package com.tareia.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

internal fun courseKey(value: String): String = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

/** Extracción local orientativa: el documento nunca autoriza por sí solo un alta. */
internal object CourseExtractor {
    // Las barras finales pueden ser I/II/III mal leídos por OCR: conservarlas para revisión.
    private val columns = Regex("(?:[\\t;,]|\\|(?!\\|*\\s*$))(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)")
    private val headers = setOf("curso", "cursos", "asignatura", "asignaturas", "nombre del curso", "nombre de asignatura",
        "codigo", "creditos", "horas", "seccion", "docente", "profesor", "horario", "total", "ciclo", "semestre",
        "lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo")
    fun extract(text: String, existing: List<CourseItem>): List<String> = text.take(120_000).lineSequence()
        .flatMap { it.split(columns).asSequence() }
        .map { raw -> raw.trim().trim('"').replace(Regex("^[•*·\\-]+\\s*"), "")
            .replace(Regex("^\\d{1,3}[.)]\\s*"), "")
            .replace(Regex("(?i)^(curso|asignatura)\\s*:\\s*"), "")
            .replace(Regex("^[A-Z]{1,6}[- ]?\\d{2,6}\\s+"), "")
            .replace(Regex("\\s+\\d+(?:[.,]\\d+)?(?:\\s+\\d+(?:[.,]\\d+)?)+\\s*$"), "")
            .replace(Regex("\\s+"), " ").trim() }
        .filter { name ->
            val key = courseKey(name)
            name.length in 2..120 && name.count(Char::isLetter) >= 2 && key.trimEnd('|', ' ') !in headers &&
                !Regex("(?i)\\b(universidad|facultad|escuela profesional|reporte|matricula|estudiante|alumno|pagina|creditos|docente|profesor|correo)\\b").containsMatchIn(key) &&
                !Regex("^(ciclo|semestre|periodo|total|codigo|seccion)\\b").containsMatchIn(key) &&
                !name.matches(Regex("[A-Za-z]{1,6}[- ]?\\d{2,6}")) &&
                !name.contains('@') && !name.contains("http", true) && !Regex("\\d{1,2}:\\d{2}").containsMatchIn(name) &&
                name.split(' ').size <= 15 && existing.none { courseKey(it.name) == key }
        }.distinctBy(::courseKey).take(50).toList()

    fun abbreviation(name: String, existing: List<CourseItem>): String {
        val words = courseKey(name).split(' ').filter { it.isNotBlank() && it !in setOf("de", "del", "la", "el", "y", "a", "en", "los", "las") }
        val base = (if (words.size > 1) words.joinToString("") { it.take(1) } else words.firstOrNull().orEmpty().take(4))
            .filter(Char::isLetterOrDigit).take(8).uppercase(Locale.ROOT).ifBlank { "CUR" }
        var code = base; var suffix = 2
        while (existing.any { it.abbreviation.equals(code, true) }) code = "$base${suffix++}"
        return code
    }
    fun validation(course: CourseItem, existing: List<CourseItem>): String? = when {
        course.name.trim().length !in 2..120 -> "Escribe un nombre de entre 2 y 120 caracteres."
        !course.abbreviation.trim().matches(Regex("[\\p{L}\\p{N}-]{1,12}")) -> "Usa una abreviatura de 1 a 12 letras, números o guiones."
        course.priority !in 1..5 || course.difficulty !in 1..5 -> "Elige prioridad y dificultad entre 1 y 5."
        existing.any { it.id != course.id && courseKey(it.name) == courseKey(course.name) } -> "Ya existe un curso con ese nombre."
        existing.any { it.id != course.id && it.abbreviation.equals(course.abbreviation.trim(), true) } -> "Esa abreviatura ya está asignada a otro curso."
        else -> null
    }
}

internal data class CourseImportState(val text: String = "", val candidates: List<String> = emptyList(), val index: Int = 0,
    val created: Int = 0, val skipped: Int = 0, val reviewing: Boolean = false, val message: String = "",
    val batchId: String = java.util.UUID.randomUUID().toString(), val draft: CourseItem? = null)

internal object CourseImportStore {
    private const val PREF = "tareia_course_import"
    fun load(context: Context, owner: String): CourseImportState = runCatching {
        val json = JSONObject(SecureTokenStore.readProtected(context, PREF, "draft"))
        if (!json.optString("owner").equals(owner.trim(), true)) return@runCatching CourseImportState()
        val array = json.optJSONArray("names") ?: JSONArray()
        val names = (0 until array.length()).map { array.optString(it).take(120) }.take(50)
        CourseImportState(json.optString("text").take(120_000), names, json.optInt("index").coerceIn(0, names.size),
            json.optInt("created"), json.optInt("skipped"), json.optBoolean("reviewing"), json.optString("message"), json.optString("batchId", java.util.UUID.randomUUID().toString()),
            json.optString("draft").takeIf { it.isNotBlank() }?.let { runCatching { AppStore.decodeCourse(it) }.getOrNull() })
    }.getOrDefault(CourseImportState())
    fun save(context: Context, owner: String, state: CourseImportState) {
        val json = JSONObject().put("owner", owner.trim()).put("text", state.text.take(120_000))
            .put("names", JSONArray(state.candidates.take(50))).put("index", state.index)
            .put("created", state.created).put("skipped", state.skipped).put("reviewing", state.reviewing).put("message", state.message).put("batchId", state.batchId)
            .put("draft", state.draft?.let(AppStore::encodeCourse).orEmpty())
        SecureTokenStore.writeProtected(context, PREF, "draft", json.toString())
    }
}
