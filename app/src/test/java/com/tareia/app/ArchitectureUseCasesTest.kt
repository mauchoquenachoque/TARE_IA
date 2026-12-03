package com.tareia.app

import com.tareia.app.data.repository.AcademicRepository
import com.tareia.app.data.repository.CalendarSyncGateway
import com.tareia.app.data.repository.ReminderGateway
import com.tareia.app.domain.ai.LocalHeuristicExtractionStrategy
import com.tareia.app.domain.usecase.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ArchitectureUseCasesTest {

    private class FakeAcademicRepository(initial: AppSnapshot = AppSnapshot()) : AcademicRepository {
        private val state = MutableStateFlow(initial)
        var flushCount = 0

        override fun load(): AppSnapshot = state.value
        override fun save(snapshot: AppSnapshot) { state.value = snapshot }
        override fun update(transform: (AppSnapshot) -> AppSnapshot): AppSnapshot {
            val next = transform(state.value)
            state.value = next
            return next
        }
        override fun applyLocalChanges(base: AppSnapshot, edited: AppSnapshot): AppSnapshot {
            val next = state.value.copy(
                profile = if (base.profile != edited.profile) edited.profile else state.value.profile,
                tasks = mergeTaskEdits(base.tasks, edited.tasks, state.value.tasks),
                courses = if (base.courses != edited.courses) edited.courses else state.value.courses,
                schedule = if (base.schedule != edited.schedule) edited.schedule else state.value.schedule,
                sessions = if (base.sessions != edited.sessions) edited.sessions else state.value.sessions,
                notes = if (base.notes != edited.notes) edited.notes else state.value.notes,
                folders = if (base.folders != edited.folders) edited.folders else state.value.folders,
                materialFolders = if (base.materialFolders != edited.materialFolders) edited.materialFolders else state.value.materialFolders,
                trash = if (base.trash != edited.trash) edited.trash else state.value.trash,
                selectedCalendarId = if (base.selectedCalendarId != edited.selectedCalendarId) edited.selectedCalendarId else state.value.selectedCalendarId
            )
            state.value = next
            return next
        }
        override fun flush(): Boolean { flushCount++; return true }
        override fun observeSnapshot(): Flow<AppSnapshot> = state
    }

    private class FakeReminderGateway : ReminderGateway {
        val scheduled = mutableListOf<String>()
        val cancelled = mutableListOf<String>()
        val suppressed = mutableMapOf<String, Boolean>()
        override fun schedule(task: TaskItem) { scheduled += task.id }
        override fun cancel(taskId: String) { cancelled += taskId }
        override fun cancelAulaDue(task: TaskItem) {}
        override fun suppressAulaTask(task: TaskItem, suppressed: Boolean) { this.suppressed[task.id] = suppressed }
    }

    private class FakeCalendarSyncGateway : CalendarSyncGateway {
        val deletedRemote = mutableListOf<String>()
        override suspend fun verifyConnection(token: String) {}
        override suspend fun upsertRemoteTask(token: String, ownerUid: String, task: TaskItem): String = "remote-${task.id}"
        override suspend fun getEventWebLink(token: String, ownerUid: String, taskId: String, eventId: String): String = "https://calendar.google.com/event"
        override suspend fun deleteRemoteTask(token: String, ownerUid: String, task: TaskItem) { deletedRemote += task.id }
        override fun updateLegacyLocalEventIfLinked(task: TaskItem, selectedCalendarId: Long?) {}
        override fun deleteLegacyLocalEvent(eventId: Long?) {}
    }

    @Test
    fun addTaskPreventsDuplicatesAndSchedulesReminder() {
        val repo = FakeAcademicRepository()
        val reminders = FakeReminderGateway()
        val useCase = AddTaskUseCase(repo, reminders)
        val first = TaskItem(id = "t1", title = "Ensayo IA", course = "IA", dueDate = "2030-05-10")
        val added = useCase(repo.load(), first)
        assertNotNull(added)
        assertEquals(1, added!!.tasks.size)
        assertEquals(listOf("t1"), reminders.scheduled)

        val duplicate = TaskItem(id = "t2", title = " ensayo ia ", course = "ia", dueDate = "2030-05-10")
        assertNull(useCase(added, duplicate))
        assertEquals(1, repo.load().tasks.size)
    }

    @Test
    fun toggleTaskCancelsAndReschedulesReminders() {
        val task = TaskItem(id = "t1", title = "Laboratorio", dueDate = "2030-05-10")
        val repo = FakeAcademicRepository(AppSnapshot(tasks = listOf(task)))
        val reminders = FakeReminderGateway()
        val toggle = ToggleTaskStatusUseCase(repo, reminders)

        val done = toggle(repo.load(), task)
        assertEquals("Completada", done.tasks.single().status)
        assertEquals(listOf("t1"), reminders.cancelled)

        val reopened = toggle(done, done.tasks.single())
        assertEquals("Pendiente", reopened.tasks.single().status)
        assertEquals(listOf("t1"), reminders.scheduled)
    }

    private val fakeCodec = object : TrashPayloadCodec {
        override fun encodeTask(task: TaskItem) = "${task.id}|${task.title}|${task.course}|${task.dueDate}"
        override fun decodeTask(payload: String): TaskItem {
            val p = payload.split("|")
            return TaskItem(id = p[0], title = p[1], course = p[2], dueDate = p[3])
        }
        override fun encodeCourse(course: CourseItem) = "${course.id}|${course.name}|${course.abbreviation}"
        override fun decodeCourse(payload: String): CourseItem {
            val p = payload.split("|")
            return CourseItem(id = p[0], name = p[1], abbreviation = p[2])
        }
        override fun encodeNote(note: AcademicNote) = "${note.id}|${note.title}|${note.content}"
        override fun decodeNote(payload: String): AcademicNote {
            val p = payload.split("|")
            return AcademicNote(id = p[0], title = p[1], content = p[2])
        }
    }

    @Test
    fun restoreCourseFromTrashRejectsDuplicateCourseOrAbbreviation() {
        val existingCourse = CourseItem(id = "c2", name = "Cálculo II", abbreviation = "CAL2")
        val deletedCoursePayload = fakeCodec.encodeCourse(CourseItem(id = "c1", name = "Cálculo II", abbreviation = "CAL1"))
        val trashEntry = TrashEntry(id = "tr1", type = "course", label = "Cálculo II", payload = deletedCoursePayload)
        val repo = FakeAcademicRepository(AppSnapshot(courses = listOf(existingCourse), trash = listOf(trashEntry)))
        val restore = RestoreTrashItemUseCase(repo, FakeReminderGateway(), fakeCodec)

        val failed = restore(repo.load(), trashEntry)
        assertTrue(failed.isFailure)
        assertTrue(failed.exceptionOrNull()?.message?.contains("Ya existe un curso") == true)
        assertEquals(1, repo.load().courses.size)
        assertEquals(1, repo.load().trash.size)
    }

    @Test
    fun restoreTaskFromTrashRejectsActiveDuplicateAndAllowsDistinctTask() {
        val activeTask = TaskItem(id = "t1", title = "Examen", course = "Física", dueDate = "2030-06-01")
        val dupPayload = fakeCodec.encodeTask(TaskItem(id = "t2", title = "Examen", course = "Física", dueDate = "2030-06-01"))
        val distinctPayload = fakeCodec.encodeTask(TaskItem(id = "t3", title = "Proyecto", course = "Física", dueDate = "2030-06-05"))
        val dupTrash = TrashEntry(id = "tr-dup", type = "task", label = "Examen", payload = dupPayload)
        val okTrash = TrashEntry(id = "tr-ok", type = "task", label = "Proyecto", payload = distinctPayload)

        val repo = FakeAcademicRepository(AppSnapshot(tasks = listOf(activeTask), trash = listOf(dupTrash, okTrash)))
        val reminders = FakeReminderGateway()
        val restore = RestoreTrashItemUseCase(repo, reminders, fakeCodec)

        val dupResult = restore(repo.load(), dupTrash)
        assertTrue(dupResult.isFailure)
        assertTrue(dupResult.exceptionOrNull()?.message?.contains("Ya existe una actividad") == true)
        val restored = restore(repo.load(), okTrash)
        assertTrue(restored.isSuccess)
        assertEquals(2, restored.getOrThrow().tasks.size)
        assertEquals(listOf("t3"), reminders.scheduled)
    }

    @Test
    fun updateTaskWithDeadlineChangeReplansSessions() {
        val course = CourseItem(id = "c1", name = "Algoritmos", abbreviation = "ALG", priority = 4, difficulty = 4)
        val future1 = LocalDate.now().plusDays(10).toString()
        val future2 = LocalDate.now().plusDays(14).toString()
        val task = TaskItem(id = "t1", title = "Grafos", course = "Algoritmos", dueDate = future1)
        val repo = FakeAcademicRepository(AppSnapshot(courses = listOf(course), tasks = listOf(task)))
        val update = UpdateTaskUseCase(repo, FakeCalendarSyncGateway(), FakeReminderGateway())

        val outcome = update(repo.load(), task.copy(dueDate = future2), replan = true, original = task)
        val updated = requireNotNull(outcome.snapshot)
        assertTrue(updated.sessions.isNotEmpty())
        assertTrue(updated.sessions.all { it.taskId == "t1" && it.date <= future2 })
    }

    @Test
    fun scheduleRejectsOverlappingStudyBlocks() {
        val block1 = StudyBlock(id = "b1", dayOfWeek = 1, startMinute = 600, endMinute = 720)
        val overlap = StudyBlock(id = "b2", dayOfWeek = 1, startMinute = 660, endMinute = 780)
        val valid = StudyBlock(id = "b3", dayOfWeek = 1, startMinute = 720, endMinute = 840)
        val repo = FakeAcademicRepository(AppSnapshot(schedule = listOf(block1)))
        val addBlock = AddStudyBlockUseCase(repo)

        assertNull(addBlock(repo.load(), overlap))
        val added = addBlock(repo.load(), valid)
        assertNotNull(added)
        assertEquals(2, added!!.schedule.size)
    }

    @Test
    fun localExtractionStrategyProducesLocalOriginAndDrafts() = runBlocking {
        val strategy = LocalHeuristicExtractionStrategy()
        assertEquals("Local", strategy.originLabel)
        val drafts = strategy.extract(
            "Entrega de informe de Redes el 2030-09-15",
            listOf(CourseItem(name = "Redes", abbreviation = "RED")),
            "Documento"
        )
        assertEquals(1, drafts.size)
        assertEquals("Redes", drafts.single().course)
        assertEquals("2030-09-15", drafts.single().dueDate)
    }
}
