package com.tareia.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class CoursesPlanTest {
    private val now = LocalDateTime.of(2030, 1, 1, 12, 0)
    private fun task(id: String = "t", date: String = "2030-01-04", status: String = "Pendiente") =
        TaskItem(id = id, title = "Informe $id", course = "Matemática", dueDate = date, status = status)
    private fun page(tasks: List<TaskItem>, filters: PlanFilters = PlanFilters(), index: Int = 0) = planTasks(tasks, filters, index, now)

    @Test fun courseListStripsHeadersCodesAndKeepsNumericCourseNames() {
        val text = "CURSOS\nCódigo\nCiclo IV\n1. MAT101 Cálculo Diferencial\n2. Curso: Física 2\n3. Álgebra II\nCréditos\nUniversidad de prueba\nTOTAL 20"
        val result = CourseExtractor.extract(text, emptyList())
        assertEquals(listOf("Cálculo Diferencial", "Física 2", "Álgebra II"), result)
        assertEquals(listOf("IA"), CourseExtractor.extract("IA", emptyList()))
        assertEquals(listOf("Programacion |", "Programacion ||"), CourseExtractor.extract("CURSOS |\nProgramacion |\nProgramacion ||", emptyList()))
    }
    @Test fun csvAndAccentInsensitiveDuplicatesAreHandled() {
        val text = "Código,Nombre del curso,Créditos\nMAT101,\"Cálculo Diferencial\",3\nINF102,Programación II,4\nprogramacion ii\nDocente: Persona\n12:00 - 13:00"
        val existing = listOf(CourseItem(name = "Calculo Diferencial", abbreviation = "CD"))
        assertEquals(listOf("Programación II"), CourseExtractor.extract(text, existing))
    }
    @Test fun abbreviationAvoidsExistingSymbols() {
        val courses = listOf(CourseItem(name = "Otro", abbreviation = "CD"), CourseItem(name = "Otro más", abbreviation = "CD2"))
        assertEquals("CD3", CourseExtractor.abbreviation("Cálculo Diferencial", courses))
    }
    @Test fun courseValidationKeepsDialogOpenForDuplicateNameOrCode() {
        val saved = CourseItem(name = "Matemática", abbreviation = "MAT")
        assertNotNull(CourseExtractor.validation(CourseItem(name = "matematica", abbreviation = "M2"), listOf(saved)))
        assertNotNull(CourseExtractor.validation(CourseItem(name = "Física", abbreviation = "mat"), listOf(saved)))
        assertNull(CourseExtractor.validation(saved.copy(priority = 5), listOf(saved)))
        assertNotNull(CourseExtractor.validation(saved.copy(abbreviation = "A B"), emptyList()))
    }
    @Test fun courseExtractionIsBoundedAndEmptyInputDoesNotInventCourses() {
        assertTrue(CourseExtractor.extract("", emptyList()).isEmpty())
        val text = (1..80).joinToString("\n") { "Asignatura Número ${('A'.code + it / 26).toChar()}${('A'.code + it % 26).toChar()}" }
        assertEquals(50, CourseExtractor.extract(text, emptyList()).size)
    }
    @Test fun paginationHasExactlyFiveItemsExceptLastPageAndClampsAfterDeletion() {
        val tasks = (1..11).map { task(it.toString()) }
        assertEquals(5, page(tasks).items.size)
        assertEquals(5, page(tasks, index = 1).items.size)
        val last = page(tasks, index = 99)
        assertEquals(1, last.items.size); assertEquals(2, last.page); assertEquals(11, last.first); assertEquals(11, last.last)
        assertEquals(0, page(tasks.take(2), index = 2).page)
        assertEquals(0, page(emptyList()).first)
    }
    @Test fun combinedFiltersSearchCourseStateAndUpcomingDates() {
        val tasks = listOf(task().copy(title = "Exposición"), task("done", status = "Completada"), task("old", date = "2029-12-01"), task("other").copy(course = "Física"))
        val filtered = page(tasks, PlanFilters(query = "exposicion", course = "matematica", period = "Próximos 7 días"))
        assertEquals(listOf("t"), filtered.items.map { it.id })
        assertEquals(1, page(tasks, PlanFilters(status = "Completada")).total)
    }
    @Test fun expiredTimedEventsTodayAppearInExpiredFilter() {
        val expired = task("old", "2030-01-01").copy(dueAtMillis = now.minusHours(1).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        val future = task("future", "2030-01-01").copy(dueAtMillis = now.plusHours(1).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        assertEquals(listOf("old"), page(listOf(expired, future), PlanFilters(period = "Vencidas")).items.map { it.id })
    }
    @Test fun unclassifiedCourseAndStableNameOrderingWorkAcrossPages() {
        val tasks = (1..12).map { task(it.toString()).copy(title = "Igual", course = "") }
        val filters = PlanFilters(course = "", order = "Nombre")
        val first = page(tasks, filters).items.map { it.id }
        val second = page(tasks.reversed(), filters).items.map { it.id }
        assertEquals(first, second)
        assertTrue(page(tasks, filters, 1).items.none { it.id in first })
    }
    @Test fun defaultScheduleDoesNotRepeatSlotsAndAllSessionsAreBeforeDeadline() {
        val task = task()
        val sessions = TaskPlanner.propose(task, null, emptyList(), emptyList(), now)
        assertEquals(4, sessions.size)
        assertEquals(sessions.size, sessions.map { "${it.date}:${it.startMinute}" }.distinct().size)
        assertNull(TaskPlanner.validation(sessions, task, emptyList(), emptyList(), now))
    }
    @Test fun plannerSkipsOccupiedAndPastHoursWithinRealAvailability() {
        val task = task()
        val block = StudyBlock(dayOfWeek = now.dayOfWeek.value, startMinute = 10 * 60, endMinute = 16 * 60)
        val occupied = StudySession(taskId = "other", title = "Ya planificada", date = "2030-01-01", startMinute = 12 * 60)
        val sessions = TaskPlanner.propose(task, null, listOf(block), listOf(occupied), now)
        assertTrue(sessions.isNotEmpty()); assertEquals(13 * 60, sessions.first().startMinute)
        assertNull(TaskPlanner.validation(sessions, task, listOf(block), listOf(occupied), now))
    }
    @Test fun actualDeadlineHourPreventsLateSessions() {
        val task = task(date = "2030-01-01").copy(dueAtMillis = now.plusHours(2).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        val block = StudyBlock(dayOfWeek = now.dayOfWeek.value, startMinute = 12 * 60, endMinute = 20 * 60)
        val sessions = TaskPlanner.propose(task, null, listOf(block), emptyList(), now)
        assertEquals(2, sessions.size)
        assertTrue(sessions.all { it.startMinute + it.durationMinutes <= 14 * 60 })
    }
    @Test fun completedCancelledAndExpiredTasksNeverProduceSessions() {
        for (status in listOf("Completada", "Cancelada")) assertTrue(TaskPlanner.propose(task(status = status), null, emptyList(), emptyList(), now).isEmpty())
        assertTrue(TaskPlanner.propose(task(date = "2029-12-31"), null, emptyList(), emptyList(), now).isEmpty())
        assertTrue(TaskPlanner.propose(task(date = "2030-01-01"), null, emptyList(), emptyList(), now.withHour(22)).isEmpty())
    }
    @Test fun repeatedConfirmationReplacesExistingPlanWithoutDuplicatingSessions() {
        val task = task(); val sessions = TaskPlanner.propose(task, null, emptyList(), emptyList(), now)
        val preview = PlanPreview(task, sessions, false, true)
        val first = PlanRules.confirm(AppSnapshot(tasks = listOf(task)), preview, now)
        val second = PlanRules.confirm(first, preview, now)
        assertEquals(sessions.size, second.sessions.size); assertEquals(1, second.tasks.size)
    }
    @Test fun audioConfirmationCreatesTaskAndSessionsTogether() {
        val task = task(); val sessions = TaskPlanner.propose(task, null, emptyList(), emptyList(), now)
        val result = PlanRules.confirm(AppSnapshot(), PlanPreview(task, sessions, true, true), now)
        assertEquals(task.id, result.tasks.single().id); assertEquals(sessions.size, result.sessions.size)
    }
    @Test(expected = IllegalArgumentException::class) fun invalidAudioPlanCannotCreateOrphanTask() {
        val task = task()
        PlanRules.confirm(AppSnapshot(), PlanPreview(task, emptyList(), true, true), now)
    }
    @Test(expected = IllegalArgumentException::class) fun changedRemoteDeadlineInvalidatesOpenPreview() {
        val task = task(); val sessions = TaskPlanner.propose(task, null, emptyList(), emptyList(), now)
        PlanRules.confirm(AppSnapshot(tasks = listOf(task.copy(dueDate = "2030-01-02"))), PlanPreview(task, sessions, false, true), now)
    }
    @Test(expected = IllegalArgumentException::class) fun newlyOccupiedSlotInvalidatesOpenPreview() {
        val task = task(); val sessions = TaskPlanner.propose(task, null, emptyList(), emptyList(), now)
        val other = sessions.first().copy(id = "other", taskId = "other")
        PlanRules.confirm(AppSnapshot(tasks = listOf(task), sessions = listOf(other)), PlanPreview(task, sessions, false, true), now)
    }
    @Test(expected = IllegalArgumentException::class) fun duplicateAudioTaskIsRejectedWithoutAppendingSessions() {
        val task = task(); val sessions = TaskPlanner.propose(task, null, emptyList(), emptyList(), now)
        PlanRules.confirm(AppSnapshot(tasks = listOf(task.copy(id = "saved", title = task.title.uppercase()))), PlanPreview(task, sessions, true, true), now)
    }
    @Test(expected = IllegalArgumentException::class) fun removingAllSessionsCannotBeConfirmed() {
        val task = task()
        PlanRules.confirm(AppSnapshot(tasks = listOf(task)), PlanPreview(task, emptyList(), false, true), now)
    }
}
