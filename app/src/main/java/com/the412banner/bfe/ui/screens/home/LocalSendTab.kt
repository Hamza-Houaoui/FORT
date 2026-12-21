package com.the412banner.bfe.ui.screens.home

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.the412banner.bfe.core.StringUtils
import com.the412banner.bfe.localsend.LocalSendManager
import com.the412banner.bfe.localsend.LocalSendPrefs
import com.the412banner.bfe.localsend.LsIncomingRequest
import com.the412banner.bfe.localsend.LsPeer
import com.the412banner.bfe.ui.screens.FileManagerScreen
import com.the412banner.bfe.ui.screens.OutlinedAlertDialog
import com.the412banner.bfe.ui.theme.MetroFont
import com.the412banner.bfe.ui.theme.MetroProgressDots
import com.the412banner.bfe.ui.theme.MetroToggle
import com.the412banner.bfe.util.AppSnackbar
import java.io.File

/** Shared Metro status strip showing live Active/Off indicators for ecosystem services across FORT tabs. */
@Composable
internal fun EcosystemStatusStrip(
    showTailscale: Boolean,
    showSyncthing: Boolean,
    showLocalSend: Boolean,
    showKde: Boolean,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val tsSnap by com.the412banner.bfe.tailscale.TailscaleManager.state.collectAsState()
    val stSnap by com.the412banner.bfe.syncthing.SyncthingManager.state.collectAsState()
    val lsSnap by LocalSendManager.state.collectAsState()
    val ecoSnap by com.the412banner.bfe.ecosystem.EcosystemClient.stateFlow.collectAsState()

    if (showKde) {
        LaunchedEffect(Unit) {
            com.the412banner.bfe.ecosystem.EcosystemClient.syncFromHub(context)
        }
    }

    val badges = buildList {
        if (showTailscale) add("Tailscale" to (tsSnap.state == com.the412banner.bfe.tailscale.TsState.RUNNING))
        if (showSyncthing) add("Syncthing" to (stSnap.runState == com.the412banner.bfe.syncthing.SyncthingRunState.RUNNING))
        if (showLocalSend) add("LocalSend" to lsSnap.running)
        if (showKde) add("KDE" to (ecoSnap.kdeRunning || ecoSnap.peers.any { it.online }))
    }
    if (badges.isEmpty()) return

    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        badges.forEach { (label, active) ->
            val dotColor = if (active) Color(0xFF4CAF50) else Color(0xFFE53935)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .background(cs.surfaceContainerHigh)
                    .border(1.dp, if (active) dotColor.copy(alpha = 0.55f) else cs.outlineVariant)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(7.dp).background(dotColor))
                Column {
                    Text(
                        text = label,
                        fontFamily = MetroFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (active) "connected" else "off",
                        fontFamily = MetroFont,
                        fontSize = 10.sp,
                        color = if (active) dotColor else cs.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Global in-place LocalSend device-picker popup triggered from any Share menu across FORT. */
object LocalSendQuickPicker {
    internal val files = mutableStateOf<List<File>?>(null)
    fun open(list: List<File>) {
        val valid = list.filter { it.exists() && it.isFile }
        if (valid.isNotEmpty()) files.value = valid
    }
    fun dismiss() { files.value = null }
}

@Composable
internal fun LocalSendQuickPickerHost() {
    val snap by LocalSendManager.state.collectAsState()
    LocalSendQuickPicker.files.value?.let { targets ->
        LocalSendPickerDialog(files = targets, onDismiss = { LocalSendQuickPicker.dismiss() })
    }
    snap.incomingRequest?.let { req ->
        LocalSendIncomingDialog(req = req)
    }
}

@Composable
private fun LocalSendIncomingDialog(req: LsIncomingRequest) {
    val cs = MaterialTheme.colorScheme
    OutlinedAlertDialog(
        onDismissRequest = {},
        title = {
            Column {
                Text(
                    text = "INCOMING FILE",
                    fontFamily = MetroFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp,
                    color = cs.primary,
                )
                Text(
                    text = "From ${req.senderAlias}",
                    fontFamily = MetroFont,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = req.senderIp,
                    fontFamily = MetroFont,
                    fontSize = 12.sp,
                    color = cs.onSurfaceVariant,
                )
                req.files.take(4).forEach { f ->
                    val label = f.preview?.take(80) ?: "${f.fileName} (${StringUtils.formatBytes(f.size)})"
                    Text(
                        text = label,
                        fontFamily = MetroFont,
                        fontSize = 15.sp,
                        color = cs.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (req.files.size > 4) {
                    Text(
                        text = "+${req.files.size - 4} more",
                        fontFamily = MetroFont,
                        fontSize = 13.sp,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            LsMetroButton("accept", accent = true) {
                LocalSendManager.acceptIncoming()
            }
        },
        dismissButton = {
            LsMetroButton("decline", danger = true) {
                LocalSendManager.declineIncoming()
            }
        },
    )
}

@Composable
internal fun LocalSendPickerDialog(files: List<File>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val snap by LocalSendManager.state.collectAsState()

    LaunchedEffect(Unit) {
        LocalSendManager.scanNow(context)
    }

    val titleText = if (files.size == 1) "Send ${files.first().name}" else "Send ${files.size} files"

    OutlinedAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "LOCALSEND",
                    fontFamily = MetroFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp,
                    color = cs.primary,
                )
                Text(
                    text = titleText,
                    fontFamily = MetroFont,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (snap.peers.isEmpty()) {
                    MetroProgressDots()
                    Text(
                        text = "Searching Wi-Fi for LocalSend devices…",
                        fontFamily = MetroFont,
                        fontSize = 14.sp,
                        color = cs.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "Tap a device to send:",
                        fontFamily = MetroFont,
                        fontSize = 13.sp,
                        color = cs.onSurfaceVariant,
                    )
                    snap.peers.forEach { peer ->
                        LsPeerRow(peer = peer, hasOutbox = true) {
                            onDismiss()
                            AppSnackbar.show(context, "Sending to ${peer.alias}…")
                            LocalSendManager.sendFiles(context, peer, files) { res ->
                                res.fold(
                                    onSuccess = { msg -> AppSnackbar.show(context, msg) },
                                    onFailure = { err -> AppSnackbar.show(context, err.message ?: "Send failed") },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            LsMetroButton("rescan") {
                LocalSendManager.scanNow(context)
            }
        },
        dismissButton = {
            LsMetroButton("cancel") { onDismiss() }
        },
    )
}

/**
 * Native Windows Phone Metro LocalSend v2.1 hub tab inside FORT:
 *  - Compatible with official LocalSend on Windows, Linux, macOS, Android, iOS (UDP 224.0.0.167:53317 + HTTP v2)
 *  - Background receiving into Downloads/LocalSend/ with accept/decline or auto-accept
 *  - Cross-app outbox: receives files/text shared from FORT or any other app the user builds
 */
@Composable
internal fun LocalSendTab(
    onOpenFolder: (FmLocationRequest) -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val snap by LocalSendManager.state.collectAsState()

    LaunchedEffect(Unit) {
        if (!snap.running && (LocalSendPrefs.isEnabled(context) || snap.outboxFiles.isNotEmpty() || !snap.outboxText.isNullOrBlank())) {
            LocalSendManager.start(context)
        }
    }

    var pickingFile by remember { mutableStateOf(false) }
    var showSendText by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var quickSave by remember { mutableStateOf(LocalSendPrefs.autoAccept(context)) }

    val hasOutbox = snap.outboxFiles.isNotEmpty() || !snap.outboxText.isNullOrBlank()

    fun sendOutboxTo(peer: LsPeer) {
        when {
            snap.outboxFiles.isNotEmpty() -> {
                val files = snap.outboxFiles
                LocalSendManager.sendFiles(context, peer, files) { res ->
                    res.fold(
                        onSuccess = { msg ->
                            LocalSendManager.clearOutbox()
                            AppSnackbar.show(context, msg)
                        },
                        onFailure = { err -> AppSnackbar.show(context, err.message ?: "Send failed") },
                    )
                }
            }
            !snap.outboxText.isNullOrBlank() -> {
                val txt = snap.outboxText!!
                LocalSendManager.sendText(context, peer, txt) { res ->
                    res.fold(
                        onSuccess = { msg ->
                            LocalSendManager.clearOutbox()
                            AppSnackbar.show(context, msg)
                        },
                        onFailure = { err -> AppSnackbar.show(context, err.message ?: "Send failed") },
                    )
                }
            }
            else -> {
                AppSnackbar.show(context, "Pick a file or text first, then tap ${peer.alias}")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // ── Cross-service status strip (Tailscale + Syncthing) ──
        item(key = "ls_eco_status") {
            EcosystemStatusStrip(showTailscale = true, showSyncthing = true, showLocalSend = false, showKde = false)
        }
        // ── Status & Action Strip ──
        item(key = "ls_header") {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (snap.running) "ready" else "stopped",
                    fontFamily = MetroFont,
                    fontWeight = FontWeight.Light,
                    fontSize = 34.sp,
                    lineHeight = 38.sp,
                    color = if (snap.running) cs.primary else cs.onBackground,
                    maxLines = 1,
                )
                Text(
                    text = "${snap.alias} · ${snap.statusMessage}",
                    fontFamily = MetroFont,
                    fontSize = 14.sp,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    modifier = Modifier.padding(top = 2.dp),
                )

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    LsCircleAction(
                        icon = Icons.Filled.PowerSettingsNew,
                        label = if (snap.running) "stop" else "start",
                        active = snap.running,
                        onClick = {
                            if (snap.running) LocalSendManager.stop(context) else LocalSendManager.start(context)
                        },
                    )
                    LsCircleAction(
                        icon = Icons.Filled.Radar,
                        label = "scan",
                        onClick = {
                            LocalSendManager.scanNow(context)
                            AppSnackbar.show(context, "Scanning Wi-Fi for LocalSend devices…")
                        },
                    )
                    LsCircleAction(
                        icon = Icons.Filled.UploadFile,
                        label = "file",
                        onClick = { pickingFile = true },
                    )
                    LsCircleAction(
                        icon = Icons.Filled.Send,
                        label = "text",
                        onClick = { showSendText = true },
                    )
                    LsCircleAction(
                        icon = Icons.Filled.Settings,
                        label = "settings",
                        onClick = { showSettings = true },
                    )
                }
            }
        }

        // ── Quick Save (Auto-Accept) Toggle ──
        item(key = "ls_quicksave") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        quickSave = !quickSave
                        LocalSendPrefs.setAutoAccept(context, quickSave)
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Quick Save",
                        fontFamily = MetroFont,
                        fontSize = 17.sp,
                        color = cs.onBackground,
                    )
                    Text(
                        text = "Auto-accept incoming files without asking",
                        fontFamily = MetroFont,
                        fontSize = 12.sp,
                        color = cs.onSurfaceVariant,
                    )
                }
                MetroToggle(
                    checked = quickSave,
                    onCheckedChange = {
                        quickSave = it
                        LocalSendPrefs.setAutoAccept(context, it)
                    },
                )
            }
        }

        // ── Active Transfer Progress ──
        snap.activeTransfer?.let { tr ->
            item(key = "ls_progress") {
                val frac = if (tr.totalBytes > 0L) (tr.transferredBytes.toFloat() / tr.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(cs.surfaceContainerHigh)
                        .padding(12.dp),
                ) {
                    Text(
                        text = tr.statusText.ifBlank { if (tr.isReceiving) "Receiving…" else "Sending…" },
                        fontFamily = MetroFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = cs.primary,
                    )
                    Text(
                        text = "${tr.fileName} (${StringUtils.formatBytes(tr.transferredBytes)} / ${StringUtils.formatBytes(tr.totalBytes)})",
                        fontFamily = MetroFont,
                        fontSize = 14.sp,
                        color = cs.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                    Box(Modifier.fillMaxWidth().height(4.dp).background(cs.outlineVariant)) {
                        Box(Modifier.fillMaxWidth(frac).height(4.dp).background(cs.primary))
                    }
                }
            }
        }

        // ── Incoming Receive Offer Banner ──
        snap.incomingRequest?.let { req ->
            item(key = "ls_incoming") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(2.dp, cs.primary)
                        .background(cs.surfaceContainerHigh)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "INCOMING FROM ${req.senderAlias.uppercase()}",
                        fontFamily = MetroFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        color = cs.primary,
                    )
                    val summary = if (req.files.size == 1) {
                        val f = req.files.first()
                        f.preview?.take(80) ?: "${f.fileName} (${StringUtils.formatBytes(f.size)})"
                    } else {
                        "${req.files.size} files (${StringUtils.formatBytes(req.files.sumOf { it.size })})"
                    }
                    Text(
                        text = summary,
                        fontFamily = MetroFont,
                        fontSize = 16.sp,
                        color = cs.onBackground,
                        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LsMetroButton("accept", accent = true) { LocalSendManager.acceptIncoming() }
                        LsMetroButton("decline", danger = true) { LocalSendManager.declineIncoming() }
                    }
                }
            }
        }

        // ── Pending Outbox Banner (from FORT or another ecosystem app) ──
        if (hasOutbox) {
            item(key = "ls_outbox") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, cs.primary)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "READY TO SEND · TAP A DEVICE BELOW",
                        fontFamily = MetroFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        color = cs.primary,
                    )
                    val desc = if (snap.outboxFiles.isNotEmpty()) {
                        if (snap.outboxFiles.size == 1) snap.outboxFiles.first().name
                        else "${snap.outboxFiles.size} files selected"
                    } else {
                        snap.outboxText.orEmpty().take(100)
                    }
                    Text(
                        text = desc,
                        fontFamily = MetroFont,
                        fontSize = 15.sp,
                        color = cs.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                    )
                    LsMetroButton("clear") { LocalSendManager.clearOutbox() }
                }
            }
        }

        // ── NEARBY DEVICES ──
        item(key = "ls_hdr_peers") {
            LsSectionLabel("NEARBY DEVICES (${snap.peers.size})")
        }
        if (snap.peers.isEmpty()) {
            item(key = "ls_no_peers") {
                Text(
                    text = if (snap.running) "No LocalSend devices found yet on this Wi-Fi. Open LocalSend on your PC or tablet and tap Scan."
                    else "Tap Start above to discover nearby LocalSend devices and receive files.",
                    fontFamily = MetroFont,
                    fontSize = 14.sp,
                    color = cs.onSurfaceVariant,
                )
            }
        } else {
            items(snap.peers, key = { "peer:${it.fingerprint}" }) { peer ->
                LsPeerRow(peer = peer, hasOutbox = hasOutbox, onClick = { sendOutboxTo(peer) })
            }
        }

        // ── RECEIVED ITEMS ──
        if (snap.recentReceived.isNotEmpty()) {
            item(key = "ls_hdr_received") {
                LsSectionLabel("RECEIVED")
            }
            items(snap.recentReceived, key = { "rec:${it.timestampMs}:${it.name}" }) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (item.textContent != null) {
                                val cm = context.getSystemService(ClipboardManager::class.java)
                                cm?.setPrimaryClip(ClipData.newPlainText("LocalSend text", item.textContent))
                                AppSnackbar.show(context, "Copied received text")
                            } else {
                                onOpenFolder(FmLocationRequest.folder(LocalSendPrefs.saveDir()))
                            }
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(44.dp).background(cs.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (item.textContent != null) Icons.Filled.ContentCopy else Icons.Filled.FolderOpen,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.textContent ?: item.name,
                            fontFamily = MetroFont,
                            fontSize = 17.sp,
                            color = cs.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "From ${item.senderAlias} · ${StringUtils.formatBytes(item.size)}",
                            fontFamily = MetroFont,
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (pickingFile) {
        Dialog(onDismissRequest = { pickingFile = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            BackHandler { pickingFile = false }
            Column(Modifier.fillMaxSize().background(cs.background)) {
                FileManagerScreen(
                    pickMode = true,
                    pickDirMode = false,
                    pickerTitle = "Pick a file for LocalSend",
                    onPick = { file ->
                        LocalSendManager.setOutbox(files = listOf(file))
                        LocalSendManager.scanNow(context)
                        pickingFile = false
                    },
                )
            }
        }
    }

    if (showSendText) {
        LsSendTextDialog(
            onQueue = { txt ->
                LocalSendManager.setOutbox(text = txt)
                LocalSendManager.scanNow(context)
                showSendText = false
            },
            onDismiss = { showSendText = false },
        )
    }

    if (showSettings) {
        LsSettingsDialog(onDismiss = {
            quickSave = LocalSendPrefs.autoAccept(context)
            showSettings = false
        })
    }
}

@Composable
private fun LsSectionLabel(text: String) {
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
private fun LsCircleAction(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val fg = if (active) cs.primary else cs.onBackground
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Box(modifier = Modifier.size(38.dp).border(2.dp, fg, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(text = label, fontFamily = MetroFont, fontSize = 11.sp, color = fg, maxLines = 1)
    }
}

@Composable
private fun LsMetroButton(label: String, accent: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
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
        Text(text = label, fontFamily = MetroFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = fg)
    }
}

@Composable
private fun LsPeerRow(peer: LsPeer, hasOutbox: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val icon = if (peer.deviceType.equals("mobile", true)) Icons.Filled.PhoneAndroid else Icons.Filled.Computer
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(48.dp).background(cs.primary), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = peer.alias,
                fontFamily = MetroFont,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                color = cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${peer.ip}:${peer.port}" + (if (hasOutbox) " · Tap to send" else ""),
                fontFamily = MetroFont,
                fontSize = 13.sp,
                color = if (hasOutbox) cs.primary else cs.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LsFullOverlay(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(modifier = Modifier.fillMaxSize().background(cs.background).statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = cs.onBackground)
                }
                Text("LOCALSEND", fontFamily = MetroFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 1.6.sp, color = cs.primary)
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
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

@Composable
private fun LsSendTextDialog(onQueue: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    LsFullOverlay(title = "send text", onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Message or URL", fontFamily = MetroFont) },
                modifier = Modifier.fillMaxWidth().height(160.dp),
            )
            LsMetroButton("ready to send", accent = true) {
                if (text.isNotBlank()) onQueue(text.trim())
            }
        }
    }
}

@Composable
private fun LsSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var alias by remember { mutableStateOf(LocalSendPrefs.alias(context)) }
    var autoAccept by remember { mutableStateOf(LocalSendPrefs.autoAccept(context)) }

    LsFullOverlay(title = "settings", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = alias,
                onValueChange = { alias = it },
                label = { Text("Device name on LAN", fontFamily = MetroFont) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        autoAccept = !autoAccept
                        LocalSendPrefs.setAutoAccept(context, autoAccept)
                    }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-accept incoming transfers", fontFamily = MetroFont, fontSize = 17.sp, color = cs.onBackground)
                    Text("Save files automatically to Downloads/LocalSend", fontFamily = MetroFont, fontSize = 12.sp, color = cs.onSurfaceVariant)
                }
                MetroToggle(checked = autoAccept, onCheckedChange = {
                    autoAccept = it
                    LocalSendPrefs.setAutoAccept(context, it)
                })
            }
            Text(
                text = "Save folder: ${LocalSendPrefs.saveDir().absolutePath}",
                fontFamily = MetroFont,
                fontSize = 13.sp,
                color = cs.onSurfaceVariant,
            )
            LsMetroButton("save", accent = true) {
                LocalSendPrefs.setAlias(context, alias)
                AppSnackbar.show(context, "LocalSend settings saved")
                onDismiss()
            }
        }
    }
}
