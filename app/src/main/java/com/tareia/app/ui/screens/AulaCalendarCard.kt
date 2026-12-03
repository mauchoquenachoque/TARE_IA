package com.tareia.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.tareia.app.*
import com.tareia.app.ui.components.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun AulaCalendarCard(state: AulaCalendarUiState, busy: Boolean, message: String,
    onConnect: (String, () -> Unit) -> Unit, onRefresh: () -> Unit, onDisconnect: () -> Unit) {
    val context = LocalContext.current
    // La URL contiene una credencial. No usar rememberSaveable ni mostrar el enlace guardado.
    var url by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var disconnect by remember { mutableStateOf(false) }
    var notifications by remember { mutableStateOf(AulaCalendarNotifications.canNotify(context)) }
    DisposableEffect(context) {
        val owner = context as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) notifications = AulaCalendarNotifications.canNotify(context) }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifications = AulaCalendarNotifications.canNotify(context)
    }
    SurfaceCard {
        Text("Calendario del Aula Virtual", fontWeight = FontWeight.SemiBold)
        Text("Conecta el calendario de tu aula.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.connected) Text("Conectado a ${state.host}", color = MaterialTheme.colorScheme.primary)
        if (!state.connected || editing) {
            OutlinedTextField(url, { url = it; error = "" }, label = { Text("URL privada del calendario HTTPS") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true, enabled = !busy,
                isError = error.isNotBlank(), modifier = Modifier.fillMaxWidth())
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            AppButton("Conectar calendario del aula", {
                val validation = runCatching { validateAulaCalendarUrl(url) }
                if (validation.isSuccess) confirm = true else error = validation.exceptionOrNull()?.message ?: "Revisa el enlace."
            }, enabled = !busy && url.isNotBlank())
            Text("Calendario → Exportar → Obtener URL.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        } else TextButton({ editing = true }, enabled = !busy) { Text("Cambiar enlace") }
        if (state.connected) {
            AppButton(if (busy) "Actualizando calendario…" else "Actualizar actividades ahora", onRefresh, enabled = !busy)
            TextButton({ disconnect = true }, enabled = !busy) { Text("Desconectar calendario del aula") }
        }
        if (busy) PuntoPensando("Consultando el calendario del aula…")
        if (state.lastSync > 0) Text("Última consulta: " + Instant.ofEpochMilli(state.lastSync).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")), fontSize = 12.sp)
        if (state.summary.isNotBlank()) Text(state.summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.error.isNotBlank()) Text(state.error, color = MaterialTheme.colorScheme.error)
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Revisión ~15 min con Internet; Android puede retrasarla. Avisos según tu configuración.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Text("Marca aquí las tareas entregadas.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        if (!notifications) {
            Text("Avisos desactivados.", color = MaterialTheme.colorScheme.error)
            if (Build.VERSION.SDK_INT >= 33) TextButton({ permission.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Activar avisos del aula") }
            TextButton({ context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)) }) { Text("Abrir ajustes de notificaciones") }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Conectar calendario del aula") },
        text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) { Text("Importar tareas y actualizar fechas. El enlace se guardará cifrado. No se enviarán a Google Calendar sin tu confirmación.") } },
        confirmButton = { TextButton({ confirm = false; onConnect(url) { url = ""; editing = false } }) { Text("Conectar e importar") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } })
    if (disconnect) AlertDialog(onDismissRequest = { disconnect = false }, title = { Text("Desconectar calendario del aula") },
        text = { Text("Se detendrá la conexión. Las tareas importadas se conservan.") },
        confirmButton = { TextButton({ disconnect = false; onDisconnect() }) { Text("Desconectar") } },
        dismissButton = { TextButton({ disconnect = false }) { Text("Cancelar") } })
}
