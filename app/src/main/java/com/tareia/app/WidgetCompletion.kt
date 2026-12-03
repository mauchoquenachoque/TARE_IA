package com.tareia.app

import android.app.PendingIntent
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.*
import android.net.Uri

internal object WidgetCompletion {
    const val ACTION="com.tareia.app.COMPLETE_WIDGET_TASK"
    fun hash(value: String): String = java.security.MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") {"%02x".format(it)}
    fun revision(task: TaskItem)=hash(AppStore.encodeTask(task))
    fun eligible(task: TaskItem?, revision: String): Boolean = task!=null && task.status !in setOf("Completada","Cancelada") && !task.aulaRemoteCancelled && revision(task)==revision
    fun pending(context: Context,id: Int,task: TaskItem): PendingIntent = PendingIntent.getBroadcast(context,0,
        Intent(context,WidgetCompleteReceiver::class.java).setAction(ACTION).setData(Uri.parse("tareia-widget://complete/$id/${Uri.encode(task.id)}"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id).putExtra("task_id",task.id).putExtra("revision",revision(task)).putExtra("owner",hash(AccountStorage.active(context))),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun complete(context: Context,id: Int,taskId: String,revision: String,owner: String): Boolean {
        if(WidgetUpdater.kind(context,id)!=WidgetKind.PENDING) return false
        val binding=WidgetBindings.load(context,id) ?: return false
        return completeForBinding(context,binding,taskId,revision,owner)
    }
    fun completeForBinding(context: Context,binding: WidgetBinding,taskId: String,revision: String,owner: String): Boolean {
        if(!binding.details || hash(binding.owner)!=owner || binding.owner!=AccountStorage.active(context)) return false
        val scoped=AccountStorage.bound(context,binding.owner)
        return AccountStorage.notifyIfCurrent(scoped) {
            var changed=false
            AppStore.update(scoped) {data ->
                val task=data.tasks.firstOrNull {it.id==taskId}
                if(!eligible(task,revision)) data else {
                    changed=true
                    ReminderScheduler.cancel(scoped,taskId)
                    AulaCalendarNotifications.cancelDue(scoped,task!!)
                    scoped.getSystemService(NotificationManager::class.java).cancel(taskId.hashCode())
                    data.copy(tasks=data.tasks.map {if(it.id==taskId) it.copy(status="Completada") else it})
                }
            }
            changed
        }
    }
}
class WidgetCompleteReceiver: BroadcastReceiver() {
    override fun onReceive(context: Context,intent: Intent) {
        if(intent.action!=WidgetCompletion.ACTION) return
        val result=goAsync()
        Thread {try {
            runCatching {
                WidgetCompletion.complete(context,intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1),intent.getStringExtra("task_id").orEmpty(),intent.getStringExtra("revision").orEmpty(),intent.getStringExtra("owner").orEmpty())
                WidgetUpdater.updateAll(context.applicationContext)
            }
        } finally {result.finish()}}.start()
    }
}
