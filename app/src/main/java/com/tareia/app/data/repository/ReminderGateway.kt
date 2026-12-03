package com.tareia.app.data.repository

import android.content.Context
import com.tareia.app.AulaCalendarNotifications
import com.tareia.app.AulaSubscriptionStore
import com.tareia.app.ReminderScheduler
import com.tareia.app.TaskItem

/**
 * Abstracción pura para programación de recordatorios y supresión de avisos del aula.
 */
interface ReminderGateway {
    fun schedule(task: TaskItem)
    fun cancel(taskId: String)
    fun cancelAulaDue(task: TaskItem)
    fun suppressAulaTask(task: TaskItem, suppressed: Boolean)
}

internal class DefaultReminderGateway(private val scopedContext: Context) : ReminderGateway {
    override fun schedule(task: TaskItem) = ReminderScheduler.schedule(scopedContext, task)
    override fun cancel(taskId: String) = ReminderScheduler.cancel(scopedContext, taskId)
    override fun cancelAulaDue(task: TaskItem) = AulaCalendarNotifications.cancelDue(scopedContext, task)
    override fun suppressAulaTask(task: TaskItem, suppressed: Boolean) =
        AulaSubscriptionStore.suppress(scopedContext, task, suppressed)
}
