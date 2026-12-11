package com.pureshield.blocker

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.pureshield.blocker.data.NetworkDnsHelper
import com.pureshield.blocker.ui.ActivityLogScreen
import com.pureshield.blocker.ui.BlocklistsScreen
import com.pureshield.blocker.ui.HomeDashboardScreen
import com.pureshield.blocker.ui.PinPromptDialog
import com.pureshield.blocker.ui.SafeWatchScreen
import com.pureshield.blocker.ui.SettingsSecurityScreen
import com.pureshield.blocker.ui.ShieldViewModel
import com.pureshield.blocker.ui.theme.PureShieldTheme
import com.pureshield.blocker.vpn.ShieldVpnService

class MainActivity : ComponentActivity() {

    private val viewModel: ShieldViewModel by viewModels()

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            ShieldVpnService.start(this)
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        requestVpnStart()
    }

    private val sharedWatchUrl = mutableStateOf<String?>(null)

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractSharedUrl(intent)

        setContent {
            val state by viewModel.uiState.collectAsState()
            val guardStatus by viewModel.guardStatus.collectAsState()
            val isSyncing by viewModel.isSyncing.collectAsState()
            val syncMessage by viewModel.syncMessage.collectAsState()

            PureShieldTheme(darkTheme = state.isDarkTheme) {
                val colors = MaterialTheme.colorScheme

                @Suppress("DEPRECATION")
                SideEffect {
                    window.statusBarColor = colors.background.toArgb()
                    window.navigationBarColor = colors.surface.toArgb()
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !state.isDarkTheme
                        isAppearanceLightNavigationBars = !state.isDarkTheme
                    }
                }

                LaunchedEffect(state.isVpnActive) {
                    viewModel.refreshSystemGuardStatus()
                }

                var selectedTab by remember { mutableIntStateOf(if (sharedWatchUrl.value != null) 1 else 0) }
                var pendingProtectedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
                var showSetupPinDialog by remember { mutableStateOf(false) }

                val pendingExternalUrl = sharedWatchUrl.value
                LaunchedEffect(pendingExternalUrl) {
                    if (!pendingExternalUrl.isNullOrBlank()) {
                        selectedTab = 1
                    }
                }

                fun runWithPinCheck(action: () -> Unit) {
                    if (state.hasPinLock) {
                        pendingProtectedAction = action
                    } else {
                        action()
                    }
                }

                val openPrivateDnsSetup: () -> Unit = {
                    Toast.makeText(
                        this@MainActivity,
                        "Copied '${NetworkDnsHelper.RECOMMENDED_PRIVATE_DNS_HOST}' — paste under Private DNS",
                        Toast.LENGTH_LONG
                    ).show()
                    viewModel.copyAndOpenPrivateDnsSettings()
                }

                Scaffold(
                    containerColor = colors.background,
                    topBar = {
                        TopAppBar(
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Image(
                                        painter = painterResource(id = R.drawable.ic_besafe_logo),
                                        contentDescription = "BeSafe Logo",
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "BeSafe",
                                        fontWeight = FontWeight.Bold,
                                        color = colors.onSurface
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { viewModel.setDarkTheme(!state.isDarkTheme) }
                                ) {
                                    Icon(
                                        imageVector = if (state.isDarkTheme) {
                                            Icons.Rounded.LightMode
                                        } else {
                                            Icons.Rounded.DarkMode
                                        },
                                        contentDescription = if (state.isDarkTheme) {
                                            "Switch to White Theme"
                                        } else {
                                            "Switch to Dark Theme"
                                        },
                                        tint = colors.onSurface
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = colors.surface,
                                titleContentColor = colors.onSurface
                            )
                        )
                    },
                    bottomBar = {
                        NavigationBar(containerColor = colors.surface) {
                            NavigationBarItem(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                icon = { Icon(Icons.Rounded.Shield, contentDescription = null) },
                                label = { Text("Shield") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                icon = { Icon(Icons.Rounded.PlayCircle, contentDescription = null) },
                                label = { Text("Watch") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                                label = { Text("Activity") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 3,
                                onClick = { selectedTab = 3 },
                                icon = {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.FormatListBulleted,
                                        contentDescription = null
                                    )
                                },
                                label = { Text("Lists") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 4,
                                onClick = { selectedTab = 4 },
                                icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                label = { Text("Lock") }
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        when (selectedTab) {
                            0 -> HomeDashboardScreen(
                                state = state,
                                guardStatus = guardStatus,
                                onToggleVpn = {
                                    if (state.isVpnActive) {
                                        runWithPinCheck { ShieldVpnService.stop(this@MainActivity) }
                                    } else {
                                        startProtectionFlow()
                                    }
                                },
                                onSetupPrivateDns = openPrivateDnsSetup,
                                onOpenAlwaysOnVpn = {
                                    startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
                                },
                                onOpenSafeWatch = {
                                    selectedTab = 1
                                },
                                onToggleAdBlock = { enabled ->
                                    if (!enabled) {
                                        runWithPinCheck { viewModel.setAdBlocking(false) }
                                    } else {
                                        viewModel.setAdBlocking(true)
                                    }
                                },
                                onToggleAdultBlock = { enabled ->
                                    if (!enabled) {
                                        runWithPinCheck { viewModel.setAdultBlocking(false) }
                                    } else {
                                        viewModel.setAdultBlocking(true)
                                    }
                                },
                                onToggleAntiBypass = { enabled ->
                                    if (!enabled) {
                                        runWithPinCheck { viewModel.setStrictAntiBypass(false) }
                                    } else {
                                        viewModel.setStrictAntiBypass(true)
                                    }
                                }
                            )

                            1 -> SafeWatchScreen(
                                externalUrl = sharedWatchUrl.value,
                                onConsumeExternalUrl = { sharedWatchUrl.value = null },
                                onEvaluateWebUrl = { url, isMainFrame -> viewModel.evaluateWebUrl(url, isMainFrame) },
                                onEvaluateInput = { text, isUrl -> viewModel.evaluateBrowserInput(text, isUrl) },
                                onRecordBlock = { snippet, reason -> viewModel.recordWebBlock(snippet, reason) }
                            )

                            2 -> ActivityLogScreen(
                                state = state,
                                onQuickBlock = { domain -> viewModel.addBlockedDomain(domain) },
                                onQuickAllow = { domain ->
                                    runWithPinCheck { viewModel.addAllowedDomain(domain) }
                                },
                                onClearStats = {
                                    runWithPinCheck { viewModel.clearStats() }
                                }
                            )

                            3 -> BlocklistsScreen(
                                state = state,
                                isSyncing = isSyncing,
                                syncMessage = syncMessage,
                                onSyncClick = { viewModel.syncBlocklists() },
                                onAddBlocked = { domain -> viewModel.addBlockedDomain(domain) },
                                onRemoveBlocked = { domain ->
                                    runWithPinCheck { viewModel.removeBlockedDomain(domain) }
                                },
                                onAddAllowed = { domain ->
                                    runWithPinCheck { viewModel.addAllowedDomain(domain) }
                                },
                                onRemoveAllowed = { domain -> viewModel.removeAllowedDomain(domain) }
                            )

                            4 -> SettingsSecurityScreen(
                                state = state,
                                onSelectDnsMode = { mode ->
                                    runWithPinCheck { viewModel.setUpstreamDns(mode) }
                                },
                                onSetDarkTheme = { isDark ->
                                    viewModel.setDarkTheme(isDark)
                                },
                                onSetupOrChangePin = {
                                    if (state.hasPinLock) {
                                        pendingProtectedAction = { showSetupPinDialog = true }
                                    } else {
                                        showSetupPinDialog = true
                                    }
                                },
                                onRemovePin = {
                                    runWithPinCheck { viewModel.clearPin() }
                                },
                                onOpenAlwaysOnVpnSettings = {
                                    startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
                                },
                                onSetupPrivateDns = openPrivateDnsSetup
                            )
                        }
                    }

                    pendingProtectedAction?.let { action ->
                        PinPromptDialog(
                            title = "Security PIN Required",
                            subtitle = "Enter your BeSafe PIN to modify protection settings.",
                            confirmLabel = "Unlock",
                            isSetup = false,
                            onDismiss = { pendingProtectedAction = null },
                            onValidate = { enteredPin ->
                                val ok = viewModel.verifyPin(enteredPin)
                                if (ok) {
                                    pendingProtectedAction = null
                                    action()
                                }
                                ok
                            }
                        )
                    }

                    if (showSetupPinDialog) {
                        PinPromptDialog(
                            title = if (state.hasPinLock) "Change Security PIN" else "Set Security PIN",
                            subtitle = "This PIN locks disabling protection, adult filter, and uninstall guard.",
                            confirmLabel = "Save PIN",
                            isSetup = true,
                            onDismiss = { showSetupPinDialog = false },
                            onValidate = { newPin ->
                                viewModel.setPin(newPin)
                                showSetupPinDialog = false
                                true
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedUrl(intent)
    }

    private fun extractSharedUrl(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val urlRegex = Regex("https?://\\S+")
            val extracted = urlRegex.find(sharedText)?.value ?: return
            sharedWatchUrl.value = extracted
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemGuardStatus()
    }

    private fun startProtectionFlow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        requestVpnStart()
    }

    private fun requestVpnStart() {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            ShieldVpnService.start(this)
        }
    }
}
