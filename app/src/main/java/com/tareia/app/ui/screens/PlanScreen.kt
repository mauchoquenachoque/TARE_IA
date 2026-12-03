package com.tareia.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import com.tareia.app.ui.theme.TareiaTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.tareia.app.*
import com.tareia.app.ui.components.*
import com.tareia.app.ui.util.formatMinute
import java.time.LocalDate

@Composable
internal fun PlannerScreen(data: AppSnapshot, initialTaskId: String, onConfirmPlan: (PlanPreview) -> String?) {
    var selectedId by rememberSaveable(initialTaskId) { mutableStateOf(initialTaskId) }
    var query by rememberSaveable { mutableStateOf("") }
    var filterCourse by rememberSaveable { mutableStateOf<String?>(null) }
    var status by rememberSaveable { mutableStateOf("Pendientes") }
    var period by rememberSaveable { mutableStateOf("Todas") }
    var order by rememberSaveable { mutableStateOf("Más próximas") }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var proposalJson by rememberSaveable { mutableStateOf("") }
    val proposal = remember(proposalJson) { PlanPreviewCodec.decode(proposalJson)?.takeUnless { it.newTask } }
    var message by rememberSaveable { mutableStateOf("") }
    val filters = PlanFilters(query, filterCourse, status, period, order)
    val result = remember(data.tasks, filters, page) { planTasks(data.tasks, filters, page) }
    LaunchedEffect(result.page) { page = result.page }
    LaunchedEffect(initialTaskId) {
        if (initialTaskId.isNotBlank()) {
            query = ""; filterCourse = null; status = "Todas"; period = "Todas"
            val target = planTasks(data.tasks, PlanFilters(status = "Todas", order = order), 0, anchorTaskId = initialTaskId).page
            page = target; selectedId = initialTaskId
        }
    }
    fun resetSelection() { page = 0; selectedId = "" }
    fun propose(task: TaskItem, newTask: Boolean) {
        val generated = TaskPlanner.propose(task, data.courses.firstOrNull { it.name == task.course }, data.schedule,
            data.sessions.filterNot { it.taskId == task.id })
        if (generated.isEmpty()) message = "No hay una hora libre antes del vencimiento. Revisa la fecha y tu disponibilidad en Más → Disponibilidad de estudio."
        else {
            proposalJson = PlanPreviewCodec.encode(PlanPreview(task, generated, newTask, data.schedule.isEmpty()))
            message = "Propuesta preparada. Revisa las sesiones antes de guardarlas."
        }
    }

    PageHeading("Plan de estudio", "Organiza sesiones de estudio para tus tareas existentes")
        SurfaceCard {
            Text("Selecciona una actividad", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            OutlinedTextField(query, { query = it; resetSelection() }, label = { Text("Buscar actividad o curso") }, singleLine = true, leadingIcon={Icon(Icons.Outlined.Search,null)}, modifier = Modifier.fillMaxWidth())
            var advanced by remember { mutableStateOf(false) }
            TextButton({advanced=!advanced}) { Icon(Icons.Outlined.Tune,null);Spacer(Modifier.size(8.dp));Text(if(advanced) "Ocultar filtros" else "Más filtros") }
            if(advanced) {
            PlanFilter("Curso", filterCourse?.ifBlank { "Sin curso" } ?: "Todos", listOf("Todos") + (data.courses.map { it.name } + data.tasks.map { it.course }).filter { it.isNotBlank() }.distinct().sorted() + "Sin curso") {
                filterCourse = when (it) { "Todos" -> null; "Sin curso" -> ""; else -> it }; resetSelection()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { PlanFilter("Estado", status, listOf("Pendientes", "Pendiente de validar", "Completada", "Cancelada", "Todas")) { status = it; resetSelection() } }
                Box(Modifier.weight(1f)) { PlanFilter("Fecha", period, listOf("Todas", "Hoy", "Próximos 7 días", "Vencidas")) { period = it; resetSelection() } }
            }
            PlanFilter("Orden", order, listOf("Más próximas", "Curso", "Nombre")) { order = it; resetSelection() }
            }
            Text("${result.total} actividad(es) · mostrando ${result.first}–${result.last}", style = MaterialTheme.typography.labelLarge)
            if (result.items.isEmpty()) {
                Text(if (data.tasks.isEmpty()) "Aún no tienes actividades. Registra una en Tareas antes de planificar." else "No hay actividades con estos filtros.")
                TextButton({ query = ""; filterCourse = null; status = "Todas"; period = "Todas"; resetSelection() }) { Text("Limpiar filtros") }
            }
            result.items.forEach { task -> key(task.id) {
                Card(Modifier.fillMaxWidth().selectable(selected = selectedId == task.id, role = Role.RadioButton, onClick = { selectedId = task.id }),colors=CardDefaults.cardColors(containerColor=if(selectedId==task.id) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SimboloCurso(simboloCurso(task.course,data.courses),TareiaTheme.colores.familiaDe(task.course))
                        Column(Modifier.weight(1f)) {
                            Text(task.title, fontWeight = FontWeight.SemiBold, maxLines=2, overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(task.course.ifBlank { "Sin curso" }, style = MaterialTheme.typography.bodySmall)
                            Text("Vence: ${fechaCorta(task.dueDate) ?: "Sin fecha válida"}" + if (task.dueHasTime) " · ${aulaDeadlineLabel(task).substringAfterLast(' ')}" else "", style = MaterialTheme.typography.bodySmall)
                            Text(task.status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        RadioButton(selectedId == task.id, onClick = null)
                    }
                }
            } }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ page = result.page - 1; selectedId = "" }, enabled = result.page > 0) { Text("Anterior") }
                Text("${result.page + 1} / ${result.pages}", style = MaterialTheme.typography.labelLarge)
                TextButton({ page = result.page + 1; selectedId = "" }, enabled = result.page + 1 < result.pages) { Text("Siguiente") }
            }
            val selected = result.items.firstOrNull { it.id == selectedId }
            if (selected != null) Text("Seleccionada: ${selected.title}", style = MaterialTheme.typography.bodySmall)
            AppButton("Generar propuesta", { selected?.let { propose(it, false) } }, enabled = selected != null && selected.status !in setOf("Completada", "Cancelada"))
        }
    SurfaceCard {
        Text("Próximas sesiones guardadas", style = MaterialTheme.typography.titleMedium)
        val sessions = data.sessions.filter { it.date >= LocalDate.now().toString() && (selectedId.isBlank() || it.taskId == selectedId) }
            .sortedWith(compareBy<StudySession> { it.date }.thenBy { it.startMinute })
        if (sessions.isEmpty()) Text("No hay sesiones próximas para esta selección.")
        sessions.take(10).forEach { Text("${it.date} · ${formatMinute(it.startMinute)} · ${it.durationMinutes} min · ${it.title}") }
        if (sessions.size > 10) Text("Mostrando las próximas 10 de ${sessions.size} sesiones.")
    }
    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (proposal != null) PlanProposalDialog(proposal, onDismiss = { proposalJson = ""; message = "Propuesta descartada. No se guardaron cambios." },
        onChange = { proposalJson = PlanPreviewCodec.encode(it) }, onConfirm = {
            val error = onConfirmPlan(proposal)
            if (error == null) {
                proposalJson = ""
                message = "Planificación guardada en el teléfono. No se envió a Google automáticamente."
            }
            error
        })
}

@Composable
private fun PlanFilter(label: String, value: String, options: List<String>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton({ open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("$label: $value") }
        DropdownMenu(open, { open = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            options.distinct().forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { open = false; onSelect(option) }) }
        }
    }
}

@Composable
internal fun PlanProposalDialog(preview: PlanPreview, onDismiss: () -> Unit, onChange: (PlanPreview) -> Unit, onConfirm: () -> String?) {
    var error by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.9f).padding(12.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Revisar propuesta", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(preview.task.title, style = MaterialTheme.typography.titleMedium)
                    Text("${preview.task.course.ifBlank { "Sin curso" }} · Vence ${fechaCorta(preview.task.dueDate) ?: preview.task.dueDate}" + if (preview.task.dueHasTime) " · ${aulaDeadlineLabel(preview.task).substringAfterLast(' ')}" else "")
                    SurfaceCard {
                        Text("${preview.sessions.size} sesiones · ${preview.sessions.sumOf { it.durationMinutes }} minutos · ${preview.sessions.map { it.date }.distinct().size} días", fontWeight = FontWeight.SemiBold)
                        Text("Aún no está guardada. Revisa las fechas y los horarios.", style = MaterialTheme.typography.bodySmall)
                        if (preview.defaultSchedule) Text("Sin horario configurado: se sugieren espacios de 18:00 a 21:00. Puedes cancelar y configurar tu disponibilidad en Más → Disponibilidad de estudio.", style = MaterialTheme.typography.bodySmall)
                    }
                    preview.sessions.sortedWith(compareBy<StudySession> { it.date }.thenBy { it.startMinute }).groupBy { it.date }.forEach { (date, sessions) ->
                        Text(fechaLegible(date) ?: date, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                        sessions.forEach { session -> key(session.id) { OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${formatMinute(session.startMinute)} – ${formatMinute(session.startMinute + session.durationMinutes)}", style = MaterialTheme.typography.titleMedium)
                                Text(session.title)
                                Text("Estudio · ${session.durationMinutes} minutos", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton({ error = ""; onChange(preview.copy(sessions = preview.sessions.filterNot { it.id == session.id })) }) { Text("Quitar esta sesión") }
                            }
                        } } }
                    }
                    if (preview.sessions.isEmpty()) Text("No quedan sesiones. Cancela y genera otra propuesta.", color = MaterialTheme.colorScheme.error)
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                AppButton("Confirmar y guardar planificación", { error = onConfirm().orEmpty() }, enabled = preview.sessions.isNotEmpty())
                TextButton(onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancelar propuesta") }
            }
        }
    }
}
