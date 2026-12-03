package com.tareia.app.ui.screens

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.sp
import com.tareia.app.*
import com.tareia.app.ui.components.*

// Moodle (solo lectura), Aula Virtual y calendario.

@Composable
internal fun IntegrationsScreen(data: AppSnapshot,
    aulaState: AulaCalendarUiState, aulaBusy: Boolean, aulaMessage: String,
    onConnectAula: (String, () -> Unit) -> Unit, onRefreshAula: () -> Unit, onDisconnectAula: () -> Unit,
    onReviewCourses: () -> Unit = {}) {
    val context = LocalContext.current
    PageHeading("Aula Virtual UPT", "Tareas y cursos")
    AulaCalendarCard(aulaState, aulaBusy, aulaMessage, onConnectAula, onRefreshAula, onDisconnectAula)
    if (data.tasks.any { it.aulaFeedId.isNotBlank() }) SurfaceCard {
        Text("Cursos importados del aula", style = MaterialTheme.typography.titleMedium)
        Text("${data.tasks.count { it.aulaFeedId.isNotBlank() && it.course.isBlank() }} sin curso asignado.")
        AppButton("Revisar cursos del aula", onReviewCourses, enabled = !aulaBusy)
    }
    SurfaceCard {
        Text("Portal de la universidad", style = MaterialTheme.typography.titleMedium)
        OutlinedButton({ context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://aulavirtual.upt.edu.pe/"))) }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew,null);Spacer(Modifier.size(8.dp));Text("Abrir Aula Virtual UPT") }
    }
}

