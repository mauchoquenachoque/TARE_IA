package com.tareia.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

internal data class PlanFilters(val query: String = "", val course: String? = null, val status: String = "Pendientes",
    val period: String = "Todas", val order: String = "Más próximas")
internal data class PlanTaskPage(val items: List<TaskItem>, val total: Int, val page: Int, val pages: Int) {
    val first get() = if (total == 0) 0 else page * 5 + 1
    val last get() = minOf((page + 1) * 5, total)
}
internal fun planTasks(tasks: List<TaskItem>, filters: PlanFilters, page: Int, now: LocalDateTime = LocalDateTime.now(), anchorTaskId: String? = null): PlanTaskPage {
    val today = now.toLocalDate()
    val query = courseKey(filters.query)
    val filtered = tasks.filter { task ->
        val due = runCatching { LocalDate.parse(task.dueDate) }.getOrNull()
        (query.isBlank() || courseKey("${task.title} ${task.course}").contains(query)) &&
            (filters.course == null || courseKey(task.course) == courseKey(filters.course)) &&
            when (filters.status) { "Todas" -> true; "Pendientes" -> task.status !in setOf("Completada", "Cancelada"); else -> task.status == filters.status } &&
            when (filters.period) { "Hoy" -> due == today; "Próximos 7 días" -> due != null && !due.isBefore(today) && !due.isAfter(today.plusDays(7)) && TaskPlanner.deadline(task)?.isAfter(now) == true; "Vencidas" -> TaskPlanner.deadline(task)?.let { !it.isAfter(now) } == true; else -> true }
    }
    val ordered = when (filters.order) {
        "Nombre" -> filtered.sortedWith(compareBy<TaskItem> { courseKey(it.title) }.thenBy { it.id })
        "Curso" -> filtered.sortedWith(compareBy<TaskItem> { courseKey(it.course) }.thenBy { it.dueDate }.thenBy { it.id })
        else -> filtered.sortedWith(compareBy<TaskItem> { TaskPlanner.deadline(it)?.let { deadline -> if (deadline.isAfter(now)) 0 else 1 } ?: 2 }
            .thenBy { runCatching { LocalDate.parse(it.dueDate) }.getOrDefault(LocalDate.MAX) }
            .thenBy { it.dueAtMillis ?: Long.MAX_VALUE }.thenBy { courseKey(it.title) }.thenBy { it.id })
    }
    val pages = ((ordered.size + 4) / 5).coerceAtLeast(1)
    val requestedPage = anchorTaskId?.let { id -> ordered.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.div(5) } ?: page
    val safePage = requestedPage.coerceIn(0, pages - 1)
    return PlanTaskPage(ordered.drop(safePage * 5).take(5), ordered.size, safePage, pages)
}

internal data class PlanPreview(val task: TaskItem, val sessions: List<StudySession>, val newTask: Boolean, val defaultSchedule: Boolean)
internal object PlanPreviewCodec {
    fun encode(preview: PlanPreview): String = JSONObject().put("task", AppStore.encodeTask(preview.task)).put("new", preview.newTask)
        .put("default", preview.defaultSchedule).put("sessions", JSONArray().apply { preview.sessions.forEach {
            put(JSONObject().put("id", it.id).put("task", it.taskId).put("title", it.title).put("date", it.date).put("start", it.startMinute).put("duration", it.durationMinutes))
        } }).toString()
    fun decode(value: String): PlanPreview? = runCatching {
        val root = JSONObject(value); val array = root.getJSONArray("sessions")
        PlanPreview(AppStore.decodeTask(root.getString("task")), (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            StudySession(item.getString("id"), item.getString("task"), item.getString("title"), item.getString("date"), item.getInt("start"), item.getInt("duration"))
        }, root.getBoolean("new"), root.optBoolean("default"))
    }.getOrNull()
}

internal object PlanRules {
    fun confirm(snapshot: AppSnapshot, preview: PlanPreview, now: LocalDateTime = LocalDateTime.now()): AppSnapshot {
        val task = if (preview.newTask) preview.task else snapshot.tasks.firstOrNull { it.id == preview.task.id }
            ?: throw IllegalArgumentException("La actividad ya no existe. Selecciona otra actividad.")
        require(task.title == preview.task.title && task.course == preview.task.course && task.dueDate == preview.task.dueDate && task.dueAtMillis == preview.task.dueAtMillis) {
            "La actividad cambió mientras revisabas. Genera otra propuesta con sus datos actuales."
        }
        if (preview.newTask) require(snapshot.tasks.none { it.id == task.id || courseKey(it.title) == courseKey(task.title) && courseKey(it.course) == courseKey(task.course) && it.dueDate == task.dueDate }) {
            "Ya existe una actividad con esos datos. Usa el módulo de actividades para planificarla."
        }
        require(task.title.isNotBlank()) { "La actividad necesita un título." }
        val others = snapshot.sessions.filterNot { it.taskId == task.id }
        val error = TaskPlanner.validation(preview.sessions, task, snapshot.schedule, others, now)
        require(error == null) { error.orEmpty() }
        return snapshot.copy(tasks = if (preview.newTask) listOf(task) + snapshot.tasks else snapshot.tasks,
            sessions = others + preview.sessions.sortedWith(compareBy<StudySession> { it.date }.thenBy { it.startMinute }))
    }
}
