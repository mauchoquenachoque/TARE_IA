package com.tareia.app.data.repository

import android.content.Context
import com.tareia.app.CalendarRepository
import com.tareia.app.GoogleCalendarApi
import com.tareia.app.TaskItem

/**
 * Fachada para sincronización con Google Calendar REST v3 y compatibilidad con eventos locales
 * del dispositivo (Facade Pattern). Sin dependencia directa de Context en la firma pública.
 */
interface CalendarSyncGateway {
    suspend fun verifyConnection(token: String)
    suspend fun upsertRemoteTask(token: String, ownerUid: String, task: TaskItem): String
    suspend fun getEventWebLink(token: String, ownerUid: String, taskId: String, eventId: String): String
    suspend fun deleteRemoteTask(token: String, ownerUid: String, task: TaskItem)
    fun updateLegacyLocalEventIfLinked(task: TaskItem, selectedCalendarId: Long?)
    fun deleteLegacyLocalEvent(eventId: Long?)
}

internal class DefaultCalendarSyncGateway(private val scopedContext: Context) : CalendarSyncGateway {
    override suspend fun verifyConnection(token: String) {
        GoogleCalendarApi.verify(token)
    }

    override suspend fun upsertRemoteTask(token: String, ownerUid: String, task: TaskItem): String =
        GoogleCalendarApi.upsert(token, ownerUid, task)

    override suspend fun getEventWebLink(
        token: String,
        ownerUid: String,
        taskId: String,
        eventId: String
    ): String = GoogleCalendarApi.getEventWebLink(token, ownerUid, taskId, eventId)

    override suspend fun deleteRemoteTask(token: String, ownerUid: String, task: TaskItem) {
        GoogleCalendarApi.delete(token, ownerUid, task)
    }

    override fun updateLegacyLocalEventIfLinked(task: TaskItem, selectedCalendarId: Long?) {
        if (task.calendarEventId == null) return
        val calendarId = selectedCalendarId ?: return
        if (CalendarRepository.hasPermissions(scopedContext)) {
            runCatching { CalendarRepository.upsert(scopedContext, task, calendarId) }
        }
    }

    override fun deleteLegacyLocalEvent(eventId: Long?) {
        if (eventId != null) {
            runCatching { CalendarRepository.delete(scopedContext, eventId) }
        }
    }
}
