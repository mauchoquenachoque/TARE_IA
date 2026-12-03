package com.tareia.app

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object AppStore {
    private const val PREF = "tareia_local_data"
    private const val KEY = "snapshot_v2"
    private const val BACKUP_KEY = "snapshot_v2_backup"

    @Synchronized fun load(context: Context): AppSnapshot {
        val primary = parseSnapshot(SecureTokenStore.readProtectedResult(context, PREF, KEY))
        if (primary != null) return primary
        val backup = parseSnapshot(SecureTokenStore.readProtectedResult(context, PREF, BACKUP_KEY))
        return backup ?: AppSnapshot()
    }

    private fun parseSnapshot(result: Result<String>): AppSnapshot? {
        val raw = result.getOrNull() ?: return null
        if (raw.isBlank()) return AppSnapshot()
        return runCatching {
            val root = JSONObject(raw)
            AppSnapshot(
                profile = root.optJSONObject("profile")?.toProfile() ?: UserProfile(),
                tasks = root.optJSONArray("tasks").toListOf { it.toTask() },
                courses = root.optJSONArray("courses").toListOf { it.toCourse() },
                schedule = root.optJSONArray("schedule").toListOf { it.toBlock() },
                sessions = root.optJSONArray("sessions").toListOf { it.toSession() },
                notes = root.optJSONArray("notes").toListOf { it.toNote() },
                folders = root.optJSONArray("folders").toStringList().ifEmpty { listOf("Sin clasificar") },
                trash = root.optJSONArray("trash").toListOf { it.toTrash() },
                selectedCalendarId = root.optLong("selectedCalendarId", -1L).takeIf { it >= 0 },
                aulaCourseMappings = root.optJSONArray("aulaCourseMappings").toListOf { AulaCourseMapping(it.optString("feedId"), it.optString("remoteKey"), it.optString("courseId")) },
                materialFolders = root.optJSONArray("materialFolders").toListOf { MaterialFolder(it.getString("id"), it.optString("name"), it.optString("courseId"), it.optString("taskId")) }
            )
        }.getOrNull()
    }

    @Synchronized fun save(context: Context, snapshot: AppSnapshot) {
        val scoped = AccountStorage.context(context)
        val owner = AccountStorage.owner(scoped)
        require(owner.isBlank() || owner.startsWith("local:") || snapshot.profile.email.isBlank() || canonicalAccount(snapshot.profile.email) == owner) {
            "El perfil no corresponde al espacio de esta cuenta."
        }
        val root = JSONObject().apply {
            put("profile", snapshot.profile.toJson())
            put("tasks", JSONArray().apply { snapshot.tasks.forEach { put(it.toJson()) } })
            put("courses", JSONArray().apply { snapshot.courses.forEach { put(it.toJson()) } })
            put("schedule", JSONArray().apply { snapshot.schedule.forEach { put(it.toJson()) } })
            put("sessions", JSONArray().apply { snapshot.sessions.forEach { put(it.toJson()) } })
            put("notes", JSONArray().apply { snapshot.notes.forEach { put(it.toJson()) } })
            put("folders", JSONArray(snapshot.folders))
            put("trash", JSONArray().apply { snapshot.trash.forEach { put(it.toJson()) } })
            put("selectedCalendarId", snapshot.selectedCalendarId ?: -1L)
            put("aulaCourseMappings", JSONArray().apply { snapshot.aulaCourseMappings.forEach { put(JSONObject().put("feedId", it.feedId).put("remoteKey", it.remoteKey).put("courseId", it.courseId)) } })
            put("materialFolders", JSONArray().apply { snapshot.materialFolders.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("courseId", it.courseId).put("taskId", it.taskId)) } })
        }
        val payload = root.toString()
        SecureTokenStore.writeProtected(scoped, PREF, KEY, payload)
        SecureTokenStore.writeProtected(scoped, PREF, BACKUP_KEY, payload)
        WidgetUpdater.request(scoped)
    }

    @Synchronized fun update(context: Context, transform: (AppSnapshot) -> AppSnapshot): AppSnapshot {
        val scoped = AccountStorage.context(context)
        val primaryResult = SecureTokenStore.readProtectedResult(scoped, PREF, KEY)
        val current = parseSnapshot(primaryResult)
            ?: parseSnapshot(SecureTokenStore.readProtectedResult(scoped, PREF, BACKUP_KEY))
            ?: throw IllegalStateException("No se pudieron leer los datos guardados de esta cuenta sin riesgo de sobrescritura.")
        val next = transform(current)
        save(scoped, next)
        return next
    }
    @Synchronized fun flush(context: Context): Boolean = AccountStorage.context(context).getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().commit()

    /** Una edición en pantalla no puede sobrescribir cambios del calendario recibidos en segundo plano. */
    @Synchronized fun applyLocalChanges(context: Context, base: AppSnapshot, edited: AppSnapshot): AppSnapshot = update(context) { live ->
        live.copy(
            profile = if (base.profile != edited.profile) edited.profile else live.profile,
            tasks = mergeTaskEdits(base.tasks, edited.tasks, live.tasks),
            courses = if (base.courses != edited.courses) edited.courses else live.courses,
            schedule = if (base.schedule != edited.schedule) edited.schedule else live.schedule,
            sessions = if (base.sessions != edited.sessions) edited.sessions else live.sessions,
            notes = if (base.notes != edited.notes) edited.notes else live.notes,
            folders = if (base.folders != edited.folders) edited.folders else live.folders,
            materialFolders = if (base.materialFolders != edited.materialFolders) edited.materialFolders else live.materialFolders,
            trash = if (base.trash != edited.trash) edited.trash else live.trash,
            selectedCalendarId = if (base.selectedCalendarId != edited.selectedCalendarId) edited.selectedCalendarId else live.selectedCalendarId
        )
    }

    fun encodeTask(item: TaskItem) = item.toJson().toString()
    fun decodeTask(value: String) = JSONObject(value).toTask()
    fun encodeCourse(item: CourseItem) = item.toJson().toString()
    fun decodeCourse(value: String) = JSONObject(value).toCourse()
    fun encodeNote(item: AcademicNote) = item.toJson().toString()
    fun decodeNote(value: String) = JSONObject(value).toNote()

    private fun TaskItem.toJson() = JSONObject().apply {
        put("id", id); put("title", title); put("course", course); put("dueDate", dueDate); put("status", status)
        put("source", source); put("externalId", externalId); put("description", description)
        put("calendarEventId", calendarEventId ?: -1L); put("reminderEnabled", reminderEnabled)
        put("googleEventId", googleEventId); put("googleCalendarAccount", googleCalendarAccount)
        put("dueAtMillis", dueAtMillis ?: -1L); put("dueHasTime", dueHasTime); put("aulaFeedId", aulaFeedId)
        put("aulaRemoteDueAtMillis", aulaRemoteDueAtMillis ?: -1L); put("aulaRemoteCancelled", aulaRemoteCancelled)
        put("aulaChangeRevision", aulaChangeRevision)
        put("aulaCourseCategories", JSONArray(aulaCourseCategories)); put("aulaCourseAssignment", aulaCourseAssignment); put("aulaCourseId", aulaCourseId)
        put("materialFolderId", materialFolderId); put("sourceNoteId", sourceNoteId); put("importBatchId", importBatchId)
    }
    private fun JSONObject.toTask() = TaskItem(
        id = optString("id"), title = optString("title"), course = optString("course"), dueDate = optString("dueDate"),
        status = optString("status", "Pendiente"), source = optString("source", "TARE-IA"), externalId = optString("externalId"),
        description = optString("description"), calendarEventId = optLong("calendarEventId", -1L).takeIf { it >= 0 },
        reminderEnabled = optBoolean("reminderEnabled", true),
        googleEventId = optString("googleEventId"), googleCalendarAccount = optString("googleCalendarAccount"),
        dueAtMillis = optLong("dueAtMillis", -1L).takeIf { it >= 0 }, dueHasTime = optBoolean("dueHasTime", false), aulaFeedId = optString("aulaFeedId"),
        aulaRemoteDueAtMillis = optLong("aulaRemoteDueAtMillis", -1L).takeIf { it >= 0 },
        aulaRemoteCancelled = optBoolean("aulaRemoteCancelled", false), aulaChangeRevision = optLong("aulaChangeRevision", 0),
        aulaCourseCategories = optJSONArray("aulaCourseCategories").toStringList(), aulaCourseAssignment = optString("aulaCourseAssignment"), aulaCourseId = optString("aulaCourseId"),
        materialFolderId = optString("materialFolderId"), sourceNoteId = optString("sourceNoteId"), importBatchId = optString("importBatchId")
    )
    private fun CourseItem.toJson() = JSONObject().apply {
        put("id", id); put("name", name); put("abbreviation", abbreviation); put("priority", priority); put("difficulty", difficulty)
    }
    private fun JSONObject.toCourse() = CourseItem(optString("id"), optString("name"), optString("abbreviation"), optInt("priority", 3), optInt("difficulty", 3))
    private fun StudyBlock.toJson() = JSONObject().apply {
        put("id", id); put("dayOfWeek", dayOfWeek); put("startMinute", startMinute); put("endMinute", endMinute); put("label", label)
    }
    private fun JSONObject.toBlock() = StudyBlock(optString("id"), optInt("dayOfWeek"), optInt("startMinute"), optInt("endMinute"), optString("label", "Disponible"))
    private fun StudySession.toJson() = JSONObject().apply {
        put("id", id); put("taskId", taskId); put("title", title); put("date", date); put("startMinute", startMinute); put("durationMinutes", durationMinutes)
    }
    private fun JSONObject.toSession() = StudySession(optString("id"), optString("taskId"), optString("title"), optString("date"), optInt("startMinute"), optInt("durationMinutes", 60))
    private fun AcademicNote.toJson() = JSONObject().apply {
        put("id", id); put("title", title); put("content", content); put("courseId", courseId); put("folder", folder); put("source", source)
        put("folderId", folderId); put("linkedTaskIds", JSONArray(linkedTaskIds)); put("importBatchId", importBatchId)
    }
    private fun JSONObject.toNote() = AcademicNote(optString("id"), optString("title"), optString("content"), optString("courseId"), optString("folder", "Sin clasificar"), optString("source", "Nota"), optString("folderId"), optJSONArray("linkedTaskIds").toStringList(), optString("importBatchId"))
    private fun TrashEntry.toJson() = JSONObject().apply {
        put("id", id); put("type", type); put("label", label); put("payload", payload); put("deletedAt", deletedAt)
    }
    private fun JSONObject.toTrash() = TrashEntry(optString("id"), optString("type"), optString("label"), optString("payload"), optLong("deletedAt", System.currentTimeMillis()))
    private fun UserProfile.toJson() = JSONObject().apply {
        put("name", name); put("email", email); put("studentCode", studentCode); put("semester", semester)
        put("pinSalt", pinSalt); put("pinHash", pinHash); put("configured", configured)
    }
    private fun JSONObject.toProfile() = UserProfile(optString("name"), optString("email"), optString("studentCode"), optString("semester"), optString("pinSalt"), optString("pinHash"), optBoolean("configured"))
    private fun JSONArray?.toStringList(): List<String> = this?.let { array -> (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
    private inline fun <T> JSONArray?.toListOf(parse: (JSONObject) -> T): List<T> = this?.let { array -> (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(parse) } }.orEmpty()
}

object LocalAuth {
    fun withPin(profile: UserProfile, pin: String): UserProfile {
        require(pin.length >= 6) { "El PIN debe tener al menos 6 caracteres." }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return profile.copy(pinSalt = Base64.encodeToString(salt, Base64.NO_WRAP), pinHash = derive(pin, salt), configured = true)
    }
    fun create(name: String, email: String, studentCode: String, semester: String, pin: String): UserProfile {
        require(name.isNotBlank() && email.contains("@") && pin.length >= 6) { "Completa nombre, correo y PIN de al menos 6 caracteres." }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return UserProfile(
            name = name.trim(), email = email.trim(), studentCode = studentCode.trim(), semester = semester.trim(),
            pinSalt = Base64.encodeToString(salt, Base64.NO_WRAP),
            pinHash = derive(pin, salt), configured = true
        )
    }

    fun verify(profile: UserProfile, pin: String): Boolean {
        if (!profile.configured || pin.isBlank()) return false
        val salt = runCatching { Base64.decode(profile.pinSalt, Base64.NO_WRAP) }.getOrNull() ?: return false
        val actual = runCatching { derive(pin, salt) }.getOrNull() ?: return false
        return MessageDigest.isEqual(actual.toByteArray(), profile.pinHash.toByteArray())
    }

    private fun derive(pin: String, salt: ByteArray): String {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
}
