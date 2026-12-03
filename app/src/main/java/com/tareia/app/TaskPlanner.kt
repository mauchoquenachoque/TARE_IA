package com.tareia.app

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object TaskPlanner {
    internal fun deadline(task: TaskItem): LocalDateTime? = task.dueAtMillis?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime()
    } ?: runCatching { LocalDate.parse(task.dueDate).atTime(23, 59) }.getOrNull()

    fun propose(task: TaskItem, course: CourseItem?, availability: List<StudyBlock>, existing: List<StudySession>,
        now: LocalDateTime = LocalDateTime.now()): List<StudySession> {
        if (task.status in setOf("Completada", "Cancelada")) return emptyList()
        val due = deadline(task) ?: return emptyList()
        if (!due.isAfter(now)) return emptyList()
        val count = (1 + ((course?.difficulty ?: 3) + (course?.priority ?: 3)) / 2).coerceIn(2, 6)
        val sessions = mutableListOf<StudySession>()
        val blocks = availability.filter { it.startMinute >= 0 && it.endMinute <= 1440 && it.endMinute > it.startMinute }
            .sortedBy { it.startMinute }
        val days = generateSequence(now.toLocalDate()) { it.plusDays(1) }.takeWhile { !it.isAfter(due.toLocalDate()) }.take(366)
        for (day in days) {
            val matching = if (availability.isEmpty()) listOf(StudyBlock(dayOfWeek = day.dayOfWeek.value, startMinute = 18 * 60, endMinute = 21 * 60))
                else blocks.filter { it.dayOfWeek == day.dayOfWeek.value }
            for (block in matching) {
                var start = block.startMinute
                while (start + 60 <= block.endMinute && sessions.size < count) {
                    val session = StudySession(taskId = task.id, title = task.title, date = day.toString(), startMinute = start)
                    if (validation(listOf(session), task, availability, existing + sessions, now) == null) sessions += session
                    start += 60
                }
                if (sessions.size >= count) break
            }
            if (sessions.size >= count) break
        }
        return sessions
    }

    fun validation(sessions: List<StudySession>, task: TaskItem, availability: List<StudyBlock>, existing: List<StudySession>,
        now: LocalDateTime = LocalDateTime.now()): String? {
        if (sessions.isEmpty()) return "La propuesta no tiene sesiones. Genera otra propuesta."
        if (task.status in setOf("Completada", "Cancelada")) return "La actividad ya está completada o cancelada."
        val due = deadline(task) ?: return "La actividad no tiene una fecha límite válida."
        val checked = mutableListOf<StudySession>()
        for (session in sessions) {
            val day = runCatching { LocalDate.parse(session.date) }.getOrNull() ?: return "Hay una sesión con fecha inválida."
            if (session.taskId != task.id || session.startMinute !in 0..1439 || session.durationMinutes !in 25..180 || session.startMinute + session.durationMinutes > 1440)
                return "Hay una sesión con datos inválidos."
            val start = day.atStartOfDay().plusMinutes(session.startMinute.toLong())
            if (start.isBefore(now) || start.plusMinutes(session.durationMinutes.toLong()).isAfter(due))
                return "La propuesta quedó fuera del plazo. Vuelve a generarla."
            if (availability.isNotEmpty() && availability.none { it.dayOfWeek == day.dayOfWeek.value && session.startMinute >= it.startMinute && session.startMinute + session.durationMinutes <= it.endMinute })
                return "El horario disponible cambió. Vuelve a generar la propuesta."
            if ((existing + checked).any { it.id == session.id || it.date == session.date &&
                    overlaps(session.startMinute, session.startMinute + session.durationMinutes, it.startMinute, it.startMinute + it.durationMinutes) })
                return "Una sesión coincide con otra planificación. Vuelve a generar la propuesta."
            checked += session
        }
        return null
    }
    private fun overlaps(aStart: Int, aEnd: Int, bStart: Int, bEnd: Int) = aStart < bEnd && bStart < aEnd
}
