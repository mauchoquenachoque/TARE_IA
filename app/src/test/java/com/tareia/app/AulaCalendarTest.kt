package com.tareia.app

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class AulaCalendarTest {
    private val lima = ZoneId.of("America/Lima")
    private val now = Instant.parse("2030-01-01T12:00:00Z").toEpochMilli()
    private fun calendar(vararg events: String) = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\n" + events.joinToString("\r\n") + "\r\nEND:VCALENDAR\r\n"
    private fun event(uid: String = "event-1", date: String = "20300110T235900Z", extra: String = "", title: String = "Informe") =
        "BEGIN:VEVENT\r\nUID:$uid\r\nDTSTART:$date\r\nSUMMARY:$title\r\n$extra\r\nEND:VEVENT"
    private fun feed(text: String) = AulaIcsParser.parse(text, lima)
    private fun merge(tasks: List<TaskItem>, data: AulaCalendarFeed, suppressed: Set<String> = emptySet()) =
        AulaCalendarMerger.merge(tasks, data, "feed", emptyList(), suppressed, now, lima)

    @Test fun utcDeadlineKeepsActualInstantAndLocalDate() {
        val data = feed(calendar(event(date = "20300110T020000Z")))
        val task = merge(emptyList(), data).tasks.single()
        assertEquals("2030-01-09", task.dueDate)
        assertEquals(Instant.parse("2030-01-10T02:00:00Z").toEpochMilli(), task.dueAtMillis)
        assertTrue(task.dueHasTime)
    }
    @Test fun namedTimezoneAndFoldedUnicodeText() {
        val raw = "BEGIN:VEVENT\r\nUID:unicode\r\nDTSTART;TZID=\"America/Lima\":20300110T180000\r\nSUMMARY:Exposición de \r\n investigación\\, grupo 2\r\nDESCRIPTION:Primera\\nSegunda\r\nEND:VEVENT"
        val item = feed(calendar(raw)).events.single()
        assertEquals("Exposición de investigación, grupo 2", item.title)
        assertEquals("Primera\nSegunda", item.description)
        assertEquals(Instant.parse("2030-01-10T23:00:00Z").toEpochMilli(), item.dueAtMillis)
    }
    @Test fun byteFoldInsideUtf8CharacterDoesNotCorruptSpanishTitle() {
        val bytes = calendar(event(title = "Matemática")).toByteArray(Charsets.UTF_8)
        val split = bytes.indexOfFirst { it == 0xc3.toByte() } + 1
        val folded = bytes.copyOfRange(0, split) + byteArrayOf(13, 10, 32) + bytes.copyOfRange(split, bytes.size)
        assertEquals("Matemática", AulaIcsParser.parseBytes(folded, lima).events.single().title)
    }
    @Test fun dateOnlyUsesDeclaredReferenceWithoutPretendingKnownTime() {
        val task = merge(emptyList(), feed(calendar(event(date = "20300101")))).tasks.single()
        assertEquals("2030-01-01", task.dueDate)
        assertFalse(task.dueHasTime)
        assertEquals(Instant.parse("2030-01-02T04:59:00Z").toEpochMilli(), task.dueAtMillis)
    }
    @Test fun nestedAlarmDoesNotReplaceEventTitle() {
        val item = feed(calendar(event(extra = "BEGIN:VALARM\r\nSUMMARY:Alarma\r\nEND:VALARM"))).events.single()
        assertEquals("Informe", item.title)
    }
    @Test fun missingUidAndInvalidDateAreReportedAsSkipped() {
        val invalid = event(date = "20300230T180000Z")
        val noUid = event().replace("UID:event-1\r\n", "")
        val data = feed(calendar(invalid, noUid, event(uid = "valid")))
        assertEquals(2, data.skipped); assertEquals(1, data.events.size)
    }
    @Test(expected = IllegalArgumentException::class) fun htmlLoginPageIsNotCalendar() { feed("<html>Inicia sesión</html>") }
    @Test(expected = IllegalArgumentException::class) fun incompleteDownloadIsRejected() { feed(calendar(event()).replace("END:VCALENDAR", "")) }
    @Test(expected = IllegalArgumentException::class) fun unsupportedRecurrenceIsNotSilentlyInvented() { feed(calendar(event(extra = "RRULE:FREQ=WEEKLY"))) }
    @Test fun higherSequenceWinsForDuplicateUid() {
        val data = feed(calendar(event(extra = "SEQUENCE:2", title = "Nuevo"), event(extra = "SEQUENCE:1", title = "Viejo")))
        assertEquals("Nuevo", data.events.single().title)
    }
    @Test fun descriptionDoesNotLeakExportTokens() {
        val item = feed(calendar(event(extra = "DESCRIPTION:Enlace?authtoken=secreto123&x=2"))).events.single()
        assertFalse(item.description.contains("secreto123"))
    }
    @Test fun repeatPollDoesNotDuplicateOrReportDateChange() {
        val data = feed(calendar(event()))
        val first = merge(emptyList(), data)
        val repeat = merge(first.tasks, data)
        assertEquals(1, repeat.tasks.size); assertTrue(repeat.added.isEmpty()); assertTrue(repeat.changed.isEmpty())
    }
    @Test fun timeChangeOnSameDateIsDetectedOnce() {
        val initial = merge(emptyList(), feed(calendar(event(date = "20300110T180000Z"))))
        val update = merge(initial.tasks, feed(calendar(event(date = "20300110T200000Z"))))
        assertEquals(1, update.changed.size)
        assertEquals(1L, update.tasks.single().aulaChangeRevision)
        assertEquals(initial.tasks.single().id, update.tasks.single().id)
        assertTrue(merge(update.tasks, feed(calendar(event(date = "20300110T200000Z")))).changed.isEmpty())
    }
    @Test fun successiveDateReversionsHaveDistinctRevisions() {
        val a = feed(calendar(event(date = "20300110T180000Z")))
        val b = feed(calendar(event(date = "20300110T200000Z")))
        val first = merge(emptyList(), a)
        val second = merge(first.tasks, b)
        val third = merge(second.tasks, a)
        val fourth = merge(third.tasks, b)
        assertEquals(3L, fourth.tasks.single().aulaChangeRevision)
    }
    @Test fun completedTaskStaysCompletedAndDoesNotAlertOnDateChange() {
        val old = merge(emptyList(), feed(calendar(event()))).tasks.single().copy(status = "Completada")
        val result = merge(listOf(old), feed(calendar(event(date = "20300112T235900Z"))))
        assertEquals("Completada", result.tasks.single().status); assertTrue(result.changed.isEmpty())
    }
    @Test fun disappearingEventIsKeptBecauseExportWindowCanChange() {
        val old = merge(emptyList(), feed(calendar(event()))).tasks
        assertEquals(old, merge(old, feed(calendar())).tasks)
    }
    @Test fun cancellationWithoutStartCancelsExistingEventOnlyOnce() {
        val old = merge(emptyList(), feed(calendar(event()))).tasks
        val cancelledFeed = feed(calendar("BEGIN:VEVENT\r\nUID:event-1\r\nSTATUS:CANCELLED\r\nEND:VEVENT"))
        val result = merge(old, cancelledFeed)
        assertEquals("Cancelada", result.tasks.single().status); assertEquals(1, result.cancelled.size)
        assertTrue(merge(result.tasks, cancelledFeed).cancelled.isEmpty())
        val restored = merge(result.tasks, feed(calendar(event())))
        assertEquals("Pendiente", restored.tasks.single().status)
    }
    @Test fun deletionSuppressionPreventsReimport() {
        val data = feed(calendar(event()))
        val id = merge(emptyList(), data).tasks.single().id
        assertTrue(merge(emptyList(), data, setOf(id)).tasks.isEmpty())
    }
    @Test fun identicalTitlesWithDifferentUidsRemainDifferentActivities() {
        assertEquals(2, merge(emptyList(), feed(calendar(event(uid = "a"), event(uid = "b")))).tasks.size)
    }
    @Test fun newlyExpiredEventsAreNotImported() { assertTrue(merge(emptyList(), feed(calendar(event(date = "20200101T120000Z")))).tasks.isEmpty()) }
    @Test fun localDateEditIsPreservedUntilRemoteDeadlineReallyChanges() {
        val data = feed(calendar(event()))
        val edited = merge(emptyList(), data).tasks.single().copy(dueDate = "2030-01-15", dueAtMillis = null)
        assertEquals("2030-01-15", merge(listOf(edited), data).tasks.single().dueDate)
    }
    @Test fun tokenRotationDoesNotChangeFeedIdentity() {
        val a = validateAulaCalendarUrl("https://example.test/calendar/export_execute.php?userid=1&authtoken=fixture-a&preset_time=recentupcoming")
        val b = validateAulaCalendarUrl("https://example.test/calendar/export_execute.php?authtoken=fixture-b&userid=1&preset_time=month")
        assertEquals(aulaFeedIdentity("owner", a), aulaFeedIdentity("owner", b))
        assertNotEquals(aulaFeedIdentity("owner", a), aulaFeedIdentity("other", a))
    }
    @Test fun invalidUrlsAreRejectedWithoutEchoingSecrets() {
        for (value in listOf("http://example.test/?authtoken=secret", "https://user:secret@example.test/a", "https://example.test/a#secret", "https://localhost/a")) {
            try { validateAulaCalendarUrl(value); fail("Debió rechazar una URL inválida") }
            catch (e: IllegalArgumentException) { assertFalse(e.message.orEmpty().contains("secret")) }
        }
    }
    @Test fun duePhasesRespectTimeCompletionAndUserPreference() {
        val task = TaskItem(title = "Prueba", dueDate = "2030-01-01", dueAtMillis = now + 2 * 3_600_000)
        assertEquals("24h", aulaDuePhase(task, now))
        assertEquals("30m", aulaDuePhase(task.copy(dueAtMillis = now + 60_000), now))
        assertNull(aulaDuePhase(task.copy(status = "Completada"), now))
        assertNull(aulaDuePhase(task.copy(status = "Cancelada"), now))
        assertNull(aulaDuePhase(task.copy(reminderEnabled = false), now))
        assertNull(aulaDuePhase(task.copy(dueAtMillis = now - 1), now))
    }
    @Test fun concurrentUiCompletionDoesNotOverwriteRemoteDateOrNewTasks() {
        val base = TaskItem(id = "a", title = "Actividad", dueDate = "2030-01-01")
        val remote = base.copy(dueDate = "2030-01-20", dueAtMillis = now + 9999, aulaChangeRevision = 2)
        val fresh = base.copy(id = "b", title = "Importada en segundo plano")
        val merged = mergeTaskEdits(listOf(base), listOf(base.copy(status = "Completada")), listOf(remote, fresh))
        assertEquals(2, merged.size)
        assertEquals("2030-01-20", merged.first().dueDate)
        assertEquals("Completada", merged.first().status)
        assertEquals(2L, merged.first().aulaChangeRevision)
    }
    @Test fun concurrentUiDeletionDoesNotResurrectTask() {
        val base = TaskItem(id = "a", title = "Actividad", dueDate = "2030-01-01")
        assertTrue(mergeTaskEdits(listOf(base), emptyList(), listOf(base.copy(dueDate = "2030-02-01"))).isEmpty())
    }
}
