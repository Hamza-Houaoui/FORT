package com.the412banner.bfe.ui.screens.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.the412banner.bfe.server.ServerManager
import com.the412banner.bfe.ui.components.BRAND_NAME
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

private val METRO_PIVOTS = listOf("storage", "library", "connect")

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
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = 0) { METRO_PIVOTS.size }
    val server by ServerManager.state.collectAsState()
    var moreMenu by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    val checkForUpdates = rememberUpdateCheck()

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .statusBarsPadding(),
    ) {
        // ── Top uppercase Windows Phone app title ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = BRAND_NAME.uppercase(),
                fontFamily = MetroFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                letterSpacing = 1.8.sp,
                color = cs.onBackground,
            )
            if (server.anyRunning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(cs.primary)
                        .clickable(onClick = onOpenServer)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Icon(Icons.Filled.Wifi, null, tint = Color.White, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "SHARING",
                        fontFamily = MetroFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 1.sp,
                        color = Color.White,
                    )
                }
            }
        }

        // ── Huge Windows Phone Pivot Headers (storage · library · connect) ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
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
                    color = if (active) cs.onBackground else cs.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.clickable { scope.launch { pager.animateScrollToPage(idx) } },
                )
            }
        }

        // ── Swipeable Pivot Pages ──
        PullRefreshBox(
            onRefresh = onRefresh,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (page) {
                        0 -> {
                            items(storageTiles, key = { it.key }) { tile ->
                                MetroHomeTileRow(tile)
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

        // ── Classic Windows Phone Bottom Command Bar ──
        MetroCommandBar(
            items = listOf(
                MetroCommandItem(Icons.Filled.FolderOpen, "files", onClick = onOpenFiles),
                MetroCommandItem(Icons.Filled.Add, "add", onClick = appStorage.add),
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
                                onClick = { moreMenu = false; onRefresh() },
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
