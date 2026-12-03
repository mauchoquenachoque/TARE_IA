package com.tareia.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tareia.app.ui.theme.Espacio
import com.tareia.app.ui.theme.TareiaTheme

// Componentes base compartidos por todas las pantallas.

/** Título de pantalla; TalkBack lo anuncia como encabezado para navegar por secciones. */
@Composable
internal fun PageHeading(title: String, subtitle: String = "") {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Icon(headingIcon(title),null,Modifier.size(26.dp),tint=MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).semantics { heading() })
        }
        if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Subtítulo de sección dentro de una pantalla (también navegable como encabezado). */
@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
}

@Composable
internal fun SurfaceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth(), shape=MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Column(Modifier.fillMaxWidth().padding(Espacio.lg), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
internal fun AppButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().padding(vertical=2.dp)) { actionIcon(text)?.let { Icon(it,null,Modifier.size(20.dp)); androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp)) }; Text(text) }
}

/**
 * Estado de una actividad. Reemplaza el AssistChip anterior, que TalkBack
 * anunciaba como botón aunque no hacía nada. El estado se comunica con texto
 * y color a la vez (nunca solo con color).
 */
@Composable
internal fun StatusBadge(status: String, modifier: Modifier = Modifier) {
    val states=TareiaTheme.colores.estados
    val done=status.contains("completad",true)
    val color=when { done -> states.exito;status=="Pendiente de validar" -> states.ambar;status=="Cancelada" -> MaterialTheme.colorScheme.error;else -> MaterialTheme.colorScheme.onSurfaceVariant }
    Surface(modifier=modifier.semantics {contentDescription="Estado: $status"},shape=androidx.compose.foundation.shape.RoundedCornerShape(50),color=color.copy(alpha=.12f),contentColor=color) {
        Row(Modifier.padding(horizontal=8.dp,vertical=4.dp),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(if(done) Icons.Outlined.CheckCircle else if(status=="Cancelada") Icons.Outlined.Cancel else if(status=="Pendiente de validar") Icons.Outlined.Pending else Icons.Outlined.RadioButtonUnchecked,null,Modifier.size(14.dp))
            Text(if(status=="Pendiente de validar") "Por validar" else status,style=MaterialTheme.typography.labelSmall)
        }
    }
}
