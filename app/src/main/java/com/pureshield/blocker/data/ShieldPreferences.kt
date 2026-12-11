package com.pureshield.blocker.data

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.security.SecureRandom
import android.util.Base64

enum class UpstreamDnsMode(
    val id: String,
    val displayName: String,
    val description: String,
    val primaryIp: String,
    val secondaryIp: String
) {
    ADGUARD_FAMILY(
        id = "adguard_family",
        displayName = "AdGuard Family (Recommended)",
        description = "Blocks ads, trackers, adult sites & enforces SafeSearch",
        primaryIp = "94.140.14.15",
        secondaryIp = "94.140.15.16"
    ),
    CLOUDFLARE_FAMILY(
        id = "cloudflare_family",
        displayName = "Cloudflare for Families",
        description = "Blocks malware, adult sites & enforces SafeSearch",
        primaryIp = "1.1.1.3",
        secondaryIp = "1.0.0.3"
    ),
    CLEANBROWSING_ADULT(
        id = "cleanbrowsing_adult",
        displayName = "CleanBrowsing Adult Filter",
        description = "Strict adult & NSFW domain filtering + SafeSearch",
        primaryIp = "185.228.168.10",
        secondaryIp = "185.228.169.11"
    ),
    CLOUDFLARE_STANDARD(
        id = "cloudflare_standard",
        displayName = "Standard DNS (Local Lists Only)",
        description = "Fast 1.1.1.1 using only on-device BeSafe blocklists",
        primaryIp = "1.1.1.1",
        secondaryIp = "1.0.0.1"
    );

    companion object {
        fun fromId(id: String?): UpstreamDnsMode =
            entries.firstOrNull { it.id == id } ?: ADGUARD_FAMILY
    }
}

class ShieldPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("pureshield_prefs", Context.MODE_PRIVATE)

    var vpnShouldRun: Boolean
        get() = prefs.getBoolean(KEY_VPN_SHOULD_RUN, false)
        set(value) = prefs.edit().putBoolean(KEY_VPN_SHOULD_RUN, value).apply()

    var adBlockingEnabled: Boolean
        get() = prefs.getBoolean(KEY_AD_BLOCKING, true)
        set(value) = prefs.edit().putBoolean(KEY_AD_BLOCKING, value).apply()

    var adultBlockingEnabled: Boolean
        get() = prefs.getBoolean(KEY_ADULT_BLOCKING, true)
        set(value) = prefs.edit().putBoolean(KEY_ADULT_BLOCKING, value).apply()

    var strictAntiBypassEnabled: Boolean
        get() = prefs.getBoolean(KEY_STRICT_ANTI_BYPASS, true)
        set(value) = prefs.edit().putBoolean(KEY_STRICT_ANTI_BYPASS, value).apply()

    var accessibilityGuardEnabled: Boolean
        get() = prefs.getBoolean(KEY_ACCESSIBILITY_GUARD, true)
        set(value) = prefs.edit().putBoolean(KEY_ACCESSIBILITY_GUARD, value).apply()

    var upstreamDnsMode: UpstreamDnsMode
        get() = UpstreamDnsMode.fromId(prefs.getString(KEY_UPSTREAM_DNS, UpstreamDnsMode.ADGUARD_FAMILY.id))
        set(value) = prefs.edit().putString(KEY_UPSTREAM_DNS, value.id).apply()

    var adsBlockedCount: Long
        get() = prefs.getLong(KEY_ADS_BLOCKED, 0L)
        set(value) = prefs.edit().putLong(KEY_ADS_BLOCKED, value).apply()

    var adultBlockedCount: Long
        get() = prefs.getLong(KEY_ADULT_BLOCKED, 0L)
        set(value) = prefs.edit().putLong(KEY_ADULT_BLOCKED, value).apply()

    var totalQueriesCount: Long
        get() = prefs.getLong(KEY_TOTAL_QUERIES, 0L)
        set(value) = prefs.edit().putLong(KEY_TOTAL_QUERIES, value).apply()

    var customBlockedDomains: Set<String>
        get() = prefs.getStringSet(KEY_CUSTOM_BLOCKED, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_CUSTOM_BLOCKED, value).apply()

    var customAllowedDomains: Set<String>
        get() = prefs.getStringSet(KEY_CUSTOM_ALLOWED, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_CUSTOM_ALLOWED, value).apply()

    var lastSyncTimestamp: Long
        get() = prefs.getLong(KEY_LAST_SYNC, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC, value).apply()

    var isDarkTheme: Boolean
        get() = prefs.getBoolean(KEY_DARK_THEME, true)
        set(value) = prefs.edit().putBoolean(KEY_DARK_THEME, value).apply()

    fun hasPin(): Boolean = !prefs.getString(KEY_PIN_HASH, null).isNullOrEmpty()

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val hash = hashPin(pin, saltB64)
        prefs.edit()
            .putString(KEY_PIN_SALT, saltB64)
            .putString(KEY_PIN_HASH, hash)
            .apply()
    }

    fun clearPin() {
        prefs.edit()
            .remove(KEY_PIN_SALT)
            .remove(KEY_PIN_HASH)
            .apply()
    }

    fun verifyPin(pin: String): Boolean {
        val savedHash = prefs.getString(KEY_PIN_HASH, null) ?: return true
        val salt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        return MessageDigest.isEqual(
            savedHash.toByteArray(Charsets.UTF_8),
            hashPin(pin, salt).toByteArray(Charsets.UTF_8)
        )
    }

    private fun hashPin(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    companion object {
        private const val KEY_VPN_SHOULD_RUN = "vpn_should_run"
        private const val KEY_AD_BLOCKING = "ad_blocking"
        private const val KEY_ADULT_BLOCKING = "adult_blocking"
        private const val KEY_STRICT_ANTI_BYPASS = "strict_anti_bypass"
        private const val KEY_ACCESSIBILITY_GUARD = "accessibility_guard"
        private const val KEY_UPSTREAM_DNS = "upstream_dns"
        private const val KEY_ADS_BLOCKED = "ads_blocked"
        private const val KEY_ADULT_BLOCKED = "adult_blocked"
        private const val KEY_TOTAL_QUERIES = "total_queries"
        private const val KEY_CUSTOM_BLOCKED = "custom_blocked"
        private const val KEY_CUSTOM_ALLOWED = "custom_allowed"
        private const val KEY_LAST_SYNC = "last_sync"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_DARK_THEME = "dark_theme"
    }
}
