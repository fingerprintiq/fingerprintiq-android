package com.fingerprintiq

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.suspendCoroutine

/**
 * Recognises returning visitors and finds bots.
 * Make one and use it from anywhere, for several calls at once if you like.
 */
public class FingerprintIQ internal constructor(
    private val client: Client,
    private val timeoutMs: Long,
    private val mainThread: Executor,
) {
    /**
     * @param apiKey Your public key, `fiq_live_...`. Its domains must include the package name of your app.
     * @param endpoint The server that receives the visits.
     * @param timeoutMs How long a call may take in all, the second try included.
     */
    @JvmOverloads
    public constructor(
        context: Context,
        apiKey: String,
        endpoint: String = "https://fingerprintiq.com",
        persistence: Persistence = Persistence.AUTO,
        timeoutMs: Long = 10_000,
    ) : this(
        // There is no application context yet while the app itself is being attached.
        clientFor(context.applicationContext ?: context, apiKey, endpoint, persistence),
        timeoutMs,
        Handler(Looper.getMainLooper()).let { handler -> Executor { handler.post(it) } },
    )

    /** Whether to keep a visitor token in the app's own files. */
    public enum class Persistence(internal val json: Any) {
        /** Keeps the token, except where people must be asked first, such as in the EU and the UK. */
        AUTO("auto"),

        /** Keeps the token everywhere. Use it once the person has agreed. */
        ALWAYS(true),

        /** Keeps no token, and deletes the one kept earlier. */
        NEVER(false),
    }

    public fun interface Callback {
        /** Called on the main thread. One of the two is null. */
        public fun onAnswer(visit: Visit?, error: FingerprintIQException?)
    }

    /**
     * Reports a visit and returns what we know about the visitor.
     *
     * Send [Visit.requestId] to your server and read the visit there. An altered app can fake the answer it gets here.
     * Cancelling the coroutine does not stop a call that has started.
     *
     * @param tag Anything to keep with the visit, such as `mapOf("screen" to "signup")`.
     * @param linkedId Your own ID for the user, the account or the order. No names or email addresses.
     * @throws FingerprintIQException when there is no visit.
     */
    public suspend fun identify(tag: Map<String, Any?>? = null, linkedId: String? = null): Visit =
        suspendCoroutine { continuation -> start(tag, linkedId) { continuation.resumeWith(it) } }

    /** The same for Java, and for code without coroutines. */
    public fun identify(callback: Callback) {
        identify(null, null, callback)
    }

    /** The same for Java, and for code without coroutines. */
    public fun identify(tag: Map<String, Any?>?, linkedId: String?, callback: Callback) {
        start(tag, linkedId) { answer ->
            mainThread.execute {
                callback.onAnswer(answer.getOrNull(), answer.exceptionOrNull() as FingerprintIQException?)
            }
        }
    }

    private fun start(tag: Map<String, Any?>?, linkedId: String?, onAnswer: (Result<Visit>) -> Unit) {
        // Copied now, because the caller may change the map while we wait.
        val tagCopy = tag?.let { JSONObject.wrap(it) }
        val deadline = Deadline(timeoutMs)
        val hasAnswered = AtomicBoolean()
        fun answer(result: Result<Visit>) {
            if (!hasAnswered.getAndSet(true)) onAnswer(result)
        }
        // The timeouts of a connection do not cover looking up the address, which can take half a minute.
        val timer = timers.schedule({ answer(Result.failure(timedOut())) }, timeoutMs, TimeUnit.MILLISECONDS)
        workers.execute {
            val result = runCatching { client.identify(tagCopy, linkedId, deadline) }
            timer.cancel(false)
            answer(result.recoverCatching { throw it.asFingerprintIQException() })
        }
    }

    private companion object {
        fun clientFor(context: Context, apiKey: String, endpoint: String, persistence: Persistence) =
            Client(apiKey, endpoint, persistence, TokenFile(apiKey) { context.noBackupFilesDir }) { readAppDetails(context) }

        val threads = ThreadFactory { Thread(it, "FingerprintIQ").apply { isDaemon = true } }
        val workers = ThreadPoolExecutor(4, 4, 10, TimeUnit.SECONDS, LinkedBlockingQueue(), threads)
            .apply { allowCoreThreadTimeOut(true) }
        val timers = ScheduledThreadPoolExecutor(1, threads).apply {
            setKeepAliveTime(10, TimeUnit.SECONDS)
            allowCoreThreadTimeOut(true)
            removeOnCancelPolicy = true
        }
    }
}
