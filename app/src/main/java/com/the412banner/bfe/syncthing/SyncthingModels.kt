package com.the412banner.bfe.syncthing

import android.content.Context
import androidx.preference.PreferenceManager
import java.security.SecureRandom

enum class SyncthingRunState {
    STOPPED,
    STARTING,
    RUNNING,
    WAITING_CONDITIONS,
    ERROR,
}

data class StFolder(
    val id: String,
    val label: String,
    val path: String,
    val type: String = "sendreceive", // sendreceive, sendonly, receiveonly
    val paused: Boolean = false,
    val fsWatcherEnabled: Boolean = true,
    val rescanIntervalS: Int = 3600,
    val versioningType: String = "", // "", "trashcan", "simple", "staggered"
    val versioningKeep: Int = 5,
    val deviceIds: List<String> = emptyList(),
    // Live status from /rest/db/status
    val state: String = "idle",
    val globalFiles: Long = 0L,
    val localFiles: Long = 0L,
    val globalBytes: Long = 0L,
    val localBytes: Long = 0L,
    val needFiles: Long = 0L,
    val needBytes: Long = 0L,
    val error: String = "",
) {
    val displayName: String get() = label.ifBlank { id }
    val syncPercent: Int
        get() = when {
            globalBytes <= 0L -> 100
            needBytes <= 0L -> 100
            else -> (((globalBytes - needBytes).coerceAtLeast(0L) * 100L) / globalBytes).toInt().coerceIn(0, 99)
        }
}

data class StDevice(
    val id: String,
    val name: String,
    val paused: Boolean = false,
    val introducer: Boolean = false,
    val autoAcceptFolders: Boolean = false,
    val compression: String = "metadata", // metadata, always, never
    val addresses: List<String> = listOf("dynamic"),
    // Live status from /rest/system/connections
    val connected: Boolean = false,
    val address: String = "",
    val inBytesTotal: Long = 0L,
    val outBytesTotal: Long = 0L,
    val inBps: Long = 0L,
    val outBps: Long = 0L,
    val completionPct: Int = 100,
) {
    val displayName: String get() = name.ifBlank { id.take(7) }
}

data class StPendingDevice(
    val id: String,
    val name: String,
    val address: String,
)

data class StPendingFolder(
    val id: String,
    val label: String,
    val offeredByDeviceId: String,
    val offeredByName: String,
)

data class StOptions(
    val deviceName: String = "",
    val globalAnnounceEnabled: Boolean = true,
    val localAnnounceEnabled: Boolean = true,
    val relaysEnabled: Boolean = true,
    val natEnabled: Boolean = true,
    val maxSendKbps: Int = 0,
    val maxRecvKbps: Int = 0,
)

data class StSnapshot(
    val runState: SyncthingRunState = SyncthingRunState.STOPPED,
    val statusDetail: String = "Stopped",
    val myId: String = "",
    val version: String = "",
    val totalInBps: Long = 0L,
    val totalOutBps: Long = 0L,
    val folders: List<StFolder> = emptyList(),
    val devices: List<StDevice> = emptyList(),
    val pendingDevices: List<StPendingDevice> = emptyList(),
    val pendingFolders: List<StPendingFolder> = emptyList(),
    val options: StOptions = StOptions(),
    val logs: List<String> = emptyList(),
    val errorMessage: String? = null,
)

/** Status-icon colour: white idle, sky blue transferring, orange no network, red stopped/error. */
enum class StIndicator(val argb: Long) {
    IDLE(0xFFFFFFFF), TRANSFER(0xFF29B6F6), NO_NETWORK(0xFFFF9800), STOPPED(0xFFE51400)
}

fun StSnapshot.indicator(): StIndicator = when (runState) {
    SyncthingRunState.STOPPED, SyncthingRunState.ERROR -> StIndicator.STOPPED
    SyncthingRunState.WAITING_CONDITIONS ->
        if (statusDetail.contains("network", true) || statusDetail.contains("Wi-Fi", true)) StIndicator.NO_NETWORK else StIndicator.IDLE
    else -> if (totalInBps > 2048 || totalOutBps > 2048 || folders.any { it.state == "syncing" }) StIndicator.TRANSFER else StIndicator.IDLE
}

object SyncthingPrefs {
    private const val KEY_ENABLED = "st_enabled"
    private const val KEY_WIFI_ONLY = "st_wifi_only"
    private const val KEY_MOBILE_DATA = "st_mobile_data"
    private const val KEY_CHARGING_ONLY = "st_charging_only"
    private const val KEY_START_ON_BOOT = "st_start_on_boot"
    private const val KEY_API_KEY = "st_api_key"
    // Not 8384: another Syncthing app on the phone may already own that port.
    const val GUI_PORT = 18384
    const val GUI_ADDRESS = "127.0.0.1:$GUI_PORT"

    private fun sp(ctx: Context) = PreferenceManager.getDefaultSharedPreferences(ctx)

    fun isEnabled(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_ENABLED, false)
    fun setEnabled(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_ENABLED, v).apply() }

    /** Wi-Fi only is ON by default as requested. */
    fun isWifiOnly(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_WIFI_ONLY, true)
    fun setWifiOnly(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_WIFI_ONLY, v).apply() }

    fun allowMobileData(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_MOBILE_DATA, false)
    fun setAllowMobileData(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean(KEY_MOBILE_DATA, v).putBoolean(KEY_WIFI_ONLY, !v).apply()
    }

    fun isChargingOnly(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_CHARGING_ONLY, false)
    fun setChargingOnly(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_CHARGING_ONLY, v).apply() }

    fun startOnBoot(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_START_ON_BOOT, true)
    fun setStartOnBoot(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_START_ON_BOOT, v).apply() }

    @Synchronized
    fun apiKey(ctx: Context): String {
        val p = sp(ctx)
        val existing = p.getString(KEY_API_KEY, null)
        if (!existing.isNullOrBlank()) return existing
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val key = bytes.joinToString("") { "%02x".format(it) }
        p.edit().putString(KEY_API_KEY, key).apply()
        return key
    }
}
