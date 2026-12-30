package com.blitzmas.app.core

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

object HashUtils {
    suspend fun sha256(
        resolver: ContentResolver,
        uri: Uri,
        onProgress: (Int) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val totalSize = resolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
            resolver.openInputStream(uri)?.use { stream ->
                digestStream(stream, totalSize, onProgress)
            } ?: error("Cannot open selected file")
        }
    }

    suspend fun sha256(
        file: File,
        onProgress: (Int) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            file.inputStream().use { stream ->
                digestStream(stream, file.length(), onProgress)
            }
        }
    }

    private fun digestStream(
        stream: InputStream,
        totalSize: Long,
        onProgress: (Int) -> Unit
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var read: Int
        var processed = 0L
        var lastPct = -1

        while (stream.read(buffer).also { read = it } != -1) {
            digest.update(buffer, 0, read)
            processed += read
            if (totalSize > 0) {
                val pct = ((processed * 100) / totalSize).toInt().coerceIn(0, 100)
                if (pct != lastPct) {
                    lastPct = pct
                    onProgress(pct)
                }
            }
        }
        onProgress(100)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
