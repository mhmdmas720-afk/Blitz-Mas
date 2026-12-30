package com.blitzmas.app.core

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream

data class ExtractResult(
    val filesExtracted: Int,
    val bytesExtracted: Long
)

object TarExtractor {
    suspend fun extract(
        resolver: ContentResolver,
        tarUri: Uri,
        targetDir: File,
        appendMode: Boolean,
        onProgress: (Int) -> Unit = {}
    ): Result<ExtractResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (!appendMode && targetDir.exists()) {
                targetDir.deleteRecursively()
            }
            targetDir.mkdirs()

            val totalSize = resolver.openFileDescriptor(tarUri, "r")?.use { it.statSize } ?: -1L
            var consumed = 0L
            var filesCount = 0
            var bytesOut = 0L

            resolver.openInputStream(tarUri)?.use { raw ->
                BufferedInputStream(raw, 64 * 1024).use { input ->
                    val header = ByteArray(512)
                    val buffer = ByteArray(32 * 1024)

                    while (true) {
                        val headerRead = readFully(input, header)
                        if (headerRead < 512) break
                        consumed += 512

                        if (header.all { it == 0.toByte() }) break

                        val name = readString(header, 0, 100)
                        val sizeStr = readString(header, 124, 12).trim()
                        val typeFlag = header[156].toInt().toChar()
                        val fileSize = sizeStr.toLongOrNull(8) ?: 0L

                        if (name.isBlank()) break
                        val outFile = File(targetDir, name).canonicalFile
                        val rootCanonical = targetDir.canonicalPath
                        if (!outFile.path.startsWith(rootCanonical)) {
                            error("Blocked unsafe archive path: $name")
                        }

                        if (typeFlag == '5' || name.endsWith("/")) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            var remaining = fileSize
                            FileOutputStream(outFile).use { fos ->
                                while (remaining > 0) {
                                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                                    val n = input.read(buffer, 0, toRead)
                                    if (n == -1) break
                                    fos.write(buffer, 0, n)
                                    remaining -= n
                                    consumed += n
                                    bytesOut += n
                                }
                            }
                            filesCount++
                        }

                        val pad = ((512 - (fileSize % 512)) % 512).toInt()
                        if (pad > 0) {
                            var skipLeft = pad.toLong()
                            while (skipLeft > 0) {
                                val s = input.skip(skipLeft)
                                if (s <= 0) break
                                skipLeft -= s
                                consumed += s
                            }
                        }

                        if (totalSize > 0) {
                            onProgress(((consumed * 100) / totalSize).toInt().coerceIn(0, 100))
                        }
                    }
                }
            } ?: error("Cannot open .tar archive")

            onProgress(100)
            ExtractResult(filesExtracted = filesCount, bytesExtracted = bytesOut)
        }
    }

    private fun readFully(input: BufferedInputStream, target: ByteArray): Int {
        var total = 0
        while (total < target.size) {
            val n = input.read(target, total, target.size - total)
            if (n == -1) break
            total += n
        }
        return total
    }

    private fun readString(buffer: ByteArray, offset: Int, length: Int): String {
        var end = offset
        val limit = offset + length
        while (end < limit && buffer[end] != 0.toByte()) end++
        return String(buffer, offset, end - offset, Charsets.UTF_8)
    }
}
