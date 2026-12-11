package com.pureshield.blocker.ui

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.text.TextUtils
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pureshield.blocker.PureShieldApp
import com.pureshield.blocker.data.NetworkDnsHelper
import com.pureshield.blocker.data.NetworkProtectionInfo
import com.pureshield.blocker.data.ShieldUiState
import com.pureshield.blocker.data.UpstreamDnsMode
import com.pureshield.blocker.guard.ContentGuardAccessibilityService
import com.pureshield.blocker.guard.ShieldDeviceAdminReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SystemGuardStatus(
    val accessibilityEnabled: Boolean = false,
    val deviceAdminEnabled: Boolean = false,
    val networkInfo: NetworkProtectionInfo = NetworkProtectionInfo()
)

class ShieldViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as PureShieldApp).repository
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
            accessibilityEnabled = isAccessibilityServiceEnabled(ctx),
            deviceAdminEnabled = isDeviceAdminActive(ctx),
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
    fun setAccessibilityGuard(enabled: Boolean) = repository.setAccessibilityGuardEnabled(enabled)
    fun setUpstreamDns(mode: UpstreamDnsMode) = repository.setUpstreamDnsMode(mode)
    fun setDarkTheme(isDark: Boolean) = repository.setDarkTheme(isDark)

    fun addBlockedDomain(domain: String): Boolean = repository.addCustomBlockedDomain(domain)
    fun removeBlockedDomain(domain: String) = repository.removeCustomBlockedDomain(domain)
    fun addAllowedDomain(domain: String): Boolean = repository.addCustomAllowedDomain(domain)
    fun removeAllowedDomain(domain: String) = repository.removeCustomAllowedDomain(domain)

    fun clearStats() = repository.clearLogsAndStats()

    fun deactivateDeviceAdmin() {
        val ctx = getApplication<Application>()
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = ShieldDeviceAdminReceiver.componentName(ctx)
        if (dpm.isAdminActive(admin)) {
            dpm.removeActiveAdmin(admin)
        }
        refreshSystemGuardStatus()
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

    private fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context, ContentGuardAccessibilityService::class.java)
            .flattenToString()
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val component = splitter.next()
            if (component.equals(expected, ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    private fun isDeviceAdminActive(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isAdminActive(ShieldDeviceAdminReceiver.componentName(context))
    }
}
