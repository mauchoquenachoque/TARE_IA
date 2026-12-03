package com.tareia.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import com.tareia.app.*
import com.tareia.app.ui.components.*

// Perfil local del estudiante.

@Composable
internal fun ProfileScreen(profile: UserProfile, onSave: (UserProfile) -> Unit, lockEmail: Boolean = false,
    onPinChange: (String, String?) -> String? = { _, _ -> "No disponible." }, allowDisablePin: Boolean = true) {
    var pinDialog by remember { mutableStateOf(false) }
    if (pinDialog) LocalPinDialog(profile.configured, profile.email, { pinDialog = false }, onPinChange, allowDisablePin)
    var name by remember(profile.name) { mutableStateOf(profile.name) }
    var email by remember(profile.email) { mutableStateOf(profile.email) }
    var code by remember(profile.studentCode) { mutableStateOf(profile.studentCode) }
    var semester by remember(profile.semester) { mutableStateOf(profile.semester) }
    var message by remember { mutableStateOf("") }
    PageHeading("Perfil")
    SurfaceCard {
        Text("Acceso con PIN", style = MaterialTheme.typography.titleMedium)
        Text(if (profile.configured) "PIN habilitado." else "Acceso sin conexión.")
        AppButton(if (profile.configured) "Administrar PIN" else "Configurar PIN", { pinDialog = true })
    }
    SurfaceCard {
        OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(email, { email = it }, readOnly = lockEmail, label = { Text("Correo del perfil") }, modifier = Modifier.fillMaxWidth())
        if (lockEmail) Text("Cierra sesión para cambiar de perfil.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(code, { code = it }, label = { Text("Código de estudiante") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(semester, { semester = it }, label = { Text("Semestre") }, modifier = Modifier.fillMaxWidth())
        AppButton("Guardar perfil", {
            if (name.isBlank() || !email.contains("@")) message = "Completa el nombre y un correo válido."
            else { onSave(profile.copy(name = name.trim(), email = email.trim(), studentCode = code.trim(), semester = semester.trim())); message = "Perfil actualizado." }
        })
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Tus datos académicos se guardan en el espacio local de esta cuenta. No se comparten automáticamente entre cuentas ni entre dispositivos.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    }
}
