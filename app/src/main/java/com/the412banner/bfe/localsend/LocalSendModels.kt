package com.the412banner.bfe.localsend

import android.content.Context
import android.os.Build
import android.os.Environment
import androidx.preference.PreferenceManager
import java.io.File
import java.security.SecureRandom

data class LsPeer(
    val fingerprint: String,
    val alias: String,
    val deviceModel: String,
    val deviceType: String,
    val ip: String,
    val port: Int,
    val protocol: String = "http",
    val lastSeenMs: Long = System.currentTimeMillis(),
)

data class LsFileMeta(
    val id: String,
    val fileName: String,
    val size: Long,
    val fileType: String,
    val preview: String? = null,
)

data class LsIncomingRequest(
    val sessionId: String,
    val senderAlias: String,
    val senderIp: String,
    val files: List<LsFileMeta>,
)

data class LsTransferProgress(
    val fileName: String,
    val transferredBytes: Long,
    val totalBytes: Long,
    val isReceiving: Boolean,
    val statusText: String = "",
)

data class LsReceivedItem(
    val name: String,
    val path: String?,
    val textContent: String?,
    val size: Long,
    val senderAlias: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class LsSnapshot(
    val running: Boolean = false,
    val alias: String = Build.MODEL ?: "FORT",
    val port: Int = LocalSendPrefs.DEFAULT_PORT,
    val localIp: String = "",
    val peers: List<LsPeer> = emptyList(),
    val incomingRequest: LsIncomingRequest? = null,
    val activeTransfer: LsTransferProgress? = null,
    val recentReceived: List<LsReceivedItem> = emptyList(),
    val outboxFiles: List<File> = emptyList(),
    val outboxText: String? = null,
    val statusMessage: String = "Stopped",
)

object LocalSendPrefs {
    const val DEFAULT_PORT = 53317
    const val MULTICAST_GROUP = "224.0.0.167"
    const val PROTOCOL_VERSION = "2.1"

    private const val KEY_ALIAS = "ls_alias"
    private const val KEY_AUTO_ACCEPT = "ls_auto_accept"
    private const val KEY_FINGERPRINT = "ls_fingerprint"
    private const val KEY_ENABLED = "ls_enabled"

    private fun sp(ctx: Context) = PreferenceManager.getDefaultSharedPreferences(ctx)

    fun alias(ctx: Context): String = sp(ctx).getString(KEY_ALIAS, null)?.takeIf { it.isNotBlank() } ?: (Build.MODEL ?: "FORT")
    fun setAlias(ctx: Context, v: String) { sp(ctx).edit().putString(KEY_ALIAS, v.trim()).apply() }

    fun autoAccept(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_AUTO_ACCEPT, false)
    fun setAutoAccept(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_AUTO_ACCEPT, v).apply() }

    fun isEnabled(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_ENABLED, false)
    fun setEnabled(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_ENABLED, v).apply() }

    fun saveDir(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        "LocalSend",
    ).apply { mkdirs() }

    @Synchronized
    fun fingerprint(ctx: Context): String {
        val p = sp(ctx)
        val existing = p.getString(KEY_FINGERPRINT, null)
        if (!existing.isNullOrBlank()) return existing
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val fp = bytes.joinToString("") { "%02x".format(it) }
        p.edit().putString(KEY_FINGERPRINT, fp).apply()
        return fp
    }
}
