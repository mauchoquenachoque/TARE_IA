package com.tareia.app.domain.usecase

import com.tareia.app.*
import com.tareia.app.data.repository.AcademicRepository
import com.tareia.app.data.repository.CalendarSyncGateway
import com.tareia.app.data.repository.ReminderGateway

internal class SaveCourseUseCase(private val repository: AcademicRepository) {
    operator fun invoke(base: AppSnapshot, course: CourseItem): AppSnapshot? {
        if (CourseExtractor.validation(course, base.courses) != null) return null
        val updatedCourses = if (base.courses.any { it.id == course.id }) {
            base.courses.map { if (it.id == course.id) course else it }
        } else {
            listOf(course) + base.courses
        }
        return repository.applyLocalChanges(base, base.copy(courses = updatedCourses))
    }
}

internal class DeleteCourseUseCase(
    private val repository: AcademicRepository,
    private val calendarSync: CalendarSyncGateway,
    private val reminders: ReminderGateway
) {
    fun deleteLocally(base: AppSnapshot, course: CourseItem): AppSnapshot {
        val relatedTasks = base.tasks.filter { it.course.equals(course.name, ignoreCase = true) }
        val relatedNotes = base.notes.filter { it.courseId == course.id }
        val trash = mutableListOf(TrashEntry(type = "course", label = course.name, payload = AppStore.encodeCourse(course)))
        relatedTasks.forEach { trash += TrashEntry(type = "task", label = it.title, payload = AppStore.encodeTask(it)) }
        relatedNotes.forEach { trash += TrashEntry(type = "note", label = it.title, payload = AppStore.encodeNote(it)) }
        relatedTasks.forEach { task ->
            if (task.aulaFeedId.isNotBlank()) {
                reminders.suppressAulaTask(task, true)
                reminders.cancelAulaDue(task)
            }
            reminders.cancel(task.id)
            task.calendarEventId?.let { eventId ->
                calendarSync.deleteLegacyLocalEvent(eventId)
            }
        }
        return repository.applyLocalChanges(
            base,
            base.copy(
                courses = base.courses.filterNot { it.id == course.id },
                tasks = base.tasks - relatedTasks.toSet(),
                notes = base.notes - relatedNotes.toSet(),
                trash = trash + base.trash
            )
        )
    }

    suspend fun deleteWithRemote(
        base: AppSnapshot,
        course: CourseItem,
        remoteTasks: List<TaskItem>,
        token: String,
        ownerUid: String
    ): AppSnapshot {
        remoteTasks.forEach { calendarSync.deleteRemoteTask(token, ownerUid, it) }
        return deleteLocally(base, course)
    }
}

internal class ConfirmPlanUseCase(private val repository: AcademicRepository) {
    operator fun invoke(preview: PlanPreview): Result<AppSnapshot> = runCatching {
        require(!preview.newTask) { "Registra la actividad desde Tareas antes de planificar." }
        repository.update { current -> PlanRules.confirm(current, preview) }
    }
}

internal class CommitImportUseCase(
    private val repository: AcademicRepository,
    private val reminders: ReminderGateway
) {
    operator fun invoke(workspace: ImportWorkspace): Result<Pair<AppSnapshot, ImportCommit>> = runCatching {
        var commitResult: ImportCommit? = null
        val snapshot = repository.update { current ->
            ImportRules.commit(current, workspace).also { commitResult = it }.snapshot
        }
        check(repository.flush()) { "No se pudo guardar la importación." }
        val saved = requireNotNull(commitResult)
        saved.addedTasks.forEach { reminders.schedule(it) }
        snapshot to saved
    }
}
