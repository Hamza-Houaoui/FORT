package com.the412banner.bfe.ui.screens.home

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.viewinterop.AndroidView
import com.the412banner.bfe.R
import com.the412banner.bfe.syncthing.StIndicator
import com.the412banner.bfe.syncthing.indicator
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.filled.Language
import com.the412banner.bfe.core.StringUtils
import com.the412banner.bfe.syncthing.StDevice
import com.the412banner.bfe.syncthing.StFolder
import com.the412banner.bfe.syncthing.StOptions
import com.the412banner.bfe.syncthing.SyncthingManager
import com.the412banner.bfe.syncthing.SyncthingPrefs
import com.the412banner.bfe.syncthing.SyncthingRunState
import com.the412banner.bfe.ui.screens.FileManagerScreen
import com.the412banner.bfe.ui.screens.server.QrCodeImage
import com.the412banner.bfe.ui.theme.MetroFont
import com.the412banner.bfe.ui.theme.MetroToggle
import com.the412banner.bfe.util.AppSnackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Full native Windows Phone Metro Syncthing tab inside FORT:
 *  - Pure OLED #000000 / #FFFFFF ground, 0.dp sharp tiles, Selawik typography
 *  - Live daemon status, transfer speeds, circular-outlined WP action strip
 *  - Battery optimization exemption helper for reliable 24/7 background sync
 *  - Incoming peer/folder share requests with 1-tap accept/ignore
 *  - Folders (tap opens in FORT File Manager, edit opens full Metro Folder Editor + .stignore)
 *  - Devices (add/edit/pause/remove peers)
 *  - Native Metro Device ID + QR Code, Settings (Wi-Fi only, Mobile data, Charging, Boot, Engine), and Logs
 */
@Composable
internal fun SyncthingTab(
    onOpenFolder: (FmLocationRequest) -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val snap by SyncthingManager.state.collectAsState()

    DisposableEffect(Unit) {
        SyncthingManager.uiVisible = true
        if (SyncthingPrefs.isEnabled(context) && snap.runState == SyncthingRunState.STOPPED) {
            SyncthingManager.start(context)
        }
        onDispose { SyncthingManager.uiVisible = false }
    }

    var showQr by remember { mutableStateOf(false) }
    var showWebGui by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var editFolder by remember { mutableStateOf<StFolder?>(null) }
    var isNewFolder by remember { mutableStateOf(false) }
    var editDevice by remember { mutableStateOf<StDevice?>(null) }
    var isNewDevice by remember { mutableStateOf(false) }
    var ignoreFolder by remember { mutableStateOf<StFolder?>(null) }

    val batteryOptimized = remember(snap.runState) {
        val pm = context.getSystemService(PowerManager::class.java)
        pm != null && !pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    val isRunning = snap.runState == SyncthingRunState.RUNNING
    val isActive = snap.runState == SyncthingRunState.RUNNING ||
        snap.runState == SyncthingRunState.STARTING ||
        snap.runState == SyncthingRunState.WAITING_CONDITIONS

    val headline = when (snap.runState) {
        SyncthingRunState.RUNNING -> {
            if (snap.folders.any { it.state == "syncing" }) "syncing"
            else if (snap.folders.any { it.state == "scanning" }) "scanning"
            else "running"
        }
        SyncthingRunState.STARTING -> "starting…"
        SyncthingRunState.WAITING_CONDITIONS -> snap.statusDetail.lowercase()
        SyncthingRunState.STOPPED -> "stopped"
        SyncthingRunState.ERROR -> "error"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "st_eco_status") {
            EcosystemStatusStrip(showTailscale = true, showSyncthing = false, showLocalSend = true, showKde = true)
        }
        // ── Live Status & Power Action Strip ──
        item(key = "st_header") {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val ind = snap.indicator()
                    Icon(
                        painter = painterResource(R.drawable.ic_syncthing),
                        contentDescription = "Syncthing status",
                        tint = if (ind == StIndicator.IDLE) cs.onBackground else Color(ind.argb),
                        modifier = Modifier.size(34.dp).padding(bottom = 2.dp),
                    )
                    if (ind == StIndicator.TRANSFER) {
                        Column(Modifier.padding(start = 2.dp, bottom = 2.dp)) {
                            if (snap.totalOutBps > 2048) Text("↑", fontSize = 14.sp, lineHeight = 14.sp, color = Color(ind.argb))
                            if (snap.totalInBps > 2048) Text("↓", fontSize = 14.sp, lineHeight = 14.sp, color = Color(ind.argb))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = headline,
                        fontFamily = MetroFont,
                        fontWeight = FontWeight.Light,
                        fontSize = 34.sp,
                        lineHeight = 38.sp,
                        color = if (snap.runState == SyncthingRunState.ERROR) cs.error else cs.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (snap.version.isNotBlank()) {
                        Text(
                            text = snap.version,
                            fontFamily = MetroFont,
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                val speedText = if (isRunning && (snap.totalInBps > 0 || snap.totalOutBps > 0)) {
                    " · ↓ ${StringUtils.formatBytes(snap.totalInBps)}/s  ↑ ${StringUtils.formatBytes(snap.totalOutBps)}/s"
                } else ""
                Text(
                    text = "${snap.statusDetail}$speedText",
                    fontFamily = MetroFont,
                    fontSize = 14.sp,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    modifier = Modifier.padding(top = 2.dp),
                )
                if (!snap.errorMessage.isNullOrBlank()) {
                    Text(
                        text = snap.errorMessage!!,
                        fontFamily = MetroFont,
                        fontSize = 13.sp,
                        color = cs.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StCircleAction(
                        icon = Icons.Filled.PowerSettingsNew,
                        label = if (isActive) "stop" else "start",
                        active = isActive,
                        onClick = {
                            if (isActive) SyncthingManager.stop(context) else SyncthingManager.start(context)
                        },
                    )
                    StCircleAction(
                        icon = Icons.Filled.Refresh,
                        label = "rescan",
                        enabled = isRunning,
                        onClick = {
                            scope.launch(Dispatchers.IO) { SyncthingManager.api(context).rescan(null) }
                            AppSnackbar.show(context, "Rescanning all folders…")
                        },
                    )
                    StCircleAction(
                        icon = Icons.Filled.QrCode,
                        label = "device id",
                        onClick = {
                            if (snap.myId.isNotBlank()) showQr = true
                            else AppSnackbar.show(context, "Start Syncthing first — the Device ID appears once it is running")
                        },
                    )
                    StCircleAction(
                        icon = Icons.Filled.Language,
                        label = "web gui",
                        onClick = {
                            if (isRunning) showWebGui = true
                            else AppSnackbar.show(context, "Start Syncthing first to open Web GUI")
                        },
                    )
                    StCircleAction(
                        icon = Icons.Filled.Settings,
                        label = "settings",
                        onClick = { showSettings = true },
                    )
                    StCircleAction(
                        icon = Icons.Filled.Description,
                        label = "logs",
                        onClick = { showLogs = true },
                    )
                }
            }
        }

        // ── Battery Optimization Guard ──
        if (batteryOptimized) {
            item(key = "st_battery_guard") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, cs.primary)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "BACKGROUND RELIABILITY",
                        fontFamily = MetroFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        color = cs.primary,
                    )
                    Text(
                        text = "Disable battery optimization for FORT so Android never kills Syncthing in the background.",
                        fontFamily = MetroFont,
                        fontSize = 13.sp,
                        color = cs.onBackground,
                        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                    )
                    StMetroButton("allow unrestricted background") {
                        requestIgnoreBatteryOptimization(context)
                    }
                }
            }
        }

        // ── Incoming Requests (Pending Devices & Folders) ──
        if (snap.pendingDevices.isNotEmpty() || snap.pendingFolders.isNotEmpty()) {
            item(key = "st_hdr_pending") {
                StSectionLabel("INCOMING REQUESTS")
            }
            items(snap.pendingDevices, key = { "pdev:${it.id}" }) { pd ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(cs.surfaceContainerHigh)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "Device: ${pd.name.ifBlank { pd.id.take(7) }}",
                        fontFamily = MetroFont,
                        fontSize = 17.sp,
                        color = cs.onBackground,
                    )
                    Text(
                        text = pd.id,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StMetroButton("accept", accent = true) {
                            isNewDevice = true
                            editDevice = StDevice(id = pd.id, name = pd.name)
                        }
                        StMetroButton("ignore") {
                            scope.launch(Dispatchers.IO) { SyncthingManager.api(context).dismissPendingDevice(pd.id) }
                        }
                    }
                }
            }
            items(snap.pendingFolders, key = { "pfol:${it.id}:${it.offeredByDeviceId}" }) { pf ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(cs.surfaceContainerHigh)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "Folder: ${pf.label}",
                        fontFamily = MetroFont,
                        fontSize = 17.sp,
                        color = cs.onBackground,
                    )
                    Text(
                        text = "Shared by ${pf.offeredByName} (ID: ${pf.id})",
                        fontFamily = MetroFont,
                        fontSize = 13.sp,
                        color = cs.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StMetroButton("accept", accent = true) {
                            val defaultPath = File(Environment.getExternalStorageDirectory(), pf.label).absolutePath
                            isNewFolder = true
                            editFolder = StFolder(
                                id = pf.id,
                                label = pf.label,
                                path = defaultPath,
                                deviceIds = listOf(pf.offeredByDeviceId),
                            )
                        }
                        StMetroButton("ignore") {
                            scope.launch(Dispatchers.IO) {
                                SyncthingManager.api(context).dismissPendingFolder(pf.id, pf.offeredByDeviceId)
                            }
                        }
                    }
                }
            }
        }

        // ── FOLDERS ──
        item(key = "st_hdr_folders") {
            StSectionLabel("FOLDERS")
        }
        if (snap.folders.isEmpty() && !isRunning) {
            item(key = "st_folders_hint") {
                Text(
                    text = "Tap Start above to launch Syncthing and manage synced folders.",
                    fontFamily = MetroFont,
                    fontSize = 14.sp,
                    color = cs.onSurfaceVariant,
                )
            }
        }
        items(snap.folders, key = { "fol:${it.id}" }) { folder ->
            StFolderRow(
                folder = folder,
                onOpen = {
                    val dir = File(folder.path)
                    if (dir.exists()) onOpenFolder(FmLocationRequest.folder(dir))
                    else AppSnackbar.show(context, "Folder not created yet: ${folder.path}")
                },
                onEdit = {
                    isNewFolder = false
                    editFolder = folder
                },
            )
        }
        if (isRunning) {
            item(key = "st_add_folder") {
                StAddRow("Add folder", "Sync a folder on this device") {
                    val randId = UUID.randomUUID().toString().replace("-", "").take(10)
                    val defaultDir = File(Environment.getExternalStorageDirectory(), "Sync").absolutePath
                    isNewFolder = true
                    editFolder = StFolder(id = randId, label = "Sync", path = defaultDir)
                }
            }
        }

        // ── DEVICES ──
        item(key = "st_hdr_devices") {
            StSectionLabel("DEVICES")
        }
        if (snap.devices.isEmpty() && isRunning) {
            item(key = "st_devices_empty") {
                Text(
                    text = "No remote devices paired yet. Share your Device ID or add a device below.",
                    fontFamily = MetroFont,
                    fontSize = 14.sp,
                    color = cs.onSurfaceVariant,
                )
            }
        }
        items(snap.devices, key = { "dev:${it.id}" }) { device ->
            StDeviceRow(
                device = device,
                onEdit = {
                    isNewDevice = false
                    editDevice = device
                },
            )
        }
        if (isRunning) {
            item(key = "st_add_device") {
                StAddRow("Add device", "Pair a PC, server, or another phone") {
                    isNewDevice = true
                    editDevice = StDevice(id = "", name = "")
                }
            }
        }
    }

    // ── Full-Screen Windows Phone Metro Overlays ──
    if (showQr && snap.myId.isNotBlank()) {
        StDeviceIdDialog(deviceId = snap.myId, onDismiss = { showQr = false })
    }
    if (showWebGui) {
        StWebGuiDialog(url = "http://${SyncthingPrefs.GUI_ADDRESS}", onDismiss = { showWebGui = false })
    }
    if (showSettings) {
        StSettingsDialog(
            options = snap.options,
            myId = snap.myId,
            isRunning = isRunning,
            onOpenWebGui = { showSettings = false; showWebGui = true },
            onDismiss = { showSettings = false },
        )
    }
    if (showLogs) {
        StLogsDialog(logs = snap.logs, onDismiss = { showLogs = false })
    }
    editFolder?.let { f ->
        StFolderEditorDialog(
            initial = f,
            isNew = isNewFolder,
            allDevices = snap.devices,
            myId = snap.myId,
            onOpenIgnores = { ignoreFolder = f },
            onDismiss = { editFolder = null },
        )
    }
    ignoreFolder?.let { f ->
        StIgnoreEditorDialog(folder = f, onDismiss = { ignoreFolder = null })
    }
    editDevice?.let { d ->
        StDeviceEditorDialog(
            initial = d,
            isNew = isNewDevice,
            onDismiss = { editDevice = null },
        )
    }
}

// ── Reusable Metro Building Blocks ──────────────────────────────────────────────────────────────

@Composable
private fun StSectionLabel(text: String) {
    Text(
        text = text,
        fontFamily = MetroFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        letterSpacing = 1.2.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
    )
}

@Composable
private fun StCircleAction(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val fg = when {
        !enabled -> cs.onSurfaceVariant.copy(alpha = 0.32f)
        active -> cs.primary
        else -> cs.onBackground
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .border(2.dp, fg, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            fontFamily = MetroFont,
            fontSize = 11.sp,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun StMetroButton(label: String, accent: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val border = when {
        danger -> cs.error
        accent -> cs.primary
        else -> cs.onBackground
    }
    val bg = if (accent) cs.primary else Color.Transparent
    val fg = when {
        accent -> Color.White
        danger -> cs.error
        else -> cs.onBackground
    }
    Box(
        modifier = Modifier
            .background(bg)
            .border(2.dp, border)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            fontFamily = MetroFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = fg,
        )
    }
}

@Composable
private fun StFolderRow(folder: StFolder, onOpen: () -> Unit, onEdit: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tileBg = when {
        folder.error.isNotBlank() -> cs.error
        folder.paused -> cs.surfaceContainerHigh
        else -> cs.primary
    }
    val tileFg = if (folder.paused && folder.error.isBlank()) cs.onSurface else Color.White
    val stateLabel = when {
        folder.error.isNotBlank() -> "Error: ${folder.error}"
        folder.paused -> "Paused"
        folder.state == "syncing" -> "Syncing ${folder.syncPercent}%"
        folder.state == "scanning" -> "Scanning…"
        folder.state == "idle" && folder.needFiles == 0L -> "Up to date"
        folder.needFiles > 0L -> "Out of sync (${folder.needFiles} left)"
        else -> folder.state.replaceFirstChar { it.uppercase() }
    }
    val stats = listOfNotNull(
        stateLabel,
        folder.globalFiles.takeIf { it > 0 }?.let { "$it files" },
        folder.globalBytes.takeIf { it > 0 }?.let { StringUtils.formatBytes(it) },
    ).joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(48.dp).background(tileBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (folder.state == "syncing") Icons.Filled.Sync else Icons.Filled.Folder,
                contentDescription = null,
                tint = tileFg,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folder.displayName,
                fontFamily = MetroFont,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                color = cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stats,
                fontFamily = MetroFont,
                fontSize = 13.sp,
                color = if (folder.error.isNotBlank()) cs.error else cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (folder.state == "syncing" && !folder.paused) {
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(3.dp).background(cs.outlineVariant)) {
                    Box(Modifier.fillMaxWidth((folder.syncPercent / 100f).coerceIn(0f, 1f)).height(3.dp).background(cs.primary))
                }
            }
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.Edit, contentDescription = "Edit folder", tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun StDeviceRow(device: StDevice, onEdit: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tileBg = if (device.connected && !device.paused) cs.primary else cs.surfaceContainerHigh
    val tileFg = if (device.connected && !device.paused) Color.White else cs.onSurface
    val status = when {
        device.paused -> "Paused"
        device.connected && device.completionPct < 100 -> "Syncing ${device.completionPct}%"
        device.connected -> {
            val spd = if (device.inBps > 0 || device.outBps > 0) {
                " · ↓${StringUtils.formatBytes(device.inBps)}/s ↑${StringUtils.formatBytes(device.outBps)}/s"
            } else ""
            "Connected$spd"
        }
        else -> "Disconnected"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(48.dp).background(tileBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Computer, contentDescription = null, tint = tileFg, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.displayName,
                fontFamily = MetroFont,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                color = cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = status,
                fontFamily = MetroFont,
                fontSize = 13.sp,
                color = if (device.connected) cs.primary else cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.Edit, contentDescription = "Edit device", tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun StAddRow(title: String, subtitle: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(48.dp).background(cs.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = cs.onSurface, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontFamily = MetroFont, fontSize = 20.sp, lineHeight = 24.sp, color = cs.onBackground)
            Text(subtitle, fontFamily = MetroFont, fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
    }
}

// ── Full-Screen Metro Overlays (QR, Folder Editor, .stignore, Device Editor, Settings, Logs) ──

@Composable
private fun MetroFullOverlay(
    title: String,
    kicker: String = "SYNCTHING",
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(cs.background)
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 20.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = cs.onBackground)
                }
                Text(
                    text = kicker,
                    fontFamily = MetroFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    letterSpacing = 1.6.sp,
                    color = cs.primary,
                )
            }
            Text(
                text = title.lowercase(),
                fontFamily = MetroFont,
                fontWeight = FontWeight.Light,
                fontSize = 36.sp,
                lineHeight = 40.sp,
                color = cs.onBackground,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
            )
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun StDeviceIdDialog(deviceId: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    MetroFullOverlay(title = "device id", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            QrCodeImage(text = deviceId, size = 220.dp)
            Spacer(Modifier.height(18.dp))
            Text(
                text = deviceId,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                color = cs.onBackground,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cs.surfaceContainerHigh)
                    .padding(14.dp),
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StMetroButton("copy id", accent = true) {
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm?.setPrimaryClip(ClipData.newPlainText("Syncthing Device ID", deviceId))
                    AppSnackbar.show(context, "Device ID copied")
                }
                StMetroButton("share") {
                    val share = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, deviceId)
                    runCatching { context.startActivity(Intent.createChooser(share, "Share Device ID")) }
                }
            }
        }
    }
}

@Composable
private fun StFolderEditorDialog(
    initial: StFolder,
    isNew: Boolean,
    allDevices: List<StDevice>,
    myId: String,
    onOpenIgnores: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var label by remember { mutableStateOf(initial.label) }
    var id by remember { mutableStateOf(initial.id) }
    var path by remember { mutableStateOf(initial.path) }
    var type by remember { mutableStateOf(initial.type) }
    var paused by remember { mutableStateOf(initial.paused) }
    var watch by remember { mutableStateOf(initial.fsWatcherEnabled) }
    var rescanS by remember { mutableStateOf(initial.rescanIntervalS.toString()) }
    var verType by remember { mutableStateOf(initial.versioningType) }
    var verKeep by remember { mutableStateOf(initial.versioningKeep.toString()) }
    var sharedWith by remember { mutableStateOf(initial.deviceIds.toSet()) }
    var pickingPath by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    if (pickingPath) {
        Dialog(onDismissRequest = { pickingPath = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            BackHandler { pickingPath = false }
            Column(Modifier.fillMaxSize().background(cs.background)) {
                FileManagerScreen(
                    pickMode = true,
                    pickDirMode = true,
                    initialDir = File(path).takeIf { it.exists() },
                    pickerTitle = "Choose sync folder",
                    onPick = { dir ->
                        path = dir.absolutePath
                        if (label.isBlank() || label == "Sync") label = dir.name
                        pickingPath = false
                    },
                )
            }
        }
        return
    }

    MetroFullOverlay(title = if (isNew) "add folder" else "edit folder", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Folder label", fontFamily = MetroFont) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = id,
                onValueChange = { if (isNew) id = it },
                enabled = isNew,
                label = { Text("Folder ID", fontFamily = MetroFont) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text("Path", fontFamily = MetroFont) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                StMetroButton("browse") { pickingPath = true }
            }

            StSectionLabel("FOLDER TYPE")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("sendreceive" to "Send & Receive", "sendonly" to "Send Only", "receiveonly" to "Receive Only").forEach { (k, t) ->
                    val sel = type == k
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (sel) cs.primary else Color.Transparent)
                            .border(1.5.dp, if (sel) cs.primary else cs.outline)
                            .clickable { type = k }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t, fontFamily = MetroFont, fontSize = 12.sp, color = if (sel) Color.White else cs.onBackground, maxLines = 1)
                    }
                }
            }

            if (allDevices.isNotEmpty()) {
                StSectionLabel("SHARE WITH DEVICES")
                allDevices.forEach { dev ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                sharedWith = if (dev.id in sharedWith) sharedWith - dev.id else sharedWith + dev.id
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = dev.id in sharedWith,
                            onCheckedChange = { c -> sharedWith = if (c) sharedWith + dev.id else sharedWith - dev.id },
                        )
                        Text(dev.displayName, fontFamily = MetroFont, fontSize = 16.sp, color = cs.onBackground)
                    }
                }
            }

            StSectionLabel("FILE VERSIONING")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("" to "None", "trashcan" to "Trash Can", "simple" to "Simple", "staggered" to "Staggered").forEach { (k, t) ->
                    val sel = verType == k
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (sel) cs.primary else Color.Transparent)
                            .border(1.5.dp, if (sel) cs.primary else cs.outline)
                            .clickable { verType = k }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t, fontFamily = MetroFont, fontSize = 12.sp, color = if (sel) Color.White else cs.onBackground, maxLines = 1)
                    }
                }
            }
            if (verType == "trashcan" || verType == "simple") {
                OutlinedTextField(
                    value = verKeep,
                    onValueChange = { verKeep = it.filter { c -> c.isDigit() } },
                    label = { Text(if (verType == "trashcan") "Clean out after (days)" else "Keep versions", fontFamily = MetroFont) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            StToggleRow("Watch for changes", watch) { watch = it }
            StToggleRow("Paused", paused) { paused = it }
            OutlinedTextField(
                value = rescanS,
                onValueChange = { rescanS = it.filter { c -> c.isDigit() } },
                label = { Text("Full rescan interval (seconds)", fontFamily = MetroFont) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (!isNew) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StMetroButton("edit .stignore") { onOpenIgnores() }
                    StMetroButton("rescan now") {
                        scope.launch(Dispatchers.IO) { SyncthingManager.api(context).rescan(id) }
                        AppSnackbar.show(context, "Rescanning ${label.ifBlank { id }}…")
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StMetroButton(if (saving) "saving…" else "save", accent = true) {
                    if (saving || id.isBlank() || path.isBlank()) return@StMetroButton
                    saving = true
                    val updated = initial.copy(
                        id = id.trim(),
                        label = label.trim().ifBlank { id.trim() },
                        path = path.trim(),
                        type = type,
                        paused = paused,
                        fsWatcherEnabled = watch,
                        rescanIntervalS = rescanS.toIntOrNull() ?: 3600,
                        versioningType = verType,
                        versioningKeep = verKeep.toIntOrNull() ?: 5,
                        deviceIds = sharedWith.toList(),
                    )
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { SyncthingManager.api(context).putFolder(updated, myId) }
                        saving = false
                        res.fold(
                            onSuccess = { AppSnackbar.show(context, "Folder saved"); onDismiss() },
                            onFailure = { AppSnackbar.show(context, it.message ?: "Save failed") },
                        )
                    }
                }
                if (!isNew) {
                    StMetroButton("remove", danger = true) {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { SyncthingManager.api(context).deleteFolder(id) }
                            res.fold(
                                onSuccess = { AppSnackbar.show(context, "Folder removed from Syncthing"); onDismiss() },
                                onFailure = { AppSnackbar.show(context, it.message ?: "Remove failed") },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StIgnoreEditorDialog(folder: StFolder, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(folder.id) {
        val lines = withContext(Dispatchers.IO) { SyncthingManager.api(context).getIgnores(folder.id) }
        text = lines.joinToString("\n")
        loaded = true
    }

    MetroFullOverlay(title = ".stignore", kicker = folder.displayName.uppercase(), onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "One ignore pattern per line (e.g. *.tmp, cache/, (?d).DS_Store).",
                fontFamily = MetroFont,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                enabled = loaded,
                modifier = Modifier.fillMaxWidth().weight(1f),
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
            )
            StMetroButton("save .stignore", accent = true) {
                scope.launch {
                    val lines = text.lines().map { it.trimEnd() }.filter { it.isNotEmpty() }
                    val res = withContext(Dispatchers.IO) { SyncthingManager.api(context).setIgnores(folder.id, lines) }
                    res.fold(
                        onSuccess = { AppSnackbar.show(context, "Ignore patterns saved"); onDismiss() },
                        onFailure = { AppSnackbar.show(context, it.message ?: "Failed to save") },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StDeviceEditorDialog(
    initial: StDevice,
    isNew: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var id by remember { mutableStateOf(initial.id) }
    var name by remember { mutableStateOf(initial.name) }
    var paused by remember { mutableStateOf(initial.paused) }
    var introducer by remember { mutableStateOf(initial.introducer) }
    var autoAccept by remember { mutableStateOf(initial.autoAcceptFolders) }
    var compression by remember { mutableStateOf(initial.compression) }
    var addresses by remember { mutableStateOf(initial.addresses.joinToString(", ")) }
    var saving by remember { mutableStateOf(false) }

    MetroFullOverlay(title = if (isNew) "add device" else "edit device", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = id,
                    onValueChange = { if (isNew) id = it },
                    enabled = isNew,
                    label = { Text("Device ID", fontFamily = MetroFont) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                if (isNew) {
                    StMetroButton("paste") {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                        if (!clip.isNullOrBlank()) id = clip
                    }
                }
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Device name", fontFamily = MetroFont) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = addresses,
                onValueChange = { addresses = it },
                label = { Text("Addresses (comma-separated, e.g. dynamic)", fontFamily = MetroFont) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            StSectionLabel("COMPRESSION")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("metadata" to "Metadata", "always" to "All Data", "never" to "Off").forEach { (k, t) ->
                    val sel = compression == k
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (sel) cs.primary else Color.Transparent)
                            .border(1.5.dp, if (sel) cs.primary else cs.outline)
                            .clickable { compression = k }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t, fontFamily = MetroFont, fontSize = 13.sp, color = if (sel) Color.White else cs.onBackground)
                    }
                }
            }

            StToggleRow("Introducer", introducer) { introducer = it }
            StToggleRow("Auto accept folders", autoAccept) { autoAccept = it }
            StToggleRow("Paused", paused) { paused = it }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StMetroButton(if (saving) "saving…" else "save", accent = true) {
                    if (saving || id.isBlank()) return@StMetroButton
                    saving = true
                    val updated = initial.copy(
                        id = id.trim(),
                        name = name.trim(),
                        paused = paused,
                        introducer = introducer,
                        autoAcceptFolders = autoAccept,
                        compression = compression,
                        addresses = addresses.split(',').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("dynamic") },
                    )
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { SyncthingManager.api(context).putDevice(updated) }
                        saving = false
                        res.fold(
                            onSuccess = { AppSnackbar.show(context, "Device saved"); onDismiss() },
                            onFailure = { AppSnackbar.show(context, it.message ?: "Save failed") },
                        )
                    }
                }
                if (!isNew) {
                    StMetroButton("remove", danger = true) {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { SyncthingManager.api(context).deleteDevice(id) }
                            res.fold(
                                onSuccess = { AppSnackbar.show(context, "Device removed"); onDismiss() },
                                onFailure = { AppSnackbar.show(context, it.message ?: "Remove failed") },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StSettingsDialog(
    options: StOptions,
    myId: String,
    isRunning: Boolean,
    onOpenWebGui: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var wifiOnly by remember { mutableStateOf(SyncthingPrefs.isWifiOnly(context)) }
    var mobileData by remember { mutableStateOf(SyncthingPrefs.allowMobileData(context)) }
    var chargingOnly by remember { mutableStateOf(SyncthingPrefs.isChargingOnly(context)) }
    var startOnBoot by remember { mutableStateOf(SyncthingPrefs.startOnBoot(context)) }

    var deviceName by remember { mutableStateOf(options.deviceName) }
    var globalDisc by remember { mutableStateOf(options.globalAnnounceEnabled) }
    var localDisc by remember { mutableStateOf(options.localAnnounceEnabled) }
    var relays by remember { mutableStateOf(options.relaysEnabled) }
    var nat by remember { mutableStateOf(options.natEnabled) }
    var maxSend by remember { mutableStateOf(options.maxSendKbps.toString()) }
    var maxRecv by remember { mutableStateOf(options.maxRecvKbps.toString()) }

    MetroFullOverlay(title = "settings", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StSectionLabel("RUN CONDITIONS")
            StToggleRow("Run on Wi-Fi only", wifiOnly) { v ->
                wifiOnly = v
                mobileData = !v
                SyncthingPrefs.setWifiOnly(context, v)
                SyncthingPrefs.setAllowMobileData(context, !v)
                SyncthingManager.recheckConditions(context)
            }
            StToggleRow("Allow mobile data (4G / 5G)", mobileData) { v ->
                mobileData = v
                wifiOnly = !v
                SyncthingPrefs.setAllowMobileData(context, v)
                SyncthingManager.recheckConditions(context)
            }
            StToggleRow("Run only while charging", chargingOnly) { v ->
                chargingOnly = v
                SyncthingPrefs.setChargingOnly(context, v)
                SyncthingManager.recheckConditions(context)
            }
            StToggleRow("Start automatically on boot", startOnBoot) { v ->
                startOnBoot = v
                SyncthingPrefs.setStartOnBoot(context, v)
            }

            StMetroButton("disable battery optimization") {
                requestIgnoreBatteryOptimization(context)
            }

            if (isRunning) {
                StSectionLabel("SYNCTHING ENGINE")
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it },
                    label = { Text("This device name", fontFamily = MetroFont) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                StToggleRow("Global discovery", globalDisc) { globalDisc = it }
                StToggleRow("Local discovery", localDisc) { localDisc = it }
                StToggleRow("Relaying", relays) { relays = it }
                StToggleRow("NAT traversal (UPnP)", nat) { nat = it }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = maxSend,
                        onValueChange = { maxSend = it.filter { c -> c.isDigit() } },
                        label = { Text("Max send KB/s (0=∞)", fontFamily = MetroFont) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = maxRecv,
                        onValueChange = { maxRecv = it.filter { c -> c.isDigit() } },
                        label = { Text("Max recv KB/s (0=∞)", fontFamily = MetroFont) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StMetroButton("save engine options", accent = true) {
                        val newOpts = StOptions(
                            deviceName = deviceName,
                            globalAnnounceEnabled = globalDisc,
                            localAnnounceEnabled = localDisc,
                            relaysEnabled = relays,
                            natEnabled = nat,
                            maxSendKbps = maxSend.toIntOrNull() ?: 0,
                            maxRecvKbps = maxRecv.toIntOrNull() ?: 0,
                        )
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { SyncthingManager.api(context).patchOptions(newOpts, myId) }
                            res.fold(
                                onSuccess = { AppSnackbar.show(context, "Syncthing options saved") },
                                onFailure = { AppSnackbar.show(context, it.message ?: "Failed") },
                            )
                        }
                    }
                    StMetroButton("restart") {
                        SyncthingManager.restart(context)
                        AppSnackbar.show(context, "Restarting Syncthing…")
                    }
                }

                StSectionLabel("ADVANCED")
                StMetroButton("open web gui (${SyncthingPrefs.GUI_ADDRESS})") {
                    onOpenWebGui()
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun StWebGuiDialog(url: String, onDismiss: () -> Unit) {
    MetroFullOverlay(title = "web gui", onDismiss = onDismiss) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    webViewClient = WebViewClient()
                    loadUrl(url)
                }
            },
        )
    }
}

@Composable
private fun StLogsDialog(logs: List<String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    MetroFullOverlay(title = "logs", onDismiss = onDismiss) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                StMetroButton("copy logs") {
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm?.setPrimaryClip(ClipData.newPlainText("Syncthing logs", logs.joinToString("\n")))
                    AppSnackbar.show(context, "Logs copied")
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier.fillMaxSize().background(cs.surfaceContainerHigh).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (logs.isEmpty()) {
                    item {
                        Text("No log lines yet.", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = cs.onSurfaceVariant)
                    }
                } else {
                    items(logs.reversed()) { line ->
                        Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = cs.onBackground)
                    }
                }
            }
        }
    }
}

@Composable
private fun StToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontFamily = MetroFont,
            fontSize = 17.sp,
            color = cs.onBackground,
            modifier = Modifier.weight(1f),
        )
        MetroToggle(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@SuppressLint("BatteryLife")
private fun requestIgnoreBatteryOptimization(context: Context) {
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
