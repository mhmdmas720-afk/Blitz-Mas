package com.blitzmas.app.core

import java.io.File

data class VersionScanResult(
    val detectedVersion: String?,
    val folderNames: List<String>,
    val hasMixedVersions: Boolean
)

object VersionFixManager {
    private val versionRegex = Regex("^\\d{6,10}$")

    fun scanAssetPacks(assetPacksDir: File?): VersionScanResult {
        if (assetPacksDir == null || !assetPacksDir.exists()) {
            return VersionScanResult(null, emptyList(), false)
        }
        val folders = assetPacksDir.listFiles()
            ?.filter { it.isDirectory }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()

        val numericVersions = folders.filter { versionRegex.matches(it) }.distinct()
        return when {
            numericVersions.size == 1 -> VersionScanResult(numericVersions.first(), folders, false)
            numericVersions.size > 1 -> VersionScanResult(null, folders, true)
            else -> VersionScanResult(null, folders, false)
        }
    }

    fun renameVersions(
        assetPacksDir: File,
        findText: String,
        replaceText: String
    ): Result<Int> = runCatching {
        require(assetPacksDir.exists() && assetPacksDir.isDirectory) { "AssetPacks folder not found" }
        require(findText.isNotBlank() && replaceText.isNotBlank()) { "Find & Replace cannot be empty" }

        var renamedCount = 0
        val children = assetPacksDir.listFiles() ?: emptyArray()
        for (dir in children) {
            if (dir.isDirectory && dir.name.contains(findText)) {
                val newName = dir.name.replace(findText, replaceText)
                val dest = File(assetPacksDir, newName)
                if (!dest.exists() && dir.renameTo(dest)) {
                    renamedCount++
                }
            }
        }
        renamedCount
    }
}
