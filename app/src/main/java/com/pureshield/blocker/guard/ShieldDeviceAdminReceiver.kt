package com.pureshield.blocker.guard

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent

class ShieldDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "BeSafe uninstall protection is active. Unlock inside the BeSafe app to disable."
    }

    companion object {
        fun componentName(context: Context): ComponentName {
            return ComponentName(context, ShieldDeviceAdminReceiver::class.java)
        }
    }
}
