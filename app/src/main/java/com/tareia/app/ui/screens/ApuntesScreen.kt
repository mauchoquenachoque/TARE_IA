package com.tareia.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.Alignment
import com.tareia.app.ui.theme.TareiaTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tareia.app.*
import com.tareia.app.ui.components.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NotesScreen(data: AppSnapshot, unclassifiedOnly: Boolean, onSave: (AcademicNote) -> Unit,
    onDelete: (AcademicNote) -> Unit, onFolder: (String) -> Unit,
    initialCourseId: String? = null, initialFolderId: String? = null, initialTaskId: String = "",
    onImport: (String, String) -> Unit = { _, _ -> }, onCreateFolder: (String, String) -> String? = { _, _ -> "No disponible." }) {
    var courseId by remember(initialCourseId, initialFolderId, initialTaskId) { mutableStateOf(if (unclassifiedOnly) "" else initialCourseId) }
    var folderId by remember(initialFolderId, initialTaskId) { mutableStateOf(initialFolderId) }
    var taskId by remember(initialTaskId) { mutableStateOf(initialTaskId) }
    var editor by remember { mutableStateOf(false) }; var editing by remember { mutableStateOf<AcademicNote?>(null) }
    var folderDialog by remember { mutableStateOf(false) }; var folderName by remember { mutableStateOf("") }; var feedback by remember { mutableStateOf("") }
    val columns=if(androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.2f || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp<360) 1 else 2
    val folders = MaterialRules.folders(data)
    val task = data.tasks.firstOrNull { it.id == taskId }
    val selectedFolder = folders.firstOrNull { it.id == folderId }
    val scope = selectedFolder?.let { MaterialRules.scope(it.courseId, data) } ?: courseId.orEmpty()
    PageHeading(if (unclassifiedOnly) "Sin clasificar" else "Materiales", "Apuntes por curso, con carpetas opcionales")
    if (!unclassifiedOnly && (courseId != null || folderId != null || task != null)) TextButton({ courseId = null; folderId = null; taskId = "" }) { Text("Ver todos los cursos") }
    FlowRow(Modifier.fillMaxWidth(),maxItemsInEachRow=columns,horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        FilledTonalButton({onImport(scope,folderId.orEmpty())},Modifier.weight(1f)) {Icon(Icons.Outlined.DocumentScanner,null);Spacer(Modifier.size(6.dp));Text("Importar apunte")}
        OutlinedButton({editing=AcademicNote(title="",content="",courseId=scope,folderId=folderId.orEmpty(),folder=selectedFolder?.name ?: "Sin clasificar");editor=true},Modifier.weight(1f)) {Icon(Icons.Outlined.EditNote,null);Spacer(Modifier.size(6.dp));Text("Escribir apunte")}
    }
    if (task != null) Text("Materiales de: ${task.title}", style = MaterialTheme.typography.titleMedium)
    else if (courseId == null && folderId == null && !unclassifiedOnly) {
        Surface(onClick={courseId=""},color=MaterialTheme.colorScheme.surfaceContainer,shape=MaterialTheme.shapes.large) {
            Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
                Icon(Icons.Outlined.Inbox,null)
                Column(Modifier.weight(1f)) {Text("Sin clasificar",style=MaterialTheme.typography.titleMedium);Text("${data.notes.count {MaterialRules.noteCourse(it,data).isBlank()}} apuntes por organizar",style=MaterialTheme.typography.bodySmall)}
                Icon(Icons.Outlined.ChevronRight,null)
            }
        }
        SectionTitle("Carpetas por curso")
        data.courses.chunked(columns).forEach { pair -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            pair.forEach { course ->
                val family=TareiaTheme.colores.familiaDe(course.name)
                Surface(onClick={courseId=course.id},modifier=Modifier.weight(1f),color=family.contenedor,contentColor=family.contenido,shape=MaterialTheme.shapes.large) {
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {Text(course.abbreviation,style=MaterialTheme.typography.labelLarge);Icon(Icons.Outlined.Folder,null)}
                        Text(course.name,style=MaterialTheme.typography.titleMedium)
                        Text("${data.notes.count { MaterialRules.noteCourse(it,data)==course.id }} apuntes",style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if(pair.size==1 && columns==2) Spacer(Modifier.weight(1f))
        } }
        if(data.notes.isNotEmpty()) SectionTitle("Apuntes recientes")
        data.notes.takeLast(3).reversed().forEach { note ->
            Surface(onClick={editing=note;editor=true},color=MaterialTheme.colorScheme.surfaceContainerLowest,shape=MaterialTheme.shapes.large) {
                Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(if(note.source.contains("foto",true)||note.source.contains("imagen",true)) Icons.Outlined.Image else if(note.source.contains("pdf",true)) Icons.Outlined.PictureAsPdf else Icons.Outlined.Description,null,Modifier.size(32.dp))
                    Column(Modifier.weight(1f)) {Text(note.title,style=MaterialTheme.typography.titleMedium);Text(note.source,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                    Icon(Icons.Outlined.ChevronRight,null)
                }
            }
        }
    } else Text(selectedFolder?.name ?: data.courses.firstOrNull { it.id == courseId }?.name ?: "Sin clasificar", style = MaterialTheme.typography.titleMedium)
    if (task == null && courseId != null && folderId == null) {
        OutlinedButton({ folderName = ""; feedback = ""; folderDialog = true }) { Text("Crear carpeta opcional") }
        folders.filter { MaterialRules.scope(it.courseId, data) == courseId }.forEach { folder ->
            OutlinedButton({ folderId = folder.id }, Modifier.fillMaxWidth()) { Text("Carpeta: ${folder.name}") }
        }
    }
    if (selectedFolder != null) TextButton({ courseId = scope; folderId = null; taskId = "" }) { Text("Volver al curso") }
    val rows = when {
        task != null -> data.notes.filter { MaterialRules.associated(it, task, data) }
        folderId != null -> data.notes.filter { MaterialRules.folderId(it, data) == folderId }
        courseId != null -> data.notes.filter { MaterialRules.noteCourse(it, data) == courseId && MaterialRules.folderId(it, data).isBlank() }
        else -> emptyList()
    }
    if (courseId != null || folderId != null || task != null) {
        if (rows.isEmpty()) SurfaceCard { Text("Aún no hay apuntes en esta ubicación. Puedes importar contenido o escribir uno.") }
        rows.forEach { note -> SurfaceCard {
            Text(note.title, style = MaterialTheme.typography.titleMedium)
            Text(note.content.take(400))
            if (note.linkedTaskIds.isNotEmpty()) Text("Relacionado con ${note.linkedTaskIds.count { id -> data.tasks.any { it.id == id } }} tarea(s)", style = MaterialTheme.typography.bodySmall)
            TextButton({ editing = note; editor = true }) { Text("Abrir / editar apunte") }
            TextButton({ onDelete(note) }) { Text("Eliminar apunte") }
        } }
    }
    if (editor) NoteDialog(editing, data, { editor = false }, { onSave(it); editor = false })
    if (folderDialog) AlertDialog(onDismissRequest = { folderDialog = false }, title = { Text("Crear carpeta") }, text = { Column {
        OutlinedTextField(folderName, { folderName = it }, label = { Text("Nombre de carpeta") }, singleLine = true)
        if (feedback.isNotBlank()) Text(feedback, color = MaterialTheme.colorScheme.error)
    } }, confirmButton = { TextButton({ feedback = onCreateFolder(folderName, scope).orEmpty(); if (feedback.isBlank()) folderDialog = false }) { Text("Crear") } }, dismissButton = { TextButton({ folderDialog = false }) { Text("Cancelar") } })
}

@Composable
internal fun NoteDialog(note: AcademicNote?, data: AppSnapshot, onDismiss: () -> Unit, onSave: (AcademicNote) -> Unit) {
    var title by remember(note?.id) { mutableStateOf(note?.title.orEmpty()) }
    var content by remember(note?.id) { mutableStateOf(note?.content.orEmpty()) }
    var course by remember(note?.id) { mutableStateOf(note?.let { MaterialRules.noteCourse(it, data) }.orEmpty()) }
    var folder by remember(note?.id) { mutableStateOf(note?.let { MaterialRules.folderId(it, data) }.orEmpty()) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Apunte") }, text = { Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(title, { title = it }, label = { Text("Título") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(content, { content = it }, label = { Text("Contenido") }, minLines = 4, modifier = Modifier.fillMaxWidth())
        MaterialDestination(data, course, folder) { c, f -> course = c; folder = f }
    } }, confirmButton = { TextButton({
        val target = MaterialRules.folders(data).firstOrNull { it.id == folder }
        onSave((note ?: AcademicNote(title = "", content = "")).copy(title = title.trim(), content = content.trim(), courseId = course, folderId = folder, folder = target?.name ?: "Sin clasificar"))
    }, enabled = title.isNotBlank() && content.isNotBlank()) { Text("Guardar") } }, dismissButton = { TextButton(onDismiss) { Text("Cancelar") } })
}
