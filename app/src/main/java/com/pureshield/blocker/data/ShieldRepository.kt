package com.pureshield.blocker.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class QueryLogEntry(
    val id: Long,
    val domain: String,
    val reason: BlockReason,
    val timestampMs: Long
) {
    val isBlocked: Boolean get() = reason != BlockReason.NONE
}

data class ShieldUiState(
    val isVpnActive: Boolean = false,
    val adBlockingEnabled: Boolean = true,
    val adultBlockingEnabled: Boolean = true,
    val strictAntiBypassEnabled: Boolean = true,
    val accessibilityGuardEnabled: Boolean = true,
    val upstreamDnsMode: UpstreamDnsMode = UpstreamDnsMode.ADGUARD_FAMILY,
    val adsBlockedCount: Long = 0L,
    val adultBlockedCount: Long = 0L,
    val totalQueriesCount: Long = 0L,
    val blocklistStats: BlocklistStats = BlocklistStats(),
    val customBlockedDomains: Set<String> = emptySet(),
    val customAllowedDomains: Set<String> = emptySet(),
    val hasPinLock: Boolean = false,
    val isDarkTheme: Boolean = true,
    val lastSyncTimestamp: Long = 0L,
    val recentLogs: List<QueryLogEntry> = emptyList()
)

class ShieldRepository(context: Context) {

    val prefs = ShieldPreferences(context)
    val blocklistEngine = BlocklistEngine(context)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val logLock = Any()
    private val logQueue = ArrayDeque<QueryLogEntry>(MAX_LOG_ITEMS)
    private var nextLogId = 1L

    private val _uiState = MutableStateFlow(
        ShieldUiState(
            isVpnActive = false,
            adBlockingEnabled = prefs.adBlockingEnabled,
            adultBlockingEnabled = prefs.adultBlockingEnabled,
            strictAntiBypassEnabled = prefs.strictAntiBypassEnabled,
            accessibilityGuardEnabled = prefs.accessibilityGuardEnabled,
            upstreamDnsMode = prefs.upstreamDnsMode,
            adsBlockedCount = prefs.adsBlockedCount,
            adultBlockedCount = prefs.adultBlockedCount,
            totalQueriesCount = prefs.totalQueriesCount,
            customBlockedDomains = prefs.customBlockedDomains,
            customAllowedDomains = prefs.customAllowedDomains,
            hasPinLock = prefs.hasPin(),
            isDarkTheme = prefs.isDarkTheme,
            lastSyncTimestamp = prefs.lastSyncTimestamp
        )
    )
    val uiState: StateFlow<ShieldUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            val stats = blocklistEngine.reload(prefs)
            _uiState.update { it.copy(blocklistStats = stats) }

            // Auto-sync extended community Ad & Adult hosts lists if never synced or >3 days old
            val threeDaysMs = 3L * 24L * 60L * 60L * 1000L
            if (prefs.lastSyncTimestamp == 0L ||
                System.currentTimeMillis() - prefs.lastSyncTimestamp > threeDaysMs
            ) {
                syncOnlineBlocklists()
            }
        }
    }

    fun setVpnActive(active: Boolean) {
        _uiState.update { it.copy(isVpnActive = active) }
    }

    fun setVpnShouldRun(shouldRun: Boolean) {
        prefs.vpnShouldRun = shouldRun
    }

    fun setAdBlockingEnabled(enabled: Boolean) {
        prefs.adBlockingEnabled = enabled
        _uiState.update { it.copy(adBlockingEnabled = enabled) }
    }

    fun setAdultBlockingEnabled(enabled: Boolean) {
        prefs.adultBlockingEnabled = enabled
        _uiState.update { it.copy(adultBlockingEnabled = enabled) }
    }

    fun setStrictAntiBypassEnabled(enabled: Boolean) {
        prefs.strictAntiBypassEnabled = enabled
        _uiState.update { it.copy(strictAntiBypassEnabled = enabled) }
    }

    fun setAccessibilityGuardEnabled(enabled: Boolean) {
        prefs.accessibilityGuardEnabled = enabled
        _uiState.update { it.copy(accessibilityGuardEnabled = enabled) }
    }

    fun setUpstreamDnsMode(mode: UpstreamDnsMode) {
        prefs.upstreamDnsMode = mode
        _uiState.update { it.copy(upstreamDnsMode = mode) }
    }

    fun setDarkTheme(isDark: Boolean) {
        prefs.isDarkTheme = isDark
        _uiState.update { it.copy(isDarkTheme = isDark) }
    }

    fun addCustomBlockedDomain(rawDomain: String): Boolean {
        val domain = BlocklistEngine.normalizeDomain(rawDomain)
        if (domain.isEmpty() || !domain.contains('.')) return false
        val updatedBlocked = prefs.customBlockedDomains + domain
        val updatedAllowed = prefs.customAllowedDomains - domain
        prefs.customBlockedDomains = updatedBlocked
        prefs.customAllowedDomains = updatedAllowed
        blocklistEngine.updateCustomLists(prefs)
        _uiState.update {
            it.copy(customBlockedDomains = updatedBlocked, customAllowedDomains = updatedAllowed)
        }
        return true
    }

    fun removeCustomBlockedDomain(domain: String) {
        val updated = prefs.customBlockedDomains - domain
        prefs.customBlockedDomains = updated
        blocklistEngine.updateCustomLists(prefs)
        _uiState.update { it.copy(customBlockedDomains = updated) }
    }

    fun addCustomAllowedDomain(rawDomain: String): Boolean {
        val domain = BlocklistEngine.normalizeDomain(rawDomain)
        if (domain.isEmpty() || !domain.contains('.')) return false
        val updatedAllowed = prefs.customAllowedDomains + domain
        val updatedBlocked = prefs.customBlockedDomains - domain
        prefs.customAllowedDomains = updatedAllowed
        prefs.customBlockedDomains = updatedBlocked
        blocklistEngine.updateCustomLists(prefs)
        _uiState.update {
            it.copy(customAllowedDomains = updatedAllowed, customBlockedDomains = updatedBlocked)
        }
        return true
    }

    fun removeCustomAllowedDomain(domain: String) {
        val updated = prefs.customAllowedDomains - domain
        prefs.customAllowedDomains = updated
        blocklistEngine.updateCustomLists(prefs)
        _uiState.update { it.copy(customAllowedDomains = updated) }
    }

    fun setPin(pin: String) {
        prefs.setPin(pin)
        _uiState.update { it.copy(hasPinLock = true) }
    }

    fun clearPin() {
        prefs.clearPin()
        _uiState.update { it.copy(hasPinLock = false) }
    }

    fun verifyPin(pin: String): Boolean = prefs.verifyPin(pin)

    fun recordQuery(domain: String, reason: BlockReason) {
        val newTotal = prefs.totalQueriesCount + 1L
        prefs.totalQueriesCount = newTotal

        var newAds = prefs.adsBlockedCount
        var newAdult = prefs.adultBlockedCount

        when (reason) {
            BlockReason.AD, BlockReason.BYPASS -> {
                newAds += 1L
                prefs.adsBlockedCount = newAds
            }
            BlockReason.ADULT, BlockReason.UPSTREAM_FAMILY -> {
                newAdult += 1L
                prefs.adultBlockedCount = newAdult
            }
            BlockReason.CUSTOM -> {
                newAds += 1L
                prefs.adsBlockedCount = newAds
            }
            BlockReason.NONE -> Unit
        }

        val entry: QueryLogEntry
        val snapshot: List<QueryLogEntry>
        synchronized(logLock) {
            entry = QueryLogEntry(
                id = nextLogId++,
                domain = domain,
                reason = reason,
                timestampMs = System.currentTimeMillis()
            )
            logQueue.addFirst(entry)
            while (logQueue.size > MAX_LOG_ITEMS) {
                logQueue.removeLast()
            }
            snapshot = logQueue.toList()
        }

        _uiState.update {
            it.copy(
                adsBlockedCount = newAds,
                adultBlockedCount = newAdult,
                totalQueriesCount = newTotal,
                recentLogs = snapshot
            )
        }
    }

    fun recordWebBlock(snippet: String, reason: BlockReason) {
        var newAds = prefs.adsBlockedCount
        var newAdult = prefs.adultBlockedCount
        if (reason == BlockReason.AD || reason == BlockReason.CUSTOM || reason == BlockReason.BYPASS) {
            newAds += 1L
            prefs.adsBlockedCount = newAds
        } else if (reason == BlockReason.ADULT || reason == BlockReason.UPSTREAM_FAMILY) {
            newAdult += 1L
            prefs.adultBlockedCount = newAdult
        } else {
            return
        }

        val prefix = if (reason == BlockReason.ADULT || reason == BlockReason.UPSTREAM_FAMILY) {
            "Safe Watch Blocked: "
        } else {
            "Ad Blocked: "
        }
        val snapshot: List<QueryLogEntry>
        synchronized(logLock) {
            logQueue.addFirst(
                QueryLogEntry(
                    id = nextLogId++,
                    domain = "$prefix${snippet.take(40)}",
                    reason = reason,
                    timestampMs = System.currentTimeMillis()
                )
            )
            while (logQueue.size > MAX_LOG_ITEMS) {
                logQueue.removeLast()
            }
            snapshot = logQueue.toList()
        }
        _uiState.update {
            it.copy(
                adsBlockedCount = newAds,
                adultBlockedCount = newAdult,
                recentLogs = snapshot
            )
        }
    }

    fun clearLogsAndStats() {
        prefs.adsBlockedCount = 0L
        prefs.adultBlockedCount = 0L
        prefs.totalQueriesCount = 0L
        synchronized(logLock) {
            logQueue.clear()
        }
        _uiState.update {
            it.copy(
                adsBlockedCount = 0L,
                adultBlockedCount = 0L,
                totalQueriesCount = 0L,
                recentLogs = emptyList()
            )
        }
    }

    suspend fun syncOnlineBlocklists(): Result<Pair<Int, Int>> {
        val result = blocklistEngine.syncOnlineBlocklists()
        if (result.isSuccess) {
            val stats = blocklistEngine.reload(prefs)
            val now = System.currentTimeMillis()
            prefs.lastSyncTimestamp = now
            _uiState.update {
                it.copy(blocklistStats = stats, lastSyncTimestamp = now)
            }
        }
        return result
    }

    companion object {
        private const val MAX_LOG_ITEMS = 120
    }
}
