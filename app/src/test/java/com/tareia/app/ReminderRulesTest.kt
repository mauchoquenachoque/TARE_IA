package com.tareia.app
import org.junit.Test
import org.junit.Assert.*
import java.time.*
class ReminderRulesTest {
 private val zone=ZoneId.of("America/Bogota")
 private val due=ZonedDateTime.of(2030,5,12,18,0,0,0,zone).toInstant().toEpochMilli()
 private val task=TaskItem(title="Informe",dueDate="2030-05-12",dueAtMillis=due)
 @Test fun selectedClockTimeIsOnPreviousCalendarDay() {
  val triggers=ReminderRules.triggers(task,ReminderOptions(dayMinute=8*60+15),zone)
  assertEquals(ZonedDateTime.of(2030,5,11,8,15,0,0,zone).toInstant().toEpochMilli(),triggers.first().second)
  assertEquals(due-1800000,triggers.last().second)
 }
 @Test fun bothNoticesCanBeDisabledSeparately() {
  assertEquals(listOf("30m"),ReminderRules.triggers(task,ReminderOptions(dayBefore=false),zone).map {it.first})
  assertEquals(listOf("24h"),ReminderRules.triggers(task,ReminderOptions(thirtyMinutes=false),zone).map {it.first})
  assertTrue(ReminderRules.triggers(task,ReminderOptions(false,540,false),zone).isEmpty())
 }
 @Test fun noNoticeForCompletedCancelledOrDisabled() {
  listOf(task.copy(status="Completada"),task.copy(status="Cancelada"),task.copy(aulaRemoteCancelled=true),task.copy(reminderEnabled=false)).forEach {assertTrue(ReminderRules.triggers(it,ReminderOptions(),zone).isEmpty())}
 }
 @Test fun dateWithoutTimeEndsAt2359() {
  val millis=ReminderRules.deadline(task.copy(dueAtMillis=null),zone)!!
  assertEquals(LocalTime.of(23,59),Instant.ofEpochMilli(millis).atZone(zone).toLocalTime())
 }
 @Test fun invalidDateAndExpiredTaskHaveNoPhase() {
  assertNull(ReminderRules.deadline(task.copy(dueAtMillis=null,dueDate="bad"),zone))
  assertNull(ReminderRules.phase(task,due))
 }
 @Test fun wallClockSurvivesDaylightSavingTransition() {
  val ny=ZoneId.of("America/New_York")
  val t=task.copy(dueAtMillis=ZonedDateTime.of(2030,3,11,18,0,0,0,ny).toInstant().toEpochMilli())
  val at=ReminderRules.triggers(t,ReminderOptions(dayMinute=540),ny).first().second
  assertEquals(LocalTime.of(9,0),Instant.ofEpochMilli(at).atZone(ny).toLocalTime())
 }
 @Test fun urgentNoticeWinsWhenPreviousDayClockOverlapsThirtyMinutes() {
  val end=LocalDate.now().plusDays(1).atTime(0,5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
  assertEquals("30m",ReminderRules.phase(task.copy(dueAtMillis=end),end-60000,ReminderOptions(dayMinute=1439)))
 }
 @Test fun mascotReflectsProgressWithoutTasksBeingSad() {
  assertEquals(0,ProgressWidget.mood(WidgetProgress(0,0)))
  assertEquals(-1,ProgressWidget.mood(WidgetProgress(1,10)))
  assertEquals(0,ProgressWidget.mood(WidgetProgress(5,10)))
  assertEquals(1,ProgressWidget.mood(WidgetProgress(8,10)))
  assertEquals(2,ProgressWidget.mood(WidgetProgress(10,10)))
 }
}
