package com.tareia.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.tareia.app.*
import com.tareia.app.ui.components.*

// RF: acceso local y Google.

@Composable
internal fun AuthScreen(
    profile: UserProfile,
    onCreate: (UserProfile) -> Unit,
    onLogin: (String) -> Boolean,
    onGoogleLogin: () -> Unit,
    googleBusy: Boolean,
    googleMessage: String,
    allowLocalCreation: Boolean = true,
    profiles: List<LocalProfileEntry> = emptyList(),
    onProfileLogin: (String, String) -> Boolean = { _, _ -> false }
) {
    var mode by rememberSaveable { mutableStateOf("google") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var semester by rememberSaveable { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    // Desplazable: con letra grande o teclado abierto el formulario no cabe en pantalla.
    // safeDrawing: con targetSdk 35 la app es edge-to-edge; sin esto el logo quedaba bajo la
    // barra de estado y el botón bajo la barra de navegación (incluye también el teclado).
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(20.dp)) {
            SurfaceCard {
                CeldaMarca(lado = 72.dp)
                PageHeading("TARE·IA", "Elige cómo abrir tu perfil")
                AppButton("Continuar con Google", onGoogleLogin, enabled = !googleBusy)
                if (googleBusy) PuntoPensando("Conectando con Google…")
                if (googleMessage.isNotBlank()) Text(googleMessage, color = MaterialTheme.colorScheme.error)
                Text("Cada cuenta de Google tiene sus propios cursos, actividades y conexiones en este teléfono.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                OutlinedButton({ mode = "pin"; message = ""; pin = ""; selected = null }, modifier = Modifier.fillMaxWidth()) { Text("Acceder con PIN") }
                TextButton({ mode = "create"; message = ""; pin = "" }) { Text("Crear perfil local") }
                if (mode == "pin") {
                    HorizontalDivider()
                    Text("Selecciona el perfil guardado", style = MaterialTheme.typography.titleMedium)
                    if (profiles.none { it.pinEnabled }) Text("Aún no hay perfiles con PIN. Ingresa con Google y configúralo en Perfil, o crea un perfil local.")
                    profiles.filter { it.pinEnabled }.forEach { entry ->
                        OutlinedButton({ selected = entry.owner; pin = ""; message = "" }, modifier = Modifier.fillMaxWidth()) {
                            Text("${if (selected == entry.owner) "✓ " else ""}${entry.name} · ${entry.email}")
                        }
                    }
                    if (selected != null) {
                        OutlinedTextField(pin, { pin = it; message = "" }, label = { Text("PIN del perfil seleccionado") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                        AppButton("Desbloquear perfil", { if (!onProfileLogin(selected!!, pin)) message = "PIN incorrecto para este perfil." })
                    }
                    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
                }
                if (mode == "create") {
                HorizontalDivider()
                Text("Nuevo perfil exclusivamente local", style = MaterialTheme.typography.titleMedium)
                Text("Se guardará por separado. Este correo no autoriza una cuenta Google.")
                OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(email, { email = it }, label = { Text("Correo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(code, { code = it }, label = { Text("Código de estudiante (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(semester, { semester = it }, label = { Text("Semestre (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(pin, { pin = it }, label = { Text("Crea un PIN de 6 o más caracteres") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(confirmation, { confirmation = it }, label = { Text("Confirma el PIN") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
                AppButton("Crear perfil e ingresar", onClick = {
                    runCatching { require(pin == confirmation) { "Los PIN no coinciden." }; LocalAuth.create(name, email, code, semester, pin) }
                        .onSuccess(onCreate).onFailure { message = it.message ?: "Revisa los datos ingresados." }
                })
                Text("Perfil y PIN guardados localmente y cifrados en este dispositivo.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
