package com.fingerprintiq

import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

const val IDS_ONLY = """{"requestId":"req_1","visitorId":"iq_1","timestamp":1798396800000}"""

sealed class Reply {
    class Answer(val status: Int, val body: String) : Reply()
    data object HangUp : Reply()
    data object Silence : Reply()
}

class Request(val line: String, val headers: Map<String, String>, val body: JSONObject)

/** Gives its replies in order, and the last one again after that. */
class LocalServer(private vararg val replies: Reply) : Closeable {
    val requests = CopyOnWriteArrayList<Request>()

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val url = "http://127.0.0.1:${socket.localPort}"

    init {
        thread(isDaemon = true) {
            while (true) {
                val caller = try {
                    socket.accept()
                } catch (_: IOException) {
                    break
                }
                thread(isDaemon = true) { serve(caller) }
            }
        }
    }

    private fun serve(caller: Socket) {
        val input = caller.getInputStream()
        val head = generateSequence { input.readHeaderLine().ifEmpty { null } }.toList()
        val headers = head.drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val body = ByteArray(headers.getValue("content-length").toInt())
        var received = 0
        while (received < body.size) received += input.read(body, received, body.size - received)
        val request = Request(head.first(), headers, JSONObject(body.decodeToString()))

        val reply = synchronized(this) {
            requests += request
            replies[minOf(requests.size, replies.size) - 1]
        }
        when (reply) {
            is Reply.Answer -> caller.use {
                val answer = reply.body.toByteArray()
                val answerHead = "HTTP/1.1 ${reply.status} Status\r\nContent-Type: application/json\r\n" +
                    "Content-Length: ${answer.size}\r\nConnection: close\r\n\r\n"
                it.getOutputStream().write(answerHead.toByteArray() + answer)
            }
            Reply.HangUp -> caller.close()
            Reply.Silence -> {}
        }
    }

    private fun InputStream.readHeaderLine(): String {
        val line = StringBuilder()
        while (true) {
            val byte = read()
            if (byte == -1 || byte == '\n'.code) return line.trim().toString()
            line.append(byte.toChar())
        }
    }

    override fun close() = socket.close()
}

fun ok(body: String) = Reply.Answer(200, body)

/** `runBlocking`, without the coroutines library. */
fun <T> waitFor(block: suspend () -> T): T {
    val result = LinkedBlockingQueue<Result<T>>()
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result.add(it) })
    return checkNotNull(result.poll(30, TimeUnit.SECONDS)) { "No answer after 30 seconds" }.getOrThrow()
}
