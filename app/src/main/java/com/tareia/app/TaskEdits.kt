package com.tareia.app

/** Fusión de tres versiones: solo aplica los campos que el usuario cambió realmente. */
internal fun mergeTaskEdits(base: List<TaskItem>, edited: List<TaskItem>, live: List<TaskItem>): List<TaskItem> {
    val before = base.associateBy { it.id }; val after = edited.associateBy { it.id }
    val result = live.filterNot { it.id in before && it.id !in after }.associateBy { it.id }.toMutableMap()
    fun <T> pick(old: T, edit: T, latest: T): T = if (old != edit) edit else latest
    for (item in edited) {
        val old = before[item.id]
        val latest = result[item.id]
        if (old == null) { if (latest == null) result[item.id] = item; continue }
        if (old == item || latest == null) continue
        result[item.id] = latest.copy(
            aulaCourseAssignment = if (latest.aulaFeedId.isNotBlank() && old.course != item.course) "manual" else latest.aulaCourseAssignment,
            aulaCourseId = if (latest.aulaFeedId.isNotBlank() && old.course != item.course) "" else latest.aulaCourseId,
            title = pick(old.title, item.title, latest.title), course = pick(old.course, item.course, latest.course),
            dueDate = pick(old.dueDate, item.dueDate, latest.dueDate), status = pick(old.status, item.status, latest.status),
            source = pick(old.source, item.source, latest.source), externalId = pick(old.externalId, item.externalId, latest.externalId),
            description = pick(old.description, item.description, latest.description),
            calendarEventId = pick(old.calendarEventId, item.calendarEventId, latest.calendarEventId),
            reminderEnabled = pick(old.reminderEnabled, item.reminderEnabled, latest.reminderEnabled),
            googleEventId = pick(old.googleEventId, item.googleEventId, latest.googleEventId),
            googleCalendarAccount = pick(old.googleCalendarAccount, item.googleCalendarAccount, latest.googleCalendarAccount),
            dueAtMillis = pick(old.dueAtMillis, item.dueAtMillis, latest.dueAtMillis),
            dueHasTime = pick(old.dueHasTime, item.dueHasTime, latest.dueHasTime),
            aulaFeedId = pick(old.aulaFeedId, item.aulaFeedId, latest.aulaFeedId),
            aulaRemoteDueAtMillis = pick(old.aulaRemoteDueAtMillis, item.aulaRemoteDueAtMillis, latest.aulaRemoteDueAtMillis),
            aulaRemoteCancelled = pick(old.aulaRemoteCancelled, item.aulaRemoteCancelled, latest.aulaRemoteCancelled),
            aulaChangeRevision = pick(old.aulaChangeRevision, item.aulaChangeRevision, latest.aulaChangeRevision)
        )
    }
    val order = (edited.map { it.id } + live.map { it.id }).distinct()
    return order.mapNotNull { result[it] }
}
