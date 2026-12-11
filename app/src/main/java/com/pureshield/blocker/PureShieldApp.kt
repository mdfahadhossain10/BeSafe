package com.pureshield.blocker

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.pureshield.blocker.data.ShieldRepository

class PureShieldApp : Application() {

    lateinit var repository: ShieldRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannels()
        repository = ShieldRepository(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                VPN_CHANNEL_ID,
                getString(R.string.vpn_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent status notification for PureShield Ad & Adult Blocker"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val VPN_CHANNEL_ID = "pureshield_vpn_channel"
        @Volatile
        lateinit var instance: PureShieldApp
            private set
    }
}
