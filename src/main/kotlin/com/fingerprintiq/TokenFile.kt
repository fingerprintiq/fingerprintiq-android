package com.fingerprintiq

import java.io.File
import java.security.MessageDigest

/**
 * The visitor token of one API key. Belongs in `noBackupFilesDir`, so that a backup never copies it to another phone.
 * Failures are ignored: without a token a visit still works.
 */
internal class TokenFile(apiKey: String, private val folder: () -> File) {
    private val name = "fingerprintiq-" + MessageDigest.getInstance("SHA-256").digest(apiKey.toByteArray()).toHexString().take(16)

    @Synchronized
    fun read(): String? = runCatching { File(folder(), name).readText() }.getOrNull()?.ifBlank { null }

    @Synchronized
    fun save(token: String) {
        runCatching {
            val draft = File(folder(), "$name.new")
            draft.writeText(token)
            draft.renameTo(File(folder(), name))
        }
    }

    @Synchronized
    fun delete() {
        runCatching { File(folder(), name).delete() }
    }
}
