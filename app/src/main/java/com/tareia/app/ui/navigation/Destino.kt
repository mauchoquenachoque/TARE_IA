package com.tareia.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Destinos de la app. Reemplaza la navegación por cadenas (`page: String`):
 * un destino inexistente ya no compila, y el enum es Serializable, así que
 * sobrevive a rotaciones y a la muerte del proceso con `rememberSaveable`.
 */
enum class Destino(val etiqueta: String, val icono: ImageVector, val principal: Boolean = false) {
    // Barra inferior
    Inicio("Inicio", Icons.Outlined.Home, principal = true),
    Tareas("Tareas", Icons.Outlined.TaskAlt, principal = true),
    Apuntes("Materiales", Icons.AutoMirrored.Outlined.StickyNote2, principal = true),
    Plan("Plan", Icons.Outlined.CalendarMonth, principal = true),
    Mas("Más", Icons.Outlined.GridView, principal = true),

    // Herramientas (desde «Más»)
    Cursos("Cursos", Icons.Outlined.School),
    Horario("Disponibilidad de estudio", Icons.Outlined.Schedule),
    Importar("Revisar importación", Icons.Outlined.DocumentScanner),
    SinClasificar("Sin clasificar", Icons.Outlined.Inbox),
    Papelera("Papelera", Icons.Outlined.DeleteOutline),
    Integraciones("Aula Virtual UPT", Icons.Outlined.Link),
    Calendario("Google Calendar", Icons.Outlined.Event),
    Reporte("Reporte", Icons.Outlined.PictureAsPdf),
    IA("IA", Icons.Outlined.AutoAwesome),
    Perfil("Perfil", Icons.Outlined.AccountCircle),
    Permisos("Permisos", Icons.Outlined.Security),
    Ajustes("Ajustes", Icons.Outlined.Settings);

    companion object {
        val principales = entries.filter { it.principal }
        val herramientas = listOf(Cursos, Horario, Integraciones, SinClasificar, Reporte, Papelera, Ajustes)
    }
}

/** Un mismo destino padre para Atrás del sistema y el botón de la barra superior. */
internal fun parentDestination(page: Destino, importReturn: Destino = Destino.Tareas): Destino = when (page) {
    Destino.Importar -> importReturn
    Destino.Perfil, Destino.Permisos, Destino.Calendario -> Destino.Ajustes
    Destino.Horario -> Destino.Mas
    Destino.Ajustes, Destino.IA -> Destino.Mas
    else -> if (page.principal) Destino.Inicio else Destino.Mas
}
