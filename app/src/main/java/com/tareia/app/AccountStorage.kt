package com.tareia.app

import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import java.security.MessageDigest
import java.util.Locale

internal fun canonicalAccount(email: String) = email.trim().lowercase(Locale.ROOT)
internal fun accountKey(email: String): String = if (email.isBlank()) "" else MessageDigest.getInstance("SHA-256")
    .digest(canonicalAccount(email).toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }

/** Solo nuestros archivos: Firebase y las preferencias del sistema mantienen su propia identidad. */
internal object AccountStorage {
    const val META = "tareia_accounts_v1"
    val files = setOf("tareia_local_data", "tareia_moodle", "tareia_ai", "tareia_import_workspace",
        "tareia_aula_subscription", "tareia_aula_alerts", "tareia_course_import")
    private class Bound(val original: Context, val email: String) : ContextWrapper(original) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = original.getSharedPreferences(
            if (email.isNotBlank() && name in files) "account_${accountKey(email)}_$name" else name, mode)
    }
    private fun binding(context: Context): Bound? {
        var candidate = context
        repeat(20) {
            if (candidate is Bound) return candidate
            val wrapper = candidate as? ContextWrapper ?: return null
            if (wrapper.baseContext === candidate) return null
            candidate = wrapper.baseContext
        }
        return null
    }
    private fun base(context: Context): Context = binding(context)?.original ?: context
    fun bound(context: Context, email: String): Context = Bound(base(context), canonicalAccount(email))
    private fun legacy(context: Context) = bound(context, "")
    fun active(context: Context): String = SecureTokenStore.readProtected(legacy(context), META, "active_email")
    fun owner(context: Context): String = binding(context)?.email ?: active(context)
    fun context(context: Context): Context = binding(context) ?: bound(context, active(context))
    fun preferences(context: Context) = base(context).getSharedPreferences(META, Context.MODE_PRIVATE)
    fun isCurrent(context: Context) = owner(context) == active(context)
    fun notificationsAllowed(context: Context): Boolean {
        val owner = owner(context)
        if (!isCurrent(context)) return false
        if (owner.isBlank()) return true // Archivos anteriores sin migrar / contextos de pruebas aislados.
        return when (preferences(context).getString("session", "closed")) {
            "pin" -> true
            "google" -> runCatching { canonicalAccount(FirebaseAuth.getInstance().currentUser?.email.orEmpty()) == owner }.getOrDefault(false)
            else -> false
        }
    }
    @Synchronized fun notifyIfCurrent(context: Context, post: () -> Boolean): Boolean =
        if (notificationsAllowed(context)) post() else false

    @Synchronized fun prepareGoogle(context: Context, user: FirebaseUser): String {
        val actual = FirebaseAuth.getInstance().currentUser ?: throw IllegalArgumentException("La sesión de Google cambió.")
        require(actual.uid == user.uid && !user.email.isNullOrBlank() && canonicalAccount(actual.email.orEmpty()) == canonicalAccount(user.email.orEmpty())) {
            "La cuenta cambió mientras se preparaban sus datos."
        }
        return prepare(context, user.email, user.displayName)
    }
    @Synchronized fun prepareSignedOut(context: Context): String {
        require(FirebaseAuth.getInstance().currentUser == null) { "La sesión cambió. Vuelve a abrir tu cuenta." }
        return prepare(context, null)
    }
    fun background(context: Context): Context? {
        runCatching { com.google.firebase.FirebaseApp.initializeApp(context.applicationContext) }
        val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
        // Un receptor puede arrancar antes de que Firebase restaure el usuario.
        // No interpretar ese null transitorio como una orden de cerrar la sesión.
        val email = if (preferences(context).getString("session", "closed") == "pin") active(context)
            else if (user != null) prepareGoogle(context, user) else active(context)
        if (email.isBlank()) return null
        return bound(context, email).takeIf(::notificationsAllowed)
    }

    /** Se conserva el original como respaldo. Copiar el cifrado no cambia el AAD lógico. */
    @Synchronized fun migrateLegacy(context: Context) {
        val meta = preferences(context)
        if (meta.getBoolean("legacy_migrated", false)) return
        val original = legacy(context)
        val email = canonicalAccount(AppStore.load(original).profile.email)
        if (email.isBlank()) return
        val destination = bound(context, email)
        val pending = meta.getString("migration_pending", "")
        val targetEmpty = destination.getSharedPreferences("tareia_local_data", 0).all.isEmpty()
        if (targetEmpty || pending == accountKey(email)) {
            check(meta.edit().putString("migration_pending", accountKey(email)).commit()) { "No se pudo preparar la migración de datos." }
            files.forEach { name ->
                val entries = original.getSharedPreferences(name, 0).all
                val editor = destination.getSharedPreferences(name, 0).edit().clear()
                entries.forEach { (key, value) -> when (value) {
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                } }
                check(editor.commit()) { "No se pudieron copiar los datos. El respaldo original se conserva." }
            }
        }
        check(meta.edit().putBoolean("legacy_migrated", true).remove("migration_pending").commit()) { "No se pudo finalizar la migración." }
        if (active(context).isBlank()) SecureTokenStore.writeProtected(original, META, "active_email", email)
    }

    /** Recibe una identidad que ya verificó Firebase, nunca el correo escrito en un formulario. */
    @Synchronized fun prepare(context: Context, googleEmail: String?, displayName: String? = null, manageRuntime: Boolean = true): String {
        migrateLegacy(context)
        val previous = active(context)
        val email = googleEmail?.let(::canonicalAccount)?.takeIf { it.isNotBlank() } ?: previous
        if (manageRuntime && previous != email && previous.isNotBlank()) {
            stopReminders(bound(context, previous))
            AulaCalendarJobs.cancel(context)
        }
        if (email.isNotBlank()) {
            val scoped = bound(context, email)
            if (!googleEmail.isNullOrBlank()) {
                AppStore.update(scoped) { snapshot ->
                    require(snapshot.profile.email.isBlank() || canonicalAccount(snapshot.profile.email) == email) {
                        "No se pudo abrir el espacio de esta cuenta de forma segura."
                    }
                    snapshot.copy(profile = snapshot.profile.copy(email = email,
                        name = snapshot.profile.name.ifBlank { displayName?.takeIf { it.isNotBlank() } ?: "Estudiante" }))
                }
                SecureTokenStore.writeProtected(legacy(context), META, "active_email", email)
                check(preferences(context).edit().putString("session", "google").commit()) { "No se pudo abrir la sesión local." }
            } else if (preferences(context).getString("session", "closed") == "google") {
                close(context, manageRuntime)
            }
        }
        LocalProfileCatalog.recoverLegacy(context)
        if (email.isNotBlank()) LocalProfileCatalog.register(context, email, AppStore.load(bound(context, email)).profile)
        WidgetUpdater.request(context)
        return email
    }
    @Synchronized fun openPin(context: Context, manageRuntime: Boolean = true) {
        val profile = AppStore.load(context).profile
        val email = owner(context).ifBlank { canonicalAccount(profile.email) }
        require(email.isNotBlank() && profile.configured) { "El perfil local no tiene un PIN configurado." }
        if (manageRuntime && active(context).isNotBlank() && active(context) != email) close(context)
        migrateLegacy(context)
        SecureTokenStore.writeProtected(legacy(context), META, "active_email", email)
        check(preferences(context).edit().putString("session", "pin").commit()) { "No se pudo abrir el perfil local." }
        LocalProfileCatalog.register(context, email, profile)
        WidgetUpdater.request(context)
    }
    @Synchronized fun close(context: Context, manageRuntime: Boolean = true) {
        val email = active(context)
        if (email.isNotBlank()) runCatching { AppStore.flush(bound(context, email)) }
        check(preferences(context).edit().putString("session", "closed").commit()) { "No se pudo cerrar la sesión local." }
        if (manageRuntime) {
            if (email.isNotBlank()) stopReminders(bound(context, email))
            AulaCalendarJobs.cancel(context)
        }
        WidgetUpdater.request(context)
    }
    private fun stopReminders(context: Context) {
        AppStore.load(context).tasks.forEach { ReminderScheduler.cancel(context, it.id) }
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancelAll()
    }
}
