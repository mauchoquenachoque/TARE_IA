package com.tareia.app

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AulaStorageDeviceTest {
    private val base get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = mutableSetOf<String>()
    private val context get() = object : ContextWrapper(base) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            prefs += "audit_aula_$name"
            return base.getSharedPreferences("audit_aula_$name", mode)
        }
    }
    private val fixtureTaskId = "__audit_aula_notification__"
    private val importedFixtureIds = mutableSetOf<String>()
    @After fun cleanup() {
        prefs.forEach { base.getSharedPreferences(it, 0).edit().clear().commit() }
        val manager = base.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        listOf("aula:due:$fixtureTaskId:1h", "aula:due:$fixtureTaskId:24h", "aula:change:$fixtureTaskId").forEach { manager.cancel(it, 0) }
        importedFixtureIds.forEach { id ->
            ReminderScheduler.cancel(context, id)
            ReminderScheduler.cancel(base, id)
            listOf("aula:due:$id:1h", "aula:due:$id:24h", "aula:change:$id").forEach { manager.cancel(it, 0) }
        }
    }

    @Test fun privateSubscriptionIsEncryptedAndBoundToProfile() {
        val ctx = context
        val url = "https://example.test/calendar/export_execute.php?userid=1&authtoken=fixture-secret"
        val config = AulaSubscription("fixture", AulaSubscriptionStore.owner("fixture@example.invalid"), url)
        AulaSubscriptionStore.save(ctx, config)
        assertEquals(config, AulaSubscriptionStore.load(ctx))
        val raw = ctx.getSharedPreferences(AulaSubscriptionStore.PREF, 0).all.values.joinToString()
        assertFalse(raw.contains("fixture-secret")); assertFalse(raw.contains("https://"))
        assertTrue(AulaCalendarRepository.state(ctx, "fixture@example.invalid").connected)
        assertFalse(AulaCalendarRepository.state(ctx, "different@example.invalid").connected)
        assertFalse(config.toString().contains("fixture-secret"))
    }
    @Test fun taskRoundTripKeepsExactDeadlineAndRemoteRevision() {
        val ctx = context
        val task = TaskItem(title = "Fixture", dueDate = "2030-01-01", dueAtMillis = 1893492000000,
            dueHasTime = true, aulaFeedId = "fixture", aulaRemoteDueAtMillis = 1893492000000, aulaChangeRevision = 3)
        AppStore.save(ctx, AppSnapshot(tasks = listOf(task)))
        assertEquals(task, AppStore.load(ctx).tasks.single())
        val legacy = AppStore.decodeTask("""{"id":"old","title":"Anterior","dueDate":"2030-01-01"}""")
        assertNull(legacy.dueAtMillis); assertEquals("", legacy.aulaFeedId)
    }
    @Test fun concurrentStoreUpdatesDoNotLoseImportedTasks() {
        val ctx = context
        AppStore.save(ctx, AppSnapshot())
        val ready = CountDownLatch(1)
        val threads = (1..4).map { worker -> Thread {
            ready.await()
            repeat(5) { index -> AppStore.update(ctx) { it.copy(tasks = it.tasks + TaskItem(id = "$worker:$index", title = "Fixture", dueDate = "2030-01-01")) } }
        }.apply { start() } }
        ready.countDown(); threads.forEach { it.join(15000) }
        assertFalse(threads.any { it.isAlive })
        assertEquals(20, AppStore.load(ctx).tasks.size)
    }
    @Test fun uiCompletionKeepsBackgroundDeadlineInRealStorage() {
        val ctx = context
        val before = AppSnapshot(tasks = listOf(TaskItem(id = "a", title = "Fixture", dueDate = "2030-01-01")))
        AppStore.save(ctx, before)
        AppStore.update(ctx) { it.copy(tasks = it.tasks.map { t -> t.copy(dueDate = "2030-01-20") }) }
        val merged = AppStore.applyLocalChanges(ctx, before, before.copy(tasks = before.tasks.map { it.copy(status = "Completada") }))
        assertEquals("2030-01-20", merged.tasks.single().dueDate)
        assertEquals("Completada", merged.tasks.single().status)
    }
    @Test fun deniedNotificationsDoNotConsumeAlert() {
        val ctx = object : ContextWrapper(context) {
            override fun checkPermission(permission: String, pid: Int, uid: Int): Int =
                if (permission == Manifest.permission.POST_NOTIFICATIONS) PackageManager.PERMISSION_DENIED else super.checkPermission(permission, pid, uid)
        }
        if (android.os.Build.VERSION.SDK_INT < 33) return
        val task = TaskItem(id = fixtureTaskId, title = "[PRUEBA] Calendario", dueDate = "2030-01-01", dueAtMillis = System.currentTimeMillis() + 30 * 60_000)
        assertFalse(AulaCalendarNotifications.due(ctx, task))
        assertTrue(ctx.getSharedPreferences("tareia_aula_alerts", 0).all.isEmpty())
    }
    @Test fun realNotificationsAreDeduplicatedAndNewRevisionCanAlert() {
        assumeTrue("Activa las notificaciones para esta prueba de dispositivo.", AulaCalendarNotifications.canNotify(base))
        val ctx = context
        val task = TaskItem(id = fixtureTaskId, title = "[PRUEBA TARE-IA] Aviso calendario", dueDate = "2030-01-01", dueAtMillis = System.currentTimeMillis() + 30 * 60_000)
        assertTrue(AulaCalendarNotifications.due(ctx, task)); assertFalse(AulaCalendarNotifications.due(ctx, task))
        assertTrue(AulaCalendarNotifications.changed(ctx, task, "Fecha ficticia modificada", "date:1"))
        assertFalse(AulaCalendarNotifications.changed(ctx, task, "Fecha ficticia modificada", "date:1"))
        assertTrue(AulaCalendarNotifications.changed(ctx, task, "Segunda revisión ficticia", "date:2"))
        val manager = base.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertEquals(2, manager.activeNotifications.count { it.tag in setOf("aula:due:$fixtureTaskId:1h", "aula:change:$fixtureTaskId") })
    }

    @Test fun syntheticReschedulePipelineUpdatesExistingTaskAndPersistsBaseline() {
        val ctx = context
        val owner = AulaSubscriptionStore.owner("fixture@example.invalid")
        val config = AulaSubscription("__audit_pipeline__", owner, "https://example.test/fixture.ics")
        AppStore.save(ctx, AppSnapshot(profile = UserProfile(email = "fixture@example.invalid")))
        AulaSubscriptionStore.save(ctx, config)
        val due = System.currentTimeMillis() + 72 * 3_600_000L
        val event = AulaCalendarEvent("fixture-pipeline", "[PRUEBA TARE-IA] Cambio de fecha", "", "", due, false)
        importedFixtureIds += event.taskId(config.id)
        AulaCalendarRepository.applyFeed(ctx, config, AulaCalendarFeed(listOf(event), 0))
        AulaCalendarRepository.applyFeed(ctx, config, AulaCalendarFeed(listOf(event.copy(dueAtMillis = due + 86_400_000)), 0))
        val saved = AppStore.load(ctx).tasks.single()
        assertEquals(event.taskId(config.id), saved.id)
        assertEquals(due + 86_400_000, saved.dueAtMillis)
        assertEquals(1L, saved.aulaChangeRevision)
        assertTrue(AulaSubscriptionStore.load(ctx)!!.lastSync > 0)
        AulaCalendarRepository.applyFeed(ctx, config, AulaCalendarFeed(listOf(event.copy(dueAtMillis = due + 86_400_000)), 0))
        assertEquals(1, AppStore.load(ctx).tasks.size)
        assertEquals(1L, AppStore.load(ctx).tasks.single().aulaChangeRevision)
    }

    /** No guarda la URL ni datos académicos en los resultados. Ejecutar solo tras conectar manualmente. */
    @Test fun liveSubscriptionRefreshAndPeriodicJob() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("aulaLive") == "true")
        val config = AulaSubscriptionStore.load(base)
        assertNotNull("Conecta el calendario desde Integraciones antes de ejecutar esta prueba.", config)
        assertTrue(config!!.url.isNotBlank())
        try { AulaCalendarRepository.sync(base) } catch (_: Exception) { throw AssertionError("La consulta real del calendario no se completó. Consulta el estado en la app.") }
        val firstIds = AppStore.load(base).tasks.filter { it.aulaFeedId == config.id }.map { it.id }
        try { AulaCalendarRepository.sync(base) } catch (_: Exception) { throw AssertionError("La segunda consulta real no se completó.") }
        val secondIds = AppStore.load(base).tasks.filter { it.aulaFeedId == config.id }.map { it.id }
        assertEquals(secondIds.distinct().size, secondIds.size)
        assertTrue(secondIds.containsAll(firstIds))
        assertTrue(AulaSubscriptionStore.load(base)!!.lastSync > 0)
        val work = WorkManager.getInstance(base).getWorkInfosForUniqueWork(AulaCalendarJobs.NAME).get(10, TimeUnit.SECONDS)
        assertEquals(1, work.count { it.state !in setOf(WorkInfo.State.CANCELLED, WorkInfo.State.FAILED, WorkInfo.State.SUCCEEDED) })
    }
}
