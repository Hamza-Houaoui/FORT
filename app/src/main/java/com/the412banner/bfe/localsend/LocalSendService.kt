package com.the412banner.bfe.localsend

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.the412banner.bfe.MainActivity
import com.the412banner.bfe.R
import com.the412banner.bfe.server.LanAddresses
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.math.BigInteger
import java.net.DatagramPacket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.URL
import java.net.URLEncoder
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Collections
import java.util.Date
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/**
 * LocalSend v2.1 compatible ForegroundService:
 *  - UDP multicast discovery on 224.0.0.167:53317 (works with official LocalSend on PC/Mac/Linux/iOS/Android)
 *  - NanoHTTPD HTTP receive server on port 53317 (/api/localsend/v2/{info,register,prepare-upload,upload,cancel})
 *  - Saves received files directly into Downloads/LocalSend/ and notifies in background
 */
class LocalSendService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var multicastJob: Job? = null
    private var multicastSocket: MulticastSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var chargingWakeLock: android.os.PowerManager.WakeLock? = null
    private var powerReceiver: android.content.BroadcastReceiver? = null
    private var httpServer: LocalSendHttpServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                LocalSendPrefs.setEnabled(this, false)
                stopAll()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_ANNOUNCE -> {
                scope.launch {
                    sendMulticastAnnounce(announce = true)
                    probeTailscalePeers()
                }
                return START_STICKY
            }
            ACTION_ACCEPT_INCOMING -> {
                LocalSendManager.acceptIncoming()
                cancelIncomingNotif()
                return START_STICKY
            }
            ACTION_DECLINE_INCOMING -> {
                LocalSendManager.declineIncoming()
                cancelIncomingNotif()
                return START_STICKY
            }
            else -> {
                LocalSendPrefs.setEnabled(this, true)
                startForegroundCompat(buildOngoingNotif("Ready to receive on port ${LocalSendPrefs.DEFAULT_PORT}"))
                scope.launch { startEngine() }
                return START_STICKY
            }
        }
    }

    override fun onTimeout(startId: Int) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onDestroy() {
        releaseHybridLocks()
        stopAll()
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    @Synchronized
    private fun startEngine() {
        if (httpServer != null) {
            scope.launch { sendMulticastAnnounce(announce = true) }
            return
        }
        val fp = LocalSendPrefs.fingerprint(this)
        val ip = LanAddresses.detect(this).firstOrNull()?.ip.orEmpty()

        val srv = LocalSendHttpServer(this, fp)
        // Serve HTTPS with the same self-signed certificate used for outgoing LocalSend mTLS.
        val sslFactory = runCatching { LocalSendManager.serverSocketFactory(this) }.getOrNull()
        if (sslFactory == null) {
            LocalSendManager.update {
                it.copy(running = false, statusMessage = "TLS certificate initialization failed")
            }
            return
        }
        srv.makeSecure(sslFactory, null)
        val started = runCatching { srv.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false); true }.getOrDefault(false)
        if (!started) {
            LocalSendManager.update {
                it.copy(running = false, statusMessage = "Port ${LocalSendPrefs.DEFAULT_PORT} busy")
            }
            return
        }
        httpServer = srv

        val wm = applicationContext.getSystemService(WifiManager::class.java)
        multicastLock = wm?.createMulticastLock("FORT:LocalSend")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }
        val wifiMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = runCatching {
            wm?.createWifiLock(wifiMode, "FORT:LocalSendWifi")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
        attachChargingMonitor()

        LocalSendManager.update {
            it.copy(
                running = true,
                alias = LocalSendPrefs.alias(this@LocalSendService),
                localIp = ip,
                statusMessage = if (ip.isNotBlank()) "Listening on $ip:${LocalSendPrefs.DEFAULT_PORT}" else "Listening on :${LocalSendPrefs.DEFAULT_PORT}",
            )
        }
        com.the412banner.bfe.ecosystem.EcosystemClient.reportStatus(this)

        multicastJob = scope.launch {
            scope.launch { probeTailscalePeers() }
            runMulticastLoop(fp)
        }
    }

    private fun findMulticastNetworkInterface(): NetworkInterface? {
        val lanIp = LanAddresses.detect(this).firstOrNull()?.ip.orEmpty()
        if (lanIp.isNotBlank()) {
            runCatching { NetworkInterface.getByInetAddress(InetAddress.getByName(lanIp)) }.getOrNull()
                ?.takeIf { it.isUp && !it.isLoopback }
                ?.let { return it }
        }
        return runCatching {
            Collections.list(NetworkInterface.getNetworkInterfaces()).firstOrNull { nif ->
                nif.isUp && !nif.isLoopback && nif.supportsMulticast() &&
                    Collections.list(nif.inetAddresses).any { it is java.net.Inet4Address && !it.isLoopbackAddress }
            }
        }.getOrNull()
    }

    private suspend fun runMulticastLoop(myFingerprint: String) {
        val group = InetAddress.getByName(LocalSendPrefs.MULTICAST_GROUP)

        // Announce ourselves right away & periodically refresh IP/announce.
        val announceJob = scope.launch {
            sendMulticastAnnounce(announce = true)
            delay(1500L)
            sendMulticastAnnounce(announce = true)
            while (isActive && httpServer != null) {
                delay(15_000L)
                val ip = LanAddresses.detect(this@LocalSendService).firstOrNull()?.ip.orEmpty()
                LocalSendManager.pruneStalePeers(ip)
                sendMulticastAnnounce(announce = false)
            }
        }

        val buf = ByteArray(8192)
        var backoffMs = 1000L
        try {
            while (scope.isActive && httpServer != null) {
                var candidate: MulticastSocket? = null
                val sock = try {
                    val nif = findMulticastNetworkInterface()
                    MulticastSocket(LocalSendPrefs.DEFAULT_PORT).also { candidate = it }.apply {
                        reuseAddress = true
                        timeToLive = 4
                        if (nif != null) {
                            this.networkInterface = nif
                            joinGroup(InetSocketAddress(group, LocalSendPrefs.DEFAULT_PORT), nif)
                        } else {
                            joinGroup(group)
                        }
                    }
                } catch (e: IOException) {
                    runCatching { candidate?.close() }
                    runCatching { multicastSocket?.close() }
                    multicastSocket = null
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(15_000L)
                    continue
                }
                multicastSocket = sock
                backoffMs = 1000L
                try {
                    while (scope.isActive && !sock.isClosed) {
                        val packet = DatagramPacket(buf, buf.size)
                        sock.receive(packet)
                        val msg = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val senderIp = packet.address?.hostAddress.orEmpty()
                        runCatching {
                            val obj = JSONObject(msg)
                            val fp = obj.optString("fingerprint")
                            if (fp.isBlank() || fp == myFingerprint) return@runCatching
                            val peer = LsPeer(
                                fingerprint = fp,
                                alias = obj.optString("alias").ifBlank { senderIp },
                                deviceModel = obj.optString("deviceModel"),
                                deviceType = obj.optString("deviceType", "desktop"),
                                ip = senderIp,
                                port = obj.optInt("port", LocalSendPrefs.DEFAULT_PORT),
                                protocol = obj.optString("protocol", "https"),
                                lastSeenMs = System.currentTimeMillis(),
                            )
                            LocalSendManager.upsertPeer(peer)
                            if (obj.optBoolean("announce", false)) {
                                sendMulticastAnnounce(announce = false)
                            }
                        }
                    }
                } catch (e: IOException) {
                    runCatching { sock.close() }
                    multicastSocket = null
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(15_000L)
                }
            }
        } finally {
            announceJob.cancel()
            runCatching { multicastSocket?.close() }
            multicastSocket = null
        }
    }

    private fun sendMulticastAnnounce(announce: Boolean) {
        runCatching {
            val payload = deviceInfoJson(
                alias = LocalSendPrefs.alias(this),
                fingerprint = LocalSendPrefs.fingerprint(this),
                announce = announce,
            ).toString().toByteArray(Charsets.UTF_8)
            val group = InetAddress.getByName(LocalSendPrefs.MULTICAST_GROUP)
            val pkt = DatagramPacket(payload, payload.size, group, LocalSendPrefs.DEFAULT_PORT)
            multicastSocket?.send(pkt)
        }
        if (announce) scope.launch { probeTailscalePeers() }
    }

    /** Unicast-registers with Tailscale/Ecosystem peers over HTTPS so 4G devices discover Wi-Fi peers without multicast. */
    private fun probeTailscalePeers() {
        val tsSnap = com.the412banner.bfe.tailscale.TailscaleManager.state.value
        val myTsIp = tsSnap.myIp.trim()
        val candidateIps = buildSet {
            tsSnap.peers.forEach { p ->
                val ip = p.ip.trim()
                if (ip.isNotEmpty() && !ip.contains(':') && ip != myTsIp) add(ip)
            }
            com.the412banner.bfe.ecosystem.EcosystemClient.current.peers.forEach { p ->
                val ip = p.tailscaleIp.trim()
                if (ip.isNotEmpty() && !ip.contains(':') && ip != myTsIp) add(ip)
            }
        }
        if (candidateIps.isEmpty()) return
        val myFp = LocalSendPrefs.fingerprint(this)
        val bodyBytes = deviceInfoJson(LocalSendPrefs.alias(this), myFp).toString().toByteArray(Charsets.UTF_8)
        for (ip in candidateIps) {
            scope.launch {
                runCatching {
                    val url = "https://$ip:${LocalSendPrefs.DEFAULT_PORT}/api/localsend/v2/register"
                    val conn = LocalSendManager.openPeerConnection(
                        this@LocalSendService,
                        url,
                        "POST",
                        "application/json",
                    ).apply {
                        connectTimeout = 2_500
                        readTimeout = 3_000
                        doOutput = true
                    }
                    try {
                        conn.outputStream.use { it.write(bodyBytes) }
                        if (conn.responseCode in 200..299) {
                            val resp = conn.inputStream.bufferedReader().use { it.readText() }
                            val obj = JSONObject(resp)
                            val peerFp = obj.optString("fingerprint")
                            if (peerFp.isNotBlank() && peerFp != myFp) {
                                LocalSendManager.upsertPeer(
                                    LsPeer(
                                        fingerprint = peerFp,
                                        alias = obj.optString("alias").ifBlank { ip },
                                        deviceModel = obj.optString("deviceModel"),
                                        deviceType = obj.optString("deviceType", "mobile"),
                                        ip = ip,
                                        port = obj.optInt("port", LocalSendPrefs.DEFAULT_PORT),
                                        protocol = obj.optString("protocol", "https"),
                                    ),
                                )
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }
                }
            }
        }
    }

    private fun attachChargingMonitor() {
        if (powerReceiver != null) return
        val bm = applicationContext.getSystemService(android.os.BatteryManager::class.java)
        updateChargingWakeLock(bm?.isCharging == true)
        val pr = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_POWER_CONNECTED -> updateChargingWakeLock(true)
                    Intent.ACTION_POWER_DISCONNECTED -> updateChargingWakeLock(false)
                }
            }
        }
        powerReceiver = pr
        val filter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(pr, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(pr, filter)
            }
        }
    }

    private fun updateChargingWakeLock(charging: Boolean) {
        if (charging) {
            if (chargingWakeLock == null) {
                val pm = applicationContext.getSystemService(android.os.PowerManager::class.java)
                chargingWakeLock = pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "FORT:LocalSendCharging")?.apply {
                    setReferenceCounted(false)
                }
            }
            runCatching { if (chargingWakeLock?.isHeld == false) chargingWakeLock?.acquire() }
        } else {
            runCatching { if (chargingWakeLock?.isHeld == true) chargingWakeLock?.release() }
        }
    }

    private fun releaseHybridLocks() {
        powerReceiver?.let { runCatching { unregisterReceiver(it) } }
        powerReceiver = null
        runCatching { if (chargingWakeLock?.isHeld == true) chargingWakeLock?.release() }
        chargingWakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    private fun stopAll() {
        multicastJob?.cancel()
        runCatching { multicastSocket?.close() }
        multicastSocket = null
        runCatching { if (multicastLock?.isHeld == true) multicastLock?.release() }
        multicastLock = null
        releaseHybridLocks()
        runCatching { httpServer?.stop() }
        httpServer = null
        LocalSendManager.update {
            it.copy(running = false, incomingRequest = null, activeTransfer = null, statusMessage = "Stopped")
        }
        com.the412banner.bfe.ecosystem.EcosystemClient.reportStatus(this)
    }

    internal fun notifyReceived(sender: String, summary: String) {
        val openIntent = PendingIntent.getActivity(
            this, 2,
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_TAB, "localsend")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, CHANNEL_EVENTS)
            .setSmallIcon(R.drawable.ic_stat_server)
            .setContentTitle("Received from $sender")
            .setContentText(summary)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        runCatching { getSystemService(NotificationManager::class.java)?.notify(NOTIF_RECEIVED_ID, n) }
    }

    internal fun notifyIncomingRequest(req: LsIncomingRequest) {
        val totalSize = req.files.sumOf { it.size }
        val summary = if (req.files.size == 1) {
            val f = req.files.first()
            f.preview?.take(80) ?: "${f.fileName} (${com.the412banner.bfe.core.StringUtils.formatBytes(totalSize)})"
        } else {
            "${req.files.size} files (${com.the412banner.bfe.core.StringUtils.formatBytes(totalSize)})"
        }
        val openIntent = PendingIntent.getActivity(
            this, 3,
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_TAB, "localsend")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val acceptIntent = PendingIntent.getService(
            this, 4,
            Intent(this, LocalSendService::class.java).setAction(ACTION_ACCEPT_INCOMING),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val declineIntent = PendingIntent.getService(
            this, 5,
            Intent(this, LocalSendService::class.java).setAction(ACTION_DECLINE_INCOMING),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, CHANNEL_INCOMING)
            .setSmallIcon(R.drawable.ic_stat_server)
            .setContentTitle("Incoming from ${req.senderAlias}")
            .setContentText(summary)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .addAction(0, "Accept", acceptIntent)
            .addAction(0, "Decline", declineIntent)
            .build()
        runCatching { getSystemService(NotificationManager::class.java)?.notify(NOTIF_INCOMING_ID, n) }
    }

    internal fun cancelIncomingNotif() {
        runCatching { getSystemService(NotificationManager::class.java)?.cancel(NOTIF_INCOMING_ID) }
    }

    private fun ensureChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "LocalSend background receiver", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_EVENTS, "LocalSend received files", NotificationManager.IMPORTANCE_DEFAULT),
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_INCOMING, "LocalSend incoming requests", NotificationManager.IMPORTANCE_HIGH),
        )
    }

    private fun buildOngoingNotif(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_TAB, "localsend")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, LocalSendService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_server)
            .setContentTitle("FORT LocalSend")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "localsend_service"
        const val CHANNEL_EVENTS = "localsend_events"
        const val CHANNEL_INCOMING = "localsend_incoming"
        const val NOTIF_ID = 4131
        const val NOTIF_RECEIVED_ID = 4132
        const val NOTIF_INCOMING_ID = 4133
        const val ACTION_START = "com.the412banner.bfe.localsend.START"
        const val ACTION_STOP = "com.the412banner.bfe.localsend.STOP"
        const val ACTION_ANNOUNCE = "com.the412banner.bfe.localsend.ANNOUNCE"
        const val ACTION_ACCEPT_INCOMING = "com.the412banner.bfe.localsend.ACCEPT_INCOMING"
        const val ACTION_DECLINE_INCOMING = "com.the412banner.bfe.localsend.DECLINE_INCOMING"

        fun deviceInfoJson(alias: String, fingerprint: String, announce: Boolean? = null): JSONObject =
            JSONObject()
                .put("alias", alias)
                .put("version", LocalSendPrefs.PROTOCOL_VERSION)
                .put("deviceModel", Build.MODEL ?: "Android")
                .put("deviceType", "mobile")
                .put("fingerprint", fingerprint)
                .put("port", LocalSendPrefs.DEFAULT_PORT)
                .put("protocol", "https")
                .put("download", false)
                .apply { if (announce != null) put("announce", announce) }
    }
}

private class LocalSendHttpServer(
    private val service: LocalSendService,
    private val fingerprint: String,
) : NanoHTTPD(LocalSendPrefs.DEFAULT_PORT) {

    private data class ActiveSession(
        val sessionId: String,
        val senderAlias: String,
        val files: Map<String, LsFileMeta>,
        val tokens: MutableMap<String, String>,
        val createdAtMs: Long = System.currentTimeMillis(),
    )

    private val sessions = ConcurrentHashMap<String, ActiveSession>()
    private val fileReserveLock = Any()

    private fun evictExpiredSessions() {
        val cutoff = System.currentTimeMillis() - SESSION_TTL_MS
        sessions.entries.forEach { (id, session) ->
            if (session.createdAtMs < cutoff) sessions.remove(id, session)
        }
    }

    override fun serve(session: IHTTPSession): Response {
        evictExpiredSessions()
        val uri = session.uri
        val method = session.method
        return when {
            uri == "/api/localsend/v2/info" && method == Method.GET -> {
                jsonResponse(Response.Status.OK, LocalSendService.deviceInfoJson(LocalSendPrefs.alias(service), fingerprint))
            }
            uri == "/api/localsend/v2/register" && method == Method.POST -> {
                val body = readBodyString(session)
                runCatching {
                    val obj = JSONObject(body)
                    val fp = obj.optString("fingerprint")
                    if (fp.isNotBlank() && fp != fingerprint) {
                        LocalSendManager.upsertPeer(
                            LsPeer(
                                fingerprint = fp,
                                alias = obj.optString("alias").ifBlank { session.remoteIpAddress },
                                deviceModel = obj.optString("deviceModel"),
                                deviceType = obj.optString("deviceType", "desktop"),
                                ip = session.remoteIpAddress,
                                port = obj.optInt("port", LocalSendPrefs.DEFAULT_PORT),
                                protocol = obj.optString("protocol", "https"),
                            ),
                        )
                    }
                }
                jsonResponse(Response.Status.OK, LocalSendService.deviceInfoJson(LocalSendPrefs.alias(service), fingerprint))
            }
            uri == "/api/localsend/v2/prepare-upload" && method == Method.POST -> handlePrepareUpload(session)
            uri == "/api/localsend/v2/upload" && method == Method.POST -> handleUpload(session)
            uri == "/api/localsend/v2/cancel" && method == Method.POST -> {
                val sid = session.parms["sessionId"]
                if (sid != null) {
                    sessions.remove(sid)
                    if (LocalSendManager.state.value.incomingRequest?.sessionId == sid) {
                        service.cancelIncomingNotif()
                        LocalSendManager.update { it.copy(incomingRequest = null, activeTransfer = null) }
                    }
                }
                newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "")
            }
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
        }
    }

    private fun handlePrepareUpload(session: IHTTPSession): Response {
        val body = readBodyString(session)
        val obj = runCatching { JSONObject(body) }.getOrNull()
            ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Invalid JSON")
        val info = obj.optJSONObject("info")
        val senderAlias = info?.optString("alias").orEmpty().ifBlank { session.remoteIpAddress }
        val filesObj = obj.optJSONObject("files")
            ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "No files")

        val filesMap = LinkedHashMap<String, LsFileMeta>()
        filesObj.keys().forEach { id ->
            val f = filesObj.optJSONObject(id) ?: return@forEach
            filesMap[id] = LsFileMeta(
                id = id,
                fileName = f.optString("fileName").ifBlank { "file_$id" },
                size = f.optLong("size", 0L),
                fileType = f.optString("fileType", "application/octet-stream"),
                preview = f.optString("preview").takeIf { it.isNotBlank() },
            )
        }
        val sessionId = UUID.randomUUID().toString()
        val req = LsIncomingRequest(sessionId, senderAlias, session.remoteIpAddress, filesMap.values.toList())

        val accepted = if (LocalSendPrefs.autoAccept(service)) {
            true
        } else {
            val decision = runBlocking {
                LocalSendManager.awaitIncomingDecision(
                    req = req,
                    onShow = { service.notifyIncomingRequest(req) },
                    onHide = { service.cancelIncomingNotif() },
                )
            }
            if (decision == null) {
                return newFixedLengthResponse(Response.Status.CONFLICT, MIME_PLAINTEXT, "Another request is already waiting")
            }
            decision
        }
        if (!accepted) {
            return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Declined")
        }

        // If all items are pure text messages with preview, record immediately and return 204 No Content per LocalSend spec.
        val allText = filesMap.values.isNotEmpty() && filesMap.values.all { it.fileType == "text/plain" && !it.preview.isNullOrBlank() }
        if (allText) {
            filesMap.values.forEach { f ->
                LocalSendManager.addReceived(
                    LsReceivedItem(
                        name = f.fileName,
                        path = null,
                        textContent = f.preview,
                        size = f.size,
                        senderAlias = senderAlias,
                    ),
                )
            }
            service.notifyReceived(senderAlias, filesMap.values.first().preview.orEmpty().take(80))
            return newFixedLengthResponse(Response.Status.NO_CONTENT, MIME_PLAINTEXT, "")
        }

        val tokens = HashMap<String, String>()
        val filesResp = JSONObject()
        filesMap.keys.forEach { id ->
            val tok = UUID.randomUUID().toString()
            tokens[id] = tok
            filesResp.put(id, tok)
        }
        sessions[sessionId] = ActiveSession(sessionId, senderAlias, filesMap, tokens)
        val respJson = JSONObject().put("sessionId", sessionId).put("files", filesResp)
        return jsonResponse(Response.Status.OK, respJson)
    }

    private fun handleUpload(session: IHTTPSession): Response {
        val sid = session.parms["sessionId"] ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing sessionId")
        val fid = session.parms["fileId"] ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing fileId")
        val tok = session.parms["token"] ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing token")
        val active = sessions[sid] ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Unknown session")
        val meta = synchronized(active) {
            if (active.tokens[fid] != tok) {
                return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Bad token")
            }
            // Upload tokens are single-use.
            active.tokens.remove(fid)
            active.files[fid] ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Unknown fileId")
        }

        val destDir = LocalSendPrefs.saveDir()
        val safeName = meta.fileName.replace(Regex("[/\\\\:*?\"<>|]"), "_")
        val dest = synchronized(fileReserveLock) {
            var candidateFile = File(destDir, safeName)
            var suffix = 1
            while (candidateFile.exists()) {
                val dot = safeName.lastIndexOf('.')
                val candidate = if (dot > 0) "${safeName.substring(0, dot)} ($suffix)${safeName.substring(dot)}" else "$safeName ($suffix)"
                candidateFile = File(destDir, candidate)
                suffix++
            }
            runCatching { candidateFile.createNewFile() }
            candidateFile
        }

        val isChunked = session.headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
        val contentLen = session.headers["content-length"]?.toLongOrNull() ?: meta.size
        val totalExpected = if (contentLen > 0L) contentLen else meta.size
        var received = 0L

        var lastProgressMs = 0L
        fun updateProgress(force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && now - lastProgressMs < 150L) return
            lastProgressMs = now
            LocalSendManager.update {
                it.copy(
                    activeTransfer = LsTransferProgress(
                        fileName = dest.name,
                        transferredBytes = received,
                        totalBytes = totalExpected.coerceAtLeast(received),
                        isReceiving = true,
                        statusText = "Receiving from ${active.senderAlias}",
                    ),
                )
            }
        }

        return try {
            FileOutputStream(dest).use { out ->
                val input = session.inputStream
                val buf = ByteArray(64 * 1024)
                if (isChunked) {
                    // NanoHTTPD does not decode Transfer-Encoding: chunked on session.inputStream.
                    while (true) {
                        val sizeLine = readAsciiLine(input) ?: break
                        val sizeStr = sizeLine.substringBefore(';').trim()
                        if (sizeStr.isEmpty()) continue
                        val chunkSize = sizeStr.toLongOrNull(16)
                            ?: throw java.io.IOException("Invalid chunk size: $sizeStr")
                        if (chunkSize == 0L) {
                            readAsciiLine(input)
                            break
                        }
                        var remaining = chunkSize
                        while (remaining > 0L) {
                            val toRead = minOf(buf.size.toLong(), remaining).toInt()
                            val n = input.read(buf, 0, toRead)
                            if (n <= 0) throw java.io.EOFException("Unexpected EOF in chunk")
                            out.write(buf, 0, n)
                            received += n
                            remaining -= n
                            updateProgress()
                        }
                        readAsciiLine(input)
                    }
                } else {
                    while (contentLen <= 0L || received < contentLen) {
                        val toRead = if (contentLen > 0L) minOf(buf.size.toLong(), contentLen - received).toInt() else buf.size
                        val n = input.read(buf, 0, toRead)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        received += n
                        updateProgress()
                    }
                }
            }
            LocalSendManager.update { it.copy(activeTransfer = null) }
            LocalSendManager.addReceived(
                LsReceivedItem(
                    name = dest.name,
                    path = dest.absolutePath,
                    textContent = null,
                    size = received,
                    senderAlias = active.senderAlias,
                ),
            )
            service.notifyReceived(active.senderAlias, dest.name)
            newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "")
        } catch (e: Exception) {
            runCatching { dest.delete() }
            LocalSendManager.update { it.copy(activeTransfer = null) }
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, e.message ?: "Write error")
        }
    }

    private fun readAsciiLine(input: java.io.InputStream): String? {
        val sb = StringBuilder()
        var any = false
        while (true) {
            val b = input.read()
            if (b == -1) return if (any) sb.toString() else null
            any = true
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun readBodyString(session: IHTTPSession): String {
        val len = session.headers["content-length"]?.toIntOrNull() ?: 0
        if (len <= 0 || len > 1_048_576) return ""
        val buf = ByteArray(len)
        var off = 0
        val input = session.inputStream
        while (off < len) {
            val n = input.read(buf, off, len - off)
            if (n <= 0) break
            off += n
        }
        return String(buf, 0, off, Charsets.UTF_8)
    }

    private fun jsonResponse(status: Response.Status, obj: JSONObject): Response =
        newFixedLengthResponse(status, "application/json", obj.toString())

    private companion object {
        const val SESSION_TTL_MS = 10 * 60_000L
    }
}

/** Singleton facade for LocalSend UI, sending files/text, and cross-app outbox queue. */
object LocalSendManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(LsSnapshot())
    val state: StateFlow<LsSnapshot> = _state.asStateFlow()

    @Volatile private var pendingDecision: CompletableDeferred<Boolean>? = null
    private val decisionMutex = Mutex()

    internal fun update(transform: (LsSnapshot) -> LsSnapshot) {
        _state.value = transform(_state.value)
    }

    internal fun upsertPeer(peer: LsPeer) {
        update { snap ->
            val map = snap.peers.associateBy { it.fingerprint }.toMutableMap()
            map[peer.fingerprint] = peer
            snap.copy(peers = map.values.sortedBy { it.alias.lowercase() })
        }
    }

    internal fun pruneStalePeers(currentIp: String) {
        val cutoff = System.currentTimeMillis() - 90_000L
        update { snap ->
            snap.copy(
                localIp = currentIp.ifBlank { snap.localIp },
                peers = snap.peers.filter { it.lastSeenMs >= cutoff },
            )
        }
    }

    internal fun addReceived(item: LsReceivedItem) {
        update { snap ->
            snap.copy(recentReceived = (listOf(item) + snap.recentReceived).take(30))
        }
    }

    internal suspend fun awaitIncomingDecision(
        req: LsIncomingRequest,
        onShow: () -> Unit = {},
        onHide: () -> Unit = {},
    ): Boolean? {
        if (!decisionMutex.tryLock()) return null
        try {
            val def = CompletableDeferred<Boolean>()
            pendingDecision = def
            update { it.copy(incomingRequest = req) }
            onShow()
            return withTimeoutOrNull(45_000L) { def.await() } ?: false
        } finally {
            pendingDecision = null
            update { it.copy(incomingRequest = null) }
            onHide()
            decisionMutex.unlock()
        }
    }

    fun acceptIncoming() { pendingDecision?.complete(true) }
    fun declineIncoming() { pendingDecision?.complete(false) }

    fun setOutbox(files: List<File> = emptyList(), text: String? = null) {
        update { it.copy(outboxFiles = files, outboxText = text?.takeIf { s -> s.isNotBlank() }) }
    }

    fun clearOutbox() {
        update { it.copy(outboxFiles = emptyList(), outboxText = null) }
    }

    fun start(ctx: Context) {
        val intent = Intent(ctx, LocalSendService::class.java).setAction(LocalSendService.ACTION_START)
        runCatching { ctx.startForegroundService(intent) }
    }

    fun stop(ctx: Context) {
        val intent = Intent(ctx, LocalSendService::class.java).setAction(LocalSendService.ACTION_STOP)
        runCatching { ctx.startService(intent) }
    }

    fun scanNow(ctx: Context) {
        com.the412banner.bfe.ecosystem.EcosystemClient.wakePeers(ctx, "localsend")
        if (!_state.value.running) {
            start(ctx)
        } else {
            val intent = Intent(ctx, LocalSendService::class.java).setAction(LocalSendService.ACTION_ANNOUNCE)
            runCatching { ctx.startService(intent) }
        }
    }

    fun sendFiles(ctx: Context, peer: LsPeer, files: List<File>, onResult: (Result<String>) -> Unit) {
        scope.launch {
            val res = runCatching { sendFilesBlocking(ctx, peer, files) }
            update { it.copy(activeTransfer = null) }
            onResult(res)
        }
    }

    fun sendText(ctx: Context, peer: LsPeer, text: String, onResult: (Result<String>) -> Unit) {
        scope.launch {
            val res = runCatching { sendTextBlocking(ctx, peer, text) }
            update { it.copy(activeTransfer = null) }
            onResult(res)
        }
    }

    @Volatile private var cachedSslContext: SSLContext? = null

    internal fun serverSocketFactory(ctx: Context): javax.net.ssl.SSLServerSocketFactory =
        getClientSslContext(ctx).serverSocketFactory

    @Synchronized
    private fun getClientSslContext(ctx: Context): SSLContext {
        cachedSslContext?.let { return it }
        val pass = "localsend".toCharArray()
        val p12 = File(ctx.applicationContext.filesDir, "localsend_client.p12")
        val ks = KeyStore.getInstance("PKCS12")
        val loaded = if (p12.exists()) {
            runCatching { FileInputStream(p12).use { ks.load(it, pass) }; true }.getOrDefault(false)
        } else false
        if (!loaded) {
            val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, SecureRandom()) }
            val kp = kpg.generateKeyPair()
            val now = System.currentTimeMillis()
            val subject = X500Name("CN=FORT LocalSend")
            val builder = JcaX509v3CertificateBuilder(
                subject,
                BigInteger.valueOf(now),
                Date(now - 86_400_000L),
                Date(now + 10L * 365L * 86_400_000L),
                subject,
                kp.public,
            )
            val signer = JcaContentSignerBuilder("SHA256withRSA").build(kp.private)
            val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))
            ks.load(null, null)
            ks.setKeyEntry("localsend", kp.private, pass, arrayOf(cert))
            runCatching { FileOutputStream(p12).use { ks.store(it, pass) } }
        }
        val privKey = ks.getKey("localsend", pass) as java.security.PrivateKey
        val chain = ks.getCertificateChain("localsend").map { it as X509Certificate }.toTypedArray()
        val forceKeyManager = object : javax.net.ssl.X509ExtendedKeyManager() {
            override fun getClientAliases(keyType: String?, issuers: Array<out java.security.Principal>?): Array<String> = arrayOf("localsend")
            override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out java.security.Principal>?, socket: java.net.Socket?): String = "localsend"
            override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out java.security.Principal>?, engine: javax.net.ssl.SSLEngine?): String = "localsend"
            override fun getServerAliases(keyType: String?, issuers: Array<out java.security.Principal>?): Array<String> = arrayOf("localsend")
            override fun chooseServerAlias(keyType: String?, issuers: Array<out java.security.Principal>?, socket: java.net.Socket?): String = "localsend"
            override fun getCertificateChain(alias: String?): Array<X509Certificate> = chain
            override fun getPrivateKey(alias: String?): java.security.PrivateKey = privKey
        }
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(c: Array<X509Certificate>, a: String) = Unit
            override fun checkServerTrusted(c: Array<X509Certificate>, a: String) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        return SSLContext.getInstance("TLS").apply {
            init(arrayOf<javax.net.ssl.KeyManager>(forceKeyManager), trustAll, SecureRandom())
        }.also { cachedSslContext = it }
    }

    internal fun openPeerConnection(ctx: Context, url: String, method: String, contentType: String? = null): HttpURLConnection {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 8000
            readTimeout = 30_000
            if (contentType != null) {
                doOutput = true
                setRequestProperty("Content-Type", contentType)
            }
        }
        // Official LocalSend v2.1 HTTPS peers require mTLS (client presents a self-signed X.509 cert).
        if (conn is HttpsURLConnection) {
            conn.sslSocketFactory = getClientSslContext(ctx).socketFactory
            conn.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
        }
        return conn
    }

    private fun sendTextBlocking(ctx: Context, peer: LsPeer, text: String): String {
        val base = "${peer.protocol}://${peer.ip}:${peer.port}"
        val id = UUID.randomUUID().toString()
        val info = LocalSendService.deviceInfoJson(LocalSendPrefs.alias(ctx), LocalSendPrefs.fingerprint(ctx))
        val fileObj = JSONObject()
            .put("id", id)
            .put("fileName", "message.txt")
            .put("size", text.toByteArray(Charsets.UTF_8).size)
            .put("fileType", "text/plain")
            .put("preview", text)
        val payload = JSONObject().put("info", info).put("files", JSONObject().put(id, fileObj))

        val conn = openPeerConnection(ctx, "$base/api/localsend/v2/prepare-upload", "POST", "application/json; charset=utf-8")
        try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code == 204 || code == 200) return "Sent text to ${peer.alias}"
            error("${peer.alias} declined ($code)")
        } finally {
            conn.disconnect()
        }
    }

    private fun sendFilesBlocking(ctx: Context, peer: LsPeer, files: List<File>): String {
        val valid = files.filter { it.exists() && it.isFile }
        if (valid.isEmpty()) error("No readable files selected")
        val base = "${peer.protocol}://${peer.ip}:${peer.port}"
        val info = LocalSendService.deviceInfoJson(LocalSendPrefs.alias(ctx), LocalSendPrefs.fingerprint(ctx))
        val filesJson = JSONObject()
        val idToFile = LinkedHashMap<String, File>()
        valid.forEachIndexed { idx, f ->
            val id = "f$idx"
            idToFile[id] = f
            filesJson.put(
                id,
                JSONObject()
                    .put("id", id)
                    .put("fileName", f.name)
                    .put("size", f.length())
                    .put("fileType", "application/octet-stream"),
            )
        }
        val prepBody = JSONObject().put("info", info).put("files", filesJson)
        update {
            it.copy(
                activeTransfer = LsTransferProgress(
                    fileName = valid.first().name,
                    transferredBytes = 0L,
                    totalBytes = valid.sumOf { f -> f.length() },
                    isReceiving = false,
                    statusText = "Waiting for ${peer.alias} to accept…",
                ),
            )
        }
        val prepConn = openPeerConnection(ctx, "$base/api/localsend/v2/prepare-upload", "POST", "application/json; charset=utf-8")
        val prepResp = try {
            prepConn.outputStream.use { it.write(prepBody.toString().toByteArray(Charsets.UTF_8)) }
            val code = prepConn.responseCode
            if (code == 204) return "Sent to ${peer.alias}"
            if (code !in 200..299) error("${peer.alias} declined ($code)")
            JSONObject(prepConn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            prepConn.disconnect()
        }

        val sessionId = prepResp.optString("sessionId")
        val tokensObj = prepResp.optJSONObject("files") ?: error("Missing file tokens")
        idToFile.forEach { (id, file) ->
            val token = tokensObj.optString(id)
            if (token.isBlank()) return@forEach
            val upUrl = "$base/api/localsend/v2/upload?sessionId=${URLEncoder.encode(sessionId, "UTF-8")}&fileId=${URLEncoder.encode(id, "UTF-8")}&token=${URLEncoder.encode(token, "UTF-8")}"
            val upConn = openPeerConnection(ctx, upUrl, "POST", "application/octet-stream").apply {
                setFixedLengthStreamingMode(file.length())
            }
            try {
                var sent = 0L
                val total = file.length()
                FileInputStream(file).use { input ->
                    upConn.outputStream.use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            sent += n
                            update {
                                it.copy(
                                    activeTransfer = LsTransferProgress(
                                        fileName = file.name,
                                        transferredBytes = sent,
                                        totalBytes = total,
                                        isReceiving = false,
                                        statusText = "Sending to ${peer.alias}",
                                    ),
                                )
                            }
                        }
                    }
                }
                val code = upConn.responseCode
                if (code !in 200..299) error("Upload failed for ${file.name} ($code)")
            } finally {
                upConn.disconnect()
            }
        }
        return "Sent ${valid.size} file${if (valid.size == 1) "" else "s"} to ${peer.alias}"
    }
}

/** Receives Wake-on-Demand broadcasts from WinLauncher so sleeping devices wake LocalSend and announce immediately. */
class LocalSendWakeReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != "com.metrowin.ecosystem.WAKE") return
        val target = intent.getStringExtra("target").orEmpty()
        if (target.isNotEmpty() && target != "all" && target != "localsend") return
        if (!LocalSendPrefs.isEnabled(context)) return
        val pm = context.applicationContext.getSystemService(android.os.PowerManager::class.java)
        runCatching {
            // Finite 10s wake lock gives the async LocalSendService startup + multicast announce time to run.
            pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "FORT:LocalSendWake")?.apply {
                setReferenceCounted(false)
                acquire(10_000L)
            }
        }
        runCatching { LocalSendManager.start(context.applicationContext) }
        runCatching {
            context.applicationContext.startService(
                Intent(context.applicationContext, LocalSendService::class.java).setAction(LocalSendService.ACTION_ANNOUNCE),
            )
        }
    }
}
