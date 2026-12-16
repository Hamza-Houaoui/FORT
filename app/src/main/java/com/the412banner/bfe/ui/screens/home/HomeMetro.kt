package com.the412banner.bfe.ui.screens.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import com.the412banner.bfe.R
import com.the412banner.bfe.cloud.CloudSection
import com.the412banner.bfe.cloud.CloudServices
import com.the412banner.bfe.cloud.CloudSetup
import com.the412banner.bfe.cloud.RemoteShortcuts
import com.the412banner.bfe.server.ServerManager
import com.the412banner.bfe.storage.RemoteBackend
import com.the412banner.bfe.syncthing.StIndicator
import com.the412banner.bfe.syncthing.SyncthingManager
import com.the412banner.bfe.syncthing.indicator
import com.the412banner.bfe.ui.components.BfeDropdownMenu
import com.the412banner.bfe.ui.icons.FileTypeIcon
import com.the412banner.bfe.ui.screens.MenuItemDivider
import com.the412banner.bfe.ui.screens.PullRefreshBox
import com.the412banner.bfe.ui.screens.describeLocation
import com.the412banner.bfe.ui.theme.MetroCommandBar
import com.the412banner.bfe.ui.theme.MetroCommandItem
import com.the412banner.bfe.ui.theme.MetroFont
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

private val METRO_PIVOTS = listOf("storage", "library", "connect", "syncthing", "tailscale", "localsend", "storage sense", "time", "battery", "network")

/** Allows external intents (e.g. LocalSendShareActivity) to jump straight to a Metro Pivot tab. */
object HomeMetroNav {
    private val _target = kotlinx.coroutines.flow.MutableStateFlow<Pair<Long, String>?>(null)
    val target: kotlinx.coroutines.flow.StateFlow<Pair<Long, String>?> = _target
    fun requestTab(name: String) { _target.value = System.nanoTime() to name }
    fun clear() { _target.value = null }
}

/**
 * Windows Phone 8 / 8.1 Metro Pivot Hub Home screen for FORT:
 *  - Uppercase `FORT` app header + live Wi-Fi sharing badge
 *  - Swipeable / tappable lowercase 42.sp Selawik Light Pivot headers (`storage · library · connect`)
 *  - Sharp 0.dp flat accent tiles & clean Metro list rows
 *  - Classic Windows Phone circular-outlined bottom [MetroCommandBar]
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MetroHome(
    tiles: List<HomeTile>,
    appStorage: HomeAppStorage,
    favorites: List<File>,
    onOpenFolder: (FmLocationRequest) -> Unit,
    onOpenFiles: () -> Unit,
    onOpenServer: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = 0) { METRO_PIVOTS.size }
    val pivotScroll = rememberScrollState()
    val server by ServerManager.state.collectAsState()
    var moreMenu by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var senseRefreshTick by remember { mutableIntStateOf(0) }
    val checkForUpdates = rememberUpdateCheck()

    // Live-observed connected cloud accounts (shown directly under Downloads in the `storage` tab).
    var shortcutsTick by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val sp = PreferenceManager.getDefaultSharedPreferences(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "fmRemoteShortcuts") shortcutsTick++
        }
        sp.registerOnSharedPreferenceChangeListener(listener)
        onDispose { sp.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val cloudAccounts = remember(shortcutsTick) {
        RemoteShortcuts.list(context).filter { it.section == CloudSection.CLOUD }
    }

    val storageTiles = remember(tiles) {
        tiles.filter { it.key == "main" || it.key.startsWith("sd:") || it.key == "system" || it.key == "downloads" }
    }
    val connectTiles = remember(tiles) {
        tiles.filter { it.key == "cloud" || it.key == "remote" || it.key == "server" }
    }
    val libraryTiles = remember(tiles) {
        val taken = (storageTiles + connectTiles).mapTo(HashSet()) { it.key }
        tiles.filterNot { it.key in taken }
    }

    // Track each pivot tab's (x, width) in px inside the horizontal row for the live sliding underline.
    val tabBounds = remember { mutableStateListOf<Pair<Float, Float>>().apply { repeat(METRO_PIVOTS.size) { add(0f to 0f) } } }
    val navReq by HomeMetroNav.target.collectAsState()
    LaunchedEffect(navReq) {
        val tabName = navReq?.second ?: return@LaunchedEffect
        val idx = METRO_PIVOTS.indexOf(tabName)
        if (idx >= 0) pager.animateScrollToPage(idx)
        HomeMetroNav.clear()
    }
    LaunchedEffect(pager.currentPage, tabBounds.toList()) {
        val (x, _) = tabBounds.getOrNull(pager.currentPage) ?: return@LaunchedEffect
        val padPx = with(density) { 20.dp.toPx() }
        pivotScroll.animateScrollTo((x - padPx).coerceAtLeast(0f).roundToInt())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .statusBarsPadding(),
    ) {
        if (server.anyRunning) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cs.primary)
                    .clickable(onClick = onOpenServer)
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Filled.Wifi, null, tint = Color.White, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "WI-FI SHARING ACTIVE",
                    fontFamily = MetroFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                    color = Color.White,
                )
            }
        }

        // ── Huge Windows Phone Pivot Headers with live sliding underline bar ──
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(pivotScroll),
        ) {
            Column(modifier = Modifier.width(IntrinsicSize.Max)) {
                Row(
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    METRO_PIVOTS.forEachIndexed { idx, title ->
                        val active = pager.currentPage == idx
                        Text(
                            text = title,
                            fontFamily = MetroFont,
                            fontWeight = FontWeight.Light,
                            fontSize = 42.sp,
                            lineHeight = 46.sp,
                            color = if (active) cs.onBackground else cs.onSurfaceVariant.copy(alpha = 0.42f),
                            modifier = Modifier
                                .onGloballyPositioned { coords ->
                                    val pair = coords.positionInParent().x to coords.size.width.toFloat()
                                    if (tabBounds[idx] != pair) tabBounds[idx] = pair
                                }
                                .clickable { scope.launch { pager.animateScrollToPage(idx) } },
                        )
                    }
                }
                // Full-width subtle 1.dp baseline + live 2.5.dp sliding bar matching active tab width
                val cur = pager.currentPage.coerceIn(0, METRO_PIVOTS.lastIndex)
                val frac = pager.currentPageOffsetFraction
                val target = when {
                    frac > 0f -> (cur + 1).coerceAtMost(METRO_PIVOTS.lastIndex)
                    frac < 0f -> (cur - 1).coerceAtLeast(0)
                    else -> cur
                }
                val t = kotlin.math.abs(frac).coerceIn(0f, 1f)
                val (x0, w0) = tabBounds[cur]
                val (x1, w1) = tabBounds[target]
                val barX = x0 + (x1 - x0) * t
                val barW = w0 + (w1 - w0) * t
                val padPx = with(density) { 20.dp.toPx() }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .align(Alignment.BottomStart)
                            .background(cs.outlineVariant),
                    )
                    if (barW > 0f) {
                        Box(
                            modifier = Modifier
                                .offset { IntOffset((barX + padPx).roundToInt(), 0) }
                                .width(with(density) { barW.toDp() })
                                .height(2.5.dp)
                                .align(Alignment.BottomStart)
                                .background(cs.onBackground),
                        )
                    }
                }
            }
        }

        // ── Swipeable Pivot Pages ──
        PullRefreshBox(
            onRefresh = { senseRefreshTick++; onRefresh() },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                when (page) {
                    3 -> SyncthingTab(onOpenFolder = onOpenFolder)
                    4 -> TailscaleTab()
                    5 -> LocalSendTab(onOpenFolder = onOpenFolder)
                    6 -> StorageSensePage(refreshTick = senseRefreshTick)
                    7 -> TimeSensePage(refreshTick = senseRefreshTick)
                    8 -> BatterySensePage(refreshTick = senseRefreshTick)
                    9 -> NetworkSensePage(refreshTick = senseRefreshTick)
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                    when (page) {
                        0 -> {
                            items(storageTiles, key = { it.key }) { tile ->
                                MetroHomeTileRow(tile)
                            }
                            items(cloudAccounts, key = { "cloud:${it.name}" }) { acc ->
                                val (icon, _) = CloudServices.lookForType(acc.type)
                                val serviceLabel = CloudServices.all.firstOrNull { it.type == acc.type }?.label ?: acc.type
                                MetroSimpleRow(
                                    icon = icon,
                                    title = acc.name,
                                    subtitle = serviceLabel,
                                    accentTile = true,
                                    onClick = {
                                        val start = CloudSetup.startPath(context, acc.name)
                                        onOpenFolder(FmLocationRequest.altStack(RemoteBackend.stackFor(acc.name, start, ""), acc.name))
                                    },
                                )
                            }
                            item(key = "hdr_appstorage") {
                                MetroSectionLabel("APP STORAGE")
                            }
                            items(appStorage.pins, key = { "pin:${it.key}" }) { pin ->
                                MetroSimpleRow(
                                    icon = Icons.Filled.FolderOpen,
                                    title = pin.label,
                                    subtitle = if (pin.isRoot) pin.path.orEmpty() else "Pinned app storage · long-press to remove",
                                    accentTile = true,
                                    onClick = { appStorage.open(pin) },
                                    onLongClick = { appStorage.remove(pin) },
                                )
                            }
                            item(key = "add_appstorage") {
                                MetroSimpleRow(
                                    icon = Icons.Filled.Add,
                                    title = "Add app storage",
                                    subtitle = "Pin another app's folder (SAF or Root)",
                                    accentTile = false,
                                    onClick = appStorage.add,
                                )
                            }
                            if (favorites.isNotEmpty()) {
                                item(key = "hdr_favs") {
                                    MetroSectionLabel("FAVORITES")
                                }
                                items(favorites, key = { "fav:${it.absolutePath}" }) { dir ->
                                    MetroFavoriteRow(
                                        dir = dir,
                                        onClick = { onOpenFolder(FmLocationRequest.folder(dir)) },
                                    )
                                }
                            }
                        }
                        1 -> {
                            items(libraryTiles, key = { it.key }) { tile ->
                                MetroHomeTileRow(tile)
                            }
                        }
                        2 -> {
                            items(connectTiles, key = { it.key }) { tile ->
                                MetroHomeTileRow(tile)
                            }
                        }
                    }
                    }
                }
            }
        }

        // ── Classic Windows Phone Bottom Command Bar ──
        val stSnap by SyncthingManager.state.collectAsState()
        val stInd = stSnap.indicator()
        val stTint = if (stInd == StIndicator.IDLE) cs.onSurface else Color(stInd.argb)
        val stLabel = when (stInd) {
            StIndicator.IDLE -> "sync"
            StIndicator.TRANSFER -> "syncing"
            StIndicator.NO_NETWORK -> "no net"
            StIndicator.STOPPED -> "stopped"
        }
        MetroCommandBar(
            items = listOf(
                MetroCommandItem(Icons.Filled.FolderOpen, "files", onClick = onOpenFiles),
                MetroCommandItem(Icons.Filled.Add, "add", onClick = appStorage.add),
                MetroCommandItem(
                    icon = Icons.Filled.Refresh,
                    label = stLabel,
                    onClick = { scope.launch { pager.animateScrollToPage(3) } },
                    drawableRes = R.drawable.ic_syncthing,
                    tintOverride = stTint,
                ),
                MetroCommandItem(Icons.Filled.Settings, "settings", onClick = onOpenSettings),
                MetroCommandItem(
                    icon = Icons.Filled.MoreVert,
                    label = "more",
                    onClick = { moreMenu = true },
                    menu = {
                        BfeDropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Open file manager") },
                                leadingIcon = { Icon(Icons.Filled.FolderOpen, null, tint = cs.primary) },
                                onClick = { moreMenu = false; onOpenFiles() },
                            )
                            MenuItemDivider()
                            DropdownMenuItem(
                                text = { Text("Refresh") },
                                leadingIcon = { Icon(Icons.Filled.Refresh, null, tint = cs.primary) },
                                onClick = { moreMenu = false; senseRefreshTick++; onRefresh() },
                            )
                            MenuItemDivider()
                            DropdownMenuItem(
                                text = { Text("Check for updates") },
                                leadingIcon = { Icon(Icons.Filled.SystemUpdate, null, tint = cs.primary) },
                                onClick = { moreMenu = false; checkForUpdates() },
                            )
                            MenuItemDivider()
                            DropdownMenuItem(
                                text = { Text("About") },
                                leadingIcon = { Icon(Icons.Filled.Info, null, tint = cs.primary) },
                                onClick = { moreMenu = false; showAbout = true },
                            )
                        }
                    },
                ),
            ),
        )
    }

    if (showAbout) HomeAboutDialog(onDismiss = { showAbout = false }, onOpenSettings = onOpenSettings)
}

@Composable
private fun MetroSectionLabel(text: String) {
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
private fun MetroHomeTileRow(tile: HomeTile) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = tile.onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Sharp 0.dp Windows Phone accent square tile
        Box(
            modifier = Modifier
                .size(48.dp)
                .background(cs.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = tile.style.icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tile.label,
                fontFamily = MetroFont,
                fontWeight = FontWeight.Normal,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                color = cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = tile.stats?.replace("\n", " · ")
            if (!sub.isNullOrBlank()) {
                Text(
                    text = sub,
                    fontFamily = MetroFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (tile.hasBar) {
                Spacer(Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(cs.outlineVariant),
                ) {
                    val f = (tile.fraction ?: 0f).coerceIn(0f, 1f)
                    if (f > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(f)
                                .height(3.dp)
                                .background(cs.primary),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MetroSimpleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentTile: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .background(if (accentTile) cs.primary else cs.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (accentTile) Color.White else cs.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = MetroFont,
                fontSize = 18.sp,
                color = cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontFamily = MetroFont,
                    fontSize = 13.sp,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MetroFavoriteRow(dir: File, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val where = remember(dir.absolutePath) { describeLocation(dir).driveLabel }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .background(cs.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            FileTypeIcon(name = dir.name, isDir = true, size = 28.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = dir.name.ifBlank { dir.path },
                fontFamily = MetroFont,
                fontSize = 18.sp,
                color = cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = where,
                fontFamily = MetroFont,
                fontSize = 13.sp,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
