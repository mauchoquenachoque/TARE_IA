package com.tareia.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tareia.app.*
import com.tareia.app.di.AppContainer
import com.tareia.app.ui.components.AulaCourseReviewDialog
import com.tareia.app.ui.navigation.Destino
import com.tareia.app.ui.navigation.parentDestination
import com.tareia.app.ui.screens.*
import com.tareia.app.ui.state.TareiaUiEvent
import com.tareia.app.ui.theme.Espacio
import com.tareia.app.ui.theme.TareiaTheme
import com.tareia.app.ui.theme.changeAppearance
import com.tareia.app.ui.viewmodel.SessionViewModel
import com.tareia.app.ui.viewmodel.WorkspaceViewModel

/**
 * Shell principal de la aplicación (MVVM + Unidirectional Data Flow).
 * Coordina la identidad activa vía [SessionViewModel] y el espacio académico vía [WorkspaceViewModel].
 */
@Composable
internal fun TareIAApp(
    activity: ComponentActivity,
    incomingShare: IncomingShare?,
    onShareConsumed: () -> Unit,
    incomingWidget: WidgetRequest? = null,
    onWidgetConsumed: () -> Unit = {}
) {
    val base = LocalContext.current
    val container = remember { AppContainer.shared() }
    val googleAuth = remember(activity) { GoogleAuthManager(activity) }
    val sessionViewModel: SessionViewModel = viewModel(factory = container.sessionViewModelFactory(base))
    val sessionState by sessionViewModel.uiState.collectAsStateWithLifecycle()

    if (!sessionState.isSpaceReady) {
        TareiaTheme {
            Surface(Modifier.fillMaxSize()) {
                Column(
                    Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(sessionState.preparationError.ifBlank { "Preparando tu espacio…" })
                    if (sessionState.preparationError.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { sessionViewModel.retrySpacePreparation() }) { Text("Reintentar") }
                        TextButton(onClick = { sessionViewModel.fallbackToSignIn() }) { Text("Volver al inicio de sesión") }
                    }
                }
            }
        }
        return
    }

    val desired = sessionState.desiredOwner
    val uidKey = sessionState.firebaseUser?.uid ?: "signed-out"
    val scopedContext = remember(base, desired) { AccountStorage.bound(base, desired) }

    CompositionLocalProvider(LocalContext provides scopedContext) {
        key(desired, uidKey) {
            val workspaceViewModel: WorkspaceViewModel = viewModel(
                key = "$desired:$uidKey",
                factory = container.workspaceViewModelFactory(scopedContext)
            )
            TareiaAccountContent(
                activity = activity,
                googleAuth = googleAuth,
                sessionViewModel = sessionViewModel,
                workspaceViewModel = workspaceViewModel,
                googleEmail = sessionState.firebaseUser?.email,
                googleUid = sessionState.firebaseUser?.uid,
                localAuthenticated = sessionState.isPinSession,
                incomingShare = incomingShare,
                onShareConsumed = onShareConsumed,
                incomingWidget = incomingWidget,
                onWidgetConsumed = onWidgetConsumed
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TareiaAccountContent(
    activity: ComponentActivity,
    googleAuth: GoogleAuthManager,
    sessionViewModel: SessionViewModel,
    workspaceViewModel: WorkspaceViewModel,
    googleEmail: String?,
    googleUid: String?,
    localAuthenticated: Boolean,
    incomingShare: IncomingShare?,
    onShareConsumed: () -> Unit,
    incomingWidget: WidgetRequest?,
    onWidgetConsumed: () -> Unit
) {
    val context = LocalContext.current
    val sessionState by sessionViewModel.uiState.collectAsStateWithLifecycle()
    val state by workspaceViewModel.uiState.collectAsStateWithLifecycle()
    val data = state.snapshot

    val googleCalendarAccess = remember(activity) { GoogleCalendarAccess(activity) }
    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        googleCalendarAccess.finishResolution(result.resultCode, result.data)
    }
    val launchCalendarConsent: (android.app.PendingIntent) -> Unit = { intent ->
        calendarLauncher.launch(IntentSenderRequest.Builder(intent.intentSender).build())
    }

    var authenticated by rememberSaveable(googleUid, localAuthenticated) {
        mutableStateOf(
            googleEmail?.let { email -> googleAccountMatchesProfile(data.profile.email, email) } == true ||
                localAuthenticated
        )
    }
    LaunchedEffect(localAuthenticated) {
        if (localAuthenticated) authenticated = true
    }
    LaunchedEffect(googleUid, googleEmail, data.profile.email) {
        if (googleUid != null && googleAccountMatchesProfile(data.profile.email, googleEmail)) {
            authenticated = true
        }
    }
    LaunchedEffect(data.profile.email, localAuthenticated, googleUid) {
        workspaceViewModel.syncRuntimeSchedules()
    }

    val googleCalendarEmail = googleEmail?.takeIf { email ->
        authenticated && googleAccountMatchesProfile(data.profile.email, email)
    }
    val googleCalendarConnected = googleCalendarEmail != null &&
        state.googleCalendarConnectedEmail.equals(googleCalendarEmail, ignoreCase = true)

    LaunchedEffect(googleUid, googleCalendarEmail) {
        workspaceViewModel.restoreGoogleCalendarSilently(googleCalendarAccess, googleCalendarEmail)
    }

    var reviewAulaCourses by remember { mutableStateOf(false) }
    var widgetTaskMode by rememberSaveable { mutableStateOf("") }
    var widgetTaskToken by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableStateOf(Destino.Inicio) }
    var planTaskId by rememberSaveable { mutableStateOf("") }
    var materialCourseId by rememberSaveable { mutableStateOf<String?>(null) }
    var materialFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var materialTaskId by rememberSaveable { mutableStateOf("") }
    var importReturn by rememberSaveable { mutableStateOf(Destino.Tareas) }
    var pendingAudioText by rememberSaveable { mutableStateOf("") }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(workspaceViewModel) {
        workspaceViewModel.events.collect { event ->
            when (event) {
                is TareiaUiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.text)
                is TareiaUiEvent.NavigateTo -> page = event.destination
                is TareiaUiEvent.OpenWebUrl -> runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(event.url)))
                }.onFailure {
                    workspaceViewModel.setSyncMessage("Evento sincronizado, pero no hay una aplicación para abrir el enlace.")
                }
            }
        }
    }

    fun openImport(mode: String, courseId: String = "", folderId: String = "", origin: Destino = Destino.Tareas) {
        importReturn = origin
        if (state.importWorkspace.extractedText.isBlank()) {
            workspaceViewModel.updateImport(
                state.importWorkspace.copy(saveMode = mode, noteCourseId = courseId, noteFolderId = folderId)
            )
        }
        page = Destino.Importar
    }

    fun acceptAudio(text: String) {
        importReturn = Destino.Tareas
        workspaceViewModel.updateImport(state.importWorkspace.copy(saveMode = "tasks"))
        workspaceViewModel.acceptImportedText(text, "Audio", "Actividad dictada")
        page = Destino.Importar
    }

    LaunchedEffect(incomingWidget?.token, authenticated) {
        val request = incomingWidget ?: return@LaunchedEffect
        if (!authenticated) return@LaunchedEffect
        val binding = WidgetBindings.load(context, request.id)
        if (WidgetUpdater.kind(context, request.id) == null || binding?.owner != AccountStorage.owner(context)) {
            workspaceViewModel.setSyncMessage("Este widget pertenece a otro perfil. Abre ese perfil o vuelve a configurarlo.")
        } else {
            when (request.route) {
                "plan" -> page = Destino.Plan
                "import" -> openImport("tasks")
                else -> {
                    widgetTaskMode = request.route
                    widgetTaskToken = request.token
                    page = Destino.Tareas
                }
            }
        }
        onWidgetConsumed()
    }

    LaunchedEffect(incomingShare, authenticated) {
        if (incomingShare != null && authenticated) {
            page = Destino.Importar
            if (incomingShare.uri != null) workspaceViewModel.importDocument(incomingShare.uri, "Compartido")
            else incomingShare.text?.let { workspaceViewModel.acceptImportedText(it, "Compartido", "Texto compartido") }
            onShareConsumed()
        }
    }

    BackHandler(enabled = authenticated && page != Destino.Inicio) {
        page = parentDestination(page, importReturn)
    }

    TareiaTheme {
        if (reviewAulaCourses) {
            AulaCourseReviewDialog(
                tasks = data.tasks,
                courses = data.courses,
                onDismiss = { reviewAulaCourses = false },
                onAssign = { group, course -> workspaceViewModel.resolveAulaCourse(group, course) }
            )
        }
        if (pendingAudioText.isNotBlank()) {
            AlertDialog(
                onDismissRequest = { pendingAudioText = "" },
                title = { Text("¿Reemplazar el borrador con el dictado?") },
                text = { Text("El texto y las propuestas pendientes serán reemplazados. Las tareas y los apuntes ya guardados se conservan.") },
                confirmButton = {
                    TextButton({
                        val text = pendingAudioText
                        pendingAudioText = ""
                        acceptAudio(text)
                    }) { Text("Revisar dictado") }
                },
                dismissButton = { TextButton({ pendingAudioText = "" }) { Text("Cancelar") } }
            )
        }

        if (!authenticated) {
            AuthScreen(
                profile = data.profile,
                onCreate = { profile -> sessionViewModel.createLocalProfile(context, profile) },
                onLogin = { pin ->
                    val valid = LocalAuth.verify(data.profile, pin)
                    if (valid) {
                        AccountStorage.openPin(context)
                        sessionViewModel.authorizePinOwner(AccountStorage.owner(context))
                        authenticated = true
                    }
                    valid
                },
                onGoogleLogin = { sessionViewModel.signInWithGoogle(googleAuth) },
                googleBusy = sessionState.googleLoginBusy,
                googleMessage = sessionState.googleLoginMessage,
                allowLocalCreation = true,
                profiles = sessionViewModel.listProfiles(context),
                onProfileLogin = { owner, pin -> sessionViewModel.unlockProfileWithPin(context, owner, pin) }
            )
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text("T·", modifier = Modifier.padding(8.dp), style = MaterialTheme.typography.titleMedium)
                                }
                                Text("TARE·IA", style = MaterialTheme.typography.titleLarge)
                            }
                        },
                        navigationIcon = {
                            if (!page.principal) {
                                IconButton(onClick = { page = parentDestination(page, importReturn) }) {
                                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver")
                                }
                            }
                        },
                        actions = {
                            val dark = MaterialTheme.colorScheme.background.luminance() < .5f
                            var accountMenu by remember { mutableStateOf(false) }
                            IconButton({ changeAppearance(context, !dark) }) {
                                Icon(
                                    if (dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                    if (dark) "Usar tema claro" else "Usar tema oscuro"
                                )
                            }
                            Box {
                                IconButton({ accountMenu = true }) {
                                    Icon(Icons.Outlined.AccountCircle, "Menú de cuenta")
                                }
                                DropdownMenu(accountMenu, { accountMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Ajustes") },
                                        onClick = { accountMenu = false; page = Destino.Ajustes }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Cerrar sesión") },
                                        onClick = {
                                            accountMenu = false
                                            authenticated = false
                                            page = Destino.Inicio
                                            workspaceViewModel.clearCalendarSession()
                                            sessionViewModel.signOut(googleAuth)
                                        }
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                    )
                },
                bottomBar = {
                    val soloIconos = LocalDensity.current.fontScale >= 1.3f
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Destino.principales.forEach { destino ->
                            NavigationBarItem(
                                selected = page == destino,
                                onClick = {
                                    if (destino == Destino.Apuntes) {
                                        materialCourseId = null
                                        materialFolderId = null
                                        materialTaskId = ""
                                    }
                                    page = destino
                                },
                                icon = { Icon(destino.icono, contentDescription = if (soloIconos) destino.etiqueta else null) },
                                label = if (soloIconos) null else ({ Text(destino.etiqueta, maxLines = 1, softWrap = false) }),
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = TareiaTheme.colores.resaltador,
                                    selectedIconColor = TareiaTheme.colores.sobreResaltador,
                                    selectedTextColor = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }
                    }
                }
            ) { padding ->
                val scroll = remember(page) { ScrollState(0) }
                Box(Modifier.fillMaxSize().padding(padding)) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = Espacio.lg).widthIn(max = Espacio.anchoMax)
                            .align(Alignment.TopCenter).imePadding().verticalScroll(scroll).padding(bottom = Espacio.xl),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        when (page) {
                            Destino.Inicio -> DashboardScreen(
                                data = data,
                                onManual = {
                                    widgetTaskMode = "manual"
                                    widgetTaskToken = java.util.UUID.randomUUID().toString()
                                    page = Destino.Tareas
                                },
                                onAudio = {
                                    widgetTaskMode = "audio"
                                    widgetTaskToken = java.util.UUID.randomUUID().toString()
                                    page = Destino.Tareas
                                },
                                onImport = { openImport("tasks") },
                                onPlan = { page = Destino.Plan },
                                onTasks = { page = Destino.Tareas }
                            )
                            Destino.Tareas -> TasksScreen(
                                data = data,
                                message = state.syncMessage,
                                initialMode = widgetTaskMode,
                                entryToken = widgetTaskToken,
                                onEntryConsumed = { widgetTaskMode = "" },
                                onAdd = { workspaceViewModel.addTask(it) },
                                onEdit = { form, replan, original ->
                                    workspaceViewModel.editTask(form, replan, original, authenticated, googleCalendarAccess, launchCalendarConsent)
                                },
                                onDelete = { task ->
                                    workspaceViewModel.deleteTask(task, authenticated, googleCalendarAccess, launchCalendarConsent)
                                },
                                onToggle = { task -> workspaceViewModel.toggleTask(task) },
                                onSync = { task ->
                                    workspaceViewModel.syncTask(task, authenticated, googleCalendarAccess, launchCalendarConsent, openAfterSync = true)
                                },
                                onPlan = { task -> planTaskId = task.id; page = Destino.Plan },
                                onImport = { openImport("tasks") },
                                onAudioReview = { text ->
                                    if (state.importBusy) {
                                        workspaceViewModel.setSyncMessage("Espera a que termine la importación en curso. El dictado se conserva aquí.")
                                    } else if (state.importWorkspace.extractedText.isNotBlank()) {
                                        pendingAudioText = text
                                    } else {
                                        acceptAudio(text)
                                    }
                                },
                                onTaskFolder = { task ->
                                    materialTaskId = task.id
                                    materialFolderId = workspaceViewModel.ensureTaskFolder(task.id)
                                    page = Destino.Apuntes
                                },
                                onMaterials = { task ->
                                    materialTaskId = task.id
                                    materialFolderId = task.materialFolderId.takeIf { it.isNotBlank() }
                                    page = Destino.Apuntes
                                }
                            )
                            Destino.Importar -> ImportScreen(
                                state = data,
                                workspace = state.importWorkspace,
                                isWorking = state.importBusy,
                                onWorkspaceChange = { workspaceViewModel.updateImport(it) },
                                onDocument = { uri -> workspaceViewModel.importDocument(uri) },
                                onCamera = { bitmap -> workspaceViewModel.importCamera(bitmap) },
                                onAnalyze = { workspaceViewModel.analyzeImportWithGemini() },
                                onSaveDrafts = { workspaceViewModel.commitImport() },
                                onSaveNote = { workspaceViewModel.commitImport() },
                                onOpenNotes = {
                                    materialCourseId = state.importWorkspace.noteCourseId
                                    materialFolderId = state.importWorkspace.noteFolderId.takeIf { it.isNotBlank() }
                                    materialTaskId = ""
                                    page = Destino.Apuntes
                                },
                                onBack = { page = importReturn },
                                onOpenTasks = { page = Destino.Tareas },
                                onClear = { workspaceViewModel.clearImport() }
                            )
                            Destino.Plan -> PlannerScreen(
                                data = data,
                                initialTaskId = planTaskId,
                                onConfirmPlan = { preview -> workspaceViewModel.confirmPlan(preview) }
                            )
                            Destino.Mas -> MoreScreen(onOpen = { page = it })
                            Destino.Cursos -> CoursesScreen(
                                courses = data.courses,
                                onSave = { workspaceViewModel.saveCourse(it) },
                                onDelete = { course ->
                                    workspaceViewModel.deleteCourse(course, authenticated, googleCalendarAccess, launchCalendarConsent)
                                },
                                importState = state.courseImport,
                                busy = state.courseImportBusy,
                                onImport = { workspaceViewModel.importCourses(it) },
                                onImportChange = { workspaceViewModel.updateCourseImport(it) },
                                onAnalyzeText = { workspaceViewModel.analyzeCourseText() }
                            )
                            Destino.Horario -> ScheduleScreen(
                                blocks = data.schedule,
                                onAdd = { workspaceViewModel.addStudyBlock(it) },
                                onDelete = { workspaceViewModel.deleteStudyBlock(it) }
                            )
                            Destino.Apuntes -> NotesScreen(
                                data = data,
                                unclassifiedOnly = false,
                                onSave = { workspaceViewModel.saveNote(it) },
                                onDelete = { workspaceViewModel.deleteNote(it) },
                                onFolder = {},
                                initialCourseId = materialCourseId,
                                initialFolderId = materialFolderId,
                                initialTaskId = materialTaskId,
                                onImport = { course, folder ->
                                    materialCourseId = course
                                    materialFolderId = folder.takeIf { it.isNotBlank() }
                                    materialTaskId = ""
                                    openImport("note", course, folder, Destino.Apuntes)
                                },
                                onCreateFolder = { name, course -> workspaceViewModel.createMaterialFolder(name, course) }
                            )
                            Destino.SinClasificar -> NotesScreen(
                                data = data,
                                unclassifiedOnly = true,
                                onSave = { workspaceViewModel.saveNote(it) },
                                onDelete = { workspaceViewModel.deleteNote(it) },
                                onFolder = {},
                                onImport = { course, folder -> openImport("note", course, folder, Destino.SinClasificar) },
                                onCreateFolder = { name, course -> workspaceViewModel.createMaterialFolder(name, course) }
                            )
                            Destino.Papelera -> TrashScreen(
                                trash = data.trash,
                                onRestore = { workspaceViewModel.restoreTrashItem(it) },
                                onPurge = { workspaceViewModel.purgeTrashItem(it) }
                            )
                            Destino.Integraciones -> IntegrationsScreen(
                                data = data,
                                aulaState = state.aulaState,
                                aulaBusy = state.aulaBusy,
                                aulaMessage = state.aulaMessage,
                                onConnectAula = { url, onSuccess -> workspaceViewModel.connectAula(url, onSuccess) },
                                onRefreshAula = { workspaceViewModel.refreshAula() },
                                onDisconnectAula = { workspaceViewModel.disconnectAula() },
                                onReviewCourses = { reviewAulaCourses = true }
                            )
                            Destino.IA, Destino.Ajustes -> SettingsScreen { page = it }
                            Destino.Reporte -> ReportScreen(data.tasks)
                            Destino.Perfil -> ProfileScreen(
                                profile = data.profile,
                                onSave = { workspaceViewModel.saveProfile(it) },
                                lockEmail = AccountStorage.owner(context).isNotBlank(),
                                allowDisablePin = googleEmail?.let(::canonicalAccount) == AccountStorage.owner(context),
                                onPinChange = { current, replacement ->
                                    workspaceViewModel.changePin(googleEmail, current, replacement)
                                }
                            )
                            Destino.Calendario, Destino.Permisos -> PermissionCenter(
                                message = state.syncMessage,
                                onMessage = { workspaceViewModel.setSyncMessage(it) },
                                googleEmail = googleCalendarEmail,
                                googleConnected = googleCalendarConnected,
                                googleBusy = state.calendarBusy,
                                onConnectGoogle = {
                                    workspaceViewModel.connectGoogleCalendar(authenticated, googleCalendarAccess, launchCalendarConsent)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
