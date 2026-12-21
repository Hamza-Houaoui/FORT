package com.the412banner.bfe.tailscale

import android.content.Context
import androidx.preference.PreferenceManager

enum class TsState {
    STOPPED,
    STARTING,
    NEEDS_LOGIN,
    RUNNING,
    ERROR,
}

data class TsPeer(
    val id: String,
    val name: String,
    val dnsName: String,
    val ip: String,
    val online: Boolean,
    val os: String,
    val isExitNodeOption: Boolean = false,
    val isExitNodeActive: Boolean = false,
)

data class TsSnapshot(
    val state: TsState = TsState.STOPPED,
    val statusDetail: String = "Disconnected",
    val myIp: String = "",
    val myHostName: String = "",
    val tailnetName: String = "",
    val authUrl: String = "",
    val activeExitNodeId: String = "",
    val activeExitNodeName: String = "",
    val peers: List<TsPeer> = emptyList(),
    val errorMessage: String? = null,
)

object TailscalePrefs {
    private const val KEY_CONTROL_URL = "ts_control_url"
    private const val KEY_AUTH_KEY = "ts_auth_key"
    private const val KEY_EXIT_NODE = "ts_exit_node"
    private const val KEY_WANT_CONNECTED = "ts_want_connected"

    private fun sp(ctx: Context) = PreferenceManager.getDefaultSharedPreferences(ctx)

    /** Blank = official Tailscale control plane; set to e.g. https://headscale.example.com for Headscale. */
    fun controlUrl(ctx: Context): String = sp(ctx).getString(KEY_CONTROL_URL, "").orEmpty().trim()
    fun setControlUrl(ctx: Context, url: String) {
        sp(ctx).edit().putString(KEY_CONTROL_URL, url.trim()).apply()
    }

    fun authKey(ctx: Context): String = sp(ctx).getString(KEY_AUTH_KEY, "").orEmpty().trim()
    fun setAuthKey(ctx: Context, key: String) {
        sp(ctx).edit().putString(KEY_AUTH_KEY, key.trim()).apply()
    }

    fun exitNodeId(ctx: Context): String = sp(ctx).getString(KEY_EXIT_NODE, "").orEmpty().trim()
    fun setExitNodeId(ctx: Context, id: String) {
        sp(ctx).edit().putString(KEY_EXIT_NODE, id.trim()).apply()
    }

    fun wantConnected(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_WANT_CONNECTED, false)
    fun setWantConnected(ctx: Context, want: Boolean) {
        sp(ctx).edit().putBoolean(KEY_WANT_CONNECTED, want).apply()
    }
}
