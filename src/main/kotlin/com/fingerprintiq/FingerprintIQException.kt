package com.fingerprintiq

import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Why there is no visit. When the server refused the call, the message is its own text and says what to do,
 * for example which package name the API key does not know.
 */
public class FingerprintIQException internal constructor(
    message: String,
    /** The HTTP status, or null when no answer arrived. */
    public val status: Int? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

internal fun timedOut(cause: Throwable? = null) =
    FingerprintIQException("FingerprintIQ did not answer in time.", cause = cause)

internal fun Throwable.asFingerprintIQException() = when (this) {
    is FingerprintIQException -> this
    is SocketTimeoutException -> timedOut(this)
    is IOException -> FingerprintIQException("Could not reach FingerprintIQ: $message", cause = this)
    else -> FingerprintIQException("Could not identify the visitor: $this", cause = this)
}
