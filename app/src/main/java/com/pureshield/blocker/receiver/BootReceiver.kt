package com.pureshield.blocker.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.pureshield.blocker.data.ShieldPreferences
import com.pureshield.blocker.vpn.ShieldVpnService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val prefs = ShieldPreferences(context)
            if (prefs.vpnShouldRun && VpnService.prepare(context) == null) {
                ShieldVpnService.start(context)
            }
        }
    }
}
