package com.tareia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest

/** Opt-in. El punto de control real permanece cifrado en el teléfono, nunca en resultados. */
@RunWith(AndroidJUnit4::class)
class AccountUpgradeDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val pref = "audit_account_upgrade_checkpoint"
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun groups(snapshot: AppSnapshot) = mapOf("tasks" to snapshot.tasks.map { it.id }, "courses" to snapshot.courses.map { it.id },
        "notes" to snapshot.notes.map { it.id }, "sessions" to snapshot.sessions.map { it.id }, "schedule" to snapshot.schedule.map { it.id }, "trash" to snapshot.trash.map { it.id })

    // Solo API existente en 1.1: se ejecuta antes de instalar el APK 1.2.
    @Test fun captureBeforeUpgrade() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("accountPhase") == "before")
        assumeTrue(context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode == 2L)
        val snapshot = AppStore.load(context)
        assertTrue("Debe existir el perfil anterior para comprobar su conservación.", snapshot.profile.email.isNotBlank())
        val json = JSONObject().put("owner", snapshot.profile.email)
        groups(snapshot).forEach { (name, ids) -> json.put(name, JSONArray(ids.map(::hash))) }
        SecureTokenStore.writeProtected(context, pref, "before", json.toString())
        assertTrue(context.getSharedPreferences(pref, 0).edit().commit())
        assertTrue(SecureTokenStore.readProtected(context, pref, "before").isNotBlank())
    }
    @Test fun capturePreservedLegacyBackup() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("accountPhase") == "backup")
        val original = AppStore.load(AccountStorage.bound(context, ""))
        assertTrue(original.profile.email.isNotBlank())
        val json = JSONObject().put("owner", original.profile.email)
        groups(original).forEach { (name, ids) -> json.put(name, JSONArray(ids.map(::hash))) }
        SecureTokenStore.writeProtected(context, pref, "before", json.toString())
        assertTrue(context.getSharedPreferences(pref, 0).edit().commit())
        assertTrue(SecureTokenStore.readProtected(context, pref, "before").isNotBlank())
    }
    @Test fun verifyOriginalDataSurvivedMigration() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("accountPhase") == "after")
        val baseline = JSONObject(SecureTokenStore.readProtected(context, pref, "before"))
        AccountStorage.migrateLegacy(context)
        checkGroups(baseline, AppStore.load(AccountStorage.bound(context, baseline.getString("owner"))))
    }
    @Test fun verifySecondGoogleAccountHasOwnSpace() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("accountPhase") == "second")
        val baseline = JSONObject(SecureTokenStore.readProtected(context, pref, "before"))
        val user = restoredUser()
        assertNotNull("Selecciona manualmente otra cuenta de Google antes de esta prueba.", user)
        assertFalse("Se debe elegir una cuenta diferente a la original.", user!!.email.equals(baseline.getString("owner"), true))
        AccountStorage.prepareGoogle(context, user)
        val snapshot = AppStore.load(context)
        assertTrue(snapshot.profile.email.equals(user.email, true))
        val oldIds = baseline.getJSONArray("tasks").let { array -> (0 until array.length()).map { array.getString(it) }.toSet() }
        assertTrue("La segunda cuenta no debe mostrar actividades del perfil original.", snapshot.tasks.none { hash(it.id) in oldIds })
        assertNull("La segunda cuenta no hereda la suscripción del aula de la primera.", AulaSubscriptionStore.load(context))
        checkGroups(baseline, AppStore.load(AccountStorage.bound(context, baseline.getString("owner"))))
    }
    @Test fun verifyReturningToOriginalGoogleAccountRestoresData() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("accountPhase") == "return")
        val baseline = JSONObject(SecureTokenStore.readProtected(context, pref, "before"))
        val user = restoredUser()
        assertNotNull(user)
        assertTrue("Selecciona la cuenta original para verificar sus datos.", user!!.email.equals(baseline.getString("owner"), true))
        AccountStorage.prepareGoogle(context, user)
        checkGroups(baseline, AppStore.load(context))
    }
    private fun restoredUser(): com.google.firebase.auth.FirebaseUser? {
        val auth = FirebaseAuth.getInstance()
        val ready = java.util.concurrent.CountDownLatch(1)
        val listener = FirebaseAuth.AuthStateListener { if (it.currentUser != null) ready.countDown() }
        auth.addAuthStateListener(listener)
        try { ready.await(15, java.util.concurrent.TimeUnit.SECONDS) } finally { auth.removeAuthStateListener(listener) }
        return auth.currentUser
    }
    private fun checkGroups(baseline: JSONObject, snapshot: AppSnapshot) {
        assertTrue("El perfil debe pertenecer al correo original.", snapshot.profile.email.equals(baseline.getString("owner"), true))
        groups(snapshot).forEach { (name, ids) ->
            val present = ids.map(::hash).toSet(); val expected = baseline.getJSONArray(name)
            assertTrue("Deben conservarse los elementos anteriores de $name.", (0 until expected.length()).all { expected.getString(it) in present })
        }
    }
}
