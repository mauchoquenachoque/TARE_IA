package com.tareia.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tareia.app.*
import com.tareia.app.ui.components.*
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Reporte filtrado y exportación PDF.

@Composable
internal fun ReportScreen(tasks: List<TaskItem>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var course by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("Todas") }
    var exporting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val filtered = remember(tasks, course, status) {
        tasks.filter { (course.isBlank() || it.course.contains(course, true)) && (status == "Todas" || it.status == status) }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            exporting = true
            message = ""
            val snapshotTasks = filtered
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { PdfReport.write(context, uri, snapshotTasks) } }
                exporting = false
                message = result.fold(
                    onSuccess = { "Reporte guardado." },
                    onFailure = { it.message ?: "No se pudo generar el PDF." }
                )
            }
        }
    }
    PageHeading("Reporte de actividades", "Filtra y exporta tareas a PDF")
    SurfaceCard {
        OutlinedTextField(course, { course = it }, label = { Text("Filtrar por curso (opcional)") }, modifier = Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Todas", "Pendiente", "Pendiente de validar", "Completada").forEach { FilterChip(status == it, { status = it }, label = { Text(it) }) }
        }
        Text("${filtered.size} actividad(es) incluidas", color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppButton("Guardar PDF", { create.launch("TARE-IA-reporte-${LocalDate.now()}.pdf") }, enabled = filtered.isNotEmpty() && !exporting)
        if (exporting) PuntoPensando("Generando reporte PDF…")
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    filtered.forEach { task -> key(task.id) { TaskCard(task) } }
}
