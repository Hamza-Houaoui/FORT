package com.the412banner.bfe.ui.screens.home

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.the412banner.bfe.core.StringUtils
import com.the412banner.bfe.ui.screens.apps.AppsRepository
import com.the412banner.bfe.ui.theme.MetroFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Storage Sense tab ported from MetroWinLauncher (`StoragePage.kt` + `StorageScan.kt`):
 *  - Storage breakdown Donut chart (Apps · Photos · Videos · Music · Other) + total cache
 *  - Free-space history trend line over days
 *  - Interactive Treemap of top 12 largest apps (tap opens App Info)
 *  - Largest media files & duplicate file groups (tap opens file)
 *  - Ranked installed apps list with App / Data / Cache breakdown
 *  - "Free up space" shortcut to Android Storage Manager
 */

private data class SenseStorageInfo(val totalBytes: Long, val freeBytes: Long) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedPercent: Int get() = if (totalBytes <= 0L) 0 else ((usedBytes * 100.0) / totalBytes).roundToInt().coerceIn(0, 100)

    companion object {
        fun read(): SenseStorageInfo? = runCatching {
            val s = StatFs(Environment.getDataDirectory().path)
            SenseStorageInfo(s.totalBytes, s.availableBytes)
        }.getOrNull()
    }
}

private data class SenseMemoryStats(
    val storage: SenseStorageInfo,
    val apps: Long?,
    val photos: Long?,
    val videos: Long?,
    val music: Long?,
) {
    val used: Long get() = storage.usedBytes
    val other: Long get() = (used - listOfNotNull(apps, photos, videos, music).sum()).coerceAtLeast(0L)

    companion object {
        fun read(context: Context): SenseMemoryStats? {
            val storage = SenseStorageInfo.read() ?: return null
            val apps = runCatching {
                context.getSystemService(StorageStatsManager::class.java)
                    ?.queryStatsForUser(StorageManager.UUID_DEFAULT, Process.myUserHandle())
                    ?.let { it.appBytes + it.dataBytes + it.cacheBytes }
            }.getOrNull()

            fun mediaSum(uri: Uri): Long? = runCatching {
                context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { c ->
                    var sum = 0L
                    while (c.moveToNext()) sum += c.getLong(0)
                    sum
                }
            }.getOrNull()

            return SenseMemoryStats(
                storage = storage,
                apps = apps,
                photos = mediaSum(MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
                videos = mediaSum(MediaStore.Video.Media.EXTERNAL_CONTENT_URI),
                music = mediaSum(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI),
            )
        }
    }
}

private data class SenseAppSize(
    val label: String,
    val packageName: String,
    val app: Long,
    val data: Long,
    val cache: Long,
) {
    val total: Long get() = app + data + cache
}

private data class SenseBigFile(val name: String, val size: Long, val uri: Uri)

private data class TreemapCell(val x: Float, val y: Float, val w: Float, val h: Float)

private object SenseScan {
    private const val BIG = 12
    private const val MIN_DUPLICATE = 1_000_000L
    const val CACHE_MAX_MS = 60_000L

    fun due(at: Long, now: Long = System.currentTimeMillis()): Boolean = at <= 0L || now - at >= CACHE_MAX_MS

    fun hasUsageAccess(context: Context): Boolean = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun readAppSizes(context: Context, limit: Int = 40, active: () -> Boolean = { true }): List<SenseAppSize> {
        val storage = context.getSystemService(StorageStatsManager::class.java) ?: return emptyList()
        val pm = context.packageManager
        val user = Process.myUserHandle()
        return runCatching {
            pm.getInstalledApplications(0).mapNotNull { info ->
                if (!active()) return emptyList()
                runCatching {
                    val s = storage.queryStatsForPackage(StorageManager.UUID_DEFAULT, info.packageName, user)
                    SenseAppSize(pm.getApplicationLabel(info).toString(), info.packageName, s.appBytes, s.dataBytes, s.cacheBytes)
                }.getOrNull()
            }.sortedByDescending { it.total }.take(limit)
        }.getOrDefault(emptyList())
    }

    fun readBigAndDuplicates(context: Context): Pair<List<SenseBigFile>, List<List<SenseBigFile>>> {
        val all = ArrayList<SenseBigFile>()
        listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        ).forEach { base ->
            runCatching {
                context.contentResolver.query(
                    base,
                    arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE),
                    null,
                    null,
                    "${MediaStore.MediaColumns.SIZE} DESC",
                )?.use { cursor ->
                    var rows = 0
                    while (cursor.moveToNext() && rows++ < 1000) {
                        all += SenseBigFile(
                            cursor.getString(1).orEmpty(),
                            cursor.getLong(2),
                            ContentUris.withAppendedId(base, cursor.getLong(0)),
                        )
                    }
                }
            }
        }
        val big = all.sortedByDescending { it.size }.take(BIG)
        val dupes = all.filter { it.size >= MIN_DUPLICATE }
            .groupBy { it.name to it.size }
            .values
            .filter { it.size > 1 }
            .sortedByDescending { it.first().size * it.size }
            .take(BIG)
        return big to dupes
    }

    fun treemap(values: List<Long>): List<TreemapCell> {
        val total = values.sum().toDouble()
        if (total <= 0.0) return emptyList()
        var x = 0f
        var y = 0f
        var w = 1f
        var h = 1f
        var left = total
        return values.mapIndexed { i, v ->
            val share = if (i == values.lastIndex || left <= 0.0) 1f else (v / left).toFloat()
            left -= v
            if (w >= h) {
                val cw = w * share
                TreemapCell(x, y, cw, h).also { x += cw; w -= cw }
            } else {
                val ch = h * share
                TreemapCell(x, y, w, ch).also { y += ch; h -= ch }
            }
        }
    }

    private const val KEY_FREE = "sense_hist_free"

    @Synchronized
    fun recordFree(context: Context, free: Long) {
        val today = LocalDate.now(ZoneId.systemDefault()).toEpochDay()
        val sp = PreferenceManager.getDefaultSharedPreferences(context)
        val map = sortedMapOf<Long, Long>()
        sp.getString(KEY_FREE, "").orEmpty().lineSequence().forEach { line ->
            val p = line.split(':')
            if (p.size == 2) runCatching { map[p[0].toLong()] = p[1].toLong() }
        }
        map[today] = free
        val kept = map.entries.toList().takeLast(90).joinToString("\n") { "${it.key}:${it.value}" }
        sp.edit().putString(KEY_FREE, kept).apply()
    }

    fun freeHistory(context: Context): List<Pair<Long, Long>> {
        val sp = PreferenceManager.getDefaultSharedPreferences(context)
        return sp.getString(KEY_FREE, "").orEmpty().lineSequence().mapNotNull { line ->
            val p = line.split(':')
            if (p.size == 2) runCatching { p[0].toLong() to p[1].toLong() }.getOrNull() else null
        }.toList()
    }
}

private var senseMemoryCache: SenseMemoryStats? = null
private var senseSizesCache: Pair<Long, List<SenseAppSize>>? = null
private var senseFilesCache: Pair<Long, Pair<List<SenseBigFile>, List<List<SenseBigFile>>>>? = null

private val SensePartColors = listOf(
    Color(0xFF1BA1E2), // Apps (WP Cyan)
    Color(0xFFA4C400), // Photos (WP Lime)
    Color(0xFFF472D0), // Videos (WP Pink)
    Color(0xFFF09609), // Music (WP Amber)
    Color(0xFF8A8A8A), // Other (Grey)
)

private fun openAppInfo(context: Context, packageName: String) {
    val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(page) }
}

private fun openStorageSettings(context: Context) {
    val manage = Intent(StorageManager.ACTION_MANAGE_STORAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(manage) }.onFailure {
        runCatching { context.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

private fun openMediaFile(context: Context, file: SenseBigFile) {
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(file.uri, context.contentResolver.getType(file.uri))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(view) }
}

@Composable
internal fun StorageSensePage(refreshTick: Int) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val allowed = remember(refreshTick) { SenseScan.hasUsageAccess(context) }
    var scanning by remember { mutableIntStateOf(0) }

    val memory by produceState<SenseMemoryStats?>(senseMemoryCache, refreshTick, allowed) {
        scanning++
        try {
            value = withContext(Dispatchers.IO) {
                SenseMemoryStats.read(context)?.also { m ->
                    SenseScan.recordFree(context, m.storage.freeBytes)
                    senseMemoryCache = m
                }
            }
        } finally {
            scanning--
        }
    }

    val sizes by produceState<List<SenseAppSize>?>(senseSizesCache?.second, refreshTick, allowed) {
        if (!allowed) {
            value = emptyList()
            return@produceState
        }
        val kept = senseSizesCache
        if (kept != null && !SenseScan.due(kept.first) && refreshTick == 0) {
            value = kept.second
            return@produceState
        }
        scanning++
        try {
            value = withContext(Dispatchers.IO) {
                SenseScan.readAppSizes(context, active = { isActive }).also {
                    if (it.isNotEmpty()) senseSizesCache = System.currentTimeMillis() to it
                }
            }
        } finally {
            scanning--
        }
    }

    val files by produceState<Pair<List<SenseBigFile>, List<List<SenseBigFile>>>?>(senseFilesCache?.second, refreshTick) {
        val kept = senseFilesCache
        if (kept != null && !SenseScan.due(kept.first) && refreshTick == 0) {
            value = kept.second
            return@produceState
        }
        scanning++
        try {
            value = withContext(Dispatchers.IO) {
                SenseScan.readBigAndDuplicates(context).also {
                    senseFilesCache = System.currentTimeMillis() to it
                }
            }
        } finally {
            scanning--
        }
    }

    val m = memory
    if (m == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(0.5f).height(3.dp),
                color = cs.primary,
                trackColor = cs.surfaceContainerHigh,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "sense_summary") {
            StorageSenseSummary(m, sizes.orEmpty(), allowed, files, scanning > 0)
        }
        senseAppSizeRows(sizes.orEmpty())
    }
}

@Composable
private fun StorageSenseSummary(
    m: SenseMemoryStats,
    sizes: List<SenseAppSize>,
    allowed: Boolean,
    files: Pair<List<SenseBigFile>, List<List<SenseBigFile>>>?,
    scanning: Boolean,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val parts = listOf(
        Triple("Apps", m.apps, SensePartColors[0]),
        Triple("Photos", m.photos, SensePartColors[1]),
        Triple("Videos", m.videos, SensePartColors[2]),
        Triple("Music", m.music, SensePartColors[3]),
        Triple("Other", m.other, SensePartColors[4]),
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        if (scanning) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).height(2.dp),
                color = cs.primary,
                trackColor = Color.Transparent,
            )
        }
        Text(
            text = StringUtils.formatBytes(m.used),
            fontFamily = MetroFont,
            fontWeight = FontWeight.Light,
            fontSize = 40.sp,
            lineHeight = 44.sp,
            color = cs.onBackground,
            maxLines = 1,
        )
        Text(
            text = "of ${StringUtils.formatBytes(m.storage.totalBytes)} (${StringUtils.formatBytes(m.storage.freeBytes)} free)",
            fontFamily = MetroFont,
            fontSize = 15.sp,
            color = cs.onSurfaceVariant,
            maxLines = 2,
        )

        // Donut ring
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            SenseDonut(
                parts = parts.map { (_, size, color) ->
                    val share = if (m.storage.totalBytes <= 0L) 0f else ((size ?: 0L).toFloat() / m.storage.totalBytes.toFloat())
                    share to color
                },
                text = "${m.storage.usedPercent}%",
                description = "${m.storage.usedPercent}% storage used",
            )
        }

        // Category breakdown rows
        parts.forEach { (name, size, color) ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(14.dp).background(color))
                Text(
                    text = name,
                    fontFamily = MetroFont,
                    fontSize = 18.sp,
                    color = cs.onBackground,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                )
                Text(
                    text = size?.let { StringUtils.formatBytes(it) } ?: "—",
                    fontFamily = MetroFont,
                    fontSize = 17.sp,
                    color = cs.onSurfaceVariant,
                )
            }
        }

        val cache = sizes.sumOf { it.cache }
        if (cache > 0L) {
            Text(
                text = "App cache: ${StringUtils.formatBytes(cache)}",
                fontFamily = MetroFont,
                fontSize = 14.sp,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        if (!allowed) {
            Text(
                text = "Allow Usage access to measure individual app sizes and cache.",
                fontFamily = MetroFont,
                fontSize = 13.sp,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
            SenseMetroButton("allow usage access", Modifier.padding(top = 8.dp)) {
                runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }

        SenseMetroButton("free up space", Modifier.padding(top = 12.dp)) {
            openStorageSettings(context)
        }

        // Free space trend over days
        SenseFreeTrend()

        // Interactive Treemap for top 12 apps
        if (sizes.size >= 3) {
            SenseSectionHeader("APPS TREEMAP")
            val top = sizes.take(12)
            SenseTreemap(
                items = top.mapIndexed { i, s -> Triple(s.label, s.total, SensePartColors[i % 4]) },
                onClick = { openAppInfo(context, top[it].packageName) },
            )
        }

        // Largest media files & duplicates
        SenseBigFilesSection(files)

        if (sizes.isNotEmpty()) {
            SenseSectionHeader("BIGGEST APPS")
        }
    }
}

@Composable
private fun SenseSectionHeader(text: String) {
    Text(
        text = text,
        fontFamily = MetroFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        letterSpacing = 1.2.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun SenseMetroButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .border(2.dp, cs.onBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            fontFamily = MetroFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = cs.onBackground,
        )
    }
}

@Composable
private fun SenseDonut(
    parts: List<Pair<Float, Color>>,
    text: String,
    description: String,
    modifier: Modifier = Modifier,
    size: Dp = 150.dp,
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = modifier.size(size).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val stroke = Stroke(18.dp.toPx())
            drawArc(cs.surfaceContainerHigh, 0f, 360f, false, style = stroke)
            var angle = -90f
            parts.forEach { (share, color) ->
                val sweep = 360f * share.coerceIn(0f, 1f)
                if (sweep > 0.5f) drawArc(color, angle, sweep - 1f, false, style = stroke)
                angle += sweep
            }
        }
        Text(
            text = text,
            fontFamily = MetroFont,
            fontWeight = FontWeight.Light,
            fontSize = 26.sp,
            color = cs.onBackground,
            maxLines = 1,
        )
    }
}

@Composable
private fun SenseTreemap(
    items: List<Triple<String, Long, Color>>,
    modifier: Modifier = Modifier,
    onClick: (Int) -> Unit = {},
) {
    val cells = remember(items) { SenseScan.treemap(items.map { it.second }) }
    val bg = MaterialTheme.colorScheme.background
    BoxWithConstraints(modifier.fillMaxWidth().height(190.dp)) {
        cells.forEachIndexed { i, c ->
            val (label, size, color) = items[i]
            val w = maxWidth * c.w
            val h = maxHeight * c.h
            Box(
                modifier = Modifier
                    .offset(maxWidth * c.x, maxHeight * c.y)
                    .size(w, h)
                    .border(1.dp, bg)
                    .background(color)
                    .clickable { onClick(i) }
                    .semantics { contentDescription = "$label, ${StringUtils.formatBytes(size)}" },
            ) {
                if (w > 64.dp && h > 34.dp) {
                    Column(Modifier.padding(4.dp)) {
                        Text(
                            text = label,
                            fontFamily = MetroFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = StringUtils.formatBytes(size),
                            fontFamily = MetroFont,
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SenseFreeTrend() {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val points = remember { SenseScan.freeHistory(context) }
    if (points.size < 2) return
    SenseSectionHeader("FREE SPACE TREND")
    val low = points.minOf { it.second }
    val high = points.maxOf { it.second }
    Canvas(Modifier.fillMaxWidth().height(70.dp).background(cs.surfaceContainerHigh)) {
        val dx = size.width / (points.size - 1)
        val span = (high - low).coerceAtLeast(1L).toFloat()
        var prev: Offset? = null
        points.forEachIndexed { i, (_, free) ->
            val at = Offset(i * dx, size.height - 6.dp.toPx() - (size.height - 12.dp.toPx()) * (free - low) / span)
            prev?.let { drawLine(cs.primary, it, at, 2.dp.toPx()) }
            prev = at
        }
    }
    Text(
        text = "${StringUtils.formatBytes(low)} – ${StringUtils.formatBytes(high)}",
        fontFamily = MetroFont,
        fontSize = 12.sp,
        color = cs.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun SenseBigFilesSection(files: Pair<List<SenseBigFile>, List<List<SenseBigFile>>>?) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    SenseSectionHeader("LARGEST FILES")
    if (files == null) {
        Text("Scanning media…", fontFamily = MetroFont, fontSize = 14.sp, color = cs.onSurfaceVariant)
        return
    }
    if (files.first.isEmpty()) {
        Text("No large media files found.", fontFamily = MetroFont, fontSize = 14.sp, color = cs.onSurfaceVariant)
        return
    }
    files.first.forEach { f ->
        SenseFileRow(f.name, StringUtils.formatBytes(f.size)) { openMediaFile(context, f) }
    }
    if (files.second.isNotEmpty()) {
        SenseSectionHeader("POSSIBLE DUPLICATES")
        files.second.forEach { group ->
            val first = group.first()
            SenseFileRow("${first.name} ×${group.size}", StringUtils.formatBytes(first.size * group.size)) {
                openMediaFile(context, first)
            }
        }
    }
}

@Composable
private fun SenseFileRow(name: String, size: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            fontFamily = MetroFont,
            fontSize = 16.sp,
            color = cs.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = size,
            fontFamily = MetroFont,
            fontSize = 15.sp,
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
}

private fun LazyListScope.senseAppSizeRows(sizes: List<SenseAppSize>) {
    itemsIndexed(sizes, key = { _, s -> "sense_app:${s.packageName}" }) { _, app ->
        val context = LocalContext.current
        val cs = MaterialTheme.colorScheme
        var icon by remember(app.packageName) { mutableStateOf<ImageBitmap?>(AppsRepository.cachedIcon(app.packageName)) }
        if (icon == null) {
            LaunchedEffect(app.packageName) {
                icon = withContext(Dispatchers.IO) { AppsRepository.loadIcon(context, app.packageName, 72) }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { openAppInfo(context, app.packageName) }
                .padding(vertical = 5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val bmp = icon
                if (bmp != null) {
                    Image(bitmap = bmp, contentDescription = null, modifier = Modifier.size(28.dp))
                } else {
                    Icon(Icons.Filled.Android, null, tint = cs.primary, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = app.label,
                    fontFamily = MetroFont,
                    fontSize = 18.sp,
                    color = cs.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = StringUtils.formatBytes(app.total),
                    fontFamily = MetroFont,
                    fontSize = 16.sp,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(
                text = "App ${StringUtils.formatBytes(app.app)} · Data ${StringUtils.formatBytes(app.data)} · Cache ${StringUtils.formatBytes(app.cache)}",
                fontFamily = MetroFont,
                fontSize = 12.sp,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 38.dp, top = 1.dp),
            )
        }
    }
}
