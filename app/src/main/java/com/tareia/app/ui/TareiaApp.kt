package com.tareia.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.firebase.auth.FirebaseUser
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.tareia.app.*
import com.tareia.app.ui.screens.*
import com.tareia.app.ui.navigation.*
import com.tareia.app.ui.theme.*
import java.time.LocalDate
import java.util.Locale
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import kotlinx.coroutines.launch

import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Shell de la app: estado, navegación y reglas de negocio de cada destino.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TareIAApp(activity: ComponentActivity, incomingShare: IncomingShare?, onShareConsumed: () -> Unit) {
    val context = LocalContext.current
    var data by remember { mutableStateOf(AppStore.load(context)) }
    val googleAuth = remember(activity) { GoogleAuthManager(activity) }
    val authScope = rememberCoroutineScope()
    var googleLoginBusy by remember { mutableStateOf(false) }
    var googleLoginMessage by remember { mutableStateOf("") }
    // El almacenamiento actual es local, no está separado por cuentas Google.
    // Nunca mostrar el contenido de un perfil local bajo una cuenta diferente.
    var authenticated by remember {
        mutableStateOf(FirebaseAuth.getInstance().currentUser?.let { user ->
            data.profile.email.isNotBlank() && data.profile.email.equals(user.email, ignoreCase = true)
        } ?: false)
    }
    var page by rememberSaveable { mutableStateOf(Destino.Inicio) }
    var syncMessage by remember { mutableStateOf("") }
    var planTaskId by remember { mutableStateOf("") }
    // El estado vive en la raíz: cambiar de pestaña no cancela la importación.
    // Se persiste cifrado y vinculado al perfil local para recuperarlo tras reiniciar.
    var importWorkspace by remember(data.profile.email) {
        mutableStateOf(ImportWorkspaceStore.load(context, data.profile.email))
    }
    var importBusy by remember { mutableStateOf(false) }

    fun updateImport(next: ImportWorkspace) {
        ImportWorkspaceStore.save(context, data.profile.email, next)
        importWorkspace = next
    }

    fun acceptImportedText(text: String, source: String, title: String) {
        val clean = text.take(120_000)
        updateImport(ImportWorkspace(
            extractedText = clean,
            source = source,
            documentTitle = title.ifBlank { "Apunte importado" },
            drafts = if (clean.isBlank()) emptyList() else TaskExtractor.extract(clean, data.courses, source),
            proposalOrigin = "Local",
            feedback = if (clean.isBlank()) "No se encontró texto legible. Prueba con otro archivo."
                       else "Texto reconocido. Puedes revisar las sugerencias locales o analizarlo con Gemini."
        ))
    }

    fun importDocument(uri: Uri, source: String = "Documento") {
        if (importBusy) return
        importBusy = true
        val title = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull().orEmpty().ifBlank { "Apunte importado" }
        updateImport(importWorkspace.copy(feedback = "Extrayendo texto del documento..."))
        authScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { DocumentProcessor.extractText(context, uri) }
                acceptImportedText(result, source, title)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                updateImport(importWorkspace.copy(feedback = "No se pudo leer el documento: ${e.localizedMessage ?: "Error desconocido"}"))
            } finally { importBusy = false }
        }
    }

    fun importCamera(bitmap: Bitmap) {
        if (importBusy) { bitmap.recycle(); return }
        importBusy = true
        updateImport(importWorkspace.copy(feedback = "Reconociendo el texto de la fotografía..."))
        authScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    try { DocumentProcessor.extractBitmap(bitmap) } finally { bitmap.recycle() }
                }
                acceptImportedText(result, "Cámara", "Apunte fotografiado")
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                updateImport(importWorkspace.copy(feedback = "Error al leer la fotografía: ${e.localizedMessage ?: "Error desconocido"}"))
            } finally { importBusy = false }
        }
    }

    fun analyzeImportWithGemini() {
        if (importBusy || importWorkspace.extractedText.isBlank()) return
        val textToAnalyze = importWorkspace.extractedText
        importBusy = true
        updateImport(importWorkspace.copy(feedback = "Gemini está analizando el apunte..."))
        authScope.launch {
            try {
                val proposals = AiClient.extractTasks(textToAnalyze, data.courses.map { it.name })
                // No sustituir una importación diferente si el estudiante cambió de documento.
                if (importWorkspace.extractedText == textToAnalyze) {
                    updateImport(importWorkspace.copy(
                        drafts = proposals,
                        proposalOrigin = "Gemini",
                        feedback = if (proposals.isEmpty()) "Gemini no detectó actividades explícitas. Puedes conservar el apunte sin crear tareas."
                                   else "Gemini propuso ${proposals.size} actividad(es). Revisa, corrige o descarta cada una."
                    ))
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                updateImport(importWorkspace.copy(feedback = "No se pudo analizar con Gemini: ${e.localizedMessage ?: "Error desconocido"}. Tus propuestas anteriores se conservaron."))
            } finally { importBusy = false }
        }
    }

    fun saveImportedNote() {
        val content = importWorkspace.extractedText.trim()
        val title = importWorkspace.documentTitle.trim()
        if (content.isBlank() || title.isBlank()) {
            updateImport(importWorkspace.copy(feedback = "Escribe un título y agrega texto antes de guardar el apunte."))
            return
        }
        try {
            val existing = data.notes.firstOrNull { it.id == importWorkspace.savedNoteId }
            val note = existing?.copy(title = title, content = content, source = importWorkspace.source)
                ?: AcademicNote(title = title, content = content, folder = "Sin clasificar", source = importWorkspace.source)
            val updated = if (existing != null) data.notes.map { if (it.id == existing.id) note else it }
                          else listOf(note) + data.notes
            val next = data.copy(notes = updated)
            AppStore.save(context, next)
            // Confirmar la persistencia, no mostrar éxito por una acción que no quedó guardada.
            check(AppStore.load(context).notes.any { it.id == note.id && it.content == content }) {
                "No se pudo verificar el apunte guardado."
            }
            data = next
            updateImport(importWorkspace.copy(savedNoteId = note.id,
                feedback = "Apunte «${note.title}» guardado en Más → Apuntes → Sin clasificar."))
        } catch (e: Exception) {
            updateImport(importWorkspace.copy(feedback = "No se pudo guardar el apunte: ${e.localizedMessage ?: "Error desconocido"}"))
        }
    }

    // OAuth Calendar está separado de Google Sign-In. Token solo en memoria.
    val googleCalendarAccess = remember(activity) { GoogleCalendarAccess(activity) }
    var googleCalendarConnectedEmail by remember { mutableStateOf("") }
    var calendarBusy by remember { mutableStateOf(false) }
    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        googleCalendarAccess.finishResolution(result.resultCode, result.data)
    }
    val googleCalendarUser = FirebaseAuth.getInstance().currentUser?.takeIf { user ->
        authenticated && !user.email.isNullOrBlank() &&
            user.email.equals(data.profile.email, ignoreCase = true)
    }
    val googleCalendarEmail = googleCalendarUser?.email
    val googleCalendarConnected = googleCalendarEmail != null &&
        googleCalendarConnectedEmail.equals(googleCalendarEmail, ignoreCase = true)


    fun save(next: AppSnapshot) {
        data = next
        AppStore.save(context, next)
    }
    fun duplicate(task: TaskItem, exceptId: String = ""): Boolean = data.tasks.any {
        it.id != exceptId && it.title.trim().equals(task.title.trim(), true) &&
            it.course.trim().equals(task.course.trim(), true) && it.dueDate == task.dueDate
    }
    fun addTask(task: TaskItem): Boolean {
        if (duplicate(task)) return false
        save(data.copy(tasks = listOf(task) + data.tasks))
        ReminderScheduler.schedule(context, task)
        return true
    }
    /** El PIN local no basta: la cuenta tiene que estar autenticada en Firebase. */
    fun withCalendarToken(onToken: (String, FirebaseUser) -> Unit) {
        if (calendarBusy) { syncMessage = "Ya hay una operación de Google Calendar en curso."; return }
        val user = FirebaseAuth.getInstance().currentUser
        val email = user?.email
        if (!authenticated || user == null || email.isNullOrBlank() || !email.equals(data.profile.email, true)) {
            syncMessage = "Inicia sesión con Google para conectar tu calendario. El PIN no concede acceso a Google."
            page = Destino.Permisos
            return
        }
        calendarBusy = true
        googleCalendarAccess.request(
            email = email,
            launch = { intent -> calendarLauncher.launch(IntentSenderRequest.Builder(intent.intentSender).build()) },
            onComplete = { result ->
                result.onSuccess { token -> onToken(token, user) }
                    .onFailure { error ->
                        calendarBusy = false
                        syncMessage = error.localizedMessage ?: "No fue posible autorizar Google Calendar."
                    }
            }
        )
    }

    fun connectGoogleCalendar() {
        withCalendarToken { token, user ->
            authScope.launch {
                try {
                    GoogleCalendarApi.verify(token)
                    googleCalendarConnectedEmail = user.email.orEmpty()
                    syncMessage = "Google Calendar conectado: ${user.email}."
                } catch (e: Exception) {
                    googleCalendarConnectedEmail = ""
                    syncMessage = e.localizedMessage ?: "No se pudo comprobar la conexión con Google Calendar."
                } finally { calendarBusy = false }
            }
        }
    }

    /** REST Google Calendar: identificador persistente, reintentos idempotentes. */
    fun syncTask (
        task: TaskItem,
        openAfterSync: Boolean = false
    ) {
        if (task.status == "Pendiente de validar") {
            syncMessage = "Confirma o corrige primero esta tarea antes de enviarla a Google Calendar."
            return
        }
        if (task.googleCalendarAccount.isNotBlank() &&
            !task.googleCalendarAccount.equals(data.profile.email, ignoreCase = true)) {
            syncMessage = "Esta tarea está vinculada al calendario de otra cuenta. No se sobrescribirá."
            return
        }
        withCalendarToken { token, user ->
            authScope.launch {
                try {
                    val id = GoogleCalendarApi.upsert(token, user.uid, task)
                    val email = user.email.orEmpty()
                    // Actualizar la tarea vigente, no el snapshot previo al request.
                    save(data.copy(tasks = data.tasks.map { current ->
                        if (current.id == task.id) current.copy(googleEventId = id, googleCalendarAccount = email)
                        else current
                    }))
                    googleCalendarConnectedEmail = email
                    syncMessage = "Evento sincronizado directamente con Google Calendar ($email)."

                    if (openAfterSync) {
                        try {
                            val enlace = GoogleCalendarApi.getEventWebLink(
                                token = token,
                                ownerUid = user.uid,
                                taskId = task.id,
                                eventId = id
                            )

                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(enlace)
                            )

                            context.startActivity(intent)

                            syncMessage = "Abriendo evento en Google Calendar..."

                        } catch (e: Exception) {
                            syncMessage =
                                "Evento sincronizado, pero no se pudo abrir: " +
                                        (e.localizedMessage ?: "Error desconocido")
                        }
                    }


                } catch (e: Exception) {
                    syncMessage = e.localizedMessage ?: "Falló la sincronización con Google Calendar."
                } finally { calendarBusy = false }
            }
        }
    }

    fun deleteTaskLocally(task: TaskItem) {
        if (task.calendarEventId != null) runCatching { CalendarRepository.delete(context, task.calendarEventId) }
        ReminderScheduler.cancel(context, task.id)
        val trash = TrashEntry(type = "task", label = task.title, payload = AppStore.encodeTask(task))
        save(data.copy(tasks = data.tasks.filterNot { it.id == task.id },
            sessions = data.sessions.filterNot { it.taskId == task.id },
            trash = listOf(trash) + data.trash))
    }

    fun deleteTask(task: TaskItem) {
        if (task.googleEventId.isBlank()) { deleteTaskLocally(task); return }
        if (!task.googleCalendarAccount.equals(data.profile.email, ignoreCase = true)) {
            syncMessage = "No puedes eliminar un evento vinculado a otra cuenta Google."
            return
        }
        withCalendarToken { token, user ->
            authScope.launch {
                try {
                    GoogleCalendarApi.delete(token, user.uid, task)
                    deleteTaskLocally(task)
                    syncMessage = "Actividad eliminada también de Google Calendar."
                } catch (e: Exception) {
                    syncMessage = "No se eliminó la actividad: ${e.localizedMessage ?: "falló Google Calendar"}."
                } finally { calendarBusy = false }
            }
        }
    }

    fun deleteCourseLocally(course: CourseItem) {
        val relatedTasks = data.tasks.filter { it.course.equals(course.name, true) }
        val relatedNotes = data.notes.filter { it.courseId == course.id }
        val trash = mutableListOf(TrashEntry(type = "course", label = course.name, payload = AppStore.encodeCourse(course)))
        relatedTasks.forEach { trash += TrashEntry(type = "task", label = it.title, payload = AppStore.encodeTask(it)) }
        relatedNotes.forEach { trash += TrashEntry(type = "note", label = it.title, payload = AppStore.encodeNote(it)) }
        relatedTasks.forEach { task ->
            ReminderScheduler.cancel(context, task.id)
            task.calendarEventId?.let { eventId ->
                if (CalendarRepository.hasPermissions(context)) runCatching { CalendarRepository.delete(context, eventId) }
            }
        }
        save(data.copy(courses = data.courses.filterNot { it.id == course.id },
            tasks = data.tasks - relatedTasks.toSet(), notes = data.notes - relatedNotes.toSet(),
            trash = trash + data.trash))
    }

    fun deleteCourse(course: CourseItem) {
        val remoteTasks = data.tasks.filter { it.course.equals(course.name, true) && it.googleEventId.isNotBlank() }
        if (remoteTasks.isEmpty()) { deleteCourseLocally(course); return }
        if (remoteTasks.any { !it.googleCalendarAccount.equals(data.profile.email, true) }) {
            syncMessage = "El curso contiene eventos asociados a otra cuenta Google."; return
        }
        withCalendarToken { token, user ->
            authScope.launch {
                try {
                    remoteTasks.forEach { GoogleCalendarApi.delete(token, user.uid, it) }
                    deleteCourseLocally(course)
                    syncMessage = "Curso y eventos vinculados eliminados de Google Calendar."
                } catch (e: Exception) {
                    syncMessage = "El curso se conservó: no se eliminaron todos los eventos de Google (${e.localizedMessage})."
                } finally { calendarBusy = false }
            }
        }
    }

    // Procesar el contenido compartido desde la raíz: no se pierde si se cambia de pestaña.
    LaunchedEffect(incomingShare, authenticated) {
        if (incomingShare != null && authenticated) {
            page = Destino.Importar
            if (incomingShare.uri != null) importDocument(incomingShare.uri, "Compartido")
            else incomingShare.text?.let { acceptImportedText(it, "Compartido", "Texto compartido") }
            onShareConsumed()
        }
    }
    // Atrás del sistema: herramienta → Más → Inicio → salir de la app.
    BackHandler(enabled = authenticated && page != Destino.Inicio) {
        page = if (page.principal) Destino.Inicio else Destino.Mas
    }

    TareiaTheme {
        if (!authenticated) {
            AuthScreen(data.profile,
                onCreate = { profile -> save(data.copy(profile = profile)); authenticated = true },
                onLogin = { pin ->
                    val valid = LocalAuth.verify(data.profile, pin)
                    if (valid) authenticated = true
                    valid
                },
                onGoogleLogin = {
                    if (!googleLoginBusy) {
                        googleLoginBusy = true
                        googleLoginMessage = ""
                        authScope.launch {
                            try {
                                val googleUser = googleAuth.signIn()
                                val accountEmail = googleUser.email.orEmpty()
                                if (accountEmail.isBlank()) {
                                    FirebaseAuth.getInstance().signOut()
                                    googleLoginMessage = "Google no devolvió un correo válido."
                                } else if (data.profile.email.isNotBlank() &&
                                    !data.profile.email.equals(accountEmail, ignoreCase = true)
                                ) {
                                    FirebaseAuth.getInstance().signOut()
                                    googleLoginMessage = "Este dispositivo tiene datos de otro correo. Para protegerlos, entra con el mismo correo del perfil local."
                                } else {
                                    val profile = data.profile.copy(
                                        name = googleUser.displayName?.takeIf { it.isNotBlank() }
                                            ?: data.profile.name.ifBlank { "Estudiante" },
                                        email = accountEmail
                                    )
                                    save(data.copy(profile = profile))
                                    authenticated = true
                                    googleCalendarConnectedEmail = ""
                                }
                            } catch (e: GetCredentialCancellationException) {
                                // Antes se mostraba el texto técnico «[16] Cancelled by user.»
                                googleLoginMessage = "Cancelaste el inicio de sesión con Google."
                            } catch (e: NoCredentialException) {
                                googleLoginMessage = "No hay una cuenta de Google en este dispositivo. Agrégala en Ajustes o usa el acceso local."
                            } catch (e: Exception) {
                                googleLoginMessage = e.localizedMessage ?: "No se pudo iniciar sesión con Google."
                            } finally {
                                googleLoginBusy = false
                            }
                        }
                    }
                },
                googleBusy = googleLoginBusy,
                googleMessage = googleLoginMessage
            )
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = { Column { Text("TARE·IA", fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 22.sp); Text(data.profile.name, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                        navigationIcon = { if (!page.principal) IconButton(onClick = { page = Destino.Mas }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver a Más") } },
                        actions = { TextButton(onClick = {
                            authenticated = false
                            page = Destino.Inicio
                            FirebaseAuth.getInstance().signOut()
                            googleCalendarConnectedEmail = ""
                            authScope.launch { runCatching { googleAuth.clearCredentialState() } }
                        }) { Text("Salir") } },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                    )
                },
                bottomBar = {
                    // Con letra muy grande (≥ 130 %) las etiquetas no caben en 5 destinos:
                    // se muestran solo íconos y el nombre pasa a contentDescription (TalkBack).
                    val soloIconos = LocalDensity.current.fontScale >= 1.3f
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        Destino.principales.forEach { destino -> NavigationBarItem(
                            selected = page == destino, onClick = { page = destino },
                            icon = { Icon(destino.icono, contentDescription = if (soloIconos) destino.etiqueta else null) },
                            label = if (soloIconos) null else ({ Text(destino.etiqueta, maxLines = 1, softWrap = false) }),
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = TareiaTheme.colores.resaltador,
                                selectedIconColor = TareiaTheme.colores.sobreResaltador,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            )
                        ) }
                    }
                }
            ) { padding ->
                // Cada destino empieza desde arriba (antes compartían la posición de scroll).
                val scroll = remember(page) { ScrollState(0) }
                Box(Modifier.fillMaxSize().padding(padding)) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = Espacio.lg).widthIn(max = Espacio.anchoMax)
                            .align(Alignment.TopCenter).verticalScroll(scroll).padding(bottom = Espacio.xl),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        when (page) {
                            Destino.Inicio -> DashboardScreen(data)
                            Destino.Tareas -> TasksScreen(
                                data = data,
                                message = syncMessage,
                                onAdd = { addTask(it) },
                                onEdit = { edited, replan ->
                                    if (duplicate(edited, edited.id)) false else {
                                        val oldTask = data.tasks.firstOrNull { it.id == edited.id }
                                        val shouldReplan = replan && oldTask?.dueDate != edited.dueDate
                                        val sessions = if (shouldReplan) data.sessions.filterNot { it.taskId == edited.id } +
                                            TaskPlanner.propose(edited, data.courses.firstOrNull { it.name == edited.course }, data.schedule, data.sessions.filterNot { it.taskId == edited.id })
                                        else data.sessions
                                        save(data.copy(tasks = data.tasks.map { if (it.id == edited.id) edited else it }, sessions = sessions))
                                        ReminderScheduler.schedule(context, edited)
                                        // Un evento Google existente se actualiza por REST cuando se edita la tarea.
                                        if (edited.googleEventId.isNotBlank()) syncTask(edited)
                                        // Compatibilidad con eventos antiguos del calendario local.
                                        else if (edited.calendarEventId != null && CalendarRepository.hasPermissions(context) && data.selectedCalendarId != null) {
                                            runCatching { CalendarRepository.upsert(context, edited, data.selectedCalendarId!!) }
                                        }
                                        true
                                    }
                                },
                                onDelete = { task -> deleteTask(task) },
                                onToggle = { task ->
                                    val changed = task.copy(status = if (task.status == "Completada") "Pendiente" else "Completada")
                                    save(data.copy(tasks = data.tasks.map { if (it.id == task.id) changed else it }))
                                    if (changed.status == "Completada") ReminderScheduler.cancel(context, task.id) else ReminderScheduler.schedule(context, changed)
                                },
                                onSync = { task ->
                                    syncTask(task, openAfterSync = true)
                                },
                                onPlan = { task -> planTaskId = task.id; page = Destino.Plan }
                            )
                            Destino.Importar -> ImportScreen(
                                state = data,
                                workspace = importWorkspace,
                                isWorking = importBusy,
                                onWorkspaceChange = { next -> updateImport(next) },
                                onDocument = { uri -> importDocument(uri) },
                                onCamera = { bitmap -> importCamera(bitmap) },
                                onAnalyze = { analyzeImportWithGemini() },
                                onSaveDrafts = {
                                    val drafts = importWorkspace.drafts
                                    val invalid = drafts.count { draft ->
                                        draft.title.isBlank() || runCatching { LocalDate.parse(draft.dueDate) }.isFailure
                                    }
                                    if (invalid > 0) {
                                        updateImport(importWorkspace.copy(feedback =
                                            "Corrige o descarta $invalid actividad(es) sin título o fecha antes de guardar."))
                                    } else if (drafts.isNotEmpty()) {
                                        val tasks = mutableListOf<TaskItem>()
                                        val notes = mutableListOf<AcademicNote>()
                                        val batchKeys = mutableSetOf<String>()
                                        var duplicates = 0
                                        drafts.forEach { draft ->
                                            val task = TaskItem(title = draft.title.trim(), course = draft.course.trim(),
                                                dueDate = draft.dueDate, status = if (draft.course.isBlank()) "Pendiente de validar" else "Pendiente",
                                                source = draft.source, description = draft.description)
                                            val key = "${task.title.trim().lowercase(Locale.ROOT)}|${task.course.trim().lowercase(Locale.ROOT)}|${task.dueDate}"
                                            if (duplicate(task) || !batchKeys.add(key)) { duplicates++; return@forEach }
                                            tasks += task
                                            if (draft.course.isBlank()) notes += AcademicNote(title = draft.title,
                                                content = draft.description.ifBlank { draft.title },
                                                folder = "Sin clasificar", source = draft.source)
                                        }
                                        try {
                                            if (tasks.isNotEmpty()) {
                                                val next = data.copy(tasks = tasks + data.tasks, notes = notes + data.notes)
                                                AppStore.save(context, next)
                                                val idsGuardados = AppStore.load(context).tasks.map { it.id }.toSet()
                                                check(tasks.all { it.id in idsGuardados }) {
                                                    "No se pudo verificar que las tareas quedaran guardadas."
                                                }
                                                data = next
                                                tasks.forEach { runCatching { ReminderScheduler.schedule(context, it) } }
                                            }
                                            updateImport(importWorkspace.copy(
                                                drafts = if (tasks.isNotEmpty()) emptyList() else drafts,
                                                feedback = if (tasks.isEmpty()) "No se guardó ninguna tarea: las propuestas ya existen. Puedes descartarlas."
                                                           else "${tasks.size} actividad(es) guardada(s) en Tareas." +
                                                                if (duplicates > 0) " $duplicates duplicada(s) omitida(s)." else ""
                                            ))
                                        } catch (e: Exception) {
                                            updateImport(importWorkspace.copy(feedback =
                                                "No se pudo guardar las actividades: ${e.localizedMessage ?: "Error desconocido"}"))
                                        }
                                    }
                                },
                                onSaveNote = { saveImportedNote() },
                                onOpenNotes = { page = Destino.Apuntes },
                                onClear = {
                                    ImportWorkspaceStore.clear(context)
                                    importWorkspace = ImportWorkspace()
                                }
                            )
                            Destino.Plan -> PlannerScreen(data, planTaskId,
                                onSaveTask = { task -> addTask(task) },
                                onConfirmPlan = { newSessions -> save(data.copy(sessions = data.sessions.filterNot { old -> newSessions.any { it.taskId == old.taskId } } + newSessions)) }
                            )
                            Destino.Mas -> MoreScreen(onOpen = { page = it })
                            Destino.Cursos -> CoursesScreen(data.courses,
                                onSave = { course ->
                                    val duplicateCode = data.courses.any { it.id != course.id && it.abbreviation.equals(course.abbreviation, true) }
                                    if (duplicateCode) false else {
                                        val updated = if (data.courses.any { it.id == course.id }) data.courses.map { if (it.id == course.id) course else it } else listOf(course) + data.courses
                                        save(data.copy(courses = updated)); true
                                    }
                                },
                                onDelete = { course -> deleteCourse(course) }
                            )
                            Destino.Horario -> ScheduleScreen(data.schedule, onAdd = { block ->
                                val overlap = data.schedule.any { it.dayOfWeek == block.dayOfWeek && block.startMinute < it.endMinute && it.startMinute < block.endMinute }
                                if (overlap) false else { save(data.copy(schedule = data.schedule + block)); true }
                            }, onDelete = { block -> save(data.copy(schedule = data.schedule.filterNot { it.id == block.id })) })
                            Destino.Apuntes -> NotesScreen(data, unclassifiedOnly = false,
                                onSave = { note ->
                                    val updated = if (data.notes.any { it.id == note.id }) data.notes.map { if (it.id == note.id) note else it } else listOf(note) + data.notes
                                    save(data.copy(notes = updated))
                                }, onDelete = { note ->
                                    val trash = TrashEntry(type = "note", label = note.title, payload = AppStore.encodeNote(note))
                                    save(data.copy(notes = data.notes.filterNot { it.id == note.id }, trash = listOf(trash) + data.trash))
                                }, onFolder = { folder -> if (folder !in data.folders) save(data.copy(folders = data.folders + folder)) }
                            )
                            Destino.SinClasificar -> NotesScreen(data, unclassifiedOnly = true,
                                onSave = { note -> save(data.copy(notes = data.notes.map { if (it.id == note.id) note else it })) },
                                onDelete = { note ->
                                    val trash = TrashEntry(type = "note", label = note.title, payload = AppStore.encodeNote(note))
                                    save(data.copy(notes = data.notes.filterNot { it.id == note.id }, trash = listOf(trash) + data.trash))
                                }, onFolder = { folder -> if (folder !in data.folders) save(data.copy(folders = data.folders + folder)) }
                            )
                            Destino.Papelera -> TrashScreen(data.trash,
                                onRestore = { item ->
                                    val remaining = data.trash.filterNot { it.id == item.id }
                                    runCatching {
                                        when (item.type) {
                                            "task" -> { val task = AppStore.decodeTask(item.payload); save(data.copy(tasks = listOf(task) + data.tasks, trash = remaining)); ReminderScheduler.schedule(context, task) }
                                            "course" -> save(data.copy(courses = listOf(AppStore.decodeCourse(item.payload)) + data.courses, trash = remaining))
                                            "note" -> save(data.copy(notes = listOf(AppStore.decodeNote(item.payload)) + data.notes, trash = remaining))
                                        }
                                    }
                                }, onPurge = { item -> save(data.copy(trash = data.trash.filterNot { it.id == item.id })) }
                            )
                            Destino.Integraciones -> IntegrationsScreen(data, onImportMoodle = { imported ->
                                val knownIds = data.tasks.map { it.externalId }.filter { it.isNotBlank() }.toMutableSet()
                                val fresh = imported.filter { candidate ->
                                    val sameExternal = candidate.externalId.isNotBlank() && !knownIds.add(candidate.externalId)
                                    val sameFields = data.tasks.any { it.title.equals(candidate.title, true) && it.course.equals(candidate.course, true) && it.dueDate == candidate.dueDate }
                                    !sameExternal && !sameFields
                                }.map { it.copy(status = "Pendiente de validar") }
                                if (fresh.isNotEmpty()) {
                                    save(data.copy(tasks = fresh + data.tasks)); fresh.forEach { ReminderScheduler.schedule(context, it) }
                                }
                                fresh.size
                            }, onOpenCalendar = { page = Destino.Calendario })
                            Destino.Calendario -> CalendarSettingsScreen(googleCalendarEmail,
                                googleCalendarConnected, calendarBusy, syncMessage, { connectGoogleCalendar() })
                            Destino.IA -> AiSettingsScreen()
                            Destino.Reporte -> ReportScreen(data.tasks)
                            Destino.Perfil -> ProfileScreen(data.profile, onSave = { save(data.copy(profile = it)) })
                            Destino.Permisos -> PermissionCenter(syncMessage, { syncMessage = it },
                                googleCalendarEmail, googleCalendarConnected, calendarBusy, { connectGoogleCalendar() })
                        }
                    }
                }
            }
        }
    }
}
