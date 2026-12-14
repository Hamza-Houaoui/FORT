package com.the412banner.bfe.syncthing

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Local REST API client for the bundled Syncthing daemon (`http://127.0.0.1:8384/rest/...`).
 * Uses Android's built-in HttpURLConnection (cleartext loopback is permitted by network_security_config.xml).
 */
class SyncthingApi(
    private val apiKey: String,
    private val baseUrl: String = "http://${SyncthingPrefs.GUI_ADDRESS}",
) {
    private fun request(method: String, path: String, body: String? = null, timeoutMs: Int = 5000): Pair<Int, String> {
        val conn = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("X-API-Key", apiKey)
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            if (body != null) {
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to text
        } finally {
            conn.disconnect()
        }
    }

    fun ping(): Boolean = runCatching { request("GET", "/rest/system/ping", timeoutMs = 1500).first == 200 }.getOrDefault(false)

    fun systemStatus(): JSONObject? = runCatching {
        val (code, text) = request("GET", "/rest/system/status")
        if (code == 200) JSONObject(text) else null
    }.getOrNull()

    fun systemVersion(): String = runCatching {
        val (code, text) = request("GET", "/rest/system/version")
        if (code == 200) JSONObject(text).optString("version") else ""
    }.getOrDefault("")

    fun connections(): JSONObject? = runCatching {
        val (code, text) = request("GET", "/rest/system/connections")
        if (code == 200) JSONObject(text) else null
    }.getOrNull()

    fun config(): JSONObject? = runCatching {
        val (code, text) = request("GET", "/rest/config")
        if (code == 200) JSONObject(text) else null
    }.getOrNull()

    fun folderStatus(folderId: String): JSONObject? = runCatching {
        val enc = URLEncoder.encode(folderId, "UTF-8")
        val (code, text) = request("GET", "/rest/db/status?folder=$enc")
        if (code == 200) JSONObject(text) else null
    }.getOrNull()

    fun deviceCompletion(deviceId: String): Int = runCatching {
        val enc = URLEncoder.encode(deviceId, "UTF-8")
        val (code, text) = request("GET", "/rest/db/completion?device=$enc")
        if (code == 200) JSONObject(text).optDouble("completion", 100.0).toInt().coerceIn(0, 100) else 100
    }.getOrDefault(100)

    fun pendingDevices(): List<StPendingDevice> = runCatching {
        val (code, text) = request("GET", "/rest/cluster/pending/devices")
        if (code != 200) return emptyList()
        val obj = JSONObject(text)
        buildList {
            obj.keys().forEach { id ->
                val d = obj.optJSONObject(id)
                add(StPendingDevice(id = id, name = d?.optString("name").orEmpty(), address = d?.optString("address").orEmpty()))
            }
        }
    }.getOrDefault(emptyList())

    fun pendingFolders(deviceNames: Map<String, String>): List<StPendingFolder> = runCatching {
        val (code, text) = request("GET", "/rest/cluster/pending/folders")
        if (code != 200) return emptyList()
        val obj = JSONObject(text)
        buildList {
            obj.keys().forEach { folderId ->
                val fObj = obj.optJSONObject(folderId) ?: return@forEach
                val offeredBy = fObj.optJSONObject("offeredBy") ?: return@forEach
                offeredBy.keys().forEach { devId ->
                    val offer = offeredBy.optJSONObject(devId)
                    add(
                        StPendingFolder(
                            id = folderId,
                            label = offer?.optString("label").orEmpty().ifBlank { folderId },
                            offeredByDeviceId = devId,
                            offeredByName = deviceNames[devId] ?: devId.take(7),
                        ),
                    )
                }
            }
        }
    }.getOrDefault(emptyList())

    fun putFolder(folder: StFolder, myId: String): Result<Unit> = runCatching {
        // Ensure the folder directory exists on disk before registering in Syncthing.
        File(folder.path).mkdirs()
        val devicesArr = JSONArray()
        val allIds = (folder.deviceIds + myId).filter { it.isNotBlank() }.distinct()
        allIds.forEach { devId -> devicesArr.put(JSONObject().put("deviceID", devId)) }

        val versioning = JSONObject().put("type", folder.versioningType)
        if (folder.versioningType == "trashcan") {
            versioning.put("params", JSONObject().put("cleanoutDays", folder.versioningKeep.coerceAtLeast(1).toString()))
        } else if (folder.versioningType == "simple") {
            versioning.put("params", JSONObject().put("keep", folder.versioningKeep.coerceAtLeast(1).toString()))
        }

        val payload = JSONObject()
            .put("id", folder.id)
            .put("label", folder.label)
            .put("path", folder.path)
            .put("type", folder.type)
            .put("paused", folder.paused)
            .put("fsWatcherEnabled", folder.fsWatcherEnabled)
            .put("fsWatcherDelayS", 10)
            .put("rescanIntervalS", folder.rescanIntervalS)
            .put("versioning", versioning)
            .put("devices", devicesArr)

        val enc = URLEncoder.encode(folder.id, "UTF-8")
        val (code, text) = request("PUT", "/rest/config/folders/$enc", payload.toString())
        if (code !in 200..299) error("Syncthing rejected folder ($code): $text")
    }

    fun deleteFolder(folderId: String): Result<Unit> = runCatching {
        val enc = URLEncoder.encode(folderId, "UTF-8")
        val (code, text) = request("DELETE", "/rest/config/folders/$enc")
        if (code !in 200..299) error("Delete folder failed ($code): $text")
    }

    fun putDevice(device: StDevice): Result<Unit> = runCatching {
        val addrArr = JSONArray().apply {
            (device.addresses.ifEmpty { listOf("dynamic") }).forEach { put(it) }
        }
        val payload = JSONObject()
            .put("deviceID", device.id.trim())
            .put("name", device.name.trim())
            .put("paused", device.paused)
            .put("introducer", device.introducer)
            .put("autoAcceptFolders", device.autoAcceptFolders)
            .put("compression", device.compression)
            .put("addresses", addrArr)

        val enc = URLEncoder.encode(device.id.trim(), "UTF-8")
        val (code, text) = request("PUT", "/rest/config/devices/$enc", payload.toString())
        if (code !in 200..299) error("Syncthing rejected device ($code): $text")
    }

    fun deleteDevice(deviceId: String): Result<Unit> = runCatching {
        val enc = URLEncoder.encode(deviceId, "UTF-8")
        val (code, text) = request("DELETE", "/rest/config/devices/$enc")
        if (code !in 200..299) error("Delete device failed ($code): $text")
    }

    fun patchOptions(opts: StOptions, myId: String): Result<Unit> = runCatching {
        val payload = JSONObject()
            .put("globalAnnounceEnabled", opts.globalAnnounceEnabled)
            .put("localAnnounceEnabled", opts.localAnnounceEnabled)
            .put("relaysEnabled", opts.relaysEnabled)
            .put("natEnabled", opts.natEnabled)
            .put("maxSendKbps", opts.maxSendKbps.coerceAtLeast(0))
            .put("maxRecvKbps", opts.maxRecvKbps.coerceAtLeast(0))
        val (code, text) = request("PATCH", "/rest/config/options", payload.toString())
        if (code !in 200..299) error("Update options failed ($code): $text")

        if (myId.isNotBlank() && opts.deviceName.isNotBlank()) {
            val enc = URLEncoder.encode(myId, "UTF-8")
            request("PATCH", "/rest/config/devices/$enc", JSONObject().put("name", opts.deviceName.trim()).toString())
        }
    }

    fun rescan(folderId: String? = null): Boolean = runCatching {
        val path = if (folderId.isNullOrBlank()) "/rest/db/scan" else "/rest/db/scan?folder=${URLEncoder.encode(folderId, "UTF-8")}"
        request("POST", path, "").first in 200..299
    }.getOrDefault(false)

    fun dismissPendingDevice(deviceId: String): Boolean = runCatching {
        val enc = URLEncoder.encode(deviceId, "UTF-8")
        request("DELETE", "/rest/cluster/pending/devices?device=$enc").first in 200..299
    }.getOrDefault(false)

    fun dismissPendingFolder(folderId: String, deviceId: String): Boolean = runCatching {
        val fEnc = URLEncoder.encode(folderId, "UTF-8")
        val dEnc = URLEncoder.encode(deviceId, "UTF-8")
        request("DELETE", "/rest/cluster/pending/folders?folder=$fEnc&device=$dEnc").first in 200..299
    }.getOrDefault(false)

    fun getIgnores(folderId: String): List<String> = runCatching {
        val enc = URLEncoder.encode(folderId, "UTF-8")
        val (code, text) = request("GET", "/rest/db/ignores?folder=$enc")
        if (code != 200) return emptyList()
        val arr = JSONObject(text).optJSONArray("ignore") ?: return emptyList()
        List(arr.length()) { arr.optString(it) }
    }.getOrDefault(emptyList())

    fun setIgnores(folderId: String, lines: List<String>): Result<Unit> = runCatching {
        val enc = URLEncoder.encode(folderId, "UTF-8")
        val arr = JSONArray().apply { lines.forEach { put(it) } }
        val (code, text) = request("POST", "/rest/db/ignores?folder=$enc", JSONObject().put("ignore", arr).toString())
        if (code !in 200..299) error("Save .stignore failed ($code): $text")
    }

    fun shutdown() {
        runCatching { request("POST", "/rest/system/shutdown", "", timeoutMs = 2000) }
    }

    fun restart() {
        runCatching { request("POST", "/rest/system/restart", "", timeoutMs = 2000) }
    }
}
