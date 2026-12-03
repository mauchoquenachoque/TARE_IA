package com.tareia.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tareia.app.*
import com.tareia.app.ui.components.*
import java.time.LocalDate

// Actividades: crear, editar, completar, sincronizar.

@Composable
internal fun TasksScreen(
    data: AppSnapshot, message: String, onAdd: (TaskItem) -> Boolean,
    onEdit: (TaskItem, Boolean, TaskItem) -> Boolean, onDelete: (TaskItem) -> Unit,
    onToggle: (TaskItem) -> Unit, onSync: (TaskItem) -> Unit, onPlan: (TaskItem) -> Unit,
    onImport: () -> Unit = {}, onAudioReview: (String) -> Unit = {},
    onTaskFolder: (TaskItem) -> Unit = {}, onMaterials: (TaskItem) -> Unit = {},
    initialMode: String = "", entryToken: String = "", onEntryConsumed: () -> Unit = {}
) {
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TaskItem?>(null) }
    var feedback by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Todas") }
    var voice by remember { mutableStateOf(false) }
    LaunchedEffect(entryToken) {
        if (initialMode == "manual") { voice = false; editing = null; showEditor = true }
        if (initialMode == "audio") { showEditor = false; voice = true }
        if (initialMode.isNotBlank()) onEntryConsumed()
    }
    PageHeading("Tareas")
    CaptureActions(
        onManual={voice=false;editing=null;showEditor=true},
        onAudio={voice=!voice},onImport=onImport)
    if (voice) VoiceTaskCard(onAudioReview)
    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Todas", "Pendiente", "Pendiente de validar", "Completada", "Cancelada").forEach { filter ->
            FilterChip(selected = status == filter, onClick = { status = filter }, label = { Text(filter) })
        }
    }
    if (feedback.isNotBlank()) Text(feedback, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val rows = data.tasks.filter { status == "Todas" || it.status == status }.sortedBy { it.dueDate }
    if (rows.isEmpty()) SurfaceCard { Text("No hay actividades en este filtro.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    // key: cada tarjeta conserva su propio estado (p. ej. la animación del tachado) al reordenarse.
    rows.forEach { task -> key(task.id) { TaskCard(task, data.courses,
        onToggle = { onToggle(task) },
        onEdit = { editing = task; showEditor = true },
        onDelete = { onDelete(task) },
        onSync = { onSync(task) },
        onPlan = { onPlan(task) },
        onFolder = if(task.materialFolderId.isBlank()) ({onTaskFolder(task)}) else null,
        onMaterials = if(task.materialFolderId.isNotBlank() || task.sourceNoteId.isNotBlank() || data.notes.any {task.id in it.linkedTaskIds}) ({onMaterials(task)}) else null
    )
    } }
    if (showEditor) TaskEditorDialog(editing, data.courses, onDismiss = { showEditor = false }, onSave = { task, replan ->
        val original = editing
        val ok = if (original == null) onAdd(task) else onEdit(task, replan, original)
        if (!ok) {
            "Ya existe una actividad con el mismo título, curso y fecha."
        } else {
            feedback = "Actividad guardada."
            showEditor = false
            null
        }
    })
}

@Composable
internal fun TaskEditorDialog(task: TaskItem?, courses: List<CourseItem>, onDismiss: () -> Unit, onSave: (TaskItem, Boolean) -> String?) {
    var title by remember(task?.id) { mutableStateOf(task?.title.orEmpty()) }
    var course by remember(task?.id) { mutableStateOf(task?.course.orEmpty()) }
    var date by remember(task?.id) { mutableStateOf(task?.dueDate ?: LocalDate.now().plusDays(7).toString()) }
    var details by remember(task?.id) { mutableStateOf(task?.description.orEmpty()) }
    var replan by remember(task?.id) { mutableStateOf(true) }
    var error by remember(task?.id) { mutableStateOf("") }
    val validDate = runCatching { LocalDate.parse(date) }.isSuccess
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (task == null) "Nueva actividad" else "Editar actividad") },
        text = { Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            OutlinedTextField(title, { title = it; error = "" }, label = { Text("Título") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            CampoCurso(course, { course = it; error = "" }, courses)
            CampoFecha(date, { date = it; error = "" })
            OutlinedTextField(details, { details = it; error = "" }, label = { Text("Descripción (opcional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            if (task != null && task.dueDate != date) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(replan, { replan = it }); Text("Proponer una nueva planificación al guardar", fontSize = 13.sp)
            }
            if (!validDate) Text("Elige una fecha límite.", color = MaterialTheme.colorScheme.error)
        } },
        confirmButton = { TextButton(enabled = title.isNotBlank() && validDate, onClick = {
            error = onSave((task ?: TaskItem(title = title.trim(), course = course.trim(), dueDate = date.trim())).copy(
                title = title.trim(), course = course.trim(), dueDate = date.trim(), description = details.trim(),
                dueAtMillis = if (task?.dueDate == date.trim()) task.dueAtMillis else null,
                dueHasTime = task?.dueDate == date.trim() && task.dueHasTime
            ), replan).orEmpty()
        }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
