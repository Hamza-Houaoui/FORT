package com.the412banner.bfe.tailscale

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.system.OsConstants
import android.util.Log
import androidx.core.app.NotificationCompat
import com.the412banner.bfe.MainActivity
import com.the412banner.bfe.R
import com.the412banner.bfe.security.SecretVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import libtailscale.AppContext
import libtailscale.Application
import libtailscale.IPNService
import libtailscale.InputStream
import libtailscale.Libtailscale
import libtailscale.ParcelFileDescriptor
import libtailscale.VPNServiceBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Collections
import java.util.UUID

/**
 * Embedded Tailscale Android VpnService backed by `libtailscale.aar` (arm64-v8a):
 *  - Runs 100% standalone inside FORT with zero external Tailscale app required
 *  - Supports official Tailscale browser OAuth login, Auth Keys (`tskey-auth-...`), and Headscale Control URLs
 *  - Exposes live Tailnet peers, Tailscale IP (`100.x.y.z`), and Exit Node switching via [TailscaleManager]
 */
class TailscaleVpnService : VpnService(), IPNService {

    private val instanceId = UUID.randomUUID().toString()

    override fun id(): String = instanceId

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                TailscaleManager.disconnectInternal(this)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                startForegroundCompat(buildNotification("Connecting to Tailscale…"))
                TailscaleManager.attachService(this)
                return START_STICKY
            }
        }
    }

    override fun onRevoke() {
        TailscaleManager.disconnectInternal(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        TailscaleManager.detachService(this)
        super.onDestroy()
    }

    override fun newBuilder(): VPNServiceBuilder {
        val b = Builder()
            .setSession("FORT Tailscale")
            .setConfigureIntent(openAppIntent())
            .allowFamily(OsConstants.AF_INET)
            .allowFamily(OsConstants.AF_INET6)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            b.setMetered(false)
        }
        return object : VPNServiceBuilder {
            override fun setMTU(mtu: Int) { b.setMtu(mtu) }
            override fun addDNSServer(addr: String) { b.addDnsServer(addr) }
            override fun addSearchDomain(domain: String) { b.addSearchDomain(domain) }
            override fun addRoute(addr: String, prefix: Int) { b.addRoute(addr, prefix) }
            override fun excludeRoute(addr: String, prefix: Int) {
                if (Build.VERSION.SDK_INT >= 33) {
                    runCatching { b.excludeRoute(IpPrefix(InetAddress.getByName(addr), prefix)) }
                }
            }
            override fun addAddress(addr: String, prefix: Int) { b.addAddress(addr, prefix) }
            override fun establish(): ParcelFileDescriptor {
                val pfd = b.establish() ?: error("VpnService.Builder.establish() returned null (VPN permission missing)")
                return ParcelFileDescriptor { pfd.detachFd() }
            }
        }
    }

    override fun close() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun disconnectVPN() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun updateVpnStatus(connected: Boolean) {
        val snap = TailscaleManager.state.value
        val text = if (connected && snap.myIp.isNotBlank()) "Connected · ${snap.myIp}" else if (connected) "Connected" else "Disconnected"
        updateNotification(text)
    }

    internal fun updateNotification(text: String) {
        runCatching {
            getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotification(text))
        }
    }

    override fun onTimeout(startId: Int) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    private fun startForegroundCompat(notification: Notification) {
        startForeground(NOTIF_ID, notification)
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(CHANNEL_ID, "Tailscale VPN", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Keeps FORT's embedded Tailscale VPN tunnel active"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(text: String): Notification {
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, TailscaleVpnService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_server)
            .setContentTitle("FORT Tailscale")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
            .addAction(0, "Disconnect", stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "tailscale_vpn"
        const val NOTIF_ID = 4130
        const val ACTION_CONNECT = "com.the412banner.bfe.tailscale.CONNECT"
        const val ACTION_DISCONNECT = "com.the412banner.bfe.tailscale.DISCONNECT"
    }
}

/**
 * Minimal [AppContext] implementation bridging Android state storage & network interfaces to `libtailscale`.
 */
private class FortTailscaleAppContext(private val appCtx: Context) : AppContext {
    private val storePrefs = appCtx.getSharedPreferences("tailscale_statestore", Context.MODE_PRIVATE)

    override fun log(tag: String?, logLine: String?) {
        Log.d("FORT-TS/${tag.orEmpty()}", logLine.orEmpty())
    }

    private fun vaultName(key: String) = "tailscale:$key"

    override fun encryptToPref(key: String, value: String) {
        val sealed = runCatching { SecretVault.put(appCtx, vaultName(key), value); true }.getOrDefault(false)
        // Keep the pref key present (as an empty marker) for getStateStoreKeysJSON; the value itself
        // is sealed in the Keystore-backed vault. If sealing fails, retain the legacy plaintext value.
        storePrefs.edit().putString(key, if (sealed) "" else value).apply()
    }

    override fun decryptFromPref(key: String): String {
        val sealed = runCatching { SecretVault.get(appCtx, vaultName(key)) }.getOrNull()
        if (sealed != null) return sealed
        val legacy = storePrefs.getString(key, null) ?: return ""
        if (legacy.isNotEmpty()) {
            // Migrate a value written in plaintext by an earlier build into the vault.
            val migrated = runCatching { SecretVault.put(appCtx, vaultName(key), legacy); true }.getOrDefault(false)
            if (migrated) storePrefs.edit().putString(key, "").apply()
        }
        return legacy
    }

    override fun getStateStoreKeysJSON(): String {
        val arr = JSONArray()
        storePrefs.all.keys.forEach { k ->
            if (k.startsWith("statestore-")) arr.put(k.removePrefix("statestore-"))
        }
        return arr.toString()
    }

    override fun getOSVersion(): String = Build.VERSION.RELEASE ?: "14"
    override fun getSDKInt(): Long = Build.VERSION.SDK_INT.toLong()
    override fun getDeviceName(): String = Build.MODEL ?: "Android"
    override fun getInstallSource(): String = "fort"
    override fun shouldUseGoogleDNSFallback(): Boolean = true
    override fun isChromeOS(): Boolean = false
    override fun isClientLoggingEnabled(): Boolean = false

    override fun getInterfacesAsJson(): String {
        val interfaces = runCatching { Collections.list(NetworkInterface.getNetworkInterfaces()) }.getOrDefault(emptyList())
        val arr = JSONArray()
        for (nif in interfaces) {
            runCatching {
                val addrs = JSONArray()
                for (ia in nif.interfaceAddresses) {
                    val host = ia.address?.hostAddress ?: continue
                    addrs.put(JSONObject().put("ip", host).put("prefixLen", ia.networkPrefixLength.toInt()))
                }
                arr.put(
                    JSONObject()
                        .put("name", nif.name)
                        .put("index", nif.index)
                        .put("mtu", nif.mtu)
                        .put("up", nif.isUp)
                        .put("broadcast", nif.supportsMulticast())
                        .put("loopback", nif.isLoopback)
                        .put("pointToPoint", nif.isPointToPoint)
                        .put("multicast", nif.supportsMulticast())
                        .put("addrs", addrs),
                )
            }
        }
        return arr.toString()
    }

    override fun getSyspolicyStringValue(key: String): String = throw NoSuchElementException(key)
    override fun getSyspolicyBooleanValue(key: String): Boolean = throw NoSuchElementException(key)
    override fun getSyspolicyStringArrayJSONValue(key: String): String = throw NoSuchElementException(key)

    override fun hardwareAttestationKeySupported(): Boolean = false
    override fun hardwareAttestationKeyCreate(): String = throw UnsupportedOperationException()
    override fun hardwareAttestationKeyRelease(id: String) = Unit
    override fun hardwareAttestationKeyPublic(id: String): ByteArray = throw UnsupportedOperationException()
    override fun hardwareAttestationKeySign(id: String, data: ByteArray): ByteArray = throw UnsupportedOperationException()
    override fun hardwareAttestationKeyLoad(id: String) = throw UnsupportedOperationException()

    override fun bindSocketToNetwork(fd: Int): Boolean {
        val cm = appCtx.getSystemService(ConnectivityManager::class.java) ?: return TailscaleManager.protectFd(fd)
        // Under our own VPN the active network is the VPN itself; prefer a validated non-VPN network.
        val candidates = cm.allNetworks.mapNotNull { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@mapNotNull null
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            ) network to caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) else null
        }
        val net = candidates.firstOrNull { it.second }?.first ?: candidates.firstOrNull()?.first
        if (net != null) {
            val bound = runCatching {
                val pfd = android.os.ParcelFileDescriptor.adoptFd(fd)
                try {
                    net.bindSocket(pfd.fileDescriptor)
                    true
                } finally {
                    pfd.detachFd()
                }
            }.getOrDefault(false)
            if (bound) return true
        }
        return TailscaleManager.protectFd(fd)
    }

    override fun getUserCACertsPEM(): ByteArray = ByteArray(0)
}

/** Singleton facade managing the embedded `libtailscale.Application` and publishing [TsSnapshot]. */
object TailscaleManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(TsSnapshot())
    val state: StateFlow<TsSnapshot> = _state.asStateFlow()

    @Volatile private var tsApp: Application? = null
    @Volatile private var activeService: TailscaleVpnService? = null
    @Volatile private var transitionState: TsState? = null
    @Volatile private var transitionUntilMs: Long = 0L
    @Volatile private var lastReportedKey: String? = null
    @Volatile var uiVisible: Boolean = false
    private var pollerJob: Job? = null
    private val transitionMutex = Mutex()

    @Synchronized
    fun ensureBackend(ctx: Context): Application {
        tsApp?.let { return it }
        val appCtx = ctx.applicationContext
        val dataDir = File(appCtx.filesDir, "tailscale").apply { mkdirs() }.absolutePath
        val directDir = File(appCtx.cacheDir, "taildrop").apply { mkdirs() }.absolutePath
        val app = Libtailscale.start(dataDir, directDir, false, FortTailscaleAppContext(appCtx))
        tsApp = app
        startPoller()
        return app
    }

    fun connect(ctx: Context) {
        scope.launch {
            transitionMutex.withLock {
                TailscalePrefs.setWantConnected(ctx, true)
                transitionState = TsState.STARTING
                transitionUntilMs = System.currentTimeMillis() + 4_000L
                _state.value = _state.value.copy(state = TsState.STARTING, statusDetail = "Starting…", errorMessage = null)
                val intent = Intent(ctx, TailscaleVpnService::class.java).setAction(TailscaleVpnService.ACTION_CONNECT)
                runCatching { ctx.startForegroundService(intent) }.onFailure { err ->
                    transitionState = null
                    _state.value = _state.value.copy(state = TsState.ERROR, statusDetail = "Start blocked", errorMessage = err.message)
                }
            }
        }
    }

    fun disconnect(ctx: Context) {
        scope.launch {
            transitionMutex.withLock {
                TailscalePrefs.setWantConnected(ctx, false)
                transitionState = TsState.STOPPED
                transitionUntilMs = System.currentTimeMillis() + 4_000L
                _state.value = _state.value.copy(state = TsState.STOPPED, statusDetail = "Disconnected")
                val intent = Intent(ctx, TailscaleVpnService::class.java).setAction(TailscaleVpnService.ACTION_DISCONNECT)
                runCatching { ctx.startService(intent) }
                runCatching { patchPrefs(ctx, JSONObject().put("WantRunning", false).put("WantRunningSet", true)) }
                pollOnce()
            }
        }
    }

    internal fun protectFd(fd: Int): Boolean =
        runCatching { activeService?.protect(fd) == true }.getOrDefault(false)

    internal fun attachService(service: TailscaleVpnService) {
        activeService = service
        scope.launch {
            transitionMutex.withLock {
                if (activeService !== service) return@withLock
                try {
                    ensureBackend(service)
                    Libtailscale.requestVPN(service)
                    delay(400L)
                    if (activeService !== service || transitionState == TsState.STOPPED) return@withLock
                    val controlUrl = TailscalePrefs.controlUrl(service)
                    val authKey = TailscalePrefs.authKey(service)
                    val exitNodeId = TailscalePrefs.exitNodeId(service)
                    val prefsPatch = JSONObject()
                        .put("WantRunning", true)
                        .put("WantRunningSet", true)
                    if (controlUrl.isNotBlank()) {
                        prefsPatch.put("ControlURL", controlUrl).put("ControlURLSet", true)
                    }
                    if (exitNodeId.isNotBlank()) {
                        prefsPatch.put("ExitNodeID", exitNodeId).put("ExitNodeIDSet", true)
                    }
                    patchPrefs(service, prefsPatch)
                    if (authKey.isNotBlank()) {
                        val startPayload = JSONObject()
                            .put("AuthKey", authKey)
                            .put("UpdatePrefs", prefsPatch)
                        callApi("POST", "/localapi/v0/start", startPayload.toString())
                        TailscalePrefs.setAuthKey(service, "")
                    }
                    pollOnce()
                } catch (e: Exception) {
                    _state.value = _state.value.copy(state = TsState.ERROR, statusDetail = "Error", errorMessage = e.message)
                }
            }
        }
    }

    internal fun detachService(service: TailscaleVpnService) {
        if (activeService === service) activeService = null
    }

    internal fun disconnectInternal(service: TailscaleVpnService) {
        lastReportedKey = null
        transitionState = TsState.STOPPED
        transitionUntilMs = System.currentTimeMillis() + 4_000L
        runCatching { Libtailscale.serviceDisconnect(service) }
        if (activeService === service) activeService = null
        _state.value = _state.value.copy(state = TsState.STOPPED, statusDetail = "Disconnected")
        com.the412banner.bfe.ecosystem.EcosystemClient.reportStatus(service)
    }

    fun startInteractiveLogin(ctx: Context, onUrl: (String) -> Unit) {
        scope.launch {
            runCatching {
                ensureBackend(ctx)
                val controlUrl = TailscalePrefs.controlUrl(ctx)
                if (controlUrl.isNotBlank()) {
                    patchPrefs(ctx, JSONObject().put("ControlURL", controlUrl).put("ControlURLSet", true))
                }
                callApi("POST", "/localapi/v0/login-interactive", "")
                for (i in 0 until 20) {
                    pollOnce()
                    val url = _state.value.authUrl
                    if (url.isNotBlank()) {
                        onUrl(url)
                        return@launch
                    }
                    delay(400L)
                }
            }
        }
    }

    fun setExitNode(ctx: Context, nodeId: String) {
        TailscalePrefs.setExitNodeId(ctx, nodeId)
        scope.launch {
            runCatching {
                ensureBackend(ctx)
                patchPrefs(ctx, JSONObject().put("ExitNodeID", nodeId).put("ExitNodeIDSet", true))
                pollOnce()
            }
        }
    }

    fun logout(ctx: Context) {
        scope.launch {
            runCatching {
                ensureBackend(ctx)
                callApi("POST", "/localapi/v0/logout", "")
                pollOnce()
            }
        }
    }

    private fun patchPrefs(ctx: Context, body: JSONObject) {
        ensureBackend(ctx)
        callApi("PATCH", "/localapi/v0/prefs", body.toString())
    }

    private fun callApi(method: String, endpoint: String, body: String? = null): Pair<Int, String> {
        val app = tsApp ?: return 0 to ""
        val stream: InputStream? = if (body != null && body.isNotEmpty()) {
            val bais = ByteArrayInputStream(body.toByteArray(Charsets.UTF_8))
            object : InputStream {
                override fun read(): ByteArray? {
                    val buf = ByteArray(4096)
                    val n = bais.read(buf)
                    return if (n <= 0) null else buf.copyOf(n)
                }
                override fun close() { bais.close() }
            }
        } else null
        val resp = app.callLocalAPI(6000L, method, endpoint, stream)
        val bytes = runCatching { resp.bodyBytes() }.getOrNull()
        return resp.statusCode().toInt() to (bytes?.toString(Charsets.UTF_8).orEmpty())
    }

    private fun startPoller() {
        if (pollerJob?.isActive == true) return
        pollerJob = scope.launch {
            while (isActive) {
                val paused = _state.value.state == TsState.STOPPED && !uiVisible
                if (!paused) pollOnce()
                delay(if (uiVisible) 2500L else 15_000L)
            }
        }
    }

    private fun pollOnce() {
        if (tsApp == null) return
        val (code, text) = runCatching { callApi("GET", "/localapi/v0/status") }.getOrDefault(0 to "")
        if (code != 200 || text.isBlank()) return
        runCatching {
            val obj = JSONObject(text)
            val backendState = obj.optString("BackendState")
            val authUrl = obj.optString("AuthURL")
            val selfObj = obj.optJSONObject("Self")
            val selfIps = selfObj?.optJSONArray("TailscaleIPs")
            val myIp = if (selfIps != null && selfIps.length() > 0) selfIps.optString(0) else ""
            val myHost = selfObj?.optString("HostName").orEmpty()
            val tailnet = obj.optJSONObject("CurrentTailnet")?.optString("Name").orEmpty()

            val peersObj = obj.optJSONObject("Peer")
            val peers = mutableListOf<TsPeer>()
            var activeExitId = ""
            var activeExitName = ""
            if (peersObj != null) {
                peersObj.keys().forEach { k ->
                    val p = peersObj.optJSONObject(k) ?: return@forEach
                    val id = p.optString("ID").ifBlank { k }
                    val ips = p.optJSONArray("TailscaleIPs")
                    val ip = if (ips != null && ips.length() > 0) ips.optString(0) else ""
                    val host = p.optString("HostName").ifBlank { p.optString("DNSName").substringBefore('.') }
                    val exitOpt = p.optBoolean("ExitNodeOption", false)
                    val exitActive = p.optBoolean("ExitNode", false)
                    if (exitActive) {
                        activeExitId = id
                        activeExitName = host
                    }
                    peers += TsPeer(
                        id = id,
                        name = host,
                        dnsName = p.optString("DNSName").trimEnd('.'),
                        ip = ip,
                        online = p.optBoolean("Online", false),
                        os = p.optString("OS"),
                        isExitNodeOption = exitOpt,
                        isExitNodeActive = exitActive,
                    )
                }
            }
            peers.sortWith(compareByDescending<TsPeer> { it.online }.thenBy { it.name.lowercase() })

            val rawState = when (backendState) {
                "Running" -> TsState.RUNNING
                "NeedsLogin", "NeedsMachineAuth" -> TsState.NEEDS_LOGIN
                "Starting" -> TsState.STARTING
                else -> TsState.STOPPED
            }
            val now = System.currentTimeMillis()
            val pending = transitionState
            val tsState = when {
                pending == TsState.STOPPED && now < transitionUntilMs && rawState != TsState.STOPPED -> TsState.STOPPED
                pending == TsState.STARTING && now < transitionUntilMs && rawState == TsState.STOPPED -> TsState.STARTING
                else -> {
                    if (pending != null && (rawState == pending || rawState == TsState.RUNNING || rawState == TsState.NEEDS_LOGIN || now >= transitionUntilMs)) {
                        transitionState = null
                    }
                    rawState
                }
            }
            val detail = when (tsState) {
                TsState.RUNNING -> buildString {
                    append(if (tailnet.isNotBlank()) tailnet else "Connected")
                    if (activeExitName.isNotBlank()) append(" · Exit: $activeExitName")
                }
                TsState.NEEDS_LOGIN -> "Sign in to connect this device"
                TsState.STARTING -> "Connecting…"
                TsState.STOPPED -> "Disconnected"
                TsState.ERROR -> "Error"
            }

            _state.value = TsSnapshot(
                state = tsState,
                statusDetail = detail,
                myIp = myIp,
                myHostName = myHost,
                tailnetName = tailnet,
                authUrl = authUrl,
                activeExitNodeId = activeExitId,
                activeExitNodeName = activeExitName,
                peers = peers,
                errorMessage = null,
            )
            if (tsState == TsState.RUNNING) {
                activeService?.updateNotification("Connected · ${myIp.ifBlank { tailnet }}")
            }
            val peerKey = peers.joinToString(",") { "${it.ip}:${it.online}" }
            val reportKey = "${tsState.name}|$detail|$myIp|$peerKey"
            if (reportKey != lastReportedKey) {
                lastReportedKey = reportKey
                activeService?.let { com.the412banner.bfe.ecosystem.EcosystemClient.reportStatus(it) }
            }
        }
    }
}
