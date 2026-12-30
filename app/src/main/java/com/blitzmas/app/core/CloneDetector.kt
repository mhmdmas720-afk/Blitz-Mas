package com.blitzmas.app.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File

data class GameEnvironment(
    val packageName: String,
    val isInstalled: Boolean,
    val dataDir: File?,
    val saveDir: File?,
    val assetPacksDir: File?,
    val konamiIdFile: File?,
    val configFile: File?
)

object CloneDetector {
    private const val TARGET_PACKAGE = "jp.konami.pesam"

    fun detect(context: Context, customPath: String = ""): GameEnvironment {
        val installed = isPackageInstalled(context.packageManager, TARGET_PACKAGE)

        val candidates = buildList {
            if (customPath.isNotBlank()) add(File(customPath))
            // Shared storage path inside cloned environments
            context.getExternalFilesDir(null)?.parentFile?.parentFile?.let { androidData ->
                add(File(androidData, "$TARGET_PACKAGE/files"))
            }
            add(File("/storage/emulated/0/Android/data/$TARGET_PACKAGE/files"))
            // Same-UID / internal clone data path fallback
            context.filesDir.parentFile?.parentFile?.let { dataData ->
                add(File(dataData, "$TARGET_PACKAGE/files"))
            }
        }

        val resolvedDataDir = candidates.firstOrNull { it.exists() && it.isDirectory }
        val saveDir = resolvedDataDir?.let { File(it, "eFootball/SaveData") }
            ?.takeIf { it.exists() }
            ?: resolvedDataDir
        val assetPacksDir = resolvedDataDir?.let { base ->
            listOf(
                File(base, "AssetPacks"),
                File(base, "download/AssetPacks"),
                File(base, "assetpacks")
            ).firstOrNull { it.exists() && it.isDirectory }
        }

        val konamiFile = findFirstFile(resolvedDataDir, listOf("eFootball.dat", "konami_id.dat"))
        val configFile = findFirstFile(resolvedDataDir, listOf("SYSTEM000", "config.dat"))

        return GameEnvironment(
            packageName = TARGET_PACKAGE,
            isInstalled = installed,
            dataDir = resolvedDataDir,
            saveDir = saveDir,
            assetPacksDir = assetPacksDir,
            konamiIdFile = konamiFile,
            configFile = configFile
        )
    }

    private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, 0)
        }
        true
    }.getOrDefault(false)

    private fun findFirstFile(base: File?, names: List<String>): File? {
        if (base == null || !base.exists()) return null
        for (name in names) {
            val direct = File(base, name)
            if (direct.exists() && direct.isFile) return direct
        }
        return base.walkTopDown()
            .maxDepth(4)
            .firstOrNull { it.isFile && names.any { n -> n.equals(it.name, ignoreCase = true) } }
    }
}
