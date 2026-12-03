package com.tareia.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tareia.app.*
import com.tareia.app.ui.components.*
import com.tareia.app.ui.theme.TareiaTheme
import com.tareia.app.ui.util.formatMinute
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun DashboardScreen(data: AppSnapshot,onManual: () -> Unit={},onAudio: () -> Unit={},onImport: () -> Unit={},onPlan: () -> Unit={},onTasks: () -> Unit={}) {
    val pending=WidgetSummary.pending(data)
    val progress=WidgetSummary.progress(data)
    val next=WidgetSummary.next(data)
    Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM",Locale("es"))),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
    Text("Hola, ${data.profile.name.substringBefore(' ').ifBlank { "estudiante" }}",style=MaterialTheme.typography.headlineLarge)
    SurfaceCard {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text("Tu progreso académico",style=MaterialTheme.typography.labelLarge)
                Text("${pending.size} pendientes",style=MaterialTheme.typography.headlineSmall)
                StatusBadge("${progress.completed} completadas")
            }
            Box(Modifier.size(72.dp),contentAlignment=Alignment.Center) {
                CircularProgressIndicator(progress={progress.percent/100f},modifier=Modifier.fillMaxSize(),strokeWidth=7.dp,trackColor=MaterialTheme.colorScheme.outlineVariant,color=MaterialTheme.colorScheme.primary)
                Text("${progress.percent}%",style=MaterialTheme.typography.titleMedium)
            }
        }
        if(progress.total==0) Text("Registra tu primera tarea para empezar.",style=MaterialTheme.typography.bodySmall)
    }
    CaptureActions(onManual,onAudio,onImport,featured=true)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text("Próxima sesión de estudio",style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
        TextButton(onPlan) { Text("Ver plan") }
    }
    if(next==null) VisualEmpty("Tu próxima sesión empieza aquí","Organiza las sesiones de tus tareas desde Plan.",Icons.AutoMirrored.Outlined.EventNote)
    else Surface(onClick=onPlan,color=MaterialTheme.colorScheme.primaryContainer,contentColor=MaterialTheme.colorScheme.onPrimaryContainer,shape=MaterialTheme.shapes.large) {
        Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
            val task=data.tasks.firstOrNull {it.id==next.taskId}
            SimboloCurso(simboloCurso(task?.course.orEmpty(),data.courses),TareiaTheme.colores.familiaDe(task?.course.orEmpty()))
            Column(Modifier.weight(1f)) { Text(next.title,style=MaterialTheme.typography.titleMedium);Text("${next.date} · ${formatMinute(next.startMinute)} · ${next.durationMinutes} min",style=MaterialTheme.typography.bodySmall) }
            Icon(Icons.Outlined.ChevronRight,null)
        }
    }
    SectionTitle("Panorama académico")
    SectionTitle("Próximas dos semanas")
    SurfaceCard { CintaEntregas(data.tasks) }
    if(data.courses.isNotEmpty()) { SectionTitle("Tus cursos"); TablaCursos(data.courses,data.tasks) }
}
