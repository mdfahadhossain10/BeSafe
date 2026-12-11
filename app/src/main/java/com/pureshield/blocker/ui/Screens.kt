package com.pureshield.blocker.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pureshield.blocker.R
import com.pureshield.blocker.data.BlockReason
import com.pureshield.blocker.data.NetworkDnsHelper
import com.pureshield.blocker.data.QueryLogEntry
import com.pureshield.blocker.data.ShieldUiState
import com.pureshield.blocker.data.UpstreamDnsMode
import com.pureshield.blocker.ui.theme.BorderDark
import com.pureshield.blocker.ui.theme.DangerRed
import com.pureshield.blocker.ui.theme.EmeraldPrimary
import com.pureshield.blocker.ui.theme.SkyAccent
import com.pureshield.blocker.ui.theme.SurfaceDark
import com.pureshield.blocker.ui.theme.SurfaceElevated
import com.pureshield.blocker.ui.theme.TextPrimary
import com.pureshield.blocker.ui.theme.TextSecondary
import com.pureshield.blocker.ui.theme.WarnAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeDashboardScreen(
    state: ShieldUiState,
    guardStatus: SystemGuardStatus,
    onToggleVpn: () -> Unit,
    onSetupPrivateDns: () -> Unit,
    onToggleAdBlock: (Boolean) -> Unit,
    onToggleAdultBlock: (Boolean) -> Unit,
    onToggleAntiBypass: (Boolean) -> Unit,
    onToggleAccessibilityGuard: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onToggleDeviceAdmin: () -> Unit
) {
    val netInfo = guardStatus.networkInfo
    val hasAlwaysOnNonVpnProtection = netInfo.isFamilyPrivateDnsConfigured ||
        (guardStatus.accessibilityEnabled && state.accessibilityGuardEnabled)
    val isAnyProtectionActive = state.isVpnActive || hasAlwaysOnNonVpnProtection

    val statusColor by animateColorAsState(
        targetValue = when {
            state.isVpnActive -> EmeraldPrimary
            hasAlwaysOnNonVpnProtection -> SkyAccent
            else -> DangerRed
        },
        label = "statusColor"
    )

    val statusTitle = when {
        state.isVpnActive && hasAlwaysOnNonVpnProtection -> "Full 3-Layer Shield Active"
        state.isVpnActive -> "Local VPN Shield Active"
        netInfo.isFamilyPrivateDnsConfigured && guardStatus.accessibilityEnabled ->
            "Protected (VPN-Free Always-On)"
        netInfo.isFamilyPrivateDnsConfigured -> "Private DNS Shield Active (VPN Off)"
        guardStatus.accessibilityEnabled && state.accessibilityGuardEnabled ->
            "Browser Guard Active (VPN Off)"
        else -> "Protection Inactive"
    }

    val statusSubtitle = when {
        netInfo.isExternalVpnActive ->
            "Another VPN is running — Private DNS & Browser Guard stay active"
        isAnyProtectionActive ->
            "Blocking ads & sexual content across your phone (works with VPN ON or OFF)"
        else ->
            "Enable Private DNS, Browser Guard, or Local VPN below"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.18f))
                            .clickable { onToggleVpn() }
                            .padding(6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_besafe_logo),
                            contentDescription = "Toggle Protection",
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = statusTitle,
                        color = TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = statusSubtitle,
                        color = TextSecondary,
                        fontSize = 13.sp
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = onToggleVpn,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isVpnActive) SurfaceElevated else EmeraldPrimary,
                            contentColor = if (state.isVpnActive) TextPrimary else Color(0xFF04130D)
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (state.isVpnActive) "Stop Local VPN Layer" else "Enable Local VPN Filter",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatTile(
                    title = "Ads Blocked",
                    value = state.adsBlockedCount.toString(),
                    accent = SkyAccent,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    title = "Sexual Blocked",
                    value = state.adultBlockedCount.toString(),
                    accent = DangerRed,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    title = "Total DNS",
                    value = state.totalQueriesCount.toString(),
                    accent = EmeraldPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            SectionTitle("Always-On Protection (Works Even When VPN Is OFF)")
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderDark),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            tint = if (netInfo.isFamilyPrivateDnsConfigured) EmeraldPrimary else WarnAmber,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "OS Private DNS (VPN-Free Mode)",
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = when {
                                    netInfo.isFamilyPrivateDnsConfigured ->
                                        "Active (${netInfo.privateDnsHost}) — blocks ads & sexual sites 24/7 with VPN ON or OFF"
                                    netInfo.isPrivateDnsActive ->
                                        "Current DNS: ${netInfo.privateDnsHost ?: "Auto"}. Set ${NetworkDnsHelper.RECOMMENDED_PRIVATE_DNS_HOST} for VPN-free blocking"
                                    else ->
                                        "Tap Setup to copy ${NetworkDnsHelper.RECOMMENDED_PRIVATE_DNS_HOST} & paste in Android Private DNS"
                                },
                                color = if (netInfo.isFamilyPrivateDnsConfigured) EmeraldPrimary else WarnAmber,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Button(
                        onClick = onSetupPrivateDns,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (netInfo.isFamilyPrivateDnsConfigured) SurfaceElevated else SkyAccent,
                            contentColor = if (netInfo.isFamilyPrivateDnsConfigured) TextPrimary else Color(0xFF04131D)
                        )
                    ) {
                        Text(
                            text = if (netInfo.isFamilyPrivateDnsConfigured) {
                                "Private DNS Active (Open Settings)"
                            } else {
                                "Copy '${NetworkDnsHelper.RECOMMENDED_PRIVATE_DNS_HOST}' & Open Settings"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    HorizontalDivider(color = SurfaceElevated)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            tint = if (guardStatus.accessibilityEnabled) EmeraldPrimary else WarnAmber,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Browser Search & Anti-Tamper Guard",
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = if (guardStatus.accessibilityEnabled) {
                                    "Active 24/7 (works with VPN ON or OFF)"
                                } else {
                                    "Enable in Accessibility Settings to block explicit searches & popups even with VPN off"
                                },
                                color = if (guardStatus.accessibilityEnabled) EmeraldPrimary else WarnAmber,
                                fontSize = 12.sp
                            )
                        }
                        if (guardStatus.accessibilityEnabled) {
                            Switch(
                                checked = state.accessibilityGuardEnabled,
                                onCheckedChange = onToggleAccessibilityGuard
                            )
                        } else {
                            OutlinedButton(onClick = onOpenAccessibilitySettings) {
                                Text("Enable", fontSize = 12.sp)
                            }
                        }
                    }

                    HorizontalDivider(color = SurfaceElevated)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AdminPanelSettings,
                            tint = if (guardStatus.deviceAdminEnabled) EmeraldPrimary else TextSecondary,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Uninstall Protection (Device Admin)",
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = if (guardStatus.deviceAdminEnabled) {
                                    "Active — app cannot be uninstalled casually"
                                } else {
                                    "Prevent accidental or unauthorized removal"
                                },
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        OutlinedButton(onClick = onToggleDeviceAdmin) {
                            Text(if (guardStatus.deviceAdminEnabled) "Disable" else "Enable", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            SectionTitle("Core Filtering Engines")
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderDark),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    ToggleRow(
                        icon = Icons.Rounded.Block,
                        iconTint = SkyAccent,
                        title = "System-Wide Ad Blocker",
                        subtitle = "Blocks banner, video, popup & in-app ad SDKs",
                        checked = state.adBlockingEnabled,
                        onCheckedChange = onToggleAdBlock
                    )
                    HorizontalDivider(color = SurfaceElevated)
                    ToggleRow(
                        icon = Icons.Rounded.VisibilityOff,
                        iconTint = DangerRed,
                        title = "Sexual Content Blocker",
                        subtitle = "Blocks adult sites, keywords & enforces SafeSearch",
                        checked = state.adultBlockingEnabled,
                        onCheckedChange = onToggleAdultBlock
                    )
                    HorizontalDivider(color = SurfaceElevated)
                    ToggleRow(
                        icon = Icons.Rounded.Security,
                        iconTint = EmeraldPrimary,
                        title = "Strict Anti-Bypass (DoH / DoT)",
                        subtitle = "Stops browsers from bypassing DNS via Secure DNS",
                        checked = state.strictAntiBypassEnabled,
                        onCheckedChange = onToggleAntiBypass
                    )
                }
            }
        }
    }
}

@Composable
fun ActivityLogScreen(
    state: ShieldUiState,
    onQuickBlock: (String) -> Unit,
    onQuickAllow: (String) -> Unit,
    onClearStats: () -> Unit
) {
    var filterMode by remember { mutableStateOf("ALL") }

    val filteredLogs = remember(state.recentLogs, filterMode) {
        when (filterMode) {
            "AD" -> state.recentLogs.filter { it.reason == BlockReason.AD || it.reason == BlockReason.BYPASS }
            "ADULT" -> state.recentLogs.filter { it.reason == BlockReason.ADULT || it.reason == BlockReason.UPSTREAM_FAMILY }
            "BLOCKED" -> state.recentLogs.filter { it.isBlocked }
            else -> state.recentLogs
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Live Filter Activity",
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onClearStats) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = "Clear Logs",
                    tint = TextSecondary
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("ALL" to "All", "BLOCKED" to "Blocked", "AD" to "Ads", "ADULT" to "Sexual").forEach { (key, label) ->
                FilterChip(
                    selected = filterMode == key,
                    onClick = { filterMode = key },
                    label = { Text(label, fontSize = 12.sp) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (filteredLogs.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (state.isVpnActive) {
                        "No matching queries recorded yet."
                    } else {
                        "Browser Guard blocks appear here even with VPN off; enable Local VPN for full DNS logs."
                    },
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filteredLogs, key = { it.id }) { entry ->
                    LogItemCard(
                        entry = entry,
                        onQuickBlock = onQuickBlock,
                        onQuickAllow = onQuickAllow
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlocklistsScreen(
    state: ShieldUiState,
    isSyncing: Boolean,
    syncMessage: String?,
    onSyncClick: () -> Unit,
    onAddBlocked: (String) -> Unit,
    onRemoveBlocked: (String) -> Unit,
    onAddAllowed: (String) -> Unit,
    onRemoveAllowed: (String) -> Unit
) {
    var domainInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderDark),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "On-Device Filter Database",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Ad domains: ${state.blocklistStats.adDomainsCount}\n" +
                            "Adult domains: ${state.blocklistStats.adultDomainsCount}\n" +
                            "Keyword rules: ${state.blocklistStats.adultKeywordsCount}\n" +
                            "DoH bypass rules: ${state.blocklistStats.bypassDomainsCount}",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onSyncClick,
                        enabled = !isSyncing,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF04130D)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Downloading Lists...")
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sync Extended Online Blocklists")
                        }
                    }
                    if (!syncMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = syncMessage, color = EmeraldPrimary, fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderDark),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Custom Domain Rules",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = domainInput,
                        onValueChange = { domainInput = it },
                        label = { Text("Enter domain (e.g. ads.example.com)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                if (domainInput.isNotBlank()) {
                                    onAddBlocked(domainInput)
                                    domainInput = ""
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Block", color = Color.White)
                        }
                        OutlinedButton(
                            onClick = {
                                if (domainInput.isNotBlank()) {
                                    onAddAllowed(domainInput)
                                    domainInput = ""
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Whitelist")
                        }
                    }
                }
            }
        }

        if (state.customBlockedDomains.isNotEmpty()) {
            item {
                SectionTitle("Custom Blocked (${state.customBlockedDomains.size})")
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.customBlockedDomains.sorted().forEach { domain ->
                        AssistChip(
                            onClick = { onRemoveBlocked(domain) },
                            label = { Text(domain, color = DangerRed) },
                            trailingIcon = {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }
            }
        }

        if (state.customAllowedDomains.isNotEmpty()) {
            item {
                SectionTitle("Whitelisted (${state.customAllowedDomains.size})")
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.customAllowedDomains.sorted().forEach { domain ->
                        AssistChip(
                            onClick = { onRemoveAllowed(domain) },
                            label = { Text(domain, color = EmeraldPrimary) },
                            trailingIcon = {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsSecurityScreen(
    state: ShieldUiState,
    onSelectDnsMode: (UpstreamDnsMode) -> Unit,
    onSetupOrChangePin: () -> Unit,
    onRemovePin: () -> Unit,
    onOpenAlwaysOnVpnSettings: () -> Unit,
    onSetupPrivateDns: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderDark),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (state.hasPinLock) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            tint = if (state.hasPinLock) EmeraldPrimary else WarnAmber,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Security PIN Lock",
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = if (state.hasPinLock) {
                                    "PIN required to pause protection or change adult filter"
                                } else {
                                    "No PIN set — anyone can turn off protection"
                                },
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onSetupOrChangePin,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (state.hasPinLock) "Change PIN" else "Set Security PIN")
                        }
                        if (state.hasPinLock) {
                            OutlinedButton(
                                onClick = onRemovePin,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Remove PIN", color = DangerRed)
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderDark),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Public, tint = SkyAccent, contentDescription = null)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "VPN-Free OS Private DNS",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Set Private DNS to '${NetworkDnsHelper.RECOMMENDED_PRIVATE_DNS_HOST}' in Android Settings -> Network & Internet -> Private DNS. This blocks ads & sexual content across your entire phone even when VPN is OFF or another VPN is used.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onSetupPrivateDns,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Copy Hostname & Open Private DNS")
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderDark),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Dns, tint = SkyAccent, contentDescription = null)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Upstream Family-Safe DNS (For VPN Mode)",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Catches millions of extra adult & ad domains and forces SafeSearch on Google, Bing, and YouTube.",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    UpstreamDnsMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectDnsMode(mode) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = state.upstreamDnsMode == mode,
                                onClick = { onSelectDnsMode(mode) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(
                                    text = mode.displayName,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "${mode.primaryIp} • ${mode.description}",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderDark),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.VpnKey, tint = EmeraldPrimary, contentDescription = null)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Always-On VPN (Optional)",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Open Android VPN Settings, tap the gear icon next to BeSafe, and enable 'Always-on VPN' if you want the local VPN filter locked on at all times.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onOpenAlwaysOnVpnSettings,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open Android VPN Settings")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        border = BorderStroke(1.dp, BorderDark),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = value,
                color = accent,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                color = TextSecondary,
                fontSize = 12.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconTint)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(text = subtitle, color = TextSecondary, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LogItemCard(
    entry: QueryLogEntry,
    onQuickBlock: (String) -> Unit,
    onQuickAllow: (String) -> Unit
) {
    val timeText = remember(entry.timestampMs) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.timestampMs))
    }
    val badgeColor = when (entry.reason) {
        BlockReason.NONE -> EmeraldPrimary
        BlockReason.AD, BlockReason.BYPASS, BlockReason.CUSTOM -> SkyAccent
        BlockReason.ADULT, BlockReason.UPSTREAM_FAMILY -> DangerRed
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        border = BorderStroke(1.dp, BorderDark),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.domain,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$timeText • ${entry.reason.label}",
                    color = badgeColor,
                    fontSize = 12.sp
                )
            }
            if (!entry.domain.startsWith("Browser")) {
                if (entry.isBlocked && entry.reason != BlockReason.ADULT) {
                    TextButton(onClick = { onQuickAllow(entry.domain) }) {
                        Text("Allow", fontSize = 12.sp)
                    }
                } else if (!entry.isBlocked) {
                    TextButton(onClick = { onQuickBlock(entry.domain) }) {
                        Text("Block", color = DangerRed, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = TextSecondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold
    )
}
