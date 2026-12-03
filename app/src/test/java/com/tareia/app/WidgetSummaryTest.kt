package com.tareia.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class WidgetSummaryTest {
    private fun task(id: String, date: String = "2030-01-01", status: String = "Pendiente") = TaskItem(id=id,title=id,dueDate=date,status=status)
    @Test fun pendingExcludesCompletedCancelledAndRemoteCancelled() {
        val data=AppSnapshot(tasks=listOf(task("pending"),task("review",status="Pendiente de validar"),task("done",status="Completada"),task("cancel",status="Cancelada"),task("remote").copy(aulaRemoteCancelled=true)))
        assertEquals(listOf("pending","review"),WidgetSummary.pending(data).map { it.id })
    }
    @Test fun overdueTasksComeFirstAndMissingDatesLast() {
        val data=AppSnapshot(tasks=listOf(task("missing",""),task("future","2030-01-03"),task("overdue","2029-12-01")))
        assertEquals(listOf("overdue","future","missing"),WidgetSummary.pending(data).map { it.id })
    }
    @Test fun exactTimestampOrdersTasksOnSameDate() {
        val data=AppSnapshot(tasks=listOf(task("b").copy(dueAtMillis=2000),task("a").copy(dueAtMillis=1000)))
        assertEquals(listOf("a","b"),WidgetSummary.pending(data).map { it.id })
    }
    @Test fun emptyProgressIsZeroWithoutDivisionError() { assertEquals(WidgetProgress(0,0),WidgetSummary.progress(AppSnapshot()));assertEquals(0,WidgetProgress(0,0).percent) }
    @Test fun progressExcludesCancelledAndTrash() {
        val data=AppSnapshot(tasks=listOf(task("done",status="Completada"),task("todo"),task("cancel",status="Cancelada"),task("remote").copy(aulaRemoteCancelled=true)),trash=listOf(TrashEntry(type="task",label="old",payload="{}")))
        assertEquals(WidgetProgress(1,2),WidgetSummary.progress(data));assertEquals(50,WidgetSummary.progress(data).percent)
    }
    @Test fun completedAllIsOneHundredPercent() { assertEquals(100,WidgetSummary.progress(AppSnapshot(tasks=listOf(task("done",status="Completada")))).percent) }
    @Test fun nextIncludesOngoingAndSkipsFinishedSessions() {
        val now=LocalDateTime.of(2030,1,1,10,30)
        val sessions=listOf(StudySession(id="finished",taskId="t",title="old",date="2030-01-01",startMinute=500,durationMinutes=60),StudySession(id="ongoing",taskId="t",title="now",date="2030-01-01",startMinute=600,durationMinutes=60),StudySession(id="future",taskId="t",title="later",date="2030-01-02",startMinute=600))
        assertEquals("ongoing",WidgetSummary.next(AppSnapshot(tasks=listOf(task("t")),sessions=sessions),now)?.id)
    }
    @Test fun nextExcludesOrphansCompletedTasksAndMalformedDates() {
        val data=AppSnapshot(tasks=listOf(task("done",status="Completada"),task("todo")),sessions=listOf(StudySession(taskId="orphan",title="orphan",date="2030-01-01",startMinute=700),StudySession(taskId="done",title="done",date="2030-01-01",startMinute=700),StudySession(taskId="todo",title="invalid",date="bad",startMinute=700)))
        assertNull(WidgetSummary.next(data,LocalDateTime.of(2030,1,1,0,0)))
    }
    @Test fun profilesNeverShareWidgetData() {
        assertTrue(WidgetSummary.mayShow("a","a",true));assertFalse(WidgetSummary.mayShow("a","b",true));assertFalse(WidgetSummary.mayShow("a","a",false));assertFalse(WidgetSummary.mayShow("","",true))
    }
}
