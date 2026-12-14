package com.the412banner.bfe.syncthing

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.the412banner.bfe.MainActivity
import com.the412banner.bfe.R
import com.the412banner.bfe.core.StringUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.ArrayDeque

/**
 * Reliable background ForegroundService managing the bundled `libsyncthingnative.so` daemon:
 *  - Enforces run conditions (Wi-Fi only by default, optional Mobile Data, optional Charging only)
 *  - Holds PARTIAL_WAKE_LOCK + WifiLock while syncing so Doze never interrupts transfers
 *  - Auto-restarts on unexpected process exit with exponential backoff
 *  - Polls local REST API (127.0.0.1:8384) and publishes live [StSnapshot] for the Windows Phone UI
 */
class SyncthingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var supervisorJob: Job? = null
    private var pollerJob: Job? = null
    @Volatile private var process: Process? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    private var powerReceiver: BroadcastReceiver? = null
    private var lastConnTimeMs = 0L
    private val lastDevBytes = HashMap<String, Pair<Long, Long>>()
    private var lastTotalBytes: Pair<Long, Long>? = null
    private val logRing = ArrayDeque<String>(MAX_LOGS)
    private val logLock = Any()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        registerConditionWatchers()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                SyncthingPrefs.setEnabled(this, false)
                stopDaemonAndService()
                return START_NOT_STICKY
            }
            ACTION_RESTART -> {
                SyncthingPrefs.setEnabled(this, true)
                startForegroundCompat(buildNotification("Restarting Syncthing…"))
                scope.launch {
                    stopNativeProcess()
                    evaluateAndRun()
                }
                return START_STICKY
            }
            ACTION_RECHECK -> {
                if (!SyncthingPrefs.isEnabled(this)) {
                    stopDaemonAndService()
                    return START_NOT_STICKY
                }
                startForegroundCompat(buildNotification(SyncthingManager.state.value.statusDetail))
                evaluateAndRun()
                return START_STICKY
            }
            else -> {
                SyncthingPrefs.setEnabled(this, true)
                startForegroundCompat(buildNotification("Starting Syncthing…"))
                evaluateAndRun()
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
        unregisterConditionWatchers()
        supervisorJob?.cancel()
        pollerJob?.cancel()
        stopNativeProcessSync()
        releaseLocks()
        scope.cancel()
        SyncthingManager.update {
            it.copy(
                runState = SyncthingRunState.STOPPED,
                statusDetail = "Stopped",
                totalInBps = 0L,
                totalOutBps = 0L,
            )
        }
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun checkConditions(): String? {
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val hasWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        val hasMobile = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val allowMobile = SyncthingPrefs.allowMobileData(this)
        val wifiOnly = SyncthingPrefs.isWifiOnly(this) && !allowMobile

        if (wifiOnly && !hasWifi) return "Waiting for Wi-Fi"
        if (!hasWifi && !hasMobile) return "Waiting for network"

        if (SyncthingPrefs.isChargingOnly(this)) {
            val batt = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = batt?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            if (!charging) return "Waiting for charger"
        }
        return null
    }

    @Synchronized
    private fun evaluateAndRun() {
        if (!SyncthingPrefs.isEnabled(this)) {
            stopDaemonAndService()
            return
        }
        val waitReason = checkConditions()
        if (waitReason != null) {
            supervisorJob?.cancel()
            pollerJob?.cancel()
            scope.launch {
                stopNativeProcess()
                releaseLocks()
                SyncthingManager.update {
                    it.copy(
                        runState = SyncthingRunState.WAITING_CONDITIONS,
                        statusDetail = waitReason,
                        totalInBps = 0L,
                        totalOutBps = 0L,
                    )
                }
                updateNotification(waitReason)
            }
            return
        }
        if (supervisorJob?.isActive == true) return
        startSupervisor()
    }

    private fun startSupervisor() {
        supervisorJob?.cancel()
        pollerJob?.cancel()
        supervisorJob = scope.launch {
            var backoffMs = 2000L
            while (isActive && SyncthingPrefs.isEnabled(this@SyncthingService)) {
                val waitReason = checkConditions()
                if (waitReason != null) {
                    stopNativeProcess()
                    releaseLocks()
                    SyncthingManager.update {
                        it.copy(runState = SyncthingRunState.WAITING_CONDITIONS, statusDetail = waitReason)
                    }
                    updateNotification(waitReason)
                    return@launch
                }

                val bin = File(applicationInfo.nativeLibraryDir, "libsyncthingnative.so")
                if (!bin.exists()) {
                    val msg = "libsyncthingnative.so not found in nativeLibraryDir"
                    appendLog(msg)
                    SyncthingManager.update {
                        it.copy(runState = SyncthingRunState.ERROR, statusDetail = "Binary missing", errorMessage = msg)
                    }
                    updateNotification("Syncthing binary missing")
                    return@launch
                }

                val homeDir = File(filesDir, "syncthing").apply { mkdirs() }
                val apiKey = SyncthingPrefs.apiKey(this@SyncthingService)
                // If an orphaned instance from an earlier start still holds the LevelDB lock, shut it down cleanly.
                val preApi = SyncthingApi(apiKey)
                if (preApi.ping()) {
                    preApi.shutdown()
                    delay(800L)
                }
                SyncthingManager.update {
                    it.copy(runState = SyncthingRunState.STARTING, statusDetail = "Starting…", errorMessage = null)
                }
                updateNotification("Starting Syncthing…")
                acquireLocks()

                val pb = ProcessBuilder(
                    bin.absolutePath,
                    "serve",
                    "--no-browser",
                    "--no-restart",
                    "--home=${homeDir.absolutePath}",
                    "--gui-address=${SyncthingPrefs.GUI_ADDRESS}",
                    "--gui-apikey=$apiKey",
                ).apply {
                    directory(homeDir)
                    redirectErrorStream(true)
                    environment().apply {
                        put("HOME", homeDir.absolutePath)
                        put("TMPDIR", cacheDir.absolutePath)
                        put("STNORESTART", "1")
                        put("STNOUPGRADE", "1")
                        put("STGUIAPIKEY", apiKey)
                    }
                }

                val startedAt = System.currentTimeMillis()
                val proc = try {
                    pb.start()
                } catch (err: Exception) {
                    appendLog("Failed to launch syncthing: ${err.message}")
                    SyncthingManager.update {
                        it.copy(runState = SyncthingRunState.ERROR, statusDetail = "Launch failed", errorMessage = err.message)
                    }
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                    continue
                }
                process = proc
                appendLog("Syncthing process started (pid alive)")

                // Start REST API poller alongside the running daemon.
                startPoller(apiKey)

                // Drain stdout/stderr into ring buffer so process never blocks on pipe buffer.
                runCatching {
                    proc.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { line -> appendLog(line) }
                    }
                }
                val code = runCatching { proc.waitFor() }.getOrDefault(-1)
                process = null
                pollerJob?.cancel()
                appendLog("Syncthing exited with code $code")

                if (!isActive || !SyncthingPrefs.isEnabled(this@SyncthingService)) break
                if (System.currentTimeMillis() - startedAt > 60_000L) backoffMs = 2000L
                SyncthingManager.update {
                    it.copy(runState = SyncthingRunState.STARTING, statusDetail = "Restarting in ${backoffMs / 1000}s…")
                }
                updateNotification("Syncthing restarting…")
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
            }
        }
    }

    private fun startPoller(apiKey: String) {
        pollerJob?.cancel()
        val api = SyncthingApi(apiKey)
        pollerJob = scope.launch {
            var version = ""
            // Wait up to 20s for HTTP REST API to become responsive.
            for (attempt in 0 until 40) {
                if (!isActive) return@launch
                if (api.ping()) break
                delay(500L)
            }
            version = api.systemVersion()
            while (isActive && process?.isAlive == true) {
                pollOnce(api, version)
                delay(if (SyncthingManager.uiVisible) 2500L else 12_000L)
            }
        }
    }

    private fun pollOnce(api: SyncthingApi, version: String) {
        val status = api.systemStatus() ?: return
        val myId = status.optString("myID")
        val cfg = api.config() ?: return
        val conns = api.connections()

        val now = System.currentTimeMillis()
        val dtSec = ((now - lastConnTimeMs) / 1000.0).takeIf { lastConnTimeMs > 0L && it > 0.2 }
        lastConnTimeMs = now

        val totalObj = conns?.optJSONObject("total")
        val totIn = totalObj?.optLong("inBytesTotal", 0L) ?: 0L
        val totOut = totalObj?.optLong("outBytesTotal", 0L) ?: 0L
        var totalInBps = 0L
        var totalOutBps = 0L
        val prevTot = lastTotalBytes
        if (dtSec != null && prevTot != null) {
            totalInBps = ((totIn - prevTot.first).coerceAtLeast(0L) / dtSec).toLong()
            totalOutBps = ((totOut - prevTot.second).coerceAtLeast(0L) / dtSec).toLong()
        }
        lastTotalBytes = totIn to totOut

        // Parse devices
        val connMap = conns?.optJSONObject("connections")
        val devArr = cfg.optJSONArray("devices")
        val devices = mutableListOf<StDevice>()
        val devNames = HashMap<String, String>()
        var myDeviceName = Build.MODEL
        if (devArr != null) {
            for (i in 0 until devArr.length()) {
                val d = devArr.optJSONObject(i) ?: continue
                val id = d.optString("deviceID")
                val name = d.optString("name")
                devNames[id] = name.ifBlank { id.take(7) }
                if (id == myId) {
                    if (name.isNotBlank()) myDeviceName = name
                    continue
                }
                val c = connMap?.optJSONObject(id)
                val connected = c?.optBoolean("connected", false) == true
                val inBytes = c?.optLong("inBytesTotal", 0L) ?: 0L
                val outBytes = c?.optLong("outBytesTotal", 0L) ?: 0L
                val prev = lastDevBytes[id]
                val inBps = if (dtSec != null && prev != null && connected) ((inBytes - prev.first).coerceAtLeast(0L) / dtSec).toLong() else 0L
                val outBps = if (dtSec != null && prev != null && connected) ((outBytes - prev.second).coerceAtLeast(0L) / dtSec).toLong() else 0L
                lastDevBytes[id] = inBytes to outBytes

                val addrsArr = d.optJSONArray("addresses")
                val addrs = if (addrsArr != null) List(addrsArr.length()) { addrsArr.optString(it) } else listOf("dynamic")
                val pct = if (connected && SyncthingManager.uiVisible) api.deviceCompletion(id) else 100

                devices += StDevice(
                    id = id,
                    name = name,
                    paused = d.optBoolean("paused", false),
                    introducer = d.optBoolean("introducer", false),
                    autoAcceptFolders = d.optBoolean("autoAcceptFolders", false),
                    compression = d.optString("compression", "metadata"),
                    addresses = addrs,
                    connected = connected,
                    address = c?.optString("address").orEmpty(),
                    inBytesTotal = inBytes,
                    outBytesTotal = outBytes,
                    inBps = inBps,
                    outBps = outBps,
                    completionPct = pct,
                )
            }
        }

        // Parse folders + live status
        val folderArr = cfg.optJSONArray("folders")
        val folders = mutableListOf<StFolder>()
        if (folderArr != null) {
            for (i in 0 until folderArr.length()) {
                val f = folderArr.optJSONObject(i) ?: continue
                val id = f.optString("id")
                val paused = f.optBoolean("paused", false)
                val st = if (!paused) api.folderStatus(id) else null
                val devListArr = f.optJSONArray("devices")
                val fDevIds = if (devListArr != null) {
                    (0 until devListArr.length()).mapNotNull { devListArr.optJSONObject(it)?.optString("deviceID") }
                        .filter { it.isNotBlank() && it != myId }
                } else emptyList()
                val verObj = f.optJSONObject("versioning")
                val verType = verObj?.optString("type").orEmpty()
                val verParams = verObj?.optJSONObject("params")
                val verKeep = when (verType) {
                    "trashcan" -> verParams?.optString("cleanoutDays")?.toIntOrNull() ?: 30
                    "simple" -> verParams?.optString("keep")?.toIntOrNull() ?: 5
                    else -> 5
                }
                folders += StFolder(
                    id = id,
                    label = f.optString("label"),
                    path = f.optString("path"),
                    type = f.optString("type", "sendreceive"),
                    paused = paused,
                    fsWatcherEnabled = f.optBoolean("fsWatcherEnabled", true),
                    rescanIntervalS = f.optInt("rescanIntervalS", 3600),
                    versioningType = verType,
                    versioningKeep = verKeep,
                    deviceIds = fDevIds,
                    state = if (paused) "paused" else st?.optString("state", "idle").orEmpty().ifBlank { "idle" },
                    globalFiles = st?.optLong("globalFiles", 0L) ?: 0L,
                    localFiles = st?.optLong("localFiles", 0L) ?: 0L,
                    globalBytes = st?.optLong("globalBytes", 0L) ?: 0L,
                    localBytes = st?.optLong("localBytes", 0L) ?: 0L,
                    needFiles = st?.optLong("needFiles", 0L) ?: 0L,
                    needBytes = st?.optLong("needBytes", 0L) ?: 0L,
                    error = st?.optString("error").orEmpty(),
                )
            }
        }

        // Parse options
        val optObj = cfg.optJSONObject("options") ?: JSONObject()
        val options = StOptions(
            deviceName = myDeviceName,
            globalAnnounceEnabled = optObj.optBoolean("globalAnnounceEnabled", true),
            localAnnounceEnabled = optObj.optBoolean("localAnnounceEnabled", true),
            relaysEnabled = optObj.optBoolean("relaysEnabled", true),
            natEnabled = optObj.optBoolean("natEnabled", true),
            maxSendKbps = optObj.optInt("maxSendKbps", 0),
            maxRecvKbps = optObj.optInt("maxRecvKbps", 0),
        )

        val pendingDevices = api.pendingDevices()
        val pendingFolders = api.pendingFolders(devNames)

        val syncingFolder = folders.firstOrNull { it.state == "syncing" || it.state == "sync-preparing" }
        val scanningFolder = folders.firstOrNull { it.state == "scanning" }
        val connectedCount = devices.count { it.connected }
        val detail = when {
            syncingFolder != null -> "Syncing ${syncingFolder.displayName} (${syncingFolder.syncPercent}%)"
            scanningFolder != null -> "Scanning ${scanningFolder.displayName}"
            connectedCount > 0 -> "Up to date · $connectedCount connected"
            devices.isEmpty() -> "Running · no devices paired"
            else -> "Running · 0 connected"
        }

        val logsSnap = synchronized(logLock) { logRing.toList() }
        SyncthingManager.update {
            it.copy(
                runState = SyncthingRunState.RUNNING,
                statusDetail = detail,
                myId = myId,
                version = version,
                totalInBps = totalInBps,
                totalOutBps = totalOutBps,
                folders = folders,
                devices = devices,
                pendingDevices = pendingDevices,
                pendingFolders = pendingFolders,
                options = options,
                logs = logsSnap,
                errorMessage = null,
            )
        }

        val speedSuffix = if (totalInBps > 1024 || totalOutBps > 1024) {
            " · ↓${StringUtils.formatBytes(totalInBps)}/s ↑${StringUtils.formatBytes(totalOutBps)}/s"
        } else ""
        updateNotification("$detail$speedSuffix")
    }

    private fun stopDaemonAndService() {
        supervisorJob?.cancel()
        pollerJob?.cancel()
        scope.launch {
            stopNativeProcess()
            releaseLocks()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private suspend fun stopNativeProcess() {
        val proc = process ?: return
        if (proc.isAlive) {
            runCatching { SyncthingApi(SyncthingPrefs.apiKey(this)).shutdown() }
            for (i in 0 until 10) {
                if (!proc.isAlive) break
                delay(200L)
            }
            if (proc.isAlive) {
                proc.destroy()
                delay(300L)
                if (proc.isAlive) proc.destroyForcibly()
            }
        }
        process = null
    }

    private fun stopNativeProcessSync() {
        val proc = process ?: return
        runCatching { proc.destroy() }
        runCatching { if (proc.isAlive) proc.destroyForcibly() }
        process = null
    }

    private fun acquireLocks() {
        if (wakeLock?.isHeld != true) {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FORT:SyncthingWakeLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        if (wifiLock?.isHeld != true) {
            val wm = applicationContext.getSystemService(WifiManager::class.java)
            @Suppress("DEPRECATION")
            wifiLock = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "FORT:SyncthingWifiLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
    }

    private fun registerConditionWatchers() {
        val cm = getSystemService(ConnectivityManager::class.java)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { evaluateAndRun() }
            override fun onLost(network: Network) { evaluateAndRun() }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { evaluateAndRun() }
        }
        runCatching {
            cm?.registerNetworkCallback(NetworkRequest.Builder().build(), cb)
            netCallback = cb
        }
        val rx = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { evaluateAndRun() }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        runCatching {
            registerReceiver(rx, filter)
            powerReceiver = rx
        }
    }

    private fun unregisterConditionWatchers() {
        netCallback?.let { cb ->
            runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) }
        }
        netCallback = null
        powerReceiver?.let { rx -> runCatching { unregisterReceiver(rx) } }
        powerReceiver = null
    }

    private fun appendLog(line: String) {
        synchronized(logLock) {
            if (logRing.size >= MAX_LOGS) logRing.removeFirst()
            logRing.addLast(line)
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(CHANNEL_ID, "Syncthing background sync", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Keeps Syncthing running reliably in the background"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, SyncthingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_syncthing)
            .setColor(SyncthingManager.state.value.indicator().argb.toInt())
            .setContentTitle("FORT Syncthing")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun updateNotification(text: String) {
        runCatching {
            getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotification(text))
        }
    }

    companion object {
        const val CHANNEL_ID = "syncthing_sync"
        const val NOTIF_ID = 4129
        const val ACTION_START = "com.the412banner.bfe.syncthing.START"
        const val ACTION_STOP = "com.the412banner.bfe.syncthing.STOP"
        const val ACTION_RESTART = "com.the412banner.bfe.syncthing.RESTART"
        const val ACTION_RECHECK = "com.the412banner.bfe.syncthing.RECHECK"
        private const val MAX_LOGS = 200
    }
}

/** Singleton facade used by the Compose UI to observe Syncthing state and run actions. */
object SyncthingManager {
    private val _state = MutableStateFlow(StSnapshot())
    val state: StateFlow<StSnapshot> = _state.asStateFlow()

    @Volatile var uiVisible: Boolean = false

    internal fun update(transform: (StSnapshot) -> StSnapshot) {
        _state.value = transform(_state.value)
    }

    fun start(ctx: Context) {
        SyncthingPrefs.setEnabled(ctx, true)
        val intent = Intent(ctx, SyncthingService::class.java).setAction(SyncthingService.ACTION_START)
        ctx.startForegroundService(intent)
    }

    fun stop(ctx: Context) {
        SyncthingPrefs.setEnabled(ctx, false)
        val intent = Intent(ctx, SyncthingService::class.java).setAction(SyncthingService.ACTION_STOP)
        runCatching { ctx.startService(intent) }
    }

    fun restart(ctx: Context) {
        val intent = Intent(ctx, SyncthingService::class.java).setAction(SyncthingService.ACTION_RESTART)
        ctx.startForegroundService(intent)
    }

    fun recheckConditions(ctx: Context) {
        if (!SyncthingPrefs.isEnabled(ctx)) return
        val intent = Intent(ctx, SyncthingService::class.java).setAction(SyncthingService.ACTION_RECHECK)
        runCatching { ctx.startForegroundService(intent) }
    }

    fun api(ctx: Context): SyncthingApi = SyncthingApi(SyncthingPrefs.apiKey(ctx))
}
