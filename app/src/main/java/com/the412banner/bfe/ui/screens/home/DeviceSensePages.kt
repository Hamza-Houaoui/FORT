package com.the412banner.bfe.ui.screens.home

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Process
import android.provider.Settings
import android.telephony.TelephonyManager
import android.text.format.DateUtils
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.the412banner.bfe.ui.screens.apps.AppsRepository
import com.the412banner.bfe.ui.theme.MetroFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import kotlin.math.abs

/**
 * Time, Battery, and Network pages ported from MetroWinLauncher (`DataPages.kt` + `DevicePages.kt` + `UsageReader.kt`).
 */

// ── Shared helpers ──────────────────────────────────────────────────────────────────────────────

private fun hasUsageAccess(context: Context): Boolean = runCatching {
    val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
    @Suppress("DEPRECATION")
    ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
}.getOrDefault(false)

private fun formatDurationMs(millis: Long): String {
    val totalMin = (millis / 60_000L).coerceAtLeast(0L)
    val h = totalMin / 60L
    val m = totalMin % 60L
    return when {
        h > 0L && m > 0L -> "${h}h ${m}m"
        h > 0L -> "${h}h"
        totalMin > 0L -> "${m}m"
        millis > 0L -> "<1m"
        else -> "0m"
    }
}

@Composable
private fun DeviceInfoRow(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontFamily = MetroFont,
            fontSize = 17.sp,
            color = cs.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            fontFamily = MetroFont,
            fontSize = 17.sp,
            color = cs.onBackground,
        )
    }
}

@Composable
private fun DeviceMetroButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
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
private fun DeviceSectionLabel(text: String) {
    Text(
        text = text,
        fontFamily = MetroFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        letterSpacing = 1.2.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun SenseGauge(
    fraction: Float,
    color: Color,
    text: String,
    description: String,
    modifier: Modifier = Modifier,
    size: Dp = 140.dp,
) {
    val cs = MaterialTheme.colorScheme
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(600), label = "sense_gauge")
    Box(
        modifier = modifier.size(size).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val stroke = Stroke(10.dp.toPx())
            drawArc(cs.surfaceContainerHigh, 135f, 270f, false, style = stroke)
            drawArc(color, 135f, 270f * shown, false, style = stroke)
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

// ── 1. TIME PAGE ────────────────────────────────────────────────────────────────────────────────

private data class SenseAppTime(val label: String, val packageName: String, val millis: Long, val lastUsed: Long)

private fun readScreenTime(context: Context, days: Int, limit: Int = 40): List<SenseAppTime> = runCatching {
    val now = ZonedDateTime.now()
    val from = now.toLocalDate().minusDays(days - 1L).atStartOfDay(now.zone).toInstant().toEpochMilli()
    val to = now.toInstant().toEpochMilli()
    val pm = context.packageManager
    val homePkg = runCatching {
        pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
    }.getOrNull()
    val leaveOut = setOfNotNull(homePkg)
    val manager = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
    manager.queryAndAggregateUsageStats(from, to).values
        .filter { it.totalTimeInForeground > 0L && it.packageName !in leaveOut }
        .mapNotNull { u ->
            val name = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(u.packageName, 0)).toString() }.getOrNull()
                ?: return@mapNotNull null
            SenseAppTime(name, u.packageName, u.totalTimeInForeground, u.lastTimeUsed)
        }
        .sortedByDescending { it.millis }
        .take(limit)
}.getOrDefault(emptyList())

@Composable
internal fun TimeSensePage(refreshTick: Int) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val allowed = remember(refreshTick) { hasUsageAccess(context) }
    var days by remember { mutableIntStateOf(1) }

    val list by produceState<List<SenseAppTime>?>(null, days, refreshTick, allowed) {
        value = if (!allowed) emptyList() else withContext(Dispatchers.IO) { readScreenTime(context, days) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
        ) {
            items(listOf(1 to "today", 7 to "7 days", 30 to "30 days")) { (d, label) ->
                val active = days == d
                Box(
                    modifier = Modifier
                        .background(if (active) cs.primary else Color.Transparent)
                        .border(1.5.dp, if (active) cs.primary else cs.outline)
                        .clickable { days = d }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = label,
                        fontFamily = MetroFont,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 14.sp,
                        color = if (active) Color.White else cs.onBackground,
                    )
                }
            }
        }

        if (!allowed) {
            Text(
                text = "Allow Usage access to see screen time per app.",
                fontFamily = MetroFont,
                fontSize = 15.sp,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            DeviceMetroButton("allow usage access", Modifier.padding(top = 12.dp)) {
                runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            return
        }

        val rows = list
        if (rows == null) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(2.dp),
                color = cs.primary,
                trackColor = Color.Transparent,
            )
            return
        }

        Text(
            text = formatDurationMs(rows.sumOf { it.millis }),
            fontFamily = MetroFont,
            fontWeight = FontWeight.Light,
            fontSize = 36.sp,
            lineHeight = 40.sp,
            color = cs.onBackground,
            maxLines = 1,
        )
        Text(
            text = "Screen time",
            fontFamily = MetroFont,
            fontSize = 15.sp,
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 10.dp),
        )

        if (rows.isEmpty()) {
            Text("No screen time recorded for this period.", fontFamily = MetroFont, fontSize = 14.sp, color = cs.onSurfaceVariant)
            return
        }

        val maxMillis = rows.first().millis.coerceAtLeast(1L)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(rows, key = { _, r -> "time:${r.packageName}" }) { _, app ->
                var icon by remember(app.packageName) { mutableStateOf<ImageBitmap?>(AppsRepository.cachedIcon(app.packageName)) }
                if (icon == null) {
                    LaunchedEffect(app.packageName) {
                        icon = withContext(Dispatchers.IO) { AppsRepository.loadIcon(context, app.packageName, 72) }
                    }
                }
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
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
                            text = formatDurationMs(app.millis),
                            fontFamily = MetroFont,
                            fontSize = 16.sp,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(modifier = Modifier.fillMaxWidth().height(5.dp).background(cs.surfaceContainerHigh)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((app.millis.toFloat() / maxMillis.toFloat()).coerceIn(0f, 1f))
                                .height(5.dp)
                                .background(cs.primary),
                        )
                    }
                    val rel = DateUtils.getRelativeTimeSpanString(
                        app.lastUsed,
                        System.currentTimeMillis(),
                        DateUtils.MINUTE_IN_MILLIS,
                    ).toString()
                    Text(
                        text = "Last used $rel",
                        fontFamily = MetroFont,
                        fontSize = 12.sp,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

// ── 2. BATTERY PAGE ─────────────────────────────────────────────────────────────────────────────

private data class SenseBatteryReading(
    val percent: Int,
    val charging: Boolean,
    val plugged: Int,
    val celsius: Float,
    val millivolts: Int,
    val health: Int,
    val technology: String,
    val microAmps: Long?,
    val microAmpHours: Long?,
)

private data class SenseBatterySample(val time: Long, val level: Int, val charging: Boolean)

private object SenseBatteryStore {
    private const val KEY = "sense_battery_hist"
    const val GAP_MS = 2 * 3_600_000L

    fun readBattery(context: Context): SenseBatteryReading? {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else 0
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val manager = context.getSystemService(BatteryManager::class.java)
        fun prop(id: Int) = runCatching { manager?.getLongProperty(id) }.getOrNull()?.takeIf { it != Long.MIN_VALUE && it != 0L }
        return SenseBatteryReading(
            percent = pct,
            charging = charging,
            plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
            celsius = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f,
            millivolts = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0),
            health = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN),
            technology = intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty(),
            microAmps = prop(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW),
            microAmpHours = prop(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER),
        )
    }

    @Synchronized
    fun record(context: Context, reading: SenseBatteryReading, minIntervalMs: Long = 15 * 60_000L) {
        val now = System.currentTimeMillis()
        val sp = PreferenceManager.getDefaultSharedPreferences(context)
        val list = read(context, now - 24 * 3_600_000L).toMutableList()
        if (list.isNotEmpty() && now - list.last().time < minIntervalMs) return
        list += SenseBatterySample(now, reading.percent, reading.charging)
        val encoded = list.takeLast(120).joinToString("\n") { "${it.time}:${it.level}:${if (it.charging) 1 else 0}" }
        sp.edit().putString(KEY, encoded).apply()
    }

    fun read(context: Context, sinceMs: Long): List<SenseBatterySample> {
        val sp = PreferenceManager.getDefaultSharedPreferences(context)
        return sp.getString(KEY, "").orEmpty().lineSequence().mapNotNull { line ->
            val p = line.split(':')
            if (p.size == 3) runCatching {
                SenseBatterySample(p[0].toLong(), p[1].toInt(), p[2] == "1")
            }.getOrNull() else null
        }.filter { it.time >= sinceMs }.toList()
    }
}

@Composable
internal fun BatterySensePage(refreshTick: Int) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val reading by produceState<SenseBatteryReading?>(null, refreshTick) {
        value = withContext(Dispatchers.IO) {
            SenseBatteryStore.readBattery(context)?.also { SenseBatteryStore.record(context, it) }
        }
    }
    val history by produceState<List<SenseBatterySample>>(emptyList(), refreshTick) {
        value = withContext(Dispatchers.IO) {
            SenseBatteryStore.read(context, System.currentTimeMillis() - 24 * 3_600_000L)
        }
    }
    val b = reading
    if (b == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Battery info unavailable.", fontFamily = MetroFont, color = cs.onSurfaceVariant)
        }
        return
    }
    val low = b.percent <= 15 && !b.charging
    val levelColor = if (low) cs.error else Color(0xFFA4C400)
    val health = when (b.health) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
        BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
        else -> "Unknown"
    }
    val plugged = when (b.plugged) {
        BatteryManager.BATTERY_PLUGGED_AC -> "AC"
        BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
        else -> ""
    }
    val statusText = (if (b.charging) "Charging" else "Discharging") + (if (plugged.isNotEmpty()) " · $plugged" else "")
    val rows = listOfNotNull(
        "Status" to statusText,
        "Temperature" to "%.1f °C".format(b.celsius),
        "Voltage" to "${b.millivolts} mV",
        "Health" to health,
        b.technology.takeIf { it.isNotEmpty() }?.let { "Technology" to it },
        b.microAmps?.let { "Current" to "${(abs(it) / 1000).toInt()} mA" },
        b.microAmpHours?.let { "Charge" to "${(it / 1000).toInt()} mAh" },
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            SenseGauge(
                fraction = b.percent / 100f,
                color = levelColor,
                text = "${b.percent}%",
                description = "Battery ${b.percent}%",
            )
        }
        rows.forEach { (k, v) -> DeviceInfoRow(k, v) }
        DeviceSectionLabel("LAST 24 HOURS")
        if (history.size < 2) {
            Text(
                text = "History chart appears after a few readings are collected.",
                fontFamily = MetroFont,
                fontSize = 13.sp,
                color = cs.onSurfaceVariant,
            )
        } else {
            val chargeColor = Color(0xFFA4C400)
            Canvas(Modifier.fillMaxWidth().height(90.dp).background(cs.surfaceContainerHigh)) {
                val start = history.first().time.toFloat()
                val span = (history.last().time - history.first().time).coerceAtLeast(1L).toFloat()
                var prev: Offset? = null
                var prevTime = 0L
                history.forEach { s ->
                    val at = Offset(size.width * (s.time - start) / span, size.height * (1f - s.level / 100f))
                    if (prev != null && s.time - prevTime <= SenseBatteryStore.GAP_MS) {
                        drawLine(if (s.charging) chargeColor else cs.primary, prev!!, at, 2.dp.toPx())
                    }
                    prev = at
                    prevTime = s.time
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ── 3. NETWORK PAGE ─────────────────────────────────────────────────────────────────────────────

private data class SenseNetworkReading(
    val transport: String,
    val metered: Boolean,
    val downKbps: Int,
    val upKbps: Int,
    val operator: String,
    val roaming: Boolean,
    val vpn: Boolean,
    val validated: Boolean,
)

private fun readNetwork(context: Context): SenseNetworkReading? {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
    val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return null) ?: return null
    val phone = context.getSystemService(TelephonyManager::class.java)
    val transport = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "Bluetooth"
        else -> "Connected"
    }
    return SenseNetworkReading(
        transport = transport,
        metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
        downKbps = caps.linkDownstreamBandwidthKbps,
        upKbps = caps.linkUpstreamBandwidthKbps,
        operator = runCatching { phone?.networkOperatorName.orEmpty() }.getOrDefault(""),
        roaming = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING),
        vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
        validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
    )
}

@Composable
internal fun NetworkSensePage(refreshTick: Int) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val reading by produceState<SenseNetworkReading?>(null, refreshTick) {
        value = withContext(Dispatchers.IO) { readNetwork(context) }
    }

    // Live measured speed ticker every 2 seconds while this tab is visible.
    var liveTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000L)
            liveTick++
        }
    }
    var last by remember { mutableStateOf<Triple<Long, Long, Long>?>(null) }
    val speed by produceState<Pair<Double, Double>?>(null, liveTick) {
        val now = Triple(TrafficStats.getTotalRxBytes(), TrafficStats.getTotalTxBytes(), System.nanoTime())
        val before = last
        last = now
        if (before != null && now.first >= 0 && before.first >= 0) {
            val seconds = (now.third - before.third) / 1e9
            if (seconds > 0.2) {
                value = ((now.first - before.first) * 8 / seconds / 1e6) to ((now.second - before.second) * 8 / seconds / 1e6)
            }
        }
    }

    val saver = remember(refreshTick) {
        runCatching {
            context.getSystemService(ConnectivityManager::class.java)?.restrictBackgroundStatus
                ?: ConnectivityManager.RESTRICT_BACKGROUND_STATUS_DISABLED
        }.getOrDefault(ConnectivityManager.RESTRICT_BACKGROUND_STATUS_DISABLED)
    }

    val n = reading
    if (n == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("×", fontFamily = MetroFont, fontWeight = FontWeight.Light, fontSize = 56.sp, color = cs.onSurfaceVariant)
            Text("Offline", fontFamily = MetroFont, fontSize = 20.sp, color = cs.onSurfaceVariant)
        }
        return
    }

    val saverText = when (saver) {
        ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED -> "On"
        ConnectivityManager.RESTRICT_BACKGROUND_STATUS_WHITELISTED -> "Exempt"
        else -> "Off"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Text(
            text = n.transport.lowercase(),
            fontFamily = MetroFont,
            fontWeight = FontWeight.Light,
            fontSize = 42.sp,
            lineHeight = 46.sp,
            color = cs.onBackground,
            maxLines = 1,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        listOfNotNull(
            n.operator.takeIf { it.isNotEmpty() }?.let { "Operator" to it },
            "Download" to "${n.downKbps / 1000} Mbit/s",
            "Upload" to "${n.upKbps / 1000} Mbit/s",
            speed?.let { "Measured" to "↓ %.1f · ↑ %.1f Mbit/s".format(it.first, it.second) },
            "Metered" to if (n.metered) "Yes" else "No",
            "Roaming" to if (n.roaming) "Yes" else "No",
            "VPN" to if (n.vpn) "Yes" else "No",
            "Internet" to if (n.validated) "Yes" else "No",
            "Data Saver" to saverText,
        ).forEach { (k, v) -> DeviceInfoRow(k, v) }

        DeviceMetroButton("data saver", Modifier.padding(top = 12.dp)) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_DATA_USAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure {
                runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
