package com.tareia.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.tareia.app.*
import com.tareia.app.ui.components.*
import com.tareia.app.ui.theme.Espacio
import com.tareia.app.ui.theme.TareiaTheme
import java.io.File
import java.util.Locale

@Composable
internal fun CoursesScreen(courses: List<CourseItem>, onSave: (CourseItem) -> Boolean, onDelete: (CourseItem) -> Unit,
    importState: CourseImportState, busy: Boolean, onImport: (Uri) -> Unit,
    onImportChange: (CourseImportState) -> Unit, onAnalyzeText: () -> Unit) {
    val context = LocalContext.current
    var dialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CourseItem?>(null) }
    var feedback by remember { mutableStateOf("") }
    var importOptions by remember {mutableStateOf(false)}
    var details by remember {mutableStateOf<CourseItem?>(null)}
    var showText by rememberSaveable { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var pendingPhoto by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onImport(uri) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingPhoto.takeIf { it.isNotBlank() }?.let(Uri::parse)
        if (success && uri != null) onImport(uri)
        else if (uri != null) runCatching { context.contentResolver.delete(uri, null, null) }
        pendingPhoto = ""
    }
    fun saveCourse(course: CourseItem): String? = CourseExtractor.validation(course, courses)
        ?: if (onSave(course)) null else "No se pudo guardar: revisa si el nombre o la abreviatura ya existen."
    fun advance(created: Boolean) {
        val next = importState.index + 1
        val count = importState.created + if (created) 1 else 0
        val skipped = importState.skipped + if (created) 0 else 1
        onImportChange(importState.copy(index = next, created = count, skipped = skipped, draft = null, reviewing = next < importState.candidates.size,
            message = if (next >= importState.candidates.size) "Revisión finalizada: $count curso(s) creados · $skipped descartados." else importState.message))
    }
    val pending = importState.index < importState.candidates.size
    fun chooseDocument() {
        importOptions=false
        runCatching {picker.launch(arrayOf("application/pdf","image/*","text/plain","text/csv","application/vnd.openxmlformats-officedocument.wordprocessingml.document"))}
            .onFailure {feedback="No se pudo abrir el selector de archivos."}
    }
    fun takePhoto() {
        importOptions=false
        runCatching {
            val directory=File(context.cacheDir,"course_photos").apply {mkdirs()}
            directory.listFiles()?.filter {System.currentTimeMillis()-it.lastModified()>86_400_000}?.forEach {it.delete()}
            val photo=File.createTempFile("course_",".jpg",directory)
            val uri=FileProvider.getUriForFile(context,"${context.packageName}.coursephotos",photo)
            pendingPhoto=uri.toString();camera.launch(uri)
        }.onFailure {feedback="No se pudo abrir la cámara."}
    }
    PageHeading("Cursos")
    AppButton("Agregar curso",{editing=null;dialog=true},enabled=!busy && !importState.reviewing)
    OutlinedButton({importOptions=true},enabled=!busy && !pending,modifier=Modifier.fillMaxWidth()) {Icon(Icons.Outlined.DocumentScanner,null);Spacer(Modifier.size(8.dp));Text("Importar cursos")}
    if(importOptions) AlertDialog(onDismissRequest={importOptions=false},icon={Icon(Icons.Outlined.DocumentScanner,null)},title={Text("Importar cursos")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        FilledTonalButton({takePhoto()},Modifier.fillMaxWidth()) {Icon(Icons.Outlined.PhotoCamera,null);Spacer(Modifier.size(8.dp));Text("Tomar foto")}
        FilledTonalButton({chooseDocument()},Modifier.fillMaxWidth()) {Icon(Icons.Outlined.DocumentScanner,null);Spacer(Modifier.size(8.dp));Text("Elegir documento o imagen")}
    }},confirmButton={TextButton({importOptions=false}) {Text("Cancelar")}})
    if(busy) PuntoPensando("Leyendo cursos…")
    if(importState.message.isNotBlank()) Text(importState.message,style=MaterialTheme.typography.bodySmall)
    if(pending) {
        Text("${importState.candidates.size-importState.index} por revisar · ${importState.created} creados",style=MaterialTheme.typography.labelLarge)
        AppButton("Continuar revisión de cursos",{onImportChange(importState.copy(reviewing=true))},enabled=!busy)
        TextButton({discard=true}) {Icon(Icons.Outlined.DeleteOutline,null);Spacer(Modifier.size(8.dp));Text("Descartar pendientes")}
    }
    TextButton({showText=!showText}) {Icon(Icons.Outlined.EditNote,null);Spacer(Modifier.size(8.dp));Text(if(showText) "Ocultar lista" else "Pegar lista")}
    if(showText) {
        OutlinedTextField(importState.text,{onImportChange(importState.copy(text=it.take(120_000)))},label={Text("Un curso por línea")},minLines=3,maxLines=8,enabled=!busy && !pending,modifier=Modifier.fillMaxWidth())
        AppButton("Detectar cursos y revisar",onAnalyzeText,enabled=!busy && !pending && importState.text.isNotBlank())
    }
    if(feedback.isNotBlank()) Text(feedback,color=MaterialTheme.colorScheme.onSurfaceVariant)
    if(courses.isEmpty()) VisualEmpty("Aún no hay cursos","Agrega o importa uno.",Icons.Outlined.School)
    else TablaCursos(courses,emptyList(),onCurso={details=it})
    details?.let {course -> AlertDialog(onDismissRequest={details=null},icon={Icon(Icons.Outlined.School,null)},title={Text(course.name)},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(course.abbreviation,style=MaterialTheme.typography.titleMedium)
        Text("Prioridad: ${course.priority}/5")
        Text("Dificultad: ${course.difficulty}/5")
        TextButton({onDelete(course);details=null}) {Icon(Icons.Outlined.DeleteOutline,null);Spacer(Modifier.size(8.dp));Text("Eliminar a papelera")}
    }},confirmButton={TextButton({details=null;editing=course;dialog=true}) {Icon(Icons.Outlined.Edit,null);Spacer(Modifier.size(8.dp));Text("Editar")}},dismissButton={TextButton({details=null}) {Text("Cerrar")}}) }
    if (dialog) CourseDialog(editing, onDismiss = { dialog = false }, onSave = {
        val error = saveCourse(it)
        if (error == null) { feedback = "Curso guardado."; dialog = false }
        error
    })
    if (importState.reviewing && pending) {
        val candidate = remember(importState.index, importState.candidates, importState.draft) {
            val name = importState.candidates[importState.index]
            importState.draft ?: CourseItem(id = "course-${importState.batchId}-${importState.index}", name = name, abbreviation = CourseExtractor.abbreviation(name, courses))
        }
        CourseDialog(candidate, heading = "Confirmar curso ${importState.index + 1} de ${importState.candidates.size}",
            confirmLabel = "Crear curso y continuar", dismissLabel = "Descartar este curso",
            onDismiss = { advance(false) }, onPause = { draft -> onImportChange(importState.copy(reviewing = false, draft = draft)) },
            onSave = { val error = saveCourse(it); if (error == null) advance(true); error })
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("Descartar cursos pendientes") },
        text = { Text("Los cursos que ya confirmaste se conservan. Se eliminará solo el borrador pendiente.") },
        confirmButton = { TextButton({ onImportChange(CourseImportState(message = "Borrador descartado. Tus cursos guardados se conservan.")); discard = false }) { Text("Descartar pendientes") } },
        dismissButton = { TextButton({ discard = false }) { Text("Cancelar") } })
}

@Composable
internal fun CourseDialog(course: CourseItem?, onDismiss: () -> Unit, onSave: (CourseItem) -> String?,
    heading: String? = null, confirmLabel: String = "Guardar", dismissLabel: String = "Cancelar", onPause: ((CourseItem) -> Unit)? = null) {
    var name by rememberSaveable(course?.id) { mutableStateOf(course?.name.orEmpty()) }
    var abbreviation by rememberSaveable(course?.id) { mutableStateOf(course?.abbreviation.orEmpty()) }
    var priority by rememberSaveable(course?.id) { mutableIntStateOf(course?.priority ?: 3) }
    var difficulty by rememberSaveable(course?.id) { mutableIntStateOf(course?.difficulty ?: 3) }
    var error by remember(course?.id) { mutableStateOf("") }
    val formScroll = rememberScrollState()
    LaunchedEffect(error) { if (error.isNotBlank()) formScroll.scrollTo(0) }
    fun currentDraft() = (course ?: CourseItem(name = name.trim(), abbreviation = abbreviation.trim())).copy(name = name.trim(), abbreviation = abbreviation.trim(), priority = priority, difficulty = difficulty)
    AlertDialog(onDismissRequest = { if (onPause != null) onPause(currentDraft()) else onDismiss() }, title = { Text(heading ?: if (course == null) "Nuevo curso" else "Editar curso") },
        text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(formScroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onPause != null) Text("Revisa y confirma.", style = MaterialTheme.typography.bodySmall)
            if (onPause != null && name.contains('|')) Text("Revisa las barras «|» del nombre: podrían ser números romanos mal leídos (I, II, III).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            OutlinedTextField(name, { name = it.take(120); error = "" }, label = { Text("Nombre del curso") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(abbreviation, { abbreviation = it.uppercase(Locale.ROOT).take(12); error = "" }, label = { Text("Abreviatura única") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Prioridad académica: $priority/5"); Slider(priority.toFloat(), { priority = it.toInt().coerceIn(1, 5) }, valueRange = 1f..5f, steps = 3)
            Text("Dificultad percibida: $difficulty/5"); Slider(difficulty.toFloat(), { difficulty = it.toInt().coerceIn(1, 5) }, valueRange = 1f..5f, steps = 3)
            if (onPause != null) TextButton({ onPause(currentDraft()) }) { Text("Pausar revisión") }
        } },
        confirmButton = { TextButton(enabled = name.isNotBlank() && abbreviation.isNotBlank(), onClick = {
            error = onSave(currentDraft()).orEmpty()
        }) { Text(confirmLabel) } }, dismissButton = { TextButton(onDismiss) { Text(dismissLabel) } })
}
