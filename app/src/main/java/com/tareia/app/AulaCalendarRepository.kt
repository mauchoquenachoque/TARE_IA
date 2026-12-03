package com.tareia.app

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

internal data class AulaSubscription(
    val id: String, val owner: String, val url: String, val lastSync: Long = 0,
    val summary: String = "", val error: String = "", val suppressed: Set<String> = emptySet()
) {
    override fun toString() = "AulaSubscription(id=$id, url=[privada])"
}

internal object AulaSubscriptionStore {
    const val PREF = "tareia_aula_subscription"
    private const val KEY = "connection"
    @Synchronized fun load(context: Context): AulaSubscription? = runCatching {
        val text = SecureTokenStore.readProtected(context, PREF, KEY)
        if (text.isBlank()) return null
        val json = JSONObject(text)
        val suppressed = json.optJSONArray("suppressed") ?: JSONArray()
        AulaSubscription(json.getString("id"), json.getString("owner"), json.optString("url"),
            json.optLong("lastSync"), json.optString("summary"), json.optString("error"),
            (0 until suppressed.length()).map { suppressed.getString(it) }.toSet())
    }.getOrNull()
    @Synchronized fun save(context: Context, config: AulaSubscription) {
        val json = JSONObject().put("id", config.id).put("owner", config.owner).put("url", config.url)
            .put("lastSync", config.lastSync).put("summary", config.summary).put("error", config.error)
            .put("suppressed", JSONArray(config.suppressed.toList()))
        SecureTokenStore.writeProtected(context, PREF, KEY, json.toString())
    }
    @Synchronized fun suppress(context: Context, task: TaskItem, suppressed: Boolean) {
        val config = load(context) ?: return
        if (config.id != task.aulaFeedId) return
        save(context, config.copy(suppressed = if (suppressed) config.suppressed + task.id else config.suppressed - task.id))
    }
    fun owner(email: String) = aulaDigest(email.trim().lowercase(java.util.Locale.ROOT))
}

internal class AulaCalendarFailure(val userMessage: String, val retryable: Boolean = false) : IOException(userMessage)

internal object AulaCalendarHttp {
    private val client = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
    fun fetch(url: String): AulaCalendarFeed {
        val uri = validateAulaCalendarUrl(url)
        try {
            client.newCall(Request.Builder().url(uri.toASCIIString()).header("Accept", "text/calendar, text/plain;q=0.9").build()).execute().use { response ->
                if (response.code == 401 || response.code == 403) throw AulaCalendarFailure("El aula rechazó el enlace. Genera una nueva URL de exportación y vuelve a conectarla.")
                if (response.code == 429 || response.code >= 500) throw AulaCalendarFailure("El aula no está disponible temporalmente. Se volverá a consultar.", true)
                if (!response.isSuccessful) throw AulaCalendarFailure("No se pudo descargar el calendario. Comprueba que el enlace sea el de exportación, no el del portal.")
                val body = response.body ?: throw AulaCalendarFailure("El aula devolvió una respuesta vacía.")
                if (body.contentLength() > 5_000_000 || body.contentType()?.subtype?.contains("html", true) == true) {
                    throw AulaCalendarFailure("El enlace no devuelve un calendario compatible o supera el tamaño permitido.")
                }
                val output = ByteArrayOutputStream()
                body.byteStream().use { input ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (output.size() + read > 5_000_000) throw AulaCalendarFailure("El calendario supera el tamaño permitido.")
                        output.write(buffer, 0, read)
                    }
                }
                return try { AulaIcsParser.parseBytes(output.toByteArray()) }
                catch (e: IllegalArgumentException) { throw AulaCalendarFailure(e.message ?: "El calendario no es compatible.") }
            }
        } catch (e: AulaCalendarFailure) { throw e }
        catch (_: Exception) { throw AulaCalendarFailure("No se pudo consultar el aula. Comprueba Internet e inténtalo de nuevo; tus actividades se conservaron.", true) }
    }
}

internal data class AulaCalendarUiState(val connected: Boolean = false, val host: String = "",
    val lastSync: Long = 0, val summary: String = "", val error: String = "")

internal object AulaCalendarRepository {
    private val mutex = Mutex()
    fun state(context: Context, email: String): AulaCalendarUiState {
        val config = AulaSubscriptionStore.load(context) ?: return AulaCalendarUiState()
        if (email.isBlank() || config.owner != AulaSubscriptionStore.owner(email)) return AulaCalendarUiState()
        return AulaCalendarUiState(config.url.isNotBlank(), runCatching { java.net.URI(config.url).host.orEmpty() }.getOrDefault(""),
            config.lastSync, config.summary, config.error)
    }

    suspend fun connect(context: Context, url: String): String = connectBound(AccountStorage.context(context), url)
    private suspend fun connectBound(context: Context, url: String): String = withContext(Dispatchers.IO) { mutex.withLock {
        require(AccountStorage.notificationsAllowed(context)) { "Ingresa en tu cuenta antes de conectar el calendario." }
        val uri = validateAulaCalendarUrl(url)
        val profile = AppStore.load(context).profile
        require(profile.email.isNotBlank()) { "Ingresa primero con tu perfil antes de conectar el calendario." }
        val owner = AulaSubscriptionStore.owner(profile.email)
        val id = aulaFeedIdentity(owner, uri)
        val existing = AulaSubscriptionStore.load(context)
        val config = if (existing?.id == id && existing.owner == owner) existing.copy(url = uri.toASCIIString())
            else AulaSubscription(id, owner, uri.toASCIIString())
        val feed = AulaCalendarHttp.fetch(config.url)
        ensureActive()
        require(AulaSubscriptionStore.owner(AppStore.load(context).profile.email) == owner) { "El perfil cambió; vuelve a conectar desde tu cuenta." }
        AulaSubscriptionStore.save(context, config.copy(suppressed = AulaSubscriptionStore.load(context)?.takeIf { it.id == id }?.suppressed ?: config.suppressed))
        val summary = applyFeed(context, config, feed)
        AulaCalendarJobs.schedule(context)
        summary
    } }

    suspend fun sync(context: Context): String = syncBound(AccountStorage.context(context))
    private suspend fun syncBound(context: Context): String = withContext(Dispatchers.IO) { mutex.withLock {
        require(AccountStorage.notificationsAllowed(context)) { "La sesión cambió. No se consultó el calendario de otra cuenta." }
        val config = AulaSubscriptionStore.load(context) ?: return@withLock "No hay una suscripción activa."
        if (config.url.isBlank() || config.owner != AulaSubscriptionStore.owner(AppStore.load(context).profile.email)) return@withLock "No hay una suscripción activa para este perfil."
        try {
            val feed = AulaCalendarHttp.fetch(config.url)
            ensureActive()
            applyFeed(context, config, feed)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) {
            val message = (e as? AulaCalendarFailure)?.userMessage ?: "No se pudo actualizar el calendario. Las actividades anteriores se conservaron."
            AulaSubscriptionStore.save(context, (AulaSubscriptionStore.load(context)?.takeIf { it.id == config.id } ?: config).copy(error = message))
            throw AulaCalendarFailure(message, (e as? AulaCalendarFailure)?.retryable ?: false)
        }
    } }

    internal fun applyFeed(context: Context, config: AulaSubscription, feed: AulaCalendarFeed): String {
        require(AccountStorage.notificationsAllowed(context)) { "La sesión cambió; no se aplicaron actividades de otra cuenta." }
        var merge: AulaMergeResult? = null
        val now = System.currentTimeMillis()
        val updated = AppStore.update(context) { snapshot ->
            if (config.owner != AulaSubscriptionStore.owner(snapshot.profile.email)) throw AulaCalendarFailure("El perfil cambió; no se importaron datos de otra cuenta.")
            val suppressed = AulaSubscriptionStore.load(context)?.suppressed.orEmpty() + snapshot.trash.mapNotNull {
                if (it.type == "task") runCatching { AppStore.decodeTask(it.payload).id }.getOrNull() else null
            }
            merge = AulaCalendarMerger.merge(snapshot.tasks, feed, config.id, snapshot.courses, suppressed.toSet(), now, mappings = snapshot.aulaCourseMappings)
            snapshot.copy(tasks = merge.tasks)
        }
        val result = merge!!
        result.cancelled.forEach { ReminderScheduler.cancel(context, it.id); AulaCalendarNotifications.cancelDue(context, it); AulaCalendarNotifications.changed(context, it, "El aula canceló esta actividad.", "cancelled:${it.aulaChangeRevision}") }
        result.changed.forEach {
            AulaCalendarNotifications.cancelDue(context, it.before)
            AulaCalendarNotifications.changed(context, it.after, "Antes: ${aulaDeadlineLabel(it.before)} · Ahora: ${aulaDeadlineLabel(it.after)}", "date:${it.after.aulaChangeRevision}")
        }
        updated.tasks.filter { it.aulaFeedId == config.id }.forEach {
            ReminderScheduler.schedule(context, it)
            AulaCalendarNotifications.due(context, it)
        }
        val summary = "${result.added.size} nuevas · ${result.changed.size} fechas actualizadas · ${result.cancelled.size} canceladas." +
            if (feed.skipped > 0) " ${feed.skipped} evento(s) sin datos válidos se omitieron." else ""
        AulaSubscriptionStore.save(context, (AulaSubscriptionStore.load(context) ?: config).copy(lastSync = now, summary = summary, error = ""))
        return summary
    }

    suspend fun disconnect(context: Context) = disconnectBound(AccountStorage.context(context))
    private suspend fun disconnectBound(context: Context) = withContext(Dispatchers.IO) { mutex.withLock {
        AulaCalendarJobs.cancel(context)
        AulaSubscriptionStore.load(context)?.let { AulaSubscriptionStore.save(context, it.copy(url = "", summary = "Actualizaciones detenidas. Las actividades y sus recordatorios locales se conservan.", error = "")) }
    } }
}

internal fun aulaDeadlineLabel(task: TaskItem): String = task.dueAtMillis?.let {
    val pattern = if (task.dueHasTime) "dd/MM/yyyy HH:mm" else "dd/MM/yyyy"
    Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern))
} ?: task.dueDate

internal object AulaCalendarJobs {
    const val NAME = "tareia-aula-calendar"
    fun schedule(context: Context) {
        if (!AccountStorage.notificationsAllowed(context)) return
        val request = PeriodicWorkRequestBuilder<AulaCalendarWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
    fun cancel(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(NAME) }
}

class AulaCalendarWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val context = AccountStorage.background(applicationContext)
        if (context != null) AulaCalendarRepository.sync(context)
        Result.success()
    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (e: Exception) {
        if (e is AulaCalendarFailure && e.retryable && runAttemptCount < 3) Result.retry() else Result.success()
    }
}
