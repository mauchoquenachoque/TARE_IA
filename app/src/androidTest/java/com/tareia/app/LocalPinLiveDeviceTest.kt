package com.tareia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Solo lectura: comprueba la configuración real tras reiniciar el proceso; no conoce el PIN. */
@RunWith(AndroidJUnit4::class)
class LocalPinLiveDeviceTest {
    @Test fun manuallyConfiguredPinAndProfileSurviveProcessRestart() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("pinLive") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val owner = AccountStorage.active(context)
        assertTrue(owner.isNotBlank())
        val profile = AppStore.load(AccountStorage.bound(context, owner)).profile
        assertTrue("Primero configura personalmente el PIN desde Perfil.", profile.configured)
        assertTrue(profile.pinHash.isNotBlank()); assertTrue(profile.pinSalt.isNotBlank())
        val entry = LocalProfileCatalog.list(context).singleOrNull { it.owner == owner }
        assertNotNull(entry); assertTrue(entry!!.pinEnabled); assertEquals(profile.email, entry.email)
    }
}
