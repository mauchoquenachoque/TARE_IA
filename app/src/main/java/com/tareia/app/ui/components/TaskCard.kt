package com.tareia.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tareia.app.*
import com.tareia.app.ui.theme.TareiaTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun TaskCard(task: TaskItem,cursos: List<CourseItem> = emptyList(),onToggle: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,onDelete: (() -> Unit)? = null,onSync: (() -> Unit)? = null,onPlan: (() -> Unit)? = null,
    onFolder: (() -> Unit)? = null,onMaterials: (() -> Unit)? = null) {
    val haptic=androidx.compose.ui.platform.LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    val done=task.status=="Completada"
    val large=androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.3f
    val urgency=urgenciaDe(task)
    val date=runCatching {LocalDate.parse(task.dueDate)}.getOrNull()
    val label=when(date) {null -> "Sin fecha";LocalDate.now() -> "Hoy";LocalDate.now().plusDays(1) -> "Mañana";else -> date.format(DateTimeFormatter.ofPattern(if(date.year==LocalDate.now().year) "d MMM" else "d MMM yyyy",Locale("es")))}
    val hour=if(task.dueHasTime && task.dueAtMillis!=null) " · "+java.time.Instant.ofEpochMilli(task.dueAtMillis).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm")) else ""
    @Composable fun badge() {
        if(task.status=="Pendiente" && urgency.nivel in setOf(NivelUrgencia.Urgente,NivelUrgencia.Vencida,NivelUrgencia.Pronto)) {
            val color=colorUrgencia(urgency.nivel)
            Surface(color=color.copy(alpha=.12f),contentColor=color,shape=androidx.compose.foundation.shape.RoundedCornerShape(50)) {
                Row(Modifier.padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Outlined.Schedule,null,Modifier.size(14.dp))
                    Text(urgency.texto,style=MaterialTheme.typography.labelMedium,maxLines=2)
                }
            }
        } else StatusBadge(task.status)
    }
    SurfaceCard {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.semantics {contentDescription="Curso: ${task.course.ifBlank { "Sin curso" }}"}) {
                SimboloCurso(simboloCurso(task.course.ifBlank { "Sin curso" },cursos),TareiaTheme.colores.familiaDe(task.course))
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                TextoTachable(task.title,tachado=done,style=MaterialTheme.typography.titleMedium.copy(fontSize=16.sp,lineHeight=21.sp),maxLines=3)
                Text(label+hour,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                badge()
            }
            Column(horizontalAlignment=Alignment.End) {
                Column {
                    if(onToggle!=null) IconButton(onClick={if(!done) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress);onToggle()}) {Icon(if(done) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,contentDescription=if(done) "Marcar pendiente" else "Completar",tint=if(done) TareiaTheme.colores.estados.exito else MaterialTheme.colorScheme.primary)}
                if(onEdit!=null || onDelete!=null || onSync!=null || onPlan!=null || onFolder!=null || onMaterials!=null) Box {
                    IconButton({menu=true}) { Icon(Icons.Outlined.MoreVert,"Más opciones de ${task.title}") }
                    DropdownMenu(menu,{menu=false}) {
                        if(onFolder!=null) DropdownMenuItem(text={Text("Crear carpeta")},onClick={menu=false;onFolder()},leadingIcon={Icon(Icons.Outlined.CreateNewFolder,null)})
                        if(onMaterials!=null) DropdownMenuItem(text={Text("Ver materiales")},onClick={menu=false;onMaterials()},leadingIcon={Icon(Icons.Outlined.FolderOpen,null)})
                        if(onEdit!=null) DropdownMenuItem(text={Text("Editar")},onClick={menu=false;onEdit()},leadingIcon={Icon(Icons.Outlined.Edit,null)})
                        if(onPlan!=null) DropdownMenuItem(text={Text("Planificar")},onClick={menu=false;onPlan()},leadingIcon={Icon(Icons.AutoMirrored.Outlined.EventNote,null)})
                        if(onSync!=null) DropdownMenuItem(text={Text("Calendario")},onClick={menu=false;onSync()},leadingIcon={Icon(Icons.Outlined.CalendarMonth,null)})
                        if(onDelete!=null) DropdownMenuItem(text={Text("Eliminar")},onClick={menu=false;onDelete()},leadingIcon={Icon(Icons.Outlined.DeleteOutline,null)})
                    }
                }
                }
            }
        }
    }
}
