package com.tareia.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tareia.app.*
import com.tareia.app.ui.screens.CourseDialog

@Composable
internal fun AulaCourseReviewDialog(tasks: List<TaskItem>, courses: List<CourseItem>, onDismiss: () -> Unit,
    onAssign: (AulaCourseGroup, CourseItem?) -> String?) {
    val groups = AulaCourseResolver.groups(tasks)
    var selected by remember { mutableStateOf<AulaCourseGroup?>(null) }
    var creating by remember { mutableStateOf<AulaCourseGroup?>(null) }
    var message by remember { mutableStateOf("") }
    fun apply(group: AulaCourseGroup, course: CourseItem?) {
        val error = onAssign(group, course)
        message = error ?: "Relación guardada. Las asignaciones manuales se conservaron."
        if (error == null) selected = null
    }
    val draft = creating
    if (draft != null) {
        CourseDialog(CourseItem(name = draft.categories.singleOrNull().orEmpty(), abbreviation = ""),
            onDismiss = { creating = null }, onSave = { course ->
                val error = onAssign(draft, course)
                if (error == null) { creating = null; selected = null; message = "Curso creado y actividades vinculadas." }
                error
            }, heading = "Crear y vincular curso", confirmLabel = "Crear y vincular")
    } else AlertDialog(onDismissRequest = onDismiss, title = { Text("Cursos del Aula Virtual") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Confirma cómo relacionar los nombres del aula con tus cursos. Se actualizarán también las actividades importadas que no tengan una asignación manual.")
            if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.primary)
            val group = selected
            if (group == null) {
                if (groups.isEmpty()) Text("No hay nombres de curso disponibles para revisar.")
                groups.forEach { item -> OutlinedButton({ selected = item; message = "" }, modifier = Modifier.fillMaxWidth()) {
                    Text("${item.categories.joinToString(" / ")} · ${item.count} actividad(es)")
                } }
                val missing = tasks.count { it.aulaFeedId.isNotBlank() && it.aulaCourseCategories.isEmpty() }
                if (missing > 0) Text("$missing actividad(es) no incluyen curso en el calendario. Puedes asignarlo editando la actividad desde Plan. Las anteriores pueden recuperar el dato al sincronizar si el evento sigue disponible.")
            } else {
                Text("Nombre recibido: ${group.categories.joinToString(" / ")}", style = MaterialTheme.typography.titleSmall)
                Text("${group.count} actividad(es). Elige un curso existente:")
                Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                    courses.forEach { course -> OutlinedButton({ apply(group, course) }, modifier = Modifier.fillMaxWidth()) { Text("Vincular a ${course.name} (${course.abbreviation})") } }
                }
                TextButton({ creating = group }) { Text("Crear curso y vincular") }
                TextButton({ apply(group, null) }) { Text("Dejar sin asignar") }
                TextButton({ selected = null }) { Text("Volver a los grupos") }
            }
        } }, confirmButton = { TextButton(onDismiss) { Text("Cerrar") } })
}
