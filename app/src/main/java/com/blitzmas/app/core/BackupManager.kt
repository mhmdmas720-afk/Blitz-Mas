package com.blitzmas.app.core

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupItem(
    val id: String,
    val name: String,
    val fileName: String,
    val path: String,
    val sizeBytes: Long,
    val createdAt: String,
    val type: String
)

class BackupManager(context: Context) {
    private val backupRoot = File(context.filesDir, "BlitzMasBackups").apply { mkdirs() }
    private val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    fun listBackups(): List<BackupItem> {
        val files = backupRoot.listFiles()?.filter { it.isFile } ?: emptyList()
        return files.sortedByDescending { it.lastModified() }.map { file ->
            val rawName = file.nameWithoutExtension
            val type = when {
                rawName.contains("SYSTEM000", ignoreCase = true) -> "CONFIG"
                rawName.contains("konami", ignoreCase = true) -> "KONAMI_ID"
                else -> "SAVE"
            }
            BackupItem(
                id = file.absolutePath,
                name = rawName.replace("_", " "),
                fileName = file.name,
                path = file.absolutePath,
                sizeBytes = file.length(),
                createdAt = dateFmt.format(Date(file.lastModified())),
                type = type
            )
        }
    }

    fun createBackup(source: File, customName: String): Result<BackupItem> = runCatching {
        require(source.exists() && source.isFile) { "Source file not found: ${source.name}" }
        val safeName = customName.trim().ifEmpty { "backup" }
            .replace(Regex("[^a-zA-Z0-9_\-\u0600-\u06FF ]"), "")
            .replace(" ", "_")
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val ext = source.extension.ifEmpty { "dat" }
        val dest = File(backupRoot, "${safeName}_${stamp}.$ext")
        source.copyTo(dest, overwrite = true)
        BackupItem(
            id = dest.absolutePath,
            name = safeName.replace("_", " "),
            fileName = dest.name,
            path = dest.absolutePath,
            sizeBytes = dest.length(),
            createdAt = dateFmt.format(Date(dest.lastModified())),
            type = "KONAMI_ID"
        )
    }

    fun restoreBackup(item: BackupItem, targetFile: File): Result<Unit> = runCatching {
        val src = File(item.path)
        require(src.exists() && src.isFile) { "Backup file missing" }
        targetFile.parentFile?.mkdirs()
        src.copyTo(targetFile, overwrite = true)
    }

    fun deleteBackup(item: BackupItem): Boolean {
        val f = File(item.path)
        return f.exists() && f.delete()
    }

    fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}
