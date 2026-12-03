package com.tareia.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.tareia.app.*
import com.tareia.app.ui.components.*
import kotlinx.coroutines.launch

// Centro de permisos.

@Composable
internal fun PermissionCenter(
    message: String,
    onMessage: (String) -> Unit,
    googleEmail: String?,
    googleConnected: Boolean,
    googleBusy: Boolean,
    onConnectGoogle: () -> Unit
) {
    val context = LocalContext.current
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        onMessage(if (result.values.all { it }) "Permisos concedidos." else "Algunos permisos fueron denegados; las funciones no relacionadas siguen disponibles.")
    }
    val noticeContext=remember(context) {AccountStorage.context(context)}
    var noticeOptions by remember(noticeContext) {mutableStateOf(ReminderOptionsStore.load(noticeContext))}
    var savingNotices by remember {mutableStateOf(false)}
    val noticeScope=rememberCoroutineScope()
    val notificationPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null
    PageHeading("Permisos")
    SurfaceCard {
        Text("Google Calendar", fontWeight = FontWeight.SemiBold)
        Text("Conecta tu calendario.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (googleEmail.isNullOrBlank()) {
            Text("Inicia sesión con Google para conectar.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text("Cuenta: $googleEmail", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AppButton(
            text = if (googleBusy) "Conectando…" else if (googleConnected) "Comprobar conexión" else "Conectar Google Calendar",
            onClick = onConnectGoogle,
            enabled = !googleBusy && !googleEmail.isNullOrBlank()
        )
        if (googleConnected) Text("Calendario conectado.", color = MaterialTheme.colorScheme.primary)
        Text("Se solicitará acceso a tus eventos.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    }
    SurfaceCard {
        Text("Notificaciones", fontWeight = FontWeight.SemiBold)
        Text("Avisos de tareas y vencimientos.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        ReminderControls(noticeOptions,savingNotices) {next ->
            savingNotices=true
            noticeScope.launch {
                val saved=runCatching {kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ReminderOptionsStore.saveAndSchedule(noticeContext,next)
                }}
                if(saved.isSuccess) {noticeOptions=next;onMessage("Avisos actualizados.")} else onMessage("No se pudieron guardar los avisos.")
                savingNotices=false
            }
        }
        if (notificationPermission != null) AppButton("Permitir notificaciones", { permissions.launch(arrayOf(notificationPermission)) })
        else Text("Las notificaciones están habilitadas por la versión de Android.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    SurfaceCard {
        Text("Micrófono", fontWeight = FontWeight.SemiBold)
        Text("Para dictar tareas. Puede usar Internet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppButton("Permitir micrófono", { permissions.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) })
    }
    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
