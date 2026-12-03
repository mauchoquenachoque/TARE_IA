package com.tareia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Estas excepciones Firebase usan TextUtils: requieren el runtime Android real. */
@RunWith(AndroidJUnit4::class)
class GoogleSignInDeviceTest {
    @Test fun networkFailureHasActionableMessage() {
        val message = googleSignInMessage(FirebaseNetworkException("private detail"))
        assertTrue(message.contains("Internet"))
        assertFalse(message.contains("private detail"))
    }
    @Test fun disabledProviderExplainsAppAuthorizationFailure() {
        val message = googleSignInMessage(FirebaseAuthException("ERROR_OPERATION_NOT_ALLOWED", "private detail"))
        assertTrue(message.contains("autorizar"))
        assertFalse(message.contains("private detail"))
    }

    @Test fun firebaseConfigurationUsesOwnedProject() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        FirebaseApp.initializeApp(context)
        assertEquals("tare-ia", FirebaseApp.getInstance().options.projectId)
        assertTrue(context.getString(R.string.default_web_client_id).endsWith(".apps.googleusercontent.com"))
    }

    /** Ejecutar expresamente DESPUÉS del acceso manual y de cerrar el proceso de la app.
     * No inicia sesión, no cambia cuentas y no borra datos. No certifica Calendar.
     */
    @Test fun verifyRestoredGoogleSessionAfterManualSignIn() = runBlocking {
        assumeTrue("Prueba real opcional: requiere -e googleLive true y acceso Google manual previo.",
            InstrumentationRegistry.getArguments().getString("googleLive") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        FirebaseApp.initializeApp(context)
        val auth = FirebaseAuth.getInstance()
        val ready = java.util.concurrent.CountDownLatch(1)
        val listener = FirebaseAuth.AuthStateListener { if (it.currentUser != null) ready.countDown() }
        auth.addAuthStateListener(listener)
        try { ready.await(15, java.util.concurrent.TimeUnit.SECONDS) }
        finally { auth.removeAuthStateListener(listener) }
        val user = auth.currentUser
        assertNotNull("Requiere completar el acceso Google manual antes de esta prueba.", user)
        assertTrue("La cuenta restaurada no corresponde al perfil local.",
            googleAccountMatchesProfile(AppStore.load(context).profile.email, user!!.email))
        val refreshed = withTimeout(30000) {
            suspendCancellableCoroutine<Boolean> { continuation ->
                user.getIdToken(true).addOnCompleteListener { task ->
                    if (continuation.isActive) continuation.resume(task.isSuccessful && !task.result?.token.isNullOrBlank())
                }
            }
        }
        assertTrue("Firebase no pudo renovar la sesión de Google.", refreshed)
    }
}
