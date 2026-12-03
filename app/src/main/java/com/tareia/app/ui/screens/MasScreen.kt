package com.tareia.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tareia.app.ui.navigation.Destino
import com.tareia.app.ui.components.*

@Composable
internal fun MoreScreen(onOpen: (Destino) -> Unit) {
    PageHeading("Más herramientas")
    val groups=listOf("Organización" to listOf(Destino.Cursos,Destino.Horario,Destino.Integraciones),
        "Archivo" to listOf(Destino.SinClasificar,Destino.Reporte,Destino.Papelera),"Cuenta" to listOf(Destino.Ajustes))
    groups.forEach { (label,destinations) ->
        SectionTitle(label)
        Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLowest),shape=MaterialTheme.shapes.large) {
            destinations.forEachIndexed { index,destination ->
                if(index>0) HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.35f))
                Surface(onClick={onOpen(destination)},color=MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=MaterialTheme.shapes.medium) { Icon(destination.icono,null,Modifier.padding(12.dp).size(24.dp),tint=MaterialTheme.colorScheme.onPrimaryContainer) }
                        Column(Modifier.weight(1f)) { Text(destination.etiqueta,style=MaterialTheme.typography.titleSmall) }
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,null)
                    }
                }
            }
        }
    }
}
