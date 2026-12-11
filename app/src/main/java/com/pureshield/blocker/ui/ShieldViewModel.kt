package com.pureshield.blocker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pureshield.blocker.BeSafeApp
import com.pureshield.blocker.data.BlockReason
import com.pureshield.blocker.data.NetworkDnsHelper
import com.pureshield.blocker.data.NetworkProtectionInfo
import com.pureshield.blocker.data.ShieldUiState
import com.pureshield.blocker.data.UpstreamDnsMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SystemGuardStatus(
    val networkInfo: NetworkProtectionInfo = NetworkProtectionInfo()
)

class ShieldViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as BeSafeApp).repository
    val uiState: StateFlow<ShieldUiState> = repository.uiState

    private val _guardStatus = MutableStateFlow(SystemGuardStatus())
    val guardStatus: StateFlow<SystemGuardStatus> = _guardStatus.asStateFlow()

    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    init {
        refreshSystemGuardStatus()
    }

    fun refreshSystemGuardStatus() {
        val ctx = getApplication<Application>()
        val ownVpnRunning = uiState.value.isVpnActive
        _guardStatus.value = SystemGuardStatus(
            networkInfo = NetworkDnsHelper.inspect(ctx, ownVpnRunning)
        )
    }

    fun copyAndOpenPrivateDnsSettings() {
        val ctx = getApplication<Application>()
        NetworkDnsHelper.copyRecommendedPrivateDns(ctx)
        NetworkDnsHelper.openPrivateDnsSettings(ctx)
    }

    fun verifyPin(pin: String): Boolean = repository.verifyPin(pin)
    fun setPin(pin: String) = repository.setPin(pin)
    fun clearPin() = repository.clearPin()

    fun setAdBlocking(enabled: Boolean) = repository.setAdBlockingEnabled(enabled)
    fun setAdultBlocking(enabled: Boolean) = repository.setAdultBlockingEnabled(enabled)
    fun setStrictAntiBypass(enabled: Boolean) = repository.setStrictAntiBypassEnabled(enabled)
    fun setUpstreamDns(mode: UpstreamDnsMode) = repository.setUpstreamDnsMode(mode)
    fun setDarkTheme(isDark: Boolean) = repository.setDarkTheme(isDark)

    fun addBlockedDomain(domain: String): Boolean = repository.addCustomBlockedDomain(domain)
    fun removeBlockedDomain(domain: String) = repository.removeCustomBlockedDomain(domain)
    fun addAllowedDomain(domain: String): Boolean = repository.addCustomAllowedDomain(domain)
    fun removeAllowedDomain(domain: String) = repository.removeCustomAllowedDomain(domain)

    fun clearStats() = repository.clearLogsAndStats()

    fun evaluateWebUrl(url: String, isMainFrame: Boolean): BlockReason {
        val prefs = repository.prefs
        return repository.blocklistEngine.evaluateWebRequestUrl(
            rawUrl = url,
            isMainFrame = isMainFrame,
            adEnabled = prefs.adBlockingEnabled,
            adultEnabled = prefs.adultBlockingEnabled,
            strictBypassEnabled = prefs.strictAntiBypassEnabled
        )
    }

    fun evaluateBrowserInput(text: String, isUrl: Boolean): BlockReason {
        val prefs = repository.prefs
        return repository.blocklistEngine.evaluateBrowserText(
            rawText = text,
            isUrlField = isUrl,
            adEnabled = prefs.adBlockingEnabled,
            adultEnabled = prefs.adultBlockingEnabled
        )
    }

    fun recordWebBlock(snippet: String, reason: BlockReason) {
        repository.recordWebBlock(snippet, reason)
    }

    fun syncBlocklists() {
        if (_isSyncing.value) return
        _isSyncing.value = true
        _syncMessage.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val res = repository.syncOnlineBlocklists()
            _isSyncing.value = false
            _syncMessage.value = res.fold(
                onSuccess = { (ads, adult) ->
                    "Synced $ads ad domains and $adult adult domains."
                },
                onFailure = { err ->
                    "Sync failed: ${err.message ?: "Check internet connection"}"
                }
            )
        }
    }

    fun dismissSyncMessage() {
        _syncMessage.value = null
    }
}
