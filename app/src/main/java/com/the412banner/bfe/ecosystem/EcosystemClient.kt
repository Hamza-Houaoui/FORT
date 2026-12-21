package com.the412banner.bfe.ecosystem

import android.content.Context
import android.net.Uri
import android.os.Bundle
import com.the412banner.bfe.localsend.LocalSendManager
import com.the412banner.bfe.syncthing.SyncthingManager
import com.the412banner.bfe.syncthing.SyncthingPrefs
import com.the412banner.bfe.syncthing.SyncthingRunState
import com.the412banner.bfe.tailscale.TailscaleManager
import com.the412banner.bfe.tailscale.TsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.concurrent.thread

data class BfeEcosystemPeer(
    val deviceId: String,
    val name: String,
    val lanIp: String,
    val tailscaleIp: String,
    val online: Boolean,
)

data class BfeEcosystemState(
    val connectedToHub: Boolean = false,
    val kdeRunning: Boolean = false,
    val passphrase: String = "",
    val syncthingFallback: Boolean = false,
    val peers: List<BfeEcosystemPeer> = emptyList(),
)

/**
 * Connects BFE File Manager to MetroWin Launcher's EcosystemProvider:
 * reads shared peers (LAN + Tailscale) & syncthingFallback flag, reports BFE status back,
 * and resolves LAN-first -> Tailscale fallback routes.
 */
object EcosystemClient {
    private val PROVIDER_URI = Uri.parse("content://com.metrowin.launcher.ecosystem")
    private val TILE_URI = Uri.parse("content://com.metrowin.launcher.tiles")

    @Volatile
    var current: BfeEcosystemState = BfeEcosystemState()
        private set

    private val _stateFlow = kotlinx.coroutines.flow.MutableStateFlow(BfeEcosystemState())
    val stateFlow: kotlinx.coroutines.flow.StateFlow<BfeEcosystemState> = _stateFlow
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun syncFromHub(context: Context) {
        val app = context.applicationContext
        thread(name = "bfe-eco-sync") {
            val bundle = runCatching {
                app.contentResolver.call(PROVIDER_URI, "get_config", null, null)
            }.getOrNull() ?: return@thread

            val raw = bundle.getString("json") ?: return@thread
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: return@thread
            val arr = json.optJSONArray("peers")
            val peers = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        add(
                            BfeEcosystemPeer(
                                deviceId = o.optString("deviceId"),
                                name = o.optString("name"),
                                lanIp = o.optString("lanIp"),
                                tailscaleIp = o.optString("tailscaleIp"),
                                online = o.optBoolean("online", false),
                            ),
                        )
                    }
                }
            }
            val syncthingFallback = json.optBoolean("syncthingFallback", false)
            val updated = BfeEcosystemState(
                connectedToHub = true,
                kdeRunning = json.optBoolean("kdeRunning", false),
                passphrase = json.optString("passphrase"),
                syncthingFallback = syncthingFallback,
                peers = peers,
            )
            current = updated
            _stateFlow.value = updated

            reportStatus(app)
        }
    }

    fun reportStatus(context: Context) {
        val app = context.applicationContext
        ioScope.launch {
            val tsSnap = TailscaleManager.state.value
            val stSnap = SyncthingManager.state.value
            val tsStatus = tsSnap.statusDetail
            val stEnabled = SyncthingPrefs.isEnabled(app)
            val stStatus = if (stEnabled) stSnap.statusDetail.ifBlank { "Syncthing on" } else "Syncthing off"
            val summary = "Tailscale: $tsStatus · $stStatus"
            runCatching {
                val extras = Bundle().apply {
                    putString("status", summary)
                    putString(
                        "manifestJson",
                        JSONObject()
                            .put("tailscale", tsStatus)
                            .put("tailscaleConnected", tsSnap.state == TsState.RUNNING)
                            .put("tailscaleIp", tsSnap.myIp)
                            .put(
                                "tailscalePeers",
                                org.json.JSONArray().apply {
                                    tsSnap.peers.forEach { p ->
                                        if (p.ip.isNotBlank()) {
                                            put(
                                                JSONObject()
                                                    .put("name", p.name)
                                                    .put("ip", p.ip)
                                                    .put("online", p.online),
                                            )
                                        }
                                    }
                                },
                            )
                            .put("syncthing", stEnabled)
                            .put("syncthingConnected", stSnap.runState == SyncthingRunState.RUNNING)
                            .put("syncthingDetail", stStatus)
                            .put("localSendRunning", LocalSendManager.state.value.running)
                            .toString(),
                    )
                }
                app.contentResolver.call(PROVIDER_URI, "report_status", app.packageName, extras)
            }
            runCatching {
                val tileExtras = Bundle().apply {
                    putString("title", "Files")
                    putString("text", summary)
                    putInt("count", 0)
                }
                app.contentResolver.call(TILE_URI, "publish", null, tileExtras)
            }
        }
    }

    /** Asks WinLauncher to send a Wake-on-Demand packet to sleeping paired devices (e.g. for LocalSend). */
    fun wakePeers(context: Context, target: String = "localsend") {
        val app = context.applicationContext
        thread(name = "bfe-eco-wake") {
            runCatching {
                val extras = Bundle().apply { putString("target", target) }
                app.contentResolver.call(PROVIDER_URI, "wake_peer", null, extras)
            }
        }
    }

}
