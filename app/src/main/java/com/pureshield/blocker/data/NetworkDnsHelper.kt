package com.pureshield.blocker.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import java.util.Locale

data class NetworkProtectionInfo(
    val isPrivateDnsActive: Boolean = false,
    val privateDnsHost: String? = null,
    val isFamilyPrivateDnsConfigured: Boolean = false,
    val isExternalVpnActive: Boolean = false
)

object NetworkDnsHelper {

    const val RECOMMENDED_PRIVATE_DNS_HOST = "family.adguard-dns.com"

    private val knownFamilyDnsHosts = setOf(
        "family.adguard-dns.com",
        "dns-family.adguard.com",
        "family.cloudflare-dns.com",
        "adult-filter-dns.cleanbrowsing.org",
        "family-filter-dns.cleanbrowsing.org"
    )

    fun inspect(context: Context, isOwnVpnRunning: Boolean): NetworkProtectionInfo {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return NetworkProtectionInfo()

        val activeNetwork = cm.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }

        val hasVpnTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val externalVpn = hasVpnTransport && !isOwnVpnRunning

        var privateDnsActive = false
        var privateDnsHost: String? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && linkProps != null) {
            privateDnsActive = linkProps.isPrivateDnsActive
            privateDnsHost = linkProps.privateDnsServerName
        }

        // Also check Settings.Global fallback so status stays accurate when offline or on VPN
        val settingMode = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_mode")
        }.getOrNull()
        val settingHost = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_specifier")
        }.getOrNull()

        if (!privateDnsActive && settingMode == "hostname" && !settingHost.isNullOrBlank()) {
            privateDnsActive = true
            privateDnsHost = settingHost
        }

        val normalizedHost = privateDnsHost?.trim()?.lowercase(Locale.US)
        val isFamilyConfigured = privateDnsActive &&
            normalizedHost != null &&
            (normalizedHost in knownFamilyDnsHosts ||
                normalizedHost.contains("family") ||
                normalizedHost.contains("adult-filter") ||
                normalizedHost.contains("cleanbrowsing"))

        return NetworkProtectionInfo(
            isPrivateDnsActive = privateDnsActive,
            privateDnsHost = privateDnsHost,
            isFamilyPrivateDnsConfigured = isFamilyConfigured,
            isExternalVpnActive = externalVpn
        )
    }

    fun copyRecommendedPrivateDns(context: Context) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(
            ClipData.newPlainText("PureShield Private DNS", RECOMMENDED_PRIVATE_DNS_HOST)
        )
    }

    fun openPrivateDnsSettings(context: Context) {
        val candidates = listOf(
            Intent("android.settings.PRIVATE_DNS_SETTINGS"),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                return
            }
        }
    }
}
