package com.tareia.app.ui.viewmodel

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.tareia.app.*
import com.tareia.app.di.WorkspaceContainer
import com.tareia.app.ui.navigation.Destino
import com.tareia.app.ui.state.TareiaUiEvent
import com.tareia.app.ui.state.WorkspaceUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel del espacio académico activo (MVVM + Unidirectional Data Flow).
 * Mantiene el estado de tareas, cursos, apuntes, planificación, importaciones, Aula Virtual y Google Calendar.
 */
internal class WorkspaceViewModel(
    private val context: Context,
    private val container: WorkspaceContainer
) : ViewModel() {

    private val repository = container.academicRepository
    private val storage = container.sessionStorage
    private val calendarSync = container.calendarSync

    private val initialSnapshot = repository.load()
    private val _uiState = MutableStateFlow(
        WorkspaceUiState(
            snapshot = initialSnapshot,
            aulaState = AulaCalendarRepository.state(context, initialSnapshot.profile.email),
            importWorkspace = ImportWorkspaceStore.load(context, initialSnapshot.profile.email),
            courseImport = CourseImportStore.load(context, initialSnapshot.profile.email)
        )
    )
    val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<TareiaUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<TareiaUiEvent> = _events.asSharedFlow()

    private val taskPrefs = context.getSharedPreferences("tareia_local_data", Context.MODE_PRIVATE)
    private val aulaPrefs = context.getSharedPreferences(AulaSubscriptionStore.PREF, Context.MODE_PRIVATE)
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        refreshFromDisk()
    }

    init {
        taskPrefs.registerOnSharedPreferenceChangeListener(prefsListener)
        aulaPrefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    override fun onCleared() {
        taskPrefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        aulaPrefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        super.onCleared()
    }

    fun refreshFromDisk() {
        val loaded = repository.load()
        _uiState.update { state ->
            state.copy(
                snapshot = loaded,
                aulaState = AulaCalendarRepository.state(context, loaded.profile.email)
            )
        }
    }

    fun syncRuntimeSchedules() {
        val state = _uiState.value
        val aula = AulaCalendarRepository.state(context, state.snapshot.profile.email)
        _uiState.update { it.copy(aulaState = aula) }
        if (storage.notificationsAllowed(context)) {
            if (aula.connected) AulaCalendarJobs.schedule(context)
            state.snapshot.tasks.forEach { ReminderScheduler.schedule(context, it) }
        } else {
            AulaCalendarJobs.cancel(context)
        }
    }

    fun setSyncMessage(message: String) {
        _uiState.update { it.copy(syncMessage = message) }
    }

    fun clearCalendarSession() {
        _uiState.update { it.copy(googleCalendarConnectedEmail = "", calendarBusy = false, syncMessage = "") }
    }

    fun restoreGoogleCalendarSilently(googleCalendarAccess: GoogleCalendarAccess, email: String?) {
        _uiState.update { it.copy(googleCalendarConnectedEmail = "") }
        if (email.isNullOrBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(calendarBusy = true) }
            try {
                val token = googleCalendarAccess.restoreToken(email)
                calendarSync.verifyConnection(token)
                _uiState.update { it.copy(googleCalendarConnectedEmail = email) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Sin permiso o sin red, queda disponible la conexión explícita.
            } finally {
                _uiState.update { it.copy(calendarBusy = false) }
            }
        }
    }

    private fun withCalendarToken(
        authenticated: Boolean,
        googleCalendarAccess: GoogleCalendarAccess,
        launchConsent: (PendingIntent) -> Unit,
        onToken: (String, FirebaseUser) -> Unit
    ) {
        if (_uiState.value.calendarBusy) {
            emitMessage("Ya hay una operación de Google Calendar en curso.")
            return
        }
        val user = FirebaseAuth.getInstance().currentUser
        val email = user?.email
        val profileEmail = _uiState.value.snapshot.profile.email
        if (!authenticated || user == null || email.isNullOrBlank() || !email.equals(profileEmail, ignoreCase = true)) {
            emitMessage("Inicia sesión con Google para conectar tu calendario. El PIN no concede acceso a Google.")
            _events.tryEmit(TareiaUiEvent.NavigateTo(Destino.Permisos))
            return
        }
        _uiState.update { it.copy(calendarBusy = true) }
        googleCalendarAccess.request(
            email = email,
            launch = launchConsent,
            onComplete = { result ->
                result.onSuccess { token -> onToken(token, user) }
                    .onFailure { error ->
                        _uiState.update { it.copy(calendarBusy = false) }
                        emitMessage(error.localizedMessage ?: "No fue posible autorizar Google Calendar.")
                    }
            }
        )
    }

    fun connectGoogleCalendar(
        authenticated: Boolean,
        googleCalendarAccess: GoogleCalendarAccess,
        launchConsent: (PendingIntent) -> Unit
    ) {
        withCalendarToken(authenticated, googleCalendarAccess, launchConsent) { token, user ->
            viewModelScope.launch {
                try {
                    calendarSync.verifyConnection(token)
                    val email = user.email.orEmpty()
                    _uiState.update { it.copy(googleCalendarConnectedEmail = email) }
                    emitMessage("Google Calendar conectado: $email.")
                } catch (e: Exception) {
                    _uiState.update { it.copy(googleCalendarConnectedEmail = "") }
                    emitMessage(e.localizedMessage ?: "No se pudo comprobar la conexión con Google Calendar.")
                } finally {
                    _uiState.update { it.copy(calendarBusy = false) }
                }
            }
        }
    }

    fun syncTask(
        task: TaskItem,
        authenticated: Boolean,
        googleCalendarAccess: GoogleCalendarAccess,
        launchConsent: (PendingIntent) -> Unit,
        openAfterSync: Boolean = false
    ) {
        if (task.status == "Pendiente de validar") {
            emitMessage("Confirma o corrige primero esta tarea antes de enviarla a Google Calendar.")
            return
        }
        val profileEmail = _uiState.value.snapshot.profile.email
        if (task.googleCalendarAccount.isNotBlank() && !task.googleCalendarAccount.equals(profileEmail, ignoreCase = true)) {
            emitMessage("Esta tarea está vinculada al calendario de otra cuenta. No se sobrescribirá.")
            return
        }
        withCalendarToken(authenticated, googleCalendarAccess, launchConsent) { token, user ->
            viewModelScope.launch {
                try {
                    val id = calendarSync.upsertRemoteTask(token, user.uid, task)
                    val email = user.email.orEmpty()
                    val current = _uiState.value.snapshot
                    val next = repository.applyLocalChanges(
                        current,
                        current.copy(tasks = current.tasks.map { item ->
                            if (item.id == task.id) item.copy(googleEventId = id, googleCalendarAccount = email) else item
                        })
                    )
                    _uiState.update { it.copy(snapshot = next, googleCalendarConnectedEmail = email) }
                    emitMessage("Evento sincronizado directamente con Google Calendar ($email).")
                    if (openAfterSync) {
                        try {
                            val link = calendarSync.getEventWebLink(token, user.uid, task.id, id)
                            _events.tryEmit(TareiaUiEvent.OpenWebUrl(link))
                            emitMessage("Abriendo evento en Google Calendar...")
                        } catch (e: Exception) {
                            emitMessage("Evento sincronizado, pero no se pudo abrir: ${e.localizedMessage ?: "Error desconocido"}")
                        }
                    }
                } catch (e: Exception) {
                    emitMessage(e.localizedMessage ?: "Falló la sincronización con Google Calendar.")
                } finally {
                    _uiState.update { it.copy(calendarBusy = false) }
                }
            }
        }
    }

    fun addTask(task: TaskItem): Boolean {
        val updated = container.addTask(_uiState.value.snapshot, task) ?: return false
        _uiState.update { it.copy(snapshot = updated) }
        return true
    }

    fun editTask(
        form: TaskItem,
        replan: Boolean,
        original: TaskItem,
        authenticated: Boolean,
        googleCalendarAccess: GoogleCalendarAccess,
        launchConsent: (PendingIntent) -> Unit
    ): Boolean {
        val outcome = container.updateTask(_uiState.value.snapshot, form, replan, original)
        val next = outcome.snapshot ?: return false
        val edited = outcome.editedTask ?: return false
        _uiState.update { it.copy(snapshot = next) }
        if (edited.googleEventId.isNotBlank()) {
            syncTask(edited, authenticated, googleCalendarAccess, launchConsent, openAfterSync = false)
        }
        return true
    }

    fun toggleTask(task: TaskItem) {
        val updated = container.toggleTaskStatus(_uiState.value.snapshot, task)
        _uiState.update { it.copy(snapshot = updated) }
    }

    fun deleteTask(
        task: TaskItem,
        authenticated: Boolean,
        googleCalendarAccess: GoogleCalendarAccess,
        launchConsent: (PendingIntent) -> Unit
    ) {
        val current = _uiState.value.snapshot
        if (task.googleEventId.isBlank()) {
            val next = container.deleteTask.deleteLocally(current, task)
            _uiState.update { it.copy(snapshot = next) }
            return
        }
        if (!task.googleCalendarAccount.equals(current.profile.email, ignoreCase = true)) {
            emitMessage("No puedes eliminar un evento vinculado a otra cuenta Google.")
            return
        }
        withCalendarToken(authenticated, googleCalendarAccess, launchConsent) { token, user ->
            viewModelScope.launch {
                try {
                    val next = container.deleteTask.deleteWithRemote(_uiState.value.snapshot, task, token, user.uid)
                    _uiState.update { it.copy(snapshot = next) }
                    emitMessage("Actividad eliminada también de Google Calendar.")
                } catch (e: Exception) {
                    emitMessage("No se eliminó la actividad: ${e.localizedMessage ?: "falló Google Calendar"}.")
                } finally {
                    _uiState.update { it.copy(calendarBusy = false) }
                }
            }
        }
    }

    fun saveCourse(course: CourseItem): Boolean {
        val next = container.saveCourse(_uiState.value.snapshot, course) ?: return false
        _uiState.update { it.copy(snapshot = next) }
        return true
    }

    fun deleteCourse(
        course: CourseItem,
        authenticated: Boolean,
        googleCalendarAccess: GoogleCalendarAccess,
        launchConsent: (PendingIntent) -> Unit
    ) {
        val current = _uiState.value.snapshot
        val remoteTasks = current.tasks.filter { it.course.equals(course.name, ignoreCase = true) && it.googleEventId.isNotBlank() }
        if (remoteTasks.isEmpty()) {
            val next = container.deleteCourse.deleteLocally(current, course)
            _uiState.update { it.copy(snapshot = next) }
            return
        }
        if (remoteTasks.any { !it.googleCalendarAccount.equals(current.profile.email, ignoreCase = true) }) {
            emitMessage("El curso contiene eventos asociados a otra cuenta Google.")
            return
        }
        withCalendarToken(authenticated, googleCalendarAccess, launchConsent) { token, user ->
            viewModelScope.launch {
                try {
                    val next = container.deleteCourse.deleteWithRemote(_uiState.value.snapshot, course, remoteTasks, token, user.uid)
                    _uiState.update { it.copy(snapshot = next) }
                    emitMessage("Curso y eventos vinculados eliminados de Google Calendar.")
                } catch (e: Exception) {
                    emitMessage("El curso se conservó: no se eliminaron todos los eventos de Google (${e.localizedMessage}).")
                } finally {
                    _uiState.update { it.copy(calendarBusy = false) }
                }
            }
        }
    }

    fun confirmPlan(preview: PlanPreview): String? {
        val result = container.confirmPlan(preview)
        result.onSuccess { updated -> _uiState.update { it.copy(snapshot = updated) } }
        return result.exceptionOrNull()?.let { error ->
            if (error is IllegalArgumentException) error.message else "No se pudo guardar la planificación. Inténtalo de nuevo."
        }
    }

    fun addStudyBlock(block: StudyBlock): Boolean {
        val next = container.addStudyBlock(_uiState.value.snapshot, block) ?: return false
        _uiState.update { it.copy(snapshot = next) }
        return true
    }

    fun deleteStudyBlock(block: StudyBlock) {
        val next = container.deleteStudyBlock(_uiState.value.snapshot, block)
        _uiState.update { it.copy(snapshot = next) }
    }

    fun saveNote(note: AcademicNote) {
        val next = container.saveNote(note)
        _uiState.update { it.copy(snapshot = next) }
    }

    fun deleteNote(note: AcademicNote) {
        val next = container.deleteNote(_uiState.value.snapshot, note)
        _uiState.update { it.copy(snapshot = next) }
    }

    fun createMaterialFolder(name: String, courseId: String): String? {
        val result = container.createMaterialFolder(name, courseId)
        result.onSuccess { next -> _uiState.update { it.copy(snapshot = next) } }
        return result.exceptionOrNull()?.message
    }

    fun ensureTaskFolder(taskId: String): String {
        val next = container.ensureTaskFolder(taskId)
        _uiState.update { it.copy(snapshot = next) }
        return next.tasks.first { it.id == taskId }.materialFolderId
    }

    fun restoreTrashItem(item: TrashEntry) {
        container.restoreTrashItem(_uiState.value.snapshot, item)
            .onSuccess { next ->
                _uiState.update { it.copy(snapshot = next) }
                emitMessage("Elemento restaurado desde la papelera.")
            }
            .onFailure { error ->
                emitMessage(error.message ?: "No se pudo restaurar el elemento sin crear duplicados.")
            }
    }

    fun purgeTrashItem(item: TrashEntry) {
        val next = container.purgeTrashItem(_uiState.value.snapshot, item)
        _uiState.update { it.copy(snapshot = next) }
    }

    fun saveProfile(profile: UserProfile) {
        val next = container.saveProfile(_uiState.value.snapshot, profile)
        _uiState.update { it.copy(snapshot = next) }
    }

    fun changePin(googleEmail: String?, currentPin: String, replacementPin: String?): String? =
        container.changePin(googleEmail, currentPin, replacementPin).also {
            if (it == null) refreshFromDisk()
        }

    fun resolveAulaCourse(group: AulaCourseGroup, course: CourseItem?): String? =
        runCatching {
            require(storage.isCurrent(context)) { "La cuenta cambió. Vuelve a abrir sus cursos." }
            val next = repository.update { AulaCourseResolver.apply(it, group, course) }
            _uiState.update { it.copy(snapshot = next) }
        }.exceptionOrNull()?.message

    fun updateImport(next: ImportWorkspace) {
        ImportWorkspaceStore.save(context, _uiState.value.snapshot.profile.email, next)
        _uiState.update { it.copy(importWorkspace = next) }
    }

    fun clearImport() {
        val current = _uiState.value.importWorkspace
        ImportWorkspaceStore.clear(context)
        _uiState.update {
            it.copy(
                importWorkspace = ImportWorkspace(
                    saveMode = current.saveMode,
                    noteCourseId = current.noteCourseId,
                    noteFolderId = current.noteFolderId
                )
            )
        }
    }

    fun acceptImportedText(text: String, source: String, title: String) {
        val state = _uiState.value
        val clean = text.take(120_000)
        val drafts = if (clean.isBlank()) emptyList() else TaskExtractor.extract(clean, state.snapshot.courses, source)
        updateImport(
            ImportWorkspace(
                extractedText = clean,
                source = source,
                documentTitle = title.ifBlank { "Apunte importado" },
                drafts = drafts,
                proposalOrigin = container.localExtractor.originLabel,
                saveMode = state.importWorkspace.saveMode,
                noteCourseId = state.importWorkspace.noteCourseId,
                noteFolderId = state.importWorkspace.noteFolderId,
                feedback = if (clean.isBlank()) "No se encontró texto legible. Prueba con otro archivo."
                else "Texto reconocido. Puedes revisar las sugerencias locales o analizarlo con Gemini."
            )
        )
    }

    fun importDocument(uri: Uri, source: String = "Documento") {
        if (_uiState.value.importBusy) return
        _uiState.update { it.copy(importBusy = true) }
        val title = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull().orEmpty().ifBlank { "Apunte importado" }
        updateImport(_uiState.value.importWorkspace.copy(feedback = "Extrayendo texto del documento..."))
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { DocumentProcessor.extractText(context, uri) }
                acceptImportedText(result, source, title)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                updateImport(_uiState.value.importWorkspace.copy(feedback = "No se pudo leer el documento: ${e.localizedMessage ?: "Error desconocido"}"))
            } finally {
                _uiState.update { it.copy(importBusy = false) }
            }
        }
    }

    fun importCamera(bitmap: Bitmap) {
        if (_uiState.value.importBusy) {
            bitmap.recycle()
            return
        }
        _uiState.update { it.copy(importBusy = true) }
        updateImport(_uiState.value.importWorkspace.copy(feedback = "Reconociendo el texto de la fotografía..."))
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    try { DocumentProcessor.extractBitmap(bitmap) } finally { bitmap.recycle() }
                }
                acceptImportedText(result, "Cámara", "Apunte fotografiado")
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                updateImport(_uiState.value.importWorkspace.copy(feedback = "Error al leer la fotografía: ${e.localizedMessage ?: "Error desconocido"}"))
            } finally {
                _uiState.update { it.copy(importBusy = false) }
            }
        }
    }

    fun analyzeImportWithGemini() {
        val current = _uiState.value
        if (current.importBusy || current.importWorkspace.extractedText.isBlank()) return
        val textToAnalyze = current.importWorkspace.extractedText
        _uiState.update { it.copy(importBusy = true) }
        updateImport(current.importWorkspace.copy(feedback = "Gemini está analizando el apunte..."))
        viewModelScope.launch {
            try {
                val proposals = container.geminiExtractor.extract(
                    textToAnalyze,
                    _uiState.value.snapshot.courses,
                    _uiState.value.importWorkspace.source
                )
                val latest = _uiState.value.importWorkspace
                if (latest.extractedText == textToAnalyze) {
                    updateImport(
                        latest.copy(
                            drafts = proposals,
                            proposalOrigin = container.geminiExtractor.originLabel,
                            feedback = if (proposals.isEmpty()) "Gemini no detectó actividades explícitas. Puedes conservar el apunte sin crear tareas."
                            else "Gemini propuso ${proposals.size} actividad(es). Revisa, corrige o descarta cada una."
                        )
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                val latest = _uiState.value.importWorkspace
                updateImport(latest.copy(feedback = "No se pudo analizar con Gemini: ${e.localizedMessage ?: "Error desconocido"}. Tus propuestas anteriores se conservaron."))
            } finally {
                _uiState.update { it.copy(importBusy = false) }
            }
        }
    }

    fun commitImport() {
        val workspace = _uiState.value.importWorkspace
        container.commitImport(workspace)
            .onSuccess { (snapshot, saved) ->
                _uiState.update { it.copy(snapshot = snapshot) }
                updateImport(
                    workspace.copy(
                        savedNoteId = saved.noteId,
                        drafts = if (workspace.saveMode != "note") emptyList() else workspace.drafts,
                        feedback = "Guardado: ${saved.addedTasks.size} tarea(s) nuevas" +
                            if (workspace.saveMode != "tasks") " y apunte en Materiales. Puedes planificar las tareas desde Plan."
                            else ". Puedes planificarlas desde Plan."
                    )
                )
            }
            .onFailure { error ->
                updateImport(workspace.copy(feedback = error.message ?: "No se pudo guardar. Tu borrador se conserva."))
            }
    }

    fun updateCourseImport(next: CourseImportState) {
        CourseImportStore.save(context, _uiState.value.snapshot.profile.email, next)
        _uiState.update { it.copy(courseImport = next) }
    }

    fun analyzeCourseText() {
        if (_uiState.value.courseImportBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(courseImportBusy = true) }
            try {
                prepareCourseReview(_uiState.value.courseImport.text)
            } finally {
                _uiState.update { it.copy(courseImportBusy = false) }
            }
        }
    }

    private suspend fun prepareCourseReview(text: String) {
        val state = _uiState.value
        val owner = state.snapshot.profile.email
        val courses = state.snapshot.courses
        val names = withContext(Dispatchers.Default) { CourseExtractor.extract(text, courses) }
        if (!_uiState.value.snapshot.profile.email.equals(owner, ignoreCase = true)) return
        updateCourseImport(
            CourseImportState(
                text = text.take(120_000),
                candidates = names,
                reviewing = names.isNotEmpty(),
                message = if (names.isEmpty()) "No se detectaron cursos nuevos. Revisa el texto: escribe un nombre por línea; los cursos existentes se omiten."
                else "${names.size} posibles cursos. Confirma, corrige o descarta cada uno."
            )
        )
    }

    fun importCourses(uri: Uri) {
        if (_uiState.value.courseImportBusy) return
        val owner = _uiState.value.snapshot.profile.email
        _uiState.update { it.copy(courseImportBusy = true) }
        updateCourseImport(_uiState.value.courseImport.copy(message = "Leyendo el documento en este dispositivo…"))
        viewModelScope.launch {
            try {
                val text = withContext(Dispatchers.IO) { CourseDocumentReader.extract(context, uri) }
                if (_uiState.value.snapshot.profile.email.equals(owner, ignoreCase = true)) {
                    prepareCourseReview(text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_uiState.value.snapshot.profile.email.equals(owner, ignoreCase = true)) {
                    updateCourseImport(
                        _uiState.value.courseImport.copy(
                            message = if (e is IllegalArgumentException) e.message ?: "El archivo no es compatible."
                            else "No se pudo leer el archivo. Prueba con otra foto, PDF o documento con texto."
                        )
                    )
                }
            } finally {
                if (uri.authority == "${context.packageName}.coursephotos") {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                }
                _uiState.update { it.copy(courseImportBusy = false) }
            }
        }
    }

    fun connectAula(url: String, onSuccess: () -> Unit) = runAulaAction {
        val message = AulaCalendarRepository.connect(context, url)
        _uiState.update { it.copy(aulaMessage = message) }
        onSuccess()
    }

    fun refreshAula() = runAulaAction {
        val message = AulaCalendarRepository.sync(context)
        _uiState.update { it.copy(aulaMessage = message) }
    }

    fun disconnectAula() = runAulaAction {
        AulaCalendarRepository.disconnect(context)
        _uiState.update { it.copy(aulaMessage = "Suscripción desconectada.") }
    }

    private fun runAulaAction(action: suspend () -> Unit) {
        if (_uiState.value.aulaBusy) return
        _uiState.update { it.copy(aulaBusy = true, aulaMessage = "") }
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = when (e) {
                    is AulaCalendarFailure -> e.userMessage
                    is IllegalArgumentException -> e.message ?: "Revisa el enlace de exportación del calendario."
                    else -> "No se pudo actualizar el calendario. Tus actividades se conservaron."
                }
                _uiState.update { it.copy(aulaMessage = message) }
            } finally {
                val currentEmail = _uiState.value.snapshot.profile.email
                _uiState.update {
                    it.copy(
                        aulaBusy = false,
                        aulaState = AulaCalendarRepository.state(context, currentEmail)
                    )
                }
            }
        }
    }

    private fun emitMessage(text: String) {
        _uiState.update { it.copy(syncMessage = text) }
        _events.tryEmit(TareiaUiEvent.ShowMessage(text))
    }
}
