package com.tareia.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

internal fun aulaEffectiveDeadline(task: TaskItem): Long? = task.dueAtMillis ?: runCatching {
    LocalDate.parse(task.dueDate).atTime(if (task.aulaFeedId.isBlank()) 9 else 23, if (task.aulaFeedId.isBlank()) 0 else 59)
        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}.getOrNull()

internal fun aulaDuePhase(task: TaskItem, now: Long): String? {
    return ReminderRules.phase(task,now)
}

internal object AulaCalendarNotifications {
    private const val PREF = "tareia_aula_alerts"
    private const val KEY = "sent"
    private const val CHANNEL = "tareia_aula_changes"
    @Synchronized fun due(context: Context, task: TaskItem): Boolean {
        val options=ReminderOptionsStore.load(context)
        val phase = ReminderRules.phase(task,System.currentTimeMillis(),options) ?: return false
        val title = if (phase == "30m") "Vence en menos de 30 minutos" else "Actividad próxima a vencer"
        return once(context, "v2:${task.id}:due:${ReminderRules.deadline(task)}:${options.dayMinute}:$phase", "aula:due:${task.id}:$phase", title,
            "${task.title} · ${aulaDeadlineLabel(task)}")
    }
    @Synchronized fun changed(context: Context, task: TaskItem, text: String, kind: String): Boolean {
        if (task.status == "Completada") return false
        return once(context, "${task.id}:$kind", "aula:change:${task.id}",
            if (kind.startsWith("cancelled")) "Actividad cancelada en el aula" else "Cambió una fecha del aula", "${task.title} · $text")
    }
    fun cancelDue(context: Context, task: TaskItem) {
        val manager = NotificationManagerCompat.from(context)
        listOf("1h", "24h", "30m").forEach { manager.cancel("aula:due:${task.id}:$it", 0) }
    }
    fun canNotify(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun once(context: Context, eventKey: String, tag: String, title: String, text: String): Boolean =
        AccountStorage.notifyIfCurrent(context) { onceForAccount(context, eventKey, tag, title, text) }

    private fun onceForAccount(context: Context, eventKey: String, tag: String, title: String, text: String): Boolean {
        if (!canNotify(context)) return false
        val ledger = runCatching { JSONObject(SecureTokenStore.readProtected(context, PREF, KEY).ifBlank { "{}" }) }.getOrDefault(JSONObject())
        val key = aulaDigest(eventKey)
        if (ledger.has(key)) return false
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Vencimientos y cambios", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
        try { manager.notify(tag, 0, notification) } catch (_: SecurityException) { return false }
        ledger.put(key, System.currentTimeMillis())
        if (ledger.length() > 5000) ledger.keys().asSequence().toList().sortedBy { ledger.optLong(it) }.take(ledger.length() - 5000).forEach { ledger.remove(it) }
        SecureTokenStore.writeProtected(context, PREF, KEY, ledger.toString())
        return true
    }
}
