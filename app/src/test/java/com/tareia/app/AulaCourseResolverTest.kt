package com.tareia.app

import org.junit.Assert.*
import org.junit.Test

class AulaCourseResolverTest {
    private val course = CourseItem(id = "math", name = "Matemática II", abbreviation = "MAT2")
    private fun task(categories: List<String> = listOf(" MATEMATICA   II ")) = TaskItem(id = "t", title = "Entrega", dueDate = "2030-01-01", aulaFeedId = "feed", aulaCourseCategories = categories)
    @Test fun uniqueNormalizedCourseMatches() { assertEquals(course.name, AulaCourseResolver.assign(task(), listOf(course), emptyList()).course) }
    @Test fun numbersAndGroupsAreNotDiscarded() { assertEquals("", AulaCourseResolver.assign(task(listOf("Matemática I")), listOf(course), emptyList()).course) }
    @Test fun collisionsNeedReview() { assertEquals("", AulaCourseResolver.assign(task(), listOf(course, course.copy(id = "other")), emptyList()).course) }
    @Test fun multipleCategoriesCannotForceFirstMatch() { assertEquals("", AulaCourseResolver.assign(task(listOf("MAT2", "FIS")), listOf(course, course.copy(id = "physics", name = "Física", abbreviation = "FIS")), emptyList()).course) }
    @Test fun confirmedMappingWinsAndIsFeedScoped() {
        val t = task(listOf("Curso remoto")); val map = AulaCourseMapping("feed", AulaCourseResolver.key(t.aulaCourseCategories), course.id)
        assertEquals(course.id, AulaCourseResolver.assign(t, listOf(course), listOf(map)).aulaCourseId)
        assertEquals("", AulaCourseResolver.assign(t.copy(aulaFeedId = "other"), listOf(course), listOf(map)).course)
    }
    @Test fun legacyAndExplicitManualAssignmentsArePreserved() {
        assertEquals("Manual", AulaCourseResolver.assign(task().copy(course = "Manual"), listOf(course), emptyList()).course)
        assertEquals("", AulaCourseResolver.assign(task().copy(aulaCourseAssignment = "manual"), listOf(course), emptyList()).course)
    }
    @Test fun skipRemainsUntilExplicitlyChanged() {
        val t = task(); val snapshot = AppSnapshot(tasks = listOf(t), courses = listOf(course))
        val group = AulaCourseResolver.groups(snapshot.tasks).single()
        val skipped = AulaCourseResolver.apply(snapshot, group, null)
        assertEquals("none", skipped.tasks.single().aulaCourseAssignment)
        assertEquals("", AulaCourseResolver.assign(skipped.tasks.single(), listOf(course), skipped.aulaCourseMappings).course)
        assertEquals(course.name, AulaCourseResolver.apply(skipped, group, course).tasks.single().course)
    }
    @Test fun repeatedApplyDoesNotDuplicateAndPreservesScheduling() {
        val t = task().copy(calendarEventId = 12, googleEventId = "external", status = "Completada", dueAtMillis = 1234, aulaChangeRevision = 5)
        val s = AppSnapshot(tasks = listOf(t), courses = listOf(course)); val group = AulaCourseResolver.groups(s.tasks).single()
        val once = AulaCourseResolver.apply(s, group, course); val twice = AulaCourseResolver.apply(once, group, course)
        assertEquals(once, twice); assertEquals(t.copy(course = course.name, aulaCourseId = course.id, aulaCourseAssignment = "auto"), twice.tasks.single())
    }
    @Test fun deletedCourseDoesNotReappear() {
        val t = AulaCourseResolver.assign(task(), listOf(course), emptyList())
        assertEquals("", AulaCourseResolver.assign(t, emptyList(), listOf(AulaCourseMapping("feed", AulaCourseResolver.key(t.aulaCourseCategories), course.id))).course)
    }
    @Test fun missingCourseIsNotGuessedFromTitle() { assertEquals("", AulaCourseResolver.assign(task(emptyList()).copy(title = course.name), listOf(course), emptyList()).course) }
    @Test fun manualCourseEditSurvivesAnotherFeedAndMappingUpdate() {
        val t = AulaCourseResolver.assign(task(), listOf(course), emptyList())
        val edited = mergeTaskEdits(listOf(t), listOf(t.copy(course = "Curso elegido")), listOf(t)).single()
        assertEquals("manual", edited.aulaCourseAssignment)
        assertEquals("Curso elegido", AulaCourseResolver.assign(edited, listOf(course), emptyList()).course)
    }
    @Test fun icsKeepsMultipleAndEscapedCategoriesAndBackfillsExistingTask() {
        val raw = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:1\r\nSUMMARY:Trabajo\r\nDTSTART:20300110T120000Z\r\nCATEGORIES:Otro\\, grupo,MAT2\r\nEND:VEVENT\r\nEND:VCALENDAR"
        val feed = AulaIcsParser.parse(raw)
        assertEquals(listOf("Otro, grupo", "MAT2"), feed.events.single().categories)
        val first = AulaCalendarMerger.merge(emptyList(), feed, "feed", emptyList(), emptySet(), 0).tasks.single()
        val second = AulaCalendarMerger.merge(listOf(first.copy(aulaCourseCategories = emptyList())), feed, "feed", listOf(course), emptySet(), 0)
        assertEquals(1, second.tasks.size); assertEquals(course.name, second.tasks.single().course); assertTrue(second.changed.isEmpty()); assertTrue(second.added.isEmpty())
    }
}
