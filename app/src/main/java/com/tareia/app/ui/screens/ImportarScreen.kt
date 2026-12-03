package com.tareia.app.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tareia.app.*
import com.tareia.app.ui.components.*
import java.time.LocalDate

/** Pantalla de importación: el estado vive en TareIAApp, no en esta pestaña.
 * El usuario puede navegar, regresar y continuar el borrador incluso tras reiniciar.
 */
@Composable
internal fun ImportScreen(
    state: AppSnapshot, workspace: ImportWorkspace, isWorking: Boolean,
    onWorkspaceChange: (ImportWorkspace) -> Unit, onDocument: (Uri) -> Unit, onCamera: (Bitmap) -> Unit,
    onAnalyze: () -> Unit, onSaveDrafts: () -> Unit, onSaveNote: () -> Unit,
    onOpenNotes: () -> Unit, onClear: () -> Unit, onBack: () -> Unit = {}, onOpenTasks: () -> Unit = {}
) {
    var clearDialog by remember { mutableStateOf(false) }
    var replaceAction by remember { mutableStateOf("") }
    var discardDialog by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) onDocument(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { if (it != null) onCamera(it) }
    fun launch(action: String) { if (action == "file") picker.launch(arrayOf("application/pdf", "image/*", "text/plain", "text/csv", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")) else camera.launch(null) }
    fun choose(action: String) { if (workspace.extractedText.isNotBlank()) replaceAction = action else launch(action) }
    TextButton(onBack) { Text("Volver sin perder el borrador") }
    PageHeading("Revisar contenido", "Una sola importación para apuntes, tareas o ambos")
    SurfaceCard {
        Text("¿Qué deseas guardar?", style = MaterialTheme.typography.titleMedium)
        listOf("note" to "Solo apunte", "tasks" to "Solo tareas", "both" to "Apunte y tareas").forEach { (mode, label) ->
            FilterChip(workspace.saveMode == mode, { onWorkspaceChange(workspace.copy(saveMode = mode)) }, label = { Text(label) }, modifier = Modifier.fillMaxWidth(), enabled = !isWorking)
        }
        if (workspace.saveMode != "tasks") {
            Text("Destino del apunte · se guardará el texto extraído")
            MaterialDestination(state, workspace.noteCourseId, workspace.noteFolderId) { course, folder -> onWorkspaceChange(workspace.copy(noteCourseId = course, noteFolderId = folder)) }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            FilledTonalButton({choose("file")},enabled=!isWorking,modifier=Modifier.weight(1f)) {
                Column(Modifier.padding(vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)) {Icon(Icons.Outlined.DocumentScanner,null,Modifier.size(28.dp));Text("Elegir imagen, PDF o texto")}
            }
            FilledTonalButton({choose("camera")},enabled=!isWorking,modifier=Modifier.weight(1f)) {
                Column(Modifier.padding(vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)) {Icon(Icons.Outlined.PhotoCamera,null,Modifier.size(28.dp));Text("Tomar foto")}
            }
        }
        if (isWorking) PuntoPensando("Procesando contenido…")
        if (workspace.feedback.isNotBlank()) Text(workspace.feedback, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (workspace.extractedText.isNotBlank()) {
        SurfaceCard {
            Text("Borrador compartido", style = MaterialTheme.typography.titleMedium)
            Text("Cambiar de opción no vuelve a leer el archivo. Tu avance se conserva al navegar y al reiniciar.")
            OutlinedTextField(workspace.documentTitle, { onWorkspaceChange(workspace.copy(documentTitle = it)) }, label = { Text("Título del contenido") }, modifier = Modifier.fillMaxWidth(), enabled = !isWorking)
            OutlinedTextField(workspace.extractedText, { onWorkspaceChange(workspace.copy(extractedText = it, drafts = emptyList(), feedback = "Texto modificado. Genera propuestas si deseas crear nuevas tareas.")) }, label = { Text("Texto reconocido") }, minLines = 4, modifier = Modifier.fillMaxWidth(), enabled = !isWorking)
            if (workspace.saveMode != "note") {
                Text("Puedes generar sugerencias locales o enviar el texto a Gemini para proponer tareas. Nada se guarda hasta que confirmes.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onAnalyze, enabled = !isWorking, modifier = Modifier.fillMaxWidth()) { Text("Proponer tareas con Gemini IA") }
                TextButton({ onWorkspaceChange(workspace.copy(drafts = TaskExtractor.extract(workspace.extractedText, state.courses, workspace.source), proposalOrigin = "Local", feedback = "Revisa las propuestas antes de confirmar.")) }, enabled = !isWorking) { Text("Generar sugerencias locales") }
            }
            TextButton({ clearDialog = true }, enabled = !isWorking) { Text("Limpiar borrador") }
        }
        if (workspace.saveMode != "note") {
            if (workspace.drafts.isEmpty()) SurfaceCard { Text("No hay propuestas pendientes. Genera sugerencias para crear tareas, o elige Solo apunte.") }
            else {
                Text("Revisa ${workspace.drafts.size} propuesta(s) · ${workspace.proposalOrigin}", style = MaterialTheme.typography.titleMedium)
                TextButton({ discardDialog = true }, enabled = !isWorking) { Text("Descartar todas las propuestas") }
                workspace.drafts.forEachIndexed { index, draft -> DraftEditor(draft, state.courses, !isWorking,
                    onChange = { edited -> onWorkspaceChange(workspace.copy(drafts = workspace.drafts.toMutableList().also { it[index] = edited })) },
                    onDiscard = { onWorkspaceChange(workspace.copy(drafts = workspace.drafts.filterIndexed { i, _ -> i != index })) }) }
            }
        }
        val invalid = workspace.saveMode != "note" && workspace.drafts.any { it.title.isBlank() || runCatching { LocalDate.parse(it.dueDate) }.isFailure }
        val hasTasks = workspace.drafts.isNotEmpty() || state.tasks.any { it.importBatchId == workspace.batchId }
        SurfaceCard {
            if (invalid) Text("Corrige o descarta las propuestas sin título o fecha válida.", color = MaterialTheme.colorScheme.error)
            Text(if (workspace.saveMode == "both") "Se guardará un apunte y se relacionará con las tareas, sin duplicar el contenido." else if (workspace.saveMode == "tasks") "Solo se guardarán tareas. Las sesiones se organizan después en Plan." else "Se guardará el apunte sin crear tareas ni sesiones.")
            AppButton(when (workspace.saveMode) { "note" -> "Confirmar y guardar apunte"; "both" -> "Confirmar y guardar apunte y tareas"; else -> "Confirmar y guardar tareas" },
                if (workspace.saveMode == "note") onSaveNote else onSaveDrafts,
                enabled = !isWorking && !invalid && (workspace.saveMode == "tasks" || workspace.documentTitle.isNotBlank()) && (workspace.saveMode == "note" || hasTasks))
            if (workspace.savedNoteId.isNotBlank()) TextButton(onOpenNotes) { Text("Ver apunte en Materiales") }
            if (state.tasks.any { it.importBatchId == workspace.batchId }) TextButton(onOpenTasks) { Text("Ver tareas guardadas") }
        }
    }
    if (replaceAction.isNotBlank()) AlertDialog(onDismissRequest = { replaceAction = "" }, title = { Text("¿Elegir otro contenido?") },
        text = { Text("Si el nuevo archivo se lee correctamente reemplazará el borrador actual. Los apuntes y las tareas ya guardados se conservan.") },
        confirmButton = { TextButton({ val action = replaceAction; replaceAction = ""; launch(action) }) { Text("Elegir otro") } }, dismissButton = { TextButton({ replaceAction = "" }) { Text("Cancelar") } })
    if (clearDialog || discardDialog) AlertDialog(onDismissRequest = { clearDialog = false; discardDialog = false }, title = { Text(if (clearDialog) "¿Limpiar borrador?" else "¿Descartar propuestas?") },
        text = { Text("Los apuntes y las tareas ya guardados no se eliminarán.") }, confirmButton = { TextButton({ if (clearDialog) onClear() else onWorkspaceChange(workspace.copy(drafts = emptyList())); clearDialog = false; discardDialog = false }) { Text("Confirmar") } },
        dismissButton = { TextButton({ clearDialog = false; discardDialog = false }) { Text("Cancelar") } })
}

@Composable
internal fun DraftEditor(
    draft: TaskDraft,
    courses: List<CourseItem>,
    enabled: Boolean = true,
    onChange: (TaskDraft) -> Unit,
    onDiscard: () -> Unit
) {
    SurfaceCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Propuesta detectada")
            SelloIA(texto = "Revisar")
        }
        OutlinedTextField(
            value = draft.title,
            onValueChange = { onChange(draft.copy(title = it)) },
            label = { Text("Actividad") },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled
        )
        CampoCurso(draft.course, { onChange(draft.copy(course = it)) }, courses,
            etiqueta = "Curso (vacío = sin clasificar)")
        CampoFecha(draft.dueDate, { onChange(draft.copy(dueDate = it)) })
        if (runCatching { LocalDate.parse(draft.dueDate) }.isFailure) {
            Text("Falta una fecha válida. Corrígela o descarta esta propuesta.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
        Text("Fuente: ${draft.source}", fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onDiscard, enabled = enabled) {
            Text("Descartar esta propuesta")
        }
    }
}
