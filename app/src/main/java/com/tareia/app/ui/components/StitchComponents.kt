package com.tareia.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tareia.app.ui.theme.TareiaTheme

@Composable
internal fun CaptureActions(onManual: () -> Unit, onAudio: () -> Unit, onImport: () -> Unit, featured: Boolean=false) {
    val background=if(featured) TareiaTheme.colores.resaltador else MaterialTheme.colorScheme.surfaceContainerLow
    Surface(color=background,contentColor=if(featured) TareiaTheme.colores.sobreResaltador else MaterialTheme.colorScheme.onSurface,shape=MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            if(featured) { Text("Registrar nueva tarea",style=MaterialTheme.typography.titleLarge);Text("Elige cómo capturar tu actividad",style=MaterialTheme.typography.bodySmall) }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                CaptureTile("Manual",Icons.Outlined.EditNote,onManual,Modifier.weight(1f),featured)
                CaptureTile("Audio",Icons.Outlined.Mic,onAudio,Modifier.weight(1f),featured)
                CaptureTile("Importar",Icons.Outlined.DocumentScanner,onImport,Modifier.weight(1f),featured)
            }
        }
    }
}
@Composable
private fun CaptureTile(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier, featured: Boolean) {
    Surface(onClick=onClick,modifier=modifier.heightIn(min=76.dp),shape=MaterialTheme.shapes.large,
        color=if(featured) MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha=.92f) else MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor=MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.padding(horizontal=4.dp,vertical=12.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Icon(icon,null,Modifier.size(24.dp));Text(label,style=MaterialTheme.typography.labelLarge,fontSize=12.sp)
        }
    }
}
internal fun headingIcon(title: String): ImageVector = when {
    title.contains("ajustes",true) -> Icons.Outlined.Settings
    title.contains("sin clasificar",true) -> Icons.Outlined.Inbox
    title.contains("propuesta",true) -> Icons.Outlined.AutoAwesome
    title.contains("guardar",true) || title.contains("confirmar",true) -> Icons.Outlined.CheckCircle
    title.contains("audio",true) -> Icons.Outlined.Mic
    title.contains("curso",true) -> Icons.Outlined.School
    title.contains("disponibilidad",true) -> Icons.Outlined.Schedule
    title.contains("aula",true) -> Icons.Outlined.Sync
    title.contains("permiso",true) -> Icons.Outlined.Security
    title.contains("perfil",true) || title.contains("PIN") -> Icons.Outlined.AccountCircle
    title.contains("papelera",true) -> Icons.Outlined.DeleteOutline
    title.contains("reporte",true) -> Icons.Outlined.PictureAsPdf
    title.contains("contenido",true) || title.contains("import",true) -> Icons.Outlined.DocumentScanner
    title.contains("apunte",true) || title.contains("material",true) -> Icons.Outlined.FolderOpen
    title.contains("plan",true) -> Icons.AutoMirrored.Outlined.EventNote
    title.contains("tarea",true) -> Icons.Outlined.TaskAlt
    else -> Icons.Outlined.GridView
}
@Composable
internal fun VisualEmpty(title: String, description: String, icon: ImageVector=Icons.Outlined.CheckCircle) {
    SurfaceCard {
        Icon(icon,null,Modifier.size(36.dp),tint=MaterialTheme.colorScheme.primary)
        Text(title,style=MaterialTheme.typography.titleMedium)
        Text(description,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
    }
}

internal fun actionIcon(text: String): ImageVector? = when {
    text.contains("Google",true) -> Icons.Outlined.AccountCircle
    text.contains("PIN",true) -> Icons.Outlined.Lock
    text.contains("notific",true) || text.contains("avisos",true) -> Icons.Outlined.NotificationsActive
    text.contains("calendario",true) -> Icons.Outlined.CalendarMonth
    text.contains("propuesta",true) -> Icons.Outlined.AutoAwesome
    text.contains("audio",true) || text.contains("dicta",true) || text.contains("micrófono",true) -> Icons.Outlined.Mic
    text.contains("import",true) || text.contains("detectar",true) -> Icons.Outlined.DocumentScanner
    text.contains("PDF",true) || text.contains("export",true) -> Icons.Outlined.PictureAsPdf
    text.contains("bloque",true) -> Icons.Outlined.Schedule
    text.contains("conectar",true) -> Icons.Outlined.Sync
    text.contains("guardar",true) || text.contains("confirmar",true) -> Icons.Outlined.CheckCircle
    text.startsWith("Agregar curso",true) -> Icons.Outlined.AddCircle
    text.contains("curso",true) -> Icons.Outlined.School
    text.contains("perfil",true) -> Icons.Outlined.AccountCircle
    else -> null
}
