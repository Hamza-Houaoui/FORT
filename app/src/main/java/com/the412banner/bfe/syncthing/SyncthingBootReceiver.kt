package com.the412banner.bfe.syncthing

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.the412banner.bfe.tailscale.TailscaleManager
import com.the412banner.bfe.tailscale.TailscalePrefs

/** Auto-starts [SyncthingService] and [TailscaleVpnService] after device reboot or app update when enabled. */
class SyncthingBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (SyncthingPrefs.isEnabled(context) && SyncthingPrefs.startOnBoot(context)) {
                runCatching { SyncthingManager.start(context) }
            }
            if (TailscalePrefs.wantConnected(context) && VpnService.prepare(context) == null) {
                runCatching { TailscaleManager.connect(context) }
            }
        }
    }
}
