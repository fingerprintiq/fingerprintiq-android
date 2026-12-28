package com.fingerprintiq

import com.fingerprintiq.FingerprintIQ.Persistence
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.ServerSocket
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class FingerprintIQTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app = AppDetails(
        id = "com.example.shop", version = "2.4.0", build = "311", model = "Google Pixel 11", osVersion = "17", tablet = false,
        deviceId = "3f2a9c1b7e5d4806", emulator = false, rooted = true, hooked = false, debugger = false,
    )

    private fun fingerprint(
        endpoint: String,
        persistence: Persistence = Persistence.AUTO,
        timeoutMs: Long = 10_000,
        apiKey: String = "fiq_live_test",
        app: AppDetails = this.app,
    ) = FingerprintIQ(
        Client(apiKey, endpoint, persistence, TokenFile(apiKey) { folder.root }) { app },
        timeoutMs,
        mainThread = Executors.newSingleThreadExecutor { Thread(it, "main") },
    )

    private fun withToken(token: String) = ok(JSONObject(IDS_ONLY).put("visitorToken", token).toString())

    @Test
    fun `sends exactly what we promise`() = LocalServer(ok(IDS_ONLY)).use { server ->
        val before = System.currentTimeMillis()
        waitFor { fingerprint(server.url).identify(tag = mapOf("screen" to "signup", "step" to 2), linkedId = "user_123") }

        val request = server.requests.single()
        val sentAt = request.body.remove("timestamp") as Long
        assertTrue(sentAt in before..System.currentTimeMillis())
        assertEquals(
            mapOf(
                "app" to mapOf(
                    "platform" to "android", "id" to "com.example.shop", "version" to "2.4.0", "build" to "311", "sdk" to BuildConfig.SDK_VERSION,
                    "model" to "Google Pixel 11", "osVersion" to "17", "tablet" to false, "deviceId" to "3f2a9c1b7e5d4806",
                    "emulator" to false, "rooted" to true, "hooked" to false, "debugger" to false,
                ),
                "signals" to mapOf(
                    "timezone" to mapOf("value" to mapOf("reported" to TimeZone.getDefault().id, "isSpoofed" to false), "duration" to 0),
                ),
                "persistence" to "auto",
                "tag" to mapOf("screen" to "signup", "step" to 2),
                "linkedId" to "user_123",
            ),
            request.body.plain(),
        )
        assertEquals("POST /v1/identify HTTP/1.1", request.line)
        assertEquals("application/json", request.headers["content-type"])
        assertEquals("fiq_live_test", request.headers["x-api-key"])
        assertEquals("com.example.shop", request.headers["x-app-id"])
        assertEquals("FingerprintIQ-Android/${BuildConfig.SDK_VERSION}", request.headers["user-agent"])
        assertNull(request.headers["origin"])
    }

    @Test
    fun `leaves out what is not there`() = LocalServer(ok(IDS_ONLY)).use { server ->
        val bare = AppDetails(
            id = "com.example.shop", version = null, build = "0", model = "Google Pixel 11", osVersion = "17", tablet = false,
            deviceId = null, emulator = false, rooted = false, hooked = false, debugger = false,
        )
        waitFor { fingerprint(server.url, app = bare).identify() }

        val body = server.requests.single().body
        assertEquals(setOf("app", "signals", "timestamp", "persistence"), body.keys().asSequence().toSet())
        assertFalse(body.getJSONObject("app").has("deviceId"))
        assertFalse(body.getJSONObject("app").has("version"))
    }

    @Test
    fun `accepts an endpoint with a path and a slash at the end`() = LocalServer(ok(IDS_ONLY)).use { server ->
        waitFor { fingerprint("${server.url}/visit/").identify() }
        assertEquals("POST /visit/v1/identify HTTP/1.1", server.requests.single().line)
    }

    @Test
    fun `keeps the token and sends it next time`() = LocalServer(withToken("one"), withToken("two"), ok(IDS_ONLY)).use { server ->
        repeat(4) { waitFor { fingerprint(server.url).identify() } }
        assertEquals(listOf(null, "one", "two", "two"), server.requests.map { it.body.opt("visitorToken") })
    }

    @Test
    fun `keeps one token for each API key`() = LocalServer(withToken("one"), ok(IDS_ONLY)).use { server ->
        waitFor { fingerprint(server.url).identify() }
        waitFor { fingerprint(server.url, apiKey = "fiq_live_other").identify() }
        assertFalse(server.requests.last().body.has("visitorToken"))
        assertFalse(folder.root.list()!!.single().contains("test"))
    }

    @Test
    fun `NEVER deletes the token and keeps no new one`() = LocalServer(withToken("one")).use { server ->
        waitFor { fingerprint(server.url, Persistence.ALWAYS).identify() }
        assertEquals(1, folder.root.list()!!.size)
        waitFor { fingerprint(server.url, Persistence.NEVER).identify() }

        assertEquals(listOf(true, false), server.requests.map { it.body.get("persistence") })
        assertFalse(server.requests.last().body.has("visitorToken"))
        assertEquals(0, folder.root.list()!!.size)
    }

    @Test
    fun `works when the token cannot be stored`() = LocalServer(withToken("one")).use { server ->
        folder.root.deleteRecursively()
        repeat(2) { assertEquals("iq_1", waitFor { fingerprint(server.url).identify() }.visitorId) }
        assertFalse(server.requests.last().body.has("visitorToken"))
    }

    @Test
    fun `tries again after a server error`() = LocalServer(Reply.Answer(503, "busy"), ok(IDS_ONLY)).use { server ->
        assertEquals("iq_1", waitFor { fingerprint(server.url).identify() }.visitorId)
        assertEquals(server.requests[0].body.plain(), server.requests[1].body.plain())
    }

    @Test
    fun `tries again after a lost connection`() = LocalServer(Reply.HangUp, ok(IDS_ONLY)).use { server ->
        assertEquals("iq_1", waitFor { fingerprint(server.url).identify() }.visitorId)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun `gives up after the second try`() = LocalServer(Reply.Answer(500, """{"error":"Something broke"}""")).use { server ->
        val error = assertThrows(FingerprintIQException::class.java) { waitFor { fingerprint(server.url).identify() } }
        assertEquals("Something broke", error.message)
        assertEquals(500, error.status)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun `does not try again when the server refuses`() = LocalServer(Reply.Answer(403, """{"error":"This API key is not for the app"}""")).use { server ->
        val error = assertThrows(FingerprintIQException::class.java) { waitFor { fingerprint(server.url).identify() } }
        assertEquals("This API key is not for the app", error.message)
        assertEquals(403, error.status)
        assertEquals(1, server.requests.size)
    }

    @Test
    fun `gives the status when an error has no text`() = LocalServer(Reply.Answer(429, "<html>")).use { server ->
        val error = assertThrows(FingerprintIQException::class.java) { waitFor { fingerprint(server.url).identify() } }
        assertEquals("FingerprintIQ answered with status 429.", error.message)
    }

    @Test
    fun `says so when nobody is there`() {
        val closed = ServerSocket(0).use { it.localPort }
        val error = assertThrows(FingerprintIQException::class.java) { waitFor { fingerprint("http://127.0.0.1:$closed").identify() } }
        assertTrue(error.message!!.startsWith("Could not reach FingerprintIQ"))
        assertNull(error.status)
        assertNotNull(error.cause)
    }

    @Test
    fun `stops waiting in time`() = LocalServer(Reply.Silence).use { server ->
        val start = System.nanoTime()
        val error = assertThrows(FingerprintIQException::class.java) { waitFor { fingerprint(server.url, timeoutMs = 300).identify() } }
        assertEquals("FingerprintIQ did not answer in time.", error.message)
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) in 250..5_000)
        assertEquals(1, server.requests.size)
    }

    @Test
    fun `refuses an answer from somebody else`() {
        for (answer in listOf("<html>Log in to the hotel Wi-Fi</html>", "{}", "", "[]")) LocalServer(ok(answer)).use { server ->
            val error = assertThrows(FingerprintIQException::class.java) { waitFor { fingerprint(server.url).identify() } }
            assertEquals("The answer did not come from FingerprintIQ.", error.message)
            assertEquals(1, server.requests.size)
        }
    }

    @Test
    fun `turns every failure into its own exception`() = LocalServer(ok(IDS_ONLY)).use { server ->
        val broken = FingerprintIQ(
            Client("key", server.url, Persistence.AUTO, TokenFile("key") { folder.root }) { throw SecurityException("no") },
            timeoutMs = 10_000,
            mainThread = Runnable::run,
        )
        val error = assertThrows(FingerprintIQException::class.java) { waitFor { broken.identify() } }
        assertTrue(error.cause is SecurityException)
    }

    @Test
    fun `calls back on the main thread`() = LocalServer(ok(IDS_ONLY), Reply.Answer(400, """{"error":"Bad"}""")).use { server ->
        val answers = LinkedBlockingQueue<Triple<String?, String?, String>>()
        val callback = FingerprintIQ.Callback { visit, error ->
            answers += Triple(visit?.visitorId, error?.message, Thread.currentThread().name)
        }
        fingerprint(server.url).identify(callback)
        assertEquals(Triple("iq_1", null, "main"), answers.poll(10, TimeUnit.SECONDS))
        fingerprint(server.url).identify(mapOf("a" to 1), "user_123", callback)
        assertEquals(Triple(null, "Bad", "main"), answers.poll(10, TimeUnit.SECONDS))
        assertEquals("user_123", server.requests.last().body.get("linkedId"))
    }

    @Test
    fun `answers many calls at once`() = LocalServer(withToken("one")).use { server ->
        val fingerprint = fingerprint(server.url)
        val answers = LinkedBlockingQueue<String>()
        repeat(50) { number ->
            fingerprint.identify(mapOf("number" to number), null) { visit, error -> answers += visit?.visitorId ?: error.toString() }
        }
        assertEquals(List(50) { "iq_1" }, List(50) { answers.poll(10, TimeUnit.SECONDS) })
        assertEquals((0..49).toSet(), server.requests.map { it.body.getJSONObject("tag").getInt("number") }.toSet())
    }

    private fun Any?.plain(): Any? = when (this) {
        is JSONObject -> keys().asSequence().associateWith { get(it).plain() }
        is JSONArray -> (0 until length()).map { get(it).plain() }
        else -> this
    }
}
