package com.tareia.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import java.time.LocalDate
import java.time.ZoneId

object ReminderScheduler {
    const val ACTION_REMINDER = "com.tareia.app.ACTION_TASK_REMINDER"
    private const val CHANNEL = "tareia_due_dates"

    fun schedule(context: Context, task: TaskItem) {
        cancel(context, task.id)
        if (!AccountStorage.isCurrent(context)) return
        if (!task.reminderEnabled || task.status in setOf("Completada", "Cancelada") || task.dueDate.isBlank()) return
        val alarm=context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        ReminderRules.triggers(task,ReminderOptionsStore.load(context)).forEach { (phase,at) ->
            if(at>System.currentTimeMillis()) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,aulaIntent(context,task.id,phase))
        }
    }

    fun cancel(context: Context, taskId: String) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.cancel(pendingIntent(context, taskId))
        listOf("24h", "1h", "30m").forEach { alarm.cancel(aulaIntent(context, taskId, it)) }
        // Identidades de la versión anterior a los espacios por cuenta.
        val old = Intent(context, ReminderReceiver::class.java).apply { action = ACTION_REMINDER; putExtra("task_id", taskId) }
        PendingIntent.getBroadcast(context, taskId.hashCode(), old, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let(alarm::cancel)
        listOf("24h", "1h", "30m").forEach { phase ->
            old.data = android.net.Uri.parse("tareia://aula-reminder/${android.net.Uri.encode(taskId)}/$phase")
            PendingIntent.getBroadcast(context, 0, old, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let(alarm::cancel)
        }
    }

    private fun aulaIntent(context: Context, taskId: String, phase: String): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_REMINDER
            val account = accountKey(AccountStorage.owner(context))
            data = android.net.Uri.parse("tareia://aula-reminder/${account.ifBlank { "legacy" }}/${android.net.Uri.encode(taskId)}/$phase")
            putExtra("account_key", account)
            putExtra("task_id", taskId);putExtra("phase",phase)
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun pendingIntent(context: Context, taskId: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_REMINDER; putExtra("task_id", taskId)
            val account = accountKey(AccountStorage.owner(context))
            data = android.net.Uri.parse("tareia://task-reminder/${account.ifBlank { "legacy" }}/${android.net.Uri.encode(taskId)}")
            putExtra("account_key", account)
        }
        return PendingIntent.getBroadcast(context, taskId.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun show(context: Context, task: TaskItem) {
        AccountStorage.notifyIfCurrent(context) { showForAccount(context, task); true }
    }
    private fun showForAccount(context: Context, task: TaskItem) {
        if (!AulaCalendarNotifications.canNotify(context)) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(CHANNEL, "Recordatorios académicos", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, task.id.hashCode(), Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Entrega próxima: ${task.title}")
            .setContentText("${task.course.ifBlank { "Actividad académica" }} · ${task.dueDate}")
            .setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
        try { manager.notify(task.id.hashCode(), notification) } catch (_: SecurityException) { /* Permiso revocado. */ }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderScheduler.ACTION_REMINDER) return
        val taskId = intent.getStringExtra("task_id") ?: return
        val scoped = runCatching { AccountStorage.background(context) }.getOrNull() ?: return
        if (intent.getStringExtra("account_key").orEmpty() != accountKey(AccountStorage.owner(scoped))) return
        val task = AppStore.load(scoped).tasks.firstOrNull { it.id == taskId } ?: return
        val phase=intent.getStringExtra("phase")
        if(phase!=null && ReminderRules.phase(task,System.currentTimeMillis(),ReminderOptionsStore.load(scoped))!=phase) return
        AulaCalendarNotifications.due(scoped,task)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val scoped = runCatching { AccountStorage.background(context) }.getOrNull() ?: return
            AppStore.load(scoped).tasks.forEach { ReminderScheduler.schedule(scoped, it) }
        }
    }
}
