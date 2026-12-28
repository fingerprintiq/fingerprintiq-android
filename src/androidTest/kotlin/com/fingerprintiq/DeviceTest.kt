package com.fingerprintiq

import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class DeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun readsTheEmulator() {
        val app = readAppDetails(context)
        assertEquals(context.packageName, app.id)
        assertTrue(app.emulator)
        assertFalse(app.hooked)
        assertFalse(app.debugger)
        assertFalse(app.tablet)
        assertTrue(app.model, app.model.isNotBlank())
        assertTrue(app.osVersion, app.osVersion.isNotBlank())
        assertTrue("${app.deviceId}", app.deviceId.orEmpty().matches(Regex("[0-9a-f]{8,16}")))
    }

    @Test
    fun identifies() = LocalServer(ok("""{"requestId":"req_1","visitorId":"iq_1","timestamp":1,"visitorToken":"one"}""")).use { server ->
        val fingerprint = FingerprintIQ(context, "fiq_live_test", server.url, FingerprintIQ.Persistence.ALWAYS)
        val visit = waitFor { fingerprint.identify(tag = mapOf("screen" to "signup")) }
        assertEquals("iq_1", visit.visitorId)

        val request = server.requests.single()
        assertEquals(context.packageName, request.headers["x-app-id"])
        assertEquals("FingerprintIQ-Android/${BuildConfig.SDK_VERSION}", request.headers["user-agent"])
        assertEquals("signup", request.body.getJSONObject("tag").getString("screen"))
        assertEquals("android", request.body.getJSONObject("app").getString("platform"))

        waitFor { fingerprint.identify() }
        assertEquals("one", server.requests.last().body.getString("visitorToken"))
        assertTrue(context.noBackupFilesDir.list().orEmpty().any { it.startsWith("fingerprintiq-") })
    }

    @Test
    fun callsBackOnTheMainThread() = LocalServer(ok(IDS_ONLY)).use { server ->
        val answers = LinkedBlockingQueue<Pair<String?, Boolean>>()
        FingerprintIQ(context, "fiq_live_test", server.url).identify { visit, _ ->
            answers += visit?.visitorId to (Looper.myLooper() == Looper.getMainLooper())
        }
        assertEquals("iq_1" to true, answers.poll(20, TimeUnit.SECONDS))
    }

    // Android has its own HTTP code, and the unit tests run with the one of Java.
    @Test
    fun triesAgainAfterALostConnection() = LocalServer(Reply.HangUp, ok(IDS_ONLY)).use { server ->
        assertEquals("iq_1", waitFor { FingerprintIQ(context, "fiq_live_test", server.url).identify() }.visitorId)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun saysWhyTheServerRefused() = LocalServer(Reply.Answer(401, """{"error":"Unknown API key"}""")).use { server ->
        val error = runCatching { waitFor { FingerprintIQ(context, "fiq_live_test", server.url).identify() } }.exceptionOrNull()
        assertEquals("Unknown API key", error?.message)
        assertEquals(401, (error as FingerprintIQException).status)
        assertEquals(1, server.requests.size)
    }

    @Test
    fun saysWhatIsWrongWithATag() = LocalServer(ok(IDS_ONLY)).use { server ->
        val error = runCatching {
            waitFor { FingerprintIQ(context, "fiq_live_test", server.url).identify(tag = mapOf("ratio" to Double.NaN)) }
        }.exceptionOrNull()
        assertTrue("$error", error is FingerprintIQException && error.message.orEmpty().contains("NaN"))
    }
}
