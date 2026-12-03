package com.tareia.app

import java.time.*

internal data class WidgetProgress(val completed: Int, val total: Int) {
    val percent: Int get() = if (total == 0) 0 else completed * 100 / total
}
internal object WidgetSummary {
    fun pending(data: AppSnapshot) = data.tasks.filter { it.status !in setOf("Completada", "Cancelada") && !it.aulaRemoteCancelled }
        .sortedWith(compareBy<TaskItem> { due(it) }.thenBy { it.title })
    private fun due(task: TaskItem): Long = task.dueAtMillis ?: runCatching {
        LocalDate.parse(task.dueDate).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.getOrDefault(Long.MAX_VALUE)
    fun progress(data: AppSnapshot): WidgetProgress {
        val tasks = data.tasks.filter { it.status != "Cancelada" && !it.aulaRemoteCancelled }
        return WidgetProgress(tasks.count { it.status == "Completada" }, tasks.size)
    }
    fun next(data: AppSnapshot, now: LocalDateTime = LocalDateTime.now()): StudySession? {
        val eligible = pending(data).map { it.id }.toSet()
        return data.sessions.filter { session -> session.taskId in eligible && session.startMinute in 0..1439 && session.durationMinutes > 0 }
            .mapNotNull { s -> runCatching { s to LocalDate.parse(s.date).atStartOfDay().plusMinutes(s.startMinute.toLong()) }.getOrNull() }
            .filter { (s, start) -> start.plusMinutes(s.durationMinutes.toLong()).isAfter(now) }
            .minByOrNull { it.second }?.first
    }
    fun mayShow(owner: String, active: String, sessionOpen: Boolean) = owner.isNotBlank() && owner == active && sessionOpen
}
