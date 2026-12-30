package com.blitzmas.app

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.blitzmas.app.core.BackupItem
import com.blitzmas.app.core.LogEntry
import com.blitzmas.app.core.LogLevel
import com.blitzmas.app.data.AppLanguage
import com.blitzmas.app.data.ThemeMode
import com.blitzmas.app.ui.theme.BlitzMasTheme
import com.blitzmas.app.ui.theme.UiStrings
import com.blitzmas.app.ui.theme.stringsFor

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: MainViewModel = viewModel()
            val state by vm.uiState.collectAsState()
            val logs by vm.logs.collectAsState()
            val strings = stringsFor(state.language)
            val layoutDir = if (state.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                BlitzMasTheme(themeMode = state.themeMode) {
                    BlitzMasApp(vm = vm, state = state, logs = logs, s = strings)
                }
            }
        }
    }
}

private enum class NavTab { HOME, BACKUPS, TOOLS, LOGS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BlitzMasApp(
    vm: MainViewModel,
    state: MainUiState,
    logs: List<LogEntry>,
    s: UiStrings
) {
    var activeTab by remember { mutableStateOf(NavTab.HOME) }
    var showSettings by remember { mutableStateOf(false) }
    var showVersionFixDialog by remember { mutableStateOf(false) }
    var showAssetsDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showDeleteConfigConfirm by remember { mutableStateOf(false) }
    var appendMode by remember { mutableStateOf(true) }

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.clearStatusMessage()
        }
    }

    val tarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) vm.extractTar(uri, appendMode)
    }

    val hashPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val name = queryFileName(context, uri) ?: "selected_file"
            vm.computeSha256(uri, name)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(s.appName, fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    IconButton(onClick = { vm.refreshEnvironment() }) {
                        Icon(Icons.Default.Refresh, contentDescription = s.refresh)
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = s.settings)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = activeTab == NavTab.HOME,
                    onClick = { activeTab = NavTab.HOME },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text(s.navHome) }
                )
                NavigationBarItem(
                    selected = activeTab == NavTab.BACKUPS,
                    onClick = { activeTab = NavTab.BACKUPS },
                    icon = { Icon(Icons.Default.Save, contentDescription = null) },
                    label = { Text(s.navBackups) }
                )
                NavigationBarItem(
                    selected = activeTab == NavTab.TOOLS,
                    onClick = { activeTab = NavTab.TOOLS },
                    icon = { Icon(Icons.Default.Build, contentDescription = null) },
                    label = { Text(s.navTools) }
                )
                NavigationBarItem(
                    selected = activeTab == NavTab.LOGS,
                    onClick = { activeTab = NavTab.LOGS },
                    icon = { Icon(Icons.Default.Terminal, contentDescription = null) },
                    label = { Text(s.navLogs) }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.isBusy) {
                if (state.progress > 0) {
                    LinearProgressIndicator(
                        progress = { state.progress / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            when (activeTab) {
                NavTab.HOME -> HomeScreen(
                    state = state,
                    s = s,
                    appendMode = appendMode,
                    onAppendModeChange = { appendMode = it },
                    onVersionFix = { showVersionFixDialog = true },
                    onExtractTar = { tarPicker.launch(arrayOf("*/*")) },
                    onBackupId = { showBackupDialog = true },
                    onDeleteConfig = { showDeleteConfigConfirm = true },
                    onViewAssets = { showAssetsDialog = true }
                )
                NavTab.BACKUPS -> BackupsScreen(
                    backups = state.backups,
                    s = s,
                    formatSize = vm.backupManager::formatSize,
                    onCreate = { showBackupDialog = true },
                    onRestore = vm::restoreBackup,
                    onDelete = vm::deleteBackup
                )
                NavTab.TOOLS -> ToolsScreen(
                    state = state,
                    s = s,
                    onPickHashFile = { hashPicker.launch(arrayOf("*/*")) },
                    onOpenVersionFix = { showVersionFixDialog = true },
                    onViewAssets = { showAssetsDialog = true }
                )
                NavTab.LOGS -> LogsScreen(
                    logs = logs,
                    s = s,
                    onExport = vm.logger::exportText,
                    onClear = vm.logger::clear
                )
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            state = state,
            s = s,
            onLanguage = vm::setLanguage,
            onTheme = vm::setThemeMode,
            onSaveCustomPath = vm::saveCustomPath,
            onDismiss = { showSettings = false }
        )
    }

    if (showVersionFixDialog) {
        VersionFixDialog(
            detectedVersion = state.versionScan.detectedVersion ?: "",
            s = s,
            onApply = { find, replace ->
                showVersionFixDialog = false
                vm.applyVersionFix(find, replace)
            },
            onDismiss = { showVersionFixDialog = false }
        )
    }

    if (showAssetsDialog) {
        AlertDialog(
            onDismissRequest = { showAssetsDialog = false },
            title = { Text(s.viewAssetsFolder) },
            text = {
                val folders = state.versionScan.folderNames
                if (folders.isEmpty()) {
                    Text(s.dataFolderMissing)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(folders) { folder ->
                            Text(
                                text = "• $folder",
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAssetsDialog = false }) { Text(s.close) }
            }
        )
    }

    if (showBackupDialog) {
        var name by remember { mutableStateOf("Konami_ID") }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text(s.createBackup) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(s.backupNameHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    showBackupDialog = false
                    vm.createBackup(name)
                }) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) { Text(s.cancel) }
            }
        )
    }

    if (showDeleteConfigConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfigConfirm = false },
            title = { Text(s.actionDeleteConfig) },
            text = { Text(s.actionDeleteConfigDesc) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDeleteConfigConfirm = false
                        vm.deleteConfigFile()
                    }
                ) { Text(s.delete) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfigConfirm = false }) { Text(s.cancel) }
            }
        )
    }
}

@Composable
private fun HomeScreen(
    state: MainUiState,
    s: UiStrings,
    appendMode: Boolean,
    onAppendModeChange: (Boolean) -> Unit,
    onVersionFix: () -> Unit,
    onExtractTar: () -> Unit,
    onBackupId: () -> Unit,
    onDeleteConfig: () -> Unit,
    onViewAssets: () -> Unit
) {
    val env = state.environment
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(s.gameStatusTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    StatusRow(
                        ok = env?.isInstalled == true,
                        text = if (env?.isInstalled == true) s.gameDetected else s.gameNotDetected
                    )
                    Spacer(Modifier.height(4.dp))
                    StatusRow(
                        ok = env?.dataDir != null,
                        text = if (env?.dataDir != null) "${s.dataFolderFound}: ${env.dataDir.name}" else s.dataFolderMissing
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onViewAssets) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.viewAssetsFolder)
                    }
                }
            }
        }

        item {
            Text(s.quickActions, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }

        item {
            ActionCard(
                icon = Icons.Default.AutoFixHigh,
                title = s.actionVersionFix,
                subtitle = s.actionVersionFixDesc,
                onClick = onVersionFix
            )
        }

        item {
            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    ActionCardContent(
                        icon = Icons.Default.FolderZip,
                        title = s.actionExtractTar,
                        subtitle = s.actionExtractTarDesc,
                        onClick = onExtractTar
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = appendMode, onCheckedChange = onAppendModeChange)
                        Text(s.appendMode, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            ActionCard(
                icon = Icons.Default.Backup,
                title = s.actionBackupId,
                subtitle = s.actionBackupIdDesc,
                onClick = onBackupId
            )
        }

        item {
            ActionCard(
                icon = Icons.Default.DeleteOutline,
                title = s.actionDeleteConfig,
                subtitle = s.actionDeleteConfigDesc,
                onClick = onDeleteConfig
            )
        }
    }
}

@Composable
private fun BackupsScreen(
    backups: List<BackupItem>,
    s: UiStrings,
    formatSize: (Long) -> String,
    onCreate: () -> Unit,
    onRestore: (BackupItem) -> Unit,
    onDelete: (BackupItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(s.createBackup)
        }
        Spacer(Modifier.height(12.dp))
        if (backups.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(s.backupsEmpty, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(backups, key = { it.id }) { item ->
                    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(item.name, fontWeight = FontWeight.Bold)
                            Text(
                                "${item.createdAt} • ${formatSize(item.sizeBytes)} • ${item.type}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(onClick = { onRestore(item) }) {
                                    Text(s.restore)
                                }
                                TextButton(onClick = { onDelete(item) }) {
                                    Text(s.delete, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolsScreen(
    state: MainUiState,
    s: UiStrings,
    onPickHashFile: () -> Unit,
    onOpenVersionFix: () -> Unit,
    onViewAssets: () -> Unit
) {
    var referenceHash by remember { mutableStateOf("") }
    val normalizedComputed = state.computedHash.trim().lowercase()
    val normalizedRef = referenceHash.trim().lowercase()
    val hasComparison = normalizedComputed.isNotEmpty() && normalizedRef.isNotEmpty()

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.sha256Title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Button(onClick = onPickHashFile) {
                        Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.pickFile)
                    }
                    if (state.computedHash.isNotEmpty()) {
                        Text(s.computedHash, style = MaterialTheme.typography.labelMedium)
                        Text(
                            text = state.computedHash,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    OutlinedTextField(
                        value = referenceHash,
                        onValueChange = { referenceHash = it },
                        label = { Text(s.pasteHashHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (hasComparison) {
                        val match = normalizedComputed == normalizedRef
                        AssistChip(
                            onClick = {},
                            label = { Text(if (match) s.hashMatch else s.hashMismatch) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (match) Icons.Default.CheckCircle else Icons.Default.Error,
                                    contentDescription = null,
                                    tint = if (match) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                            }
                        )
                    }
                }
            }
        }
        item {
            ActionCard(
                icon = Icons.Default.AutoFixHigh,
                title = s.versionFixTitle,
                subtitle = state.versionScan.detectedVersion?.let { "Detected: $it" } ?: s.actionVersionFixDesc,
                onClick = onOpenVersionFix
            )
        }
        item {
            ActionCard(
                icon = Icons.Default.FolderOpen,
                title = s.viewAssetsFolder,
                subtitle = "${state.versionScan.folderNames.size} folder(s)",
                onClick = onViewAssets
            )
        }
    }
}

@Composable
private fun LogsScreen(
    logs: List<LogEntry>,
    s: UiStrings,
    onExport: () -> String,
    onClear: () -> Unit
) {
    var filter by remember { mutableStateOf<LogLevel?>(null) }
    val clipboard = LocalClipboardManager.current
    val visible = remember(logs, filter) {
        if (filter == null) logs else logs.filter { it.level == filter }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(onExport())) }) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(s.copyAll)
            }
            TextButton(onClick = onClear) { Text(s.clearLogs) }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text(s.filterAll) })
            FilterChip(selected = filter == LogLevel.SUCCESS, onClick = { filter = LogLevel.SUCCESS }, label = { Text(s.filterSuccess) })
            FilterChip(selected = filter == LogLevel.WARNING, onClick = { filter = LogLevel.WARNING }, label = { Text(s.filterWarning) })
            FilterChip(selected = filter == LogLevel.ERROR, onClick = { filter = LogLevel.ERROR }, label = { Text(s.filterError) })
        }
        Spacer(Modifier.height(10.dp))
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(s.logsEmpty, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(visible, key = { it.id }) { entry ->
                    val badgeColor = when (entry.level) {
                        LogLevel.SUCCESS -> MaterialTheme.colorScheme.primary
                        LogLevel.WARNING -> MaterialTheme.colorScheme.secondary
                        LogLevel.ERROR -> MaterialTheme.colorScheme.error
                        LogLevel.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(
                                text = "[${entry.timestamp}] [${entry.tag}]",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor
                            )
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsDialog(
    state: MainUiState,
    s: UiStrings,
    onLanguage: (AppLanguage) -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onSaveCustomPath: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var customPath by remember { mutableStateOf(state.customPath) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.settings) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(s.language, style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.language == AppLanguage.AR,
                        onClick = { onLanguage(AppLanguage.AR) },
                        label = { Text("العربية") }
                    )
                    FilterChip(
                        selected = state.language == AppLanguage.EN,
                        onClick = { onLanguage(AppLanguage.EN) },
                        label = { Text("English") }
                    )
                }
                Text(s.theme, style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = state.themeMode == ThemeMode.DARK,
                        onClick = { onTheme(ThemeMode.DARK) },
                        label = { Text(s.themeDark) }
                    )
                    FilterChip(
                        selected = state.themeMode == ThemeMode.LIGHT,
                        onClick = { onTheme(ThemeMode.LIGHT) },
                        label = { Text(s.themeLight) }
                    )
                    FilterChip(
                        selected = state.themeMode == ThemeMode.SYSTEM,
                        onClick = { onTheme(ThemeMode.SYSTEM) },
                        label = { Text(s.themeSystem) }
                    )
                }
                OutlinedTextField(
                    value = customPath,
                    onValueChange = { customPath = it },
                    label = { Text(s.customPathLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    s.aboutDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onSaveCustomPath(customPath)
                onDismiss()
            }) { Text(s.save) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.close) }
        }
    )
}

@Composable
private fun VersionFixDialog(
    detectedVersion: String,
    s: UiStrings,
    onApply: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var find by remember { mutableStateOf(detectedVersion) }
    var replace by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.versionFixTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = find,
                    onValueChange = { find = it },
                    label = { Text(s.findLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = replace,
                    onValueChange = { replace = it },
                    label = { Text(s.replaceLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onApply(find.trim(), replace.trim()) }) { Text(s.applyRename) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}

@Composable
private fun StatusRow(ok: Boolean, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (ok) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = null,
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ActionCardContent(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun queryFileName(context: android.content.Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()
