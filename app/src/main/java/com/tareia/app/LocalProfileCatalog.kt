package com.tareia.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class LocalProfileEntry(val owner: String, val name: String, val email: String, val pinEnabled: Boolean)

/** Solo metadatos del selector. El PIN y los datos académicos permanecen en su espacio cifrado. */
internal object LocalProfileCatalog {
    private fun raw(context: Context) = AccountStorage.bound(context, "")
    @Synchronized fun list(context: Context): List<LocalProfileEntry> = runCatching {
        val array = JSONArray(SecureTokenStore.readProtected(raw(context), AccountStorage.META, "profiles").ifBlank { "[]" })
        (0 until array.length()).map { array.getJSONObject(it).let { obj ->
            LocalProfileEntry(obj.getString("owner"), obj.optString("name"), obj.optString("email"), obj.optBoolean("pin"))
        } }
    }.getOrDefault(emptyList())
    @Synchronized fun register(context: Context, owner: String, profile: UserProfile) {
        if (owner.isBlank() || profile.email.isBlank()) return
        val entries = list(context).filterNot { it.owner == owner } + LocalProfileEntry(owner, profile.name, profile.email, profile.configured)
        val array = JSONArray().apply { entries.forEach { put(JSONObject().put("owner", it.owner).put("name", it.name).put("email", it.email).put("pin", it.pinEnabled)) } }
        SecureTokenStore.writeProtected(raw(context), AccountStorage.META, "profiles", array.toString())
        check(AccountStorage.preferences(context).edit().commit()) { "No se pudo guardar el selector de perfiles." }
    }
    fun recoverLegacy(context: Context) {
        val owner = canonicalAccount(AppStore.load(raw(context)).profile.email)
        if (owner.isBlank() || list(context).any { it.owner == owner }) return
        val saved = AppStore.load(AccountStorage.bound(context, owner)).profile
        if (canonicalAccount(saved.email) == owner) register(context, owner, saved)
    }
    fun create(context: Context, profile: UserProfile): String {
        require(profile.configured) { "Configura el PIN del perfil local." }
        val owner = "local:${UUID.randomUUID()}"
        AppStore.save(AccountStorage.bound(context, owner), AppSnapshot(profile = profile))
        check(AppStore.flush(AccountStorage.bound(context, owner))) { "No se pudo guardar el perfil local." }
        register(context, owner, profile)
        return owner
    }
    fun unlock(context: Context, owner: String, pin: String, manageRuntime: Boolean = true): Boolean {
        if (list(context).none { it.owner == owner && it.pinEnabled }) return false
        val scoped = AccountStorage.bound(context, owner)
        if (!LocalAuth.verify(AppStore.load(scoped).profile, pin)) return false
        AccountStorage.openPin(scoped, manageRuntime)
        return true
    }
}
