package com.tareia.app.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.auth.FirebaseUser
import com.tareia.app.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Repositorio principal de datos académicos cifrados por cuenta (Repository Pattern).
 * La interfaz no expone android.content.Context, permitiendo probar el dominio en JVM pura.
 */
interface AcademicRepository {
    fun load(): AppSnapshot
    fun save(snapshot: AppSnapshot)
    fun update(transform: (AppSnapshot) -> AppSnapshot): AppSnapshot
    fun applyLocalChanges(base: AppSnapshot, edited: AppSnapshot): AppSnapshot
    fun flush(): Boolean
    fun observeSnapshot(): Flow<AppSnapshot>
}

internal class DefaultAcademicRepository(private val scopedContext: Context) : AcademicRepository {
    override fun load(): AppSnapshot = AppStore.load(scopedContext)

    override fun save(snapshot: AppSnapshot) = AppStore.save(scopedContext, snapshot)

    override fun update(transform: (AppSnapshot) -> AppSnapshot): AppSnapshot =
        AppStore.update(scopedContext, transform)

    override fun applyLocalChanges(base: AppSnapshot, edited: AppSnapshot): AppSnapshot =
        AppStore.applyLocalChanges(scopedContext, base, edited)

    override fun flush(): Boolean = AppStore.flush(scopedContext)

    override fun observeSnapshot(): Flow<AppSnapshot> = callbackFlow {
        val prefs = AccountStorage.context(scopedContext).getSharedPreferences("tareia_local_data", Context.MODE_PRIVATE)
        trySend(load())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            trySend(load())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
}

/**
 * Puerta de enlace para el aislamiento por cuenta y catálogo de perfiles locales.
 */
internal interface SessionStorageGateway {
    fun activeOwner(context: Context): String
    fun ownerOf(context: Context): String
    fun boundContext(context: Context, owner: String): Context
    fun isCurrent(context: Context): Boolean
    fun notificationsAllowed(context: Context): Boolean
    fun prepareGoogle(context: Context, user: FirebaseUser): String
    fun prepareSignedOut(context: Context): String
    fun openPin(context: Context)
    fun close(context: Context)
    fun listProfiles(context: Context): List<LocalProfileEntry>
    fun createLocalProfile(context: Context, profile: UserProfile): String
    fun unlockProfile(context: Context, owner: String, pin: String): Boolean
    fun registerProfile(context: Context, owner: String, profile: UserProfile)
    fun metaPreferences(context: Context): SharedPreferences
}

internal class DefaultSessionStorageGateway : SessionStorageGateway {
    override fun activeOwner(context: Context): String = AccountStorage.active(context)
    override fun ownerOf(context: Context): String = AccountStorage.owner(context)
    override fun boundContext(context: Context, owner: String): Context = AccountStorage.bound(context, owner)
    override fun isCurrent(context: Context): Boolean = AccountStorage.isCurrent(context)
    override fun notificationsAllowed(context: Context): Boolean = AccountStorage.notificationsAllowed(context)
    override fun prepareGoogle(context: Context, user: FirebaseUser): String = AccountStorage.prepareGoogle(context, user)
    override fun prepareSignedOut(context: Context): String = AccountStorage.prepareSignedOut(context)
    override fun openPin(context: Context) = AccountStorage.openPin(context)
    override fun close(context: Context) = AccountStorage.close(context)
    override fun listProfiles(context: Context): List<LocalProfileEntry> = LocalProfileCatalog.list(context)
    override fun createLocalProfile(context: Context, profile: UserProfile): String = LocalProfileCatalog.create(context, profile)
    override fun unlockProfile(context: Context, owner: String, pin: String): Boolean = LocalProfileCatalog.unlock(context, owner, pin)
    override fun registerProfile(context: Context, owner: String, profile: UserProfile) = LocalProfileCatalog.register(context, owner, profile)
    override fun metaPreferences(context: Context): SharedPreferences = AccountStorage.preferences(context)
}
