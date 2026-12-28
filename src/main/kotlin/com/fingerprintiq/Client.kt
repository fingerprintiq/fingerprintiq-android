package com.fingerprintiq

import com.fingerprintiq.FingerprintIQ.Persistence
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.TimeZone
import java.util.concurrent.TimeUnit

internal class Deadline(private val timeoutMs: Long) {
    private val start = System.nanoTime()
    val millisLeft: Long get() = timeoutMs - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
    val hasPassed: Boolean get() = millisLeft <= 0
}

/** Blocks. Call it on a background thread. */
internal class Client(
    private val apiKey: String,
    private val endpoint: String,
    private val persistence: Persistence,
    private val tokens: TokenFile,
    private val readApp: () -> AppDetails,
) {
    private class Answer(val status: Int, val text: String)

    fun identify(tag: Any?, linkedId: String?, deadline: Deadline): Visit {
        if (persistence == Persistence.NEVER) tokens.delete()
        val app = readApp()
        val body = JSONObject()
            .put("app", app.toJson())
            .put("signals", JSONObject().put("timezone", timeZone()))
            .put("timestamp", System.currentTimeMillis())
            .put("persistence", persistence.json)
            .put("visitorToken", if (persistence == Persistence.NEVER) null else tokens.read())
            .put("tag", tag)
            .put("linkedId", linkedId)

        // With an indent, Android fails on a tag that JSON cannot hold, such as NaN. Without one it returns null.
        val answer = sendWithRetry(app.id, body.toString(0).toByteArray(), deadline)
        if (answer.status !in 200..299) {
            throw FingerprintIQException(errorIn(answer.text) ?: "FingerprintIQ answered with status ${answer.status}.", answer.status)
        }
        val visit = runCatching { Visit(JSONObject(answer.text)) }.getOrElse {
            throw FingerprintIQException("The answer did not come from FingerprintIQ.", answer.status, it)
        }
        if (persistence != Persistence.NEVER) visit.visitorToken?.let(tokens::save)
        return visit
    }

    private fun timeZone() = JSONObject()
        .put("value", JSONObject().put("reported", TimeZone.getDefault().id).put("isSpoofed", false))
        .put("duration", 0)

    private fun sendWithRetry(appId: String, body: ByteArray, deadline: Deadline): Answer {
        val first = try {
            send(appId, body, deadline)
        } catch (error: IOException) {
            if (deadline.hasPassed) throw error
            null
        }
        return if (first == null || (first.status >= 500 && !deadline.hasPassed)) send(appId, body, deadline) else first
    }

    private fun send(appId: String, body: ByteArray, deadline: Deadline): Answer {
        val connection = URI("${endpoint.trimEnd('/')}/v1/identify").toURL().openConnection() as HttpURLConnection
        try {
            val timeout = deadline.millisLeft.coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
            connection.connectTimeout = timeout
            connection.readTimeout = timeout
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(body.size)
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("X-API-Key", apiKey)
            connection.setRequestProperty("X-App-Id", appId)
            // Otherwise Android adds the exact build of the phone's system, which we promise not to send.
            connection.setRequestProperty("User-Agent", "FingerprintIQ-Android/${BuildConfig.SDK_VERSION}")
            connection.outputStream.use { it.write(body) }

            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            return Answer(status, stream?.use { it.readBytes().decodeToString() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }

    private fun errorIn(text: String): String? = runCatching { JSONObject(text).opt("error") as? String }.getOrNull()
}
