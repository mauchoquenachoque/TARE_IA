package com.tareia.app

import android.content.Context
import java.time.*

internal data class ReminderOptions(val dayBefore: Boolean=true,val dayMinute: Int=540,val thirtyMinutes: Boolean=true) {
    init {require(dayMinute in 0..1439)}
}
internal object ReminderRules {
    fun deadline(task: TaskItem, zone: ZoneId=ZoneId.systemDefault()): Long? = task.dueAtMillis ?: runCatching {LocalDate.parse(task.dueDate).atTime(23,59).atZone(zone).toInstant().toEpochMilli()}.getOrNull()
    fun triggers(task: TaskItem, options: ReminderOptions, zone: ZoneId=ZoneId.systemDefault()): List<Pair<String,Long>> {
        if(!task.reminderEnabled || task.status in setOf("Completada","Cancelada") || task.aulaRemoteCancelled) return emptyList()
        val due=deadline(task,zone) ?: return emptyList()
        val result=mutableListOf<Pair<String,Long>>()
        if(options.dayBefore) result+="24h" to Instant.ofEpochMilli(due).atZone(zone).toLocalDate().minusDays(1).atTime(options.dayMinute/60,options.dayMinute%60).atZone(zone).toInstant().toEpochMilli()
        if(options.thirtyMinutes) result+="30m" to due-1_800_000L
        return result.sortedBy {it.second}
    }
    fun phase(task: TaskItem,now: Long,options: ReminderOptions=ReminderOptions()): String? {
        val due=deadline(task) ?: return null
        if(now>=due) return null
        val reached=triggers(task,options).filter {it.second<=now}
        return reached.firstOrNull {it.first=="30m"}?.first ?: reached.lastOrNull()?.first
    }
}
internal object ReminderOptionsStore {
    private fun prefs(context: Context)=AccountStorage.context(context).getSharedPreferences("tareia_local_data",0)
    fun load(context: Context): ReminderOptions {
        val p=prefs(context)
        return ReminderOptions(p.getBoolean("notice_day",true),p.getInt("notice_minute",540).coerceIn(0,1439),p.getBoolean("notice_30m",true))
    }
    fun saveAndSchedule(context: Context,options: ReminderOptions) {
        val scoped=AccountStorage.context(context)
        check(AccountStorage.notifyIfCurrent(scoped) {
            save(scoped,options)
            AppStore.load(scoped).tasks.forEach {task -> AulaCalendarNotifications.cancelDue(scoped,task);ReminderScheduler.schedule(scoped,task)}
            true
        }) {"El perfil cambió."}
    }
    fun save(context: Context,options: ReminderOptions) {
        require(AccountStorage.isCurrent(context)) {"El perfil cambió."}
        check(prefs(context).edit().putBoolean("notice_day",options.dayBefore).putInt("notice_minute",options.dayMinute).putBoolean("notice_30m",options.thirtyMinutes).commit())
    }
}
