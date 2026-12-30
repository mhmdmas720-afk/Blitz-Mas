package com.blitzmas.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.blitzmas.app.core.AppLogger
import com.blitzmas.app.core.BackupItem
import com.blitzmas.app.core.BackupManager
import com.blitzmas.app.core.CloneDetector
import com.blitzmas.app.core.GameEnvironment
import com.blitzmas.app.core.HashUtils
import com.blitzmas.app.core.LogEntry
import com.blitzmas.app.core.TarExtractor
import com.blitzmas.app.core.VersionFixManager
import com.blitzmas.app.core.VersionScanResult
import com.blitzmas.app.data.AppLanguage
import com.blitzmas.app.data.SettingsStore
import com.blitzmas.app.data.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val language: AppLanguage = AppLanguage.AR,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val customPath: String = "",
    val environment: GameEnvironment? = null,
    val versionScan: VersionScanResult = VersionScanResult(null, emptyList(), false),
    val backups: List<BackupItem> = emptyList(),
    val isBusy: Boolean = false,
    val progress: Int = 0,
    val statusMessage: String? = null,
    val computedHash: String = "",
    val lastHashFileName: String = ""
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = SettingsStore(application)
    val logger = AppLogger(application)
    val backupManager = BackupManager(application)

    private val _uiState = MutableStateFlow(
        MainUiState(
            language = settings.language,
            themeMode = settings.themeMode,
            customPath = settings.customDataPath
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()
    val logs: StateFlow<List<LogEntry>> = logger.logs

    init {
        logger.info("INIT", "Blitz Mas started")
        refreshEnvironment()
        refreshBackups()
    }

    fun setLanguage(lang: AppLanguage) {
        settings.language = lang
        _uiState.update { it.copy(language = lang) }
        logger.info("SETTINGS", "Language changed to ${lang.code.uppercase()}")
    }

    fun setThemeMode(mode: ThemeMode) {
        settings.themeMode = mode
        _uiState.update { it.copy(themeMode = mode) }
        logger.info("SETTINGS", "Theme changed to ${mode.name}")
    }

    fun saveCustomPath(path: String) {
        settings.customDataPath = path
        _uiState.update { it.copy(customPath = path.trim()) }
        logger.info("SETTINGS", "Updated custom data path")
        refreshEnvironment()
    }

    fun refreshEnvironment() {
        viewModelScope.launch(Dispatchers.IO) {
            val env = CloneDetector.detect(getApplication(), _uiState.value.customPath)
            val scan = VersionFixManager.scanAssetPacks(env.assetPacksDir)
            _uiState.update { it.copy(environment = env, versionScan = scan) }
            if (env.dataDir != null) {
                logger.success("SCAN", "Data directory found: ${env.dataDir.absolutePath}")
            } else {
                logger.warn("SCAN", "Data directory not found inside current environment")
            }
        }
    }

    fun refreshBackups() {
        _uiState.update { it.copy(backups = backupManager.listBackups()) }
    }

    fun createBackup(customName: String) {
        val source = _uiState.value.environment?.konamiIdFile
        if (source == null) {
            logger.error("BACKUP", "Konami ID file not found. Launch game first.")
            _uiState.update { it.copy(statusMessage = "Konami ID file not found") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Backing up...") }
            backupManager.createBackup(source, customName)
                .onSuccess { item ->
                    logger.success("BACKUP", "Saved backup: ${item.fileName}")
                    _uiState.update {
                        it.copy(isBusy = false, statusMessage = "Backup saved: ${item.name}")
                    }
                    refreshBackups()
                }
                .onFailure { err ->
                    logger.error("BACKUP", err.message ?: "Backup failed")
                    _uiState.update { it.copy(isBusy = false, statusMessage = err.message) }
                }
        }
    }

    fun restoreBackup(item: BackupItem) {
        val target = _uiState.value.environment?.konamiIdFile
        if (target == null) {
            logger.error("RESTORE", "Target game file path unavailable")
            _uiState.update { it.copy(statusMessage = "Target game file path unavailable") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Restoring...") }
            backupManager.restoreBackup(item, target)
                .onSuccess {
                    logger.success("RESTORE", "Restored ${item.fileName}")
                    _uiState.update { it.copy(isBusy = false, statusMessage = "Restore complete") }
                }
                .onFailure { err ->
                    logger.error("RESTORE", err.message ?: "Restore failed")
                    _uiState.update { it.copy(isBusy = false, statusMessage = err.message) }
                }
        }
    }

    fun deleteBackup(item: BackupItem) {
        if (backupManager.deleteBackup(item)) {
            logger.info("BACKUP", "Deleted backup: ${item.fileName}")
            refreshBackups()
        } else {
            logger.error("BACKUP", "Could not delete ${item.fileName}")
        }
    }

    fun deleteConfigFile() {
        val config = _uiState.value.environment?.configFile
        if (config == null || !config.exists()) {
            logger.warn("CONFIG", "SYSTEM000 config file not found")
            _uiState.update { it.copy(statusMessage = "Config file not found") }
            return
        }
        if (config.delete()) {
            logger.success("CONFIG", "Deleted ${config.name}")
            _uiState.update { it.copy(statusMessage = "Deleted ${config.name}") }
            refreshEnvironment()
        } else {
            logger.error("CONFIG", "Failed to delete ${config.name}")
            _uiState.update { it.copy(statusMessage = "Delete failed") }
        }
    }

    fun applyVersionFix(find: String, replace: String) {
        val dir = _uiState.value.environment?.assetPacksDir
        if (dir == null) {
            logger.error("VERSION_FIX", "AssetPacks folder not found")
            _uiState.update { it.copy(statusMessage = "AssetPacks folder not found") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusy = true) }
            VersionFixManager.renameVersions(dir, find, replace)
                .onSuccess { count ->
                    logger.success("VERSION_FIX", "Renamed $count folder(s): $find -> $replace")
                    _uiState.update {
                        it.copy(isBusy = false, statusMessage = "Renamed $count folder(s)")
                    }
                    refreshEnvironment()
                }
                .onFailure { err ->
                    logger.error("VERSION_FIX", err.message ?: "Rename failed")
                    _uiState.update { it.copy(isBusy = false, statusMessage = err.message) }
                }
        }
    }

    fun extractTar(uri: Uri, appendMode: Boolean) {
        val target = _uiState.value.environment?.assetPacksDir
            ?: _uiState.value.environment?.dataDir
        if (target == null) {
            logger.error("TAR", "No target directory available for extraction")
            _uiState.update { it.copy(statusMessage = "No target folder found") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progress = 0, statusMessage = "Extracting...") }
            TarExtractor.extract(
                resolver = getApplication<Application>().contentResolver,
                tarUri = uri,
                targetDir = target,
                appendMode = appendMode,
                onProgress = { pct -> _uiState.update { it.copy(progress = pct) } }
            ).onSuccess { result ->
                logger.success("TAR", "Extracted ${result.filesExtracted} files")
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        progress = 100,
                        statusMessage = "Extracted ${result.filesExtracted} files"
                    )
                }
                refreshEnvironment()
            }.onFailure { err ->
                logger.error("TAR", err.message ?: "Extraction failed")
                _uiState.update { it.copy(isBusy = false, progress = 0, statusMessage = err.message) }
            }
        }
    }

    fun computeSha256(uri: Uri, displayName: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(isBusy = true, progress = 0, lastHashFileName = displayName)
            }
            HashUtils.sha256(
                resolver = getApplication<Application>().contentResolver,
                uri = uri,
                onProgress = { pct -> _uiState.update { it.copy(progress = pct) } }
            ).onSuccess { hash ->
                logger.success("SHA256", "$displayName -> ${hash.take(16)}...")
                _uiState.update { it.copy(isBusy = false, progress = 100, computedHash = hash) }
            }.onFailure { err ->
                logger.error("SHA256", err.message ?: "Hash calculation failed")
                _uiState.update { it.copy(isBusy = false, progress = 0, statusMessage = err.message) }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
