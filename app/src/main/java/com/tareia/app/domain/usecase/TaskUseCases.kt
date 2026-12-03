package com.tareia.app.domain.usecase

import com.tareia.app.*
import com.tareia.app.data.repository.AcademicRepository
import com.tareia.app.data.repository.CalendarSyncGateway
import com.tareia.app.data.repository.ReminderGateway

internal fun isDuplicateTask(tasks: List<TaskItem>, candidate: TaskItem, exceptId: String = ""): Boolean =
    tasks.any {
        it.id != exceptId &&
            it.title.trim().equals(candidate.title.trim(), ignoreCase = true) &&
            it.course.trim().equals(candidate.course.trim(), ignoreCase = true) &&
            it.dueDate == candidate.dueDate
    }

internal class AddTaskUseCase(
    private val repository: AcademicRepository,
    private val reminders: ReminderGateway
) {
    operator fun invoke(base: AppSnapshot, task: TaskItem): AppSnapshot? {
        if (isDuplicateTask(base.tasks, task)) return null
        val updated = repository.applyLocalChanges(base, base.copy(tasks = listOf(task) + base.tasks))
        reminders.schedule(task)
        return updated
    }
}

internal data class UpdateTaskOutcome(
    val snapshot: AppSnapshot?,
    val editedTask: TaskItem? = null
)

internal class UpdateTaskUseCase(
    private val repository: AcademicRepository,
    private val calendarSync: CalendarSyncGateway,
    private val reminders: ReminderGateway
) {
    operator fun invoke(
        base: AppSnapshot,
        form: TaskItem,
        replan: Boolean,
        original: TaskItem
    ): UpdateTaskOutcome {
        val edited = mergeTaskEdits(listOf(original), listOf(form), base.tasks.filter { it.id == form.id })
            .firstOrNull() ?: return UpdateTaskOutcome(null)
        if (isDuplicateTask(base.tasks, edited, edited.id)) return UpdateTaskOutcome(null)

        val oldTask = base.tasks.firstOrNull { it.id == edited.id }
        val shouldReplan = replan && oldTask?.dueDate != edited.dueDate
        val sessions = if (shouldReplan) {
            base.sessions.filterNot { it.taskId == edited.id } + TaskPlanner.propose(
                edited,
                base.courses.firstOrNull { it.name == edited.course },
                base.schedule,
                base.sessions.filterNot { it.taskId == edited.id }
            )
        } else {
            base.sessions
        }
        val next = repository.applyLocalChanges(
            base,
            base.copy(
                tasks = base.tasks.map { if (it.id == edited.id) edited else it },
                sessions = sessions
            )
        )
        reminders.schedule(edited)
        if (edited.googleEventId.isBlank()) {
            calendarSync.updateLegacyLocalEventIfLinked(edited, next.selectedCalendarId)
        }
        return UpdateTaskOutcome(next, edited)
    }
}

internal class ToggleTaskStatusUseCase(
    private val repository: AcademicRepository,
    private val reminders: ReminderGateway
) {
    operator fun invoke(base: AppSnapshot, task: TaskItem): AppSnapshot {
        val latest = base.tasks.firstOrNull { it.id == task.id } ?: return base
        val changed = latest.copy(status = if (latest.status == "Completada") "Pendiente" else "Completada")
        val updated = repository.applyLocalChanges(
            base,
            base.copy(tasks = base.tasks.map { if (it.id == task.id) changed else it })
        )
        if (changed.status == "Completada") {
            reminders.cancel(task.id)
            if (changed.aulaFeedId.isNotBlank()) reminders.cancelAulaDue(changed)
        } else {
            reminders.schedule(changed)
        }
        return updated
    }
}

internal class DeleteTaskUseCase(
    private val repository: AcademicRepository,
    private val calendarSync: CalendarSyncGateway,
    private val reminders: ReminderGateway
) {
    fun deleteLocally(base: AppSnapshot, task: TaskItem): AppSnapshot {
        if (task.aulaFeedId.isNotBlank()) {
            reminders.suppressAulaTask(task, true)
            reminders.cancelAulaDue(task)
        }
        calendarSync.deleteLegacyLocalEvent(task.calendarEventId)
        reminders.cancel(task.id)
        val trash = TrashEntry(type = "task", label = task.title, payload = AppStore.encodeTask(task))
        return repository.applyLocalChanges(
            base,
            base.copy(
                tasks = base.tasks.filterNot { it.id == task.id },
                sessions = base.sessions.filterNot { it.taskId == task.id },
                trash = listOf(trash) + base.trash
            )
        )
    }

    suspend fun deleteWithRemote(
        base: AppSnapshot,
        task: TaskItem,
        token: String,
        ownerUid: String
    ): AppSnapshot {
        calendarSync.deleteRemoteTask(token, ownerUid, task)
        return deleteLocally(base, task)
    }
}
