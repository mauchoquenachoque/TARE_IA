package com.tareia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.auth.FirebaseAuth
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/** Consulta de solo lectura. El resultado contiene exclusivamente conteos, sin nombres ni URL. */
@RunWith(AndroidJUnit4::class)
class AulaCourseLiveDeviceTest {
    @Test fun inspectCourseMetadataFromAuthorizedSubscription() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("aulaLive") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val auth = FirebaseAuth.getInstance(); val ready = CountDownLatch(1)
        val listener = FirebaseAuth.AuthStateListener { if (it.currentUser != null) ready.countDown() }
        auth.addAuthStateListener(listener)
        try { ready.await(15, TimeUnit.SECONDS) } finally { auth.removeAuthStateListener(listener) }
        assertNotNull("Requiere la sesión Google restaurada del perfil con la suscripción.", auth.currentUser)
        AccountStorage.prepareGoogle(context, auth.currentUser!!)
        val subscription = AulaSubscriptionStore.load(context)
        assertNotNull("Requiere la suscripción ya conectada en este perfil.", subscription)
        val feed = AulaCalendarHttp.fetch(subscription!!.url)
        val report = JSONObject().put("events", feed.events.size).put("withCourseCategories", feed.events.count { it.categories.isNotEmpty() })
            .put("withoutCourseCategories", feed.events.count { it.categories.isEmpty() }).put("multipleCategories", feed.events.count { it.categories.size > 1 })
        File(context.getExternalFilesDir(null), "aula_course_metadata_counts.json").writeText(report.toString(2))
        assertTrue(feed.events.isNotEmpty())
    }
}
