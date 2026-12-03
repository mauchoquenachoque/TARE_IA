package com.tareia.app

import java.net.URI
import java.net.URLDecoder
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun aulaDigest(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }

internal fun validateAulaCalendarUrl(value: String): URI {
    val uri = runCatching { URI(value.trim().replace("&amp;", "&")) }.getOrNull()
    require(uri != null && uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
        uri.userInfo == null && uri.fragment == null && uri.port in listOf(-1, 443)) {
        "Pega un enlace de exportación de calendario HTTPS válido, sin usuario ni contraseña en la dirección."
    }
    require(uri.host.lowercase(Locale.ROOT) !in setOf("localhost", "127.0.0.1", "::1", "[::1]")) {
        "Usa la dirección HTTPS del aula virtual."
    }
    return uri
}

/** El token puede renovarse sin cambiar la identidad de las actividades del mismo usuario Moodle. */
internal fun aulaFeedIdentity(owner: String, uri: URI): String {
    val userId = uri.rawQuery.orEmpty().split('&').firstOrNull { it.substringBefore('=').equals("userid", true) }
        ?.substringAfter('=', "")?.let { URLDecoder.decode(it, "UTF-8") }.orEmpty()
    return aulaDigest("${owner.lowercase(Locale.ROOT)}|${uri.host.lowercase(Locale.ROOT)}|${uri.path}|$userId")
}

internal data class AulaCalendarEvent(
    val uid: String, val title: String, val description: String, val course: String,
    val dueAtMillis: Long?, val allDay: Boolean, val cancelled: Boolean = false, val sequence: Int = 0,
    val recurrenceId: String = "",
    val categories: List<String> = if (course.isBlank()) emptyList() else listOf(course)
) {
    fun taskId(feedId: String) = "aula-ics:$feedId:${aulaDigest("$uid|$recurrenceId")}"
}
internal data class AulaCalendarFeed(val events: List<AulaCalendarEvent>, val skipped: Int)

/** Subconjunto de VEVENT exportado por Moodle; no inventa ocurrencias de RRULE/RDATE. */
internal object AulaIcsParser {
    private data class Property(val name: String, val params: Map<String, String>, val value: String)

    fun parseBytes(bytes: ByteArray, defaultZone: ZoneId = ZoneId.systemDefault()): AulaCalendarFeed {
        require(bytes.size <= 5_000_000) { "El calendario supera el tamaño permitido." }
        // RFC 5545: desplegar líneas antes de decodificar, incluso si se cortó un carácter UTF-8.
        val unfolded = ByteArrayOutputStream(bytes.size)
        var index = 0
        while (index < bytes.size) {
            val fold = if (index + 2 < bytes.size && bytes[index] == 13.toByte() && bytes[index + 1] == 10.toByte()) 2
                else if (index + 1 < bytes.size && bytes[index] == 10.toByte()) 1 else 0
            if (fold > 0 && (bytes[index + fold] == 32.toByte() || bytes[index + fold] == 9.toByte())) index += fold + 1
            else unfolded.write(bytes[index++].toInt())
        }
        return parse(unfolded.toString("UTF-8"), defaultZone)
    }

    fun parse(text: String, defaultZone: ZoneId = ZoneId.systemDefault()): AulaCalendarFeed {
        require(text.length <= 5_000_000) { "El calendario supera el tamaño permitido." }
        val lines = mutableListOf<String>()
        text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n').forEach { line ->
            if ((line.startsWith(' ') || line.startsWith('\t')) && lines.isNotEmpty()) lines[lines.lastIndex] += line.drop(1)
            else lines += line
        }
        require(lines.firstOrNull { it.isNotBlank() }?.trim().equals("BEGIN:VCALENDAR", true) &&
            lines.lastOrNull { it.isNotBlank() }?.trim().equals("END:VCALENDAR", true)) {
            "El enlace no devolvió un calendario válido. Copia el enlace de exportación o suscripción del aula."
        }
        val events = linkedMapOf<String, AulaCalendarEvent>()
        var properties: MutableList<Property>? = null
        var nested = 0
        var count = 0
        var skipped = 0
        for (line in lines) {
            when {
                line.equals("BEGIN:VEVENT", true) -> {
                    require(properties == null && ++count <= 2000) { "El calendario contiene demasiados eventos o una estructura inválida." }
                    properties = mutableListOf(); nested = 0
                }
                line.equals("END:VEVENT", true) -> {
                    val props = properties ?: throw IllegalArgumentException("El calendario está incompleto.")
                    require(props.none { it.name in setOf("RRULE", "RDATE", "EXRULE") }) {
                        "Esta exportación incluye recurrencias no compatibles. Exporta las actividades con sus fechas individuales."
                    }
                    val event = runCatching { event(props, defaultZone) }.getOrNull()
                    if (event == null) skipped++ else {
                        val key = "${event.uid}|${event.recurrenceId}"
                        if (event.sequence >= (events[key]?.sequence ?: -1)) events[key] = event
                    }
                    properties = null
                }
                properties != null && line.startsWith("BEGIN:", true) -> nested++
                properties != null && line.startsWith("END:", true) -> nested--
                properties != null && nested == 0 -> property(line)?.let { properties.add(it) }
            }
        }
        require(properties == null) { "La descarga del calendario está incompleta. Inténtalo de nuevo." }
        return AulaCalendarFeed(events.values.toList(), skipped)
    }

    private fun property(line: String): Property? {
        var quoted = false
        val colon = line.indices.firstOrNull { index ->
            if (line[index] == '"') quoted = !quoted
            line[index] == ':' && !quoted
        } ?: return null
        val head = line.substring(0, colon).split(';')
        return Property(head.first().uppercase(Locale.ROOT), head.drop(1).associate {
            it.substringBefore('=').uppercase(Locale.ROOT) to it.substringAfter('=', "").trim('"')
        }, line.substring(colon + 1))
    }

    private fun event(props: List<Property>, zone: ZoneId): AulaCalendarEvent {
        fun value(name: String) = props.firstOrNull { it.name == name }?.value.orEmpty()
        val uid = decode(value("UID")).trim()
        val cancelled = value("STATUS").equals("CANCELLED", true)
        val title = safeText(decode(value("SUMMARY"))).trim()
        require(uid.isNotBlank() && (cancelled || title.isNotBlank()))
        val start = props.firstOrNull { it.name == "DTSTART" }
        val epoch = start?.let { parseTime(it, zone) }
        require(cancelled || epoch != null)
        val recurrence = props.firstOrNull { it.name == "RECURRENCE-ID" }?.let { parseTime(it, zone).toString() }.orEmpty()
        // CATEGORIES is TEXT with escaped separators; never guess a course from the title.
        val categories = props.filter { it.name == "CATEGORIES" }.flatMap { splitCategories(it.value) }
            .map { safeText(decode(it)).trim().take(200) }.filter { it.isNotBlank() }.distinct()
        val category = categories.firstOrNull().orEmpty()
        return AulaCalendarEvent(uid, title.take(500), safeText(decode(value("DESCRIPTION"))).take(12000),
            safeText(decode(category)).take(200), epoch, start?.value?.length == 8,
            cancelled, value("SEQUENCE").toIntOrNull() ?: 0, recurrence, categories)
    }

    private fun splitCategories(value: String): List<String> {
        val items = mutableListOf<String>(); val item = StringBuilder(); var escaped = false
        value.forEach { ch ->
            if (ch == ',' && !escaped) { items += item.toString(); item.setLength(0) } else item.append(ch)
            escaped = if (ch == '\\') !escaped else false
        }
        items += item.toString(); return items
    }

    private fun parseTime(p: Property, fallback: ZoneId): Long {
        val raw = p.value.trim()
        val zone = p.params["TZID"]?.let { ZoneId.of(it) } ?: fallback
        if (p.params["VALUE"] == "DATE" || raw.matches(Regex("\\d{8}"))) {
            // Referencia local para avisos cuando el aula solo indica una fecha, no una hora.
            return LocalDate.parse(raw, DateTimeFormatter.BASIC_ISO_DATE).atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
        }
        val utc = raw.endsWith('Z')
        val local = raw.removeSuffix("Z")
        val format = when (local.length) { 15 -> "uuuuMMdd'T'HHmmss"; 13 -> "uuuuMMdd'T'HHmm"; else -> error("Fecha inválida") }
        val dt = LocalDateTime.parse(local, DateTimeFormatter.ofPattern(format).withResolverStyle(java.time.format.ResolverStyle.STRICT))
        return dt.atZone(if (utc) ZoneOffset.UTC else zone).toInstant().toEpochMilli()
    }

    private fun decode(value: String): String = buildString {
        var index = 0
        while (index < value.length) {
            val c = value[index++]
            if (c == '\\' && index < value.length) {
                val next = value[index++]
                append(if (next == 'n' || next == 'N') '\n' else next)
            } else append(c)
        }
    }

    private fun safeText(value: String) = value.replace(Regex("<[^>]*>"), " ")
        .replace("&amp;", "&").replace("&nbsp;", " ")
        .replace(Regex("(?i)(authtoken|wstoken|access_token)=([^&\\s]+)"), "$1=[privado]")
}

internal data class AulaDateChange(val before: TaskItem, val after: TaskItem)
internal data class AulaMergeResult(val tasks: List<TaskItem>, val added: List<TaskItem>,
    val changed: List<AulaDateChange>, val cancelled: List<TaskItem>)

internal object AulaCalendarMerger {
    fun merge(current: List<TaskItem>, feed: AulaCalendarFeed, feedId: String, courses: List<CourseItem>,
              suppressed: Set<String>, now: Long, zone: ZoneId = ZoneId.systemDefault(), mappings: List<AulaCourseMapping> = emptyList()): AulaMergeResult {
        val tasks = current.associateBy { it.id }.toMutableMap()
        val added = mutableListOf<TaskItem>(); val changed = mutableListOf<AulaDateChange>(); val cancelled = mutableListOf<TaskItem>()
        for (event in feed.events) {
            val id = event.taskId(feedId)
            if (id in suppressed) continue
            val old = tasks[id]
            if (old != null && old.aulaFeedId != feedId) continue
            if (event.cancelled) {
                if (old != null && !old.aulaRemoteCancelled) {
                    val updated = old.copy(status = if (old.status == "Completada") old.status else "Cancelada", aulaRemoteCancelled = true,
                        aulaChangeRevision = old.aulaChangeRevision + 1)
                    tasks[id] = updated
                    if (old.status != "Completada") cancelled += updated
                }
                continue
            }
            val due = event.dueAtMillis ?: continue
            if (old == null) {
                if (due < now) continue
                val task = AulaCourseResolver.assign(TaskItem(id = id, title = event.title,
                    dueDate = Instant.ofEpochMilli(due).atZone(zone).toLocalDate().toString(),
                    status = "Pendiente", source = "Aula · calendario", externalId = id,
                    description = event.description, dueAtMillis = due, dueHasTime = !event.allDay, aulaFeedId = feedId, aulaRemoteDueAtMillis = due,
                    aulaCourseCategories = event.categories), courses, mappings)
                tasks[id] = task; added += task
            } else {
                val dateChanged = old.aulaRemoteDueAtMillis != due
                val updated = AulaCourseResolver.assign(old.copy(title = event.title, description = event.description,
                    aulaCourseCategories = event.categories.ifEmpty { old.aulaCourseCategories },
                    dueDate = if (dateChanged) Instant.ofEpochMilli(due).atZone(zone).toLocalDate().toString() else old.dueDate,
                    dueAtMillis = if (dateChanged) due else old.dueAtMillis, aulaRemoteDueAtMillis = due,
                    dueHasTime = if (dateChanged) !event.allDay else old.dueHasTime,
                    aulaRemoteCancelled = false,
                    aulaChangeRevision = old.aulaChangeRevision + if (dateChanged || old.aulaRemoteCancelled) 1 else 0,
                    status = if (old.aulaRemoteCancelled && old.status == "Cancelada") "Pendiente" else old.status), courses, mappings)
                tasks[id] = updated
                if (dateChanged && old.status != "Completada") changed += AulaDateChange(old, updated)
            }
        }
        // La exportación es una ventana temporal: una ausencia NO significa una cancelación.
        return AulaMergeResult(tasks.values.toList(), added, changed, cancelled)
    }
}
