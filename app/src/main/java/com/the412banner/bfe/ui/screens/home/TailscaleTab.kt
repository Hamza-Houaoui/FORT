package com.the412banner.bfe.ui.screens.home

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.the412banner.bfe.tailscale.TailscaleManager
import com.the412banner.bfe.tailscale.TailscalePrefs
import com.the412banner.bfe.tailscale.TsPeer
import com.the412banner.bfe.tailscale.TsState
import com.the412banner.bfe.ui.theme.MetroFont
import com.the412banner.bfe.ui.theme.MetroProgressDots
import com.the412banner.bfe.util.AppSnackbar

/**
 * Native Windows Phone Metro Tailscale tab inside FORT:
 *  - Connect / Disconnect via embedded VpnService (`libtailscale.aar`)
 *  - Browser OAuth login + Auth Key (`tskey-auth-...`) + custom Headscale Control URL
 *  - My Tailscale IP (`100.x.y.z`) with 1-tap copy
 *  - Exit Node picker
 *  - Tailnet devices list (`48.dp` sharp square tiles, tap copies IP)
 */
@Composable
internal fun TailscaleTab() {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val snap by TailscaleManager.state.collectAsState()

    DisposableEffect(Unit) {
        TailscaleManager.uiVisible = true
        onDispose { TailscaleManager.uiVisible = false }
    }

    var showExitNodes by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            TailscaleManager.connect(context)
        } else {
            AppSnackbar.show(context, "VPN permission is required to connect Tailscale")
        }
    }

    fun startVpnWithConsent() {
        val prep = VpnService.prepare(context)
        if (prep != null) vpnPermissionLauncher.launch(prep)
        else TailscaleManager.connect(context)
    }

    fun copyText(label: String, text: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        AppSnackbar.show(context, "Copied $text")
    }

    val isActive = snap.state == TsState.RUNNING || snap.state == TsState.STARTING || snap.state == TsState.NEEDS_LOGIN
    val headline = when (snap.state) {
        TsState.RUNNING -> "connected"
        TsState.STARTING -> "connecting…"
        TsState.NEEDS_LOGIN -> "sign in"
        TsState.STOPPED -> "disconnected"
        TsState.ERROR -> "error"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "ts_eco_status") {
            EcosystemStatusStrip(showTailscale = false, showSyncthing = true, showLocalSend = true, showKde = true)
        }
        item(key = "ts_header") {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (snap.state == TsState.STARTING) {
                    MetroProgressDots(Modifier.padding(bottom = 6.dp))
                }
                Text(
                    text = headline,
                    fontFamily = MetroFont,
                    fontWeight = FontWeight.Light,
                    fontSize = 34.sp,
                    lineHeight = 38.sp,
                    color = when (snap.state) {
                        TsState.ERROR -> cs.error
                        TsState.RUNNING -> cs.primary
                        else -> cs.onBackground
                    },
                    maxLines = 1,
                )
                Text(
                    text = snap.statusDetail,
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

                // My Tailscale IP strip (tap to copy)
                if (snap.myIp.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(cs.surfaceContainerHigh)
                            .clickable { copyText("Tailscale IP", snap.myIp) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = snap.myHostName.ifBlank { "This device" },
                                fontFamily = MetroFont,
                                fontSize = 13.sp,
                                color = cs.onSurfaceVariant,
                            )
                            Text(
                                text = snap.myIp,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 17.sp,
                                color = cs.onBackground,
                            )
                        }
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy IP", tint = cs.primary, modifier = Modifier.size(18.dp))
                    }
                }

                // Needs login banner
                if (snap.state == TsState.NEEDS_LOGIN) {
                    Spacer(Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.5.dp, cs.primary)
                            .padding(12.dp),
                    ) {
                        Text(
                            text = "AUTHENTICATION REQUIRED",
                            fontFamily = MetroFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            letterSpacing = 1.2.sp,
                            color = cs.primary,
                        )
                        Text(
                            text = "Sign in with Google, GitHub, Microsoft, or set an Auth Key / Headscale server in Settings.",
                            fontFamily = MetroFont,
                            fontSize = 13.sp,
                            color = cs.onBackground,
                            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                        )
                        TsMetroButton("sign in in browser", accent = true) {
                            val url = snap.authUrl
                            if (url.isNotBlank()) {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            } else {
                                TailscaleManager.startInteractiveLogin(context) { loginUrl ->
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(loginUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                }
                            }
                        }
                    }
                }

                // Windows Phone circular-outlined action strip
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TsCircleAction(
                        icon = Icons.Filled.PowerSettingsNew,
                        label = if (isActive) "disconnect" else "connect",
                        active = isActive,
                        onClick = {
                            if (isActive) TailscaleManager.disconnect(context) else startVpnWithConsent()
                        },
                    )
                    TsCircleAction(
                        icon = Icons.Filled.Login,
                        label = "login",
                        onClick = {
                            TailscaleManager.startInteractiveLogin(context) { loginUrl ->
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(loginUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }
                        },
                    )
                    TsCircleAction(
                        icon = Icons.Filled.Public,
                        label = "exit node",
                        active = snap.activeExitNodeId.isNotBlank(),
                        enabled = snap.state == TsState.RUNNING,
                        onClick = { showExitNodes = true },
                    )
                    TsCircleAction(
                        icon = Icons.Filled.Settings,
                        label = "settings",
                        onClick = { showSettings = true },
                    )
                }
            }
        }

        // ── TAILNET DEVICES ──
        item(key = "ts_hdr_devices") {
            TsSectionLabel("TAILNET DEVICES (${snap.peers.size})")
        }
        if (snap.peers.isEmpty()) {
            item(key = "ts_empty_peers") {
                Text(
                    text = if (snap.state == TsState.RUNNING) "No other devices in your Tailnet yet."
                    else "Tap Connect above to join your Tailnet and see your devices.",
                    fontFamily = MetroFont,
                    fontSize = 14.sp,
                    color = cs.onSurfaceVariant,
                )
            }
        } else {
            items(snap.peers, key = { "peer:${it.id}" }) { peer ->
                TsPeerRow(peer = peer, onClick = {
                    if (peer.ip.isNotBlank()) copyText(peer.name, peer.ip)
                })
            }
        }
    }

    if (showExitNodes) {
        TsExitNodeDialog(
            peers = snap.peers.filter { it.isExitNodeOption },
            activeId = snap.activeExitNodeId,
            onSelect = { id ->
                TailscaleManager.setExitNode(context, id)
                AppSnackbar.show(context, if (id.isBlank()) "Exit node disabled" else "Exit node updated")
                showExitNodes = false
            },
            onDismiss = { showExitNodes = false },
        )
    }

    if (showSettings) {
        TsSettingsDialog(
            isConnected = isActive,
            onReconnect = {
                showSettings = false
                startVpnWithConsent()
            },
            onDismiss = { showSettings = false },
        )
    }
}

@Composable
private fun TsSectionLabel(text: String) {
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
private fun TsCircleAction(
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
            modifier = Modifier.size(38.dp).border(2.dp, fg, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(text = label, fontFamily = MetroFont, fontSize = 11.sp, color = fg, maxLines = 1)
    }
}

@Composable
private fun TsMetroButton(label: String, accent: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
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
private fun TsPeerRow(peer: TsPeer, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tileBg = if (peer.online) cs.primary else cs.surfaceContainerHigh
    val tileFg = if (peer.online) Color.White else cs.onSurface
    val meta = listOfNotNull(
        peer.ip.takeIf { it.isNotBlank() },
        peer.os.takeIf { it.isNotBlank() },
        if (peer.isExitNodeActive) "Active Exit Node" else if (peer.isExitNodeOption) "Exit Node" else null,
    ).joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(48.dp).background(tileBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (peer.isExitNodeActive) Icons.Filled.Public else Icons.Filled.Computer,
                contentDescription = null,
                tint = tileFg,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = peer.name,
                fontFamily = MetroFont,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                color = cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = meta.ifBlank { if (peer.online) "Online" else "Offline" },
                fontFamily = MetroFont,
                fontSize = 13.sp,
                color = if (peer.online) cs.primary else cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TsFullOverlay(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(cs.background)
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = cs.onBackground)
                }
                Text(
                    text = "TAILSCALE",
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
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

@Composable
private fun TsExitNodeDialog(
    peers: List<TsPeer>,
    activeId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    TsFullOverlay(title = "exit node", onDismiss = onDismiss) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "exit_none") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (activeId.isBlank()) cs.primary.copy(alpha = 0.16f) else cs.surfaceContainerHigh)
                        .clickable { onSelect("") }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("None (direct internet)", fontFamily = MetroFont, fontSize = 18.sp, color = cs.onBackground, modifier = Modifier.weight(1f))
                    if (activeId.isBlank()) Icon(Icons.Filled.Check, null, tint = cs.primary)
                }
            }
            if (peers.isEmpty()) {
                item(key = "exit_empty") {
                    Text(
                        text = "No Exit Nodes are advertised in your Tailnet.",
                        fontFamily = MetroFont,
                        fontSize = 14.sp,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            items(peers, key = { "exit:${it.id}" }) { peer ->
                val selected = peer.id == activeId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (selected) cs.primary.copy(alpha = 0.16f) else cs.surfaceContainerHigh)
                        .clickable { onSelect(peer.id) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(peer.name, fontFamily = MetroFont, fontSize = 18.sp, color = cs.onBackground)
                        Text(
                            "${peer.ip} · ${if (peer.online) "Online" else "Offline"}",
                            fontFamily = MetroFont,
                            fontSize = 13.sp,
                            color = if (peer.online) cs.primary else cs.onSurfaceVariant,
                        )
                    }
                    if (selected) Icon(Icons.Filled.Check, null, tint = cs.primary)
                }
            }
        }
    }
}

@Composable
private fun TsSettingsDialog(
    isConnected: Boolean,
    onReconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var controlUrl by remember { mutableStateOf(TailscalePrefs.controlUrl(context)) }
    var authKey by remember { mutableStateOf(TailscalePrefs.authKey(context)) }

    TsFullOverlay(title = "settings", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TsSectionLabel("HEADSCALE / CUSTOM CONTROL SERVER")
            OutlinedTextField(
                value = controlUrl,
                onValueChange = { controlUrl = it },
                label = { Text("Control URL (leave blank for Tailscale)", fontFamily = MetroFont) },
                placeholder = { Text("https://headscale.example.com", fontFamily = MetroFont) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            TsSectionLabel("AUTH KEY (OPTIONAL)")
            OutlinedTextField(
                value = authKey,
                onValueChange = { authKey = it },
                label = { Text("Auth Key (tskey-auth-...)", fontFamily = MetroFont) },
                leadingIcon = { Icon(Icons.Filled.VpnKey, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TsMetroButton("save & connect", accent = true) {
                    TailscalePrefs.setControlUrl(context, controlUrl)
                    TailscalePrefs.setAuthKey(context, authKey)
                    AppSnackbar.show(context, "Tailscale settings saved")
                    onReconnect()
                }
                if (isConnected) {
                    TsMetroButton("log out", danger = true) {
                        TailscaleManager.logout(context)
                        AppSnackbar.show(context, "Logged out of Tailscale")
                        onDismiss()
                    }
                }
            }
        }
    }
}
