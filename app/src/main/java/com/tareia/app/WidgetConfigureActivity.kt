package com.tareia.app

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tareia.app.ui.theme.TareiaTheme

class WidgetConfigureActivity : ComponentActivity() {
    private var refresh by mutableIntStateOf(0)
    override fun onResume() { super.onResume(); refresh++ }
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val kind = WidgetUpdater.kind(this, id) ?: run { finish(); return }
        setContent {
            val owner = remember(refresh) { AccountStorage.active(this) }
            val allowed = remember(refresh) { owner.isNotBlank() && AccountStorage.notificationsAllowed(AccountStorage.bound(this, owner)) }
            val profile = remember(refresh) { if (allowed) AppStore.load(AccountStorage.bound(this, owner)).profile else null }
            var details by remember { mutableStateOf(WidgetBindings.load(this, id)?.details ?: false) }
            var error by remember { mutableStateOf("") }
            TareiaTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("Configurar widget", style = MaterialTheme.typography.headlineMedium)
                        Text(kind.title, style = MaterialTheme.typography.titleLarge)
                        if (profile == null) {
                            Text("Primero abre el perfil que quieres vincular. Después vuelve aquí para guardar el widget.")
                            Button({ startActivity(Intent(this@WidgetConfigureActivity, MainActivity::class.java)) }) { Text("Abrir TARE·IA") }
                        } else {
                            Text("Perfil: ${profile.name.ifBlank { "Estudiante" }}")
                            Text(profile.email)
                            Text("Este widget pertenece a este perfil. Al cerrar sesión o cambiar de cuenta, su contenido se ocultará.")
                            if (kind == WidgetKind.PENDING || kind == WidgetKind.NEXT) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(if(kind==WidgetKind.PENDING) "Mostrar tareas y botón Completar" else "Mostrar títulos en inicio", Modifier.weight(1f))
                                    Switch(details, { details = it })
                                }
                                Text("Los títulos serán visibles en la pantalla de inicio sin escribir el PIN de la app.", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (kind == WidgetKind.PROGRESS) Text("Progreso = tareas completadas / total registrado. Excluye canceladas y papelera; no mide sesiones de estudio.")
                            Button({
                                runCatching {
                                    require(AccountStorage.active(this@WidgetConfigureActivity) == owner && AccountStorage.notificationsAllowed(AccountStorage.bound(this@WidgetConfigureActivity, owner)))
                                    WidgetBindings.save(this@WidgetConfigureActivity, id, WidgetBinding(owner, details))
                                    WidgetUpdater.request(this@WidgetConfigureActivity)
                                    setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                                    finish()
                                }.onFailure { error = "La sesión cambió o no se pudo guardar. Abre tu perfil y vuelve a intentarlo." }
                            }, Modifier.fillMaxWidth()) { Text("Guardar widget") }
                        }
                        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                        TextButton({ finish() }) { Text("Cancelar") }
                    }
                }
            }
        }
    }
}
