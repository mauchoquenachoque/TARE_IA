package com.tareia.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.tareia.app.ui.components.PageHeading
import com.tareia.app.ui.navigation.Destino

@Composable
internal fun SettingsScreen(onOpen: (Destino) -> Unit) {
    PageHeading("Ajustes", "")
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column {
            listOf(Destino.Perfil to "Datos y PIN", Destino.Permisos to "Calendario y avisos").forEachIndexed { index, (destination, description) ->
                if (index > 0) HorizontalDivider()
                ListItem(headlineContent = { Text(destination.etiqueta) }, supportingContent = { Text(description) },
                    leadingContent = { Icon(destination.icono, contentDescription = null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                    modifier = Modifier.clickable(role = Role.Button, onClickLabel = "Abrir ${destination.etiqueta}") { onOpen(destination) })
            }
        }
    }
}
