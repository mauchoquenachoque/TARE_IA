package com.tareia.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
internal fun LocalPinDialog(configured: Boolean, email: String, onDismiss: () -> Unit,
    onConfirm: (current: String, replacement: String?) -> String?, allowDisable: Boolean = true) {
    var current by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var disable by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (configured) "Administrar PIN local" else "Configurar PIN local") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(email)
            Text("Abre los datos de este perfil en este teléfono, incluso sin Internet. No sustituye la autorización de Google.")
            if (configured) {
                OutlinedTextField(current, { current = it; error = "" }, label = { Text("PIN actual") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                if (allowDisable) Row { Checkbox(disable, { disable = it; error = "" }); Text("Desactivar PIN", Modifier.padding(top = 12.dp)) }
                else Text("Puedes cambiar tu PIN. Para desactivarlo se necesita una sesión Google de este perfil; los perfiles exclusivamente locales deben conservarlo.")
            }
            if (!disable) {
                OutlinedTextField(replacement, { replacement = it; error = "" }, label = { Text("Nuevo PIN (mínimo 6 caracteres)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(confirmation, { confirmation = it; error = "" }, label = { Text("Confirmar PIN") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        } }, confirmButton = { TextButton({
            error = when {
                !disable && replacement.length < 6 -> "El PIN debe tener al menos 6 caracteres."
                !disable && replacement != confirmation -> "Los PIN no coinciden."
                else -> onConfirm(current, replacement.takeUnless { disable }).orEmpty()
            }
            if (error.isBlank()) onDismiss()
        }) { Text(if (disable) "Desactivar" else "Guardar PIN") } }, dismissButton = { TextButton(onDismiss) { Text("Cancelar") } })
}
