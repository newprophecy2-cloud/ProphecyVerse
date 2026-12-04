package com.example.ui.screens.membership

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.membership.MembershipTier
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.MembershipViewModel

@Composable
fun DeviceManagementScreen(
    viewModel: MembershipViewModel,
    onBack: () -> Unit
) {
    val deviceState by viewModel.deviceState.collectAsStateWithLifecycle()
    val entitlement by viewModel.entitlement.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val isOffline by viewModel.isOffline.collectAsStateWithLifecycle()
    val backendMessage by viewModel.backendStatusMessage.collectAsStateWithLifecycle()
    val actionState by viewModel.actionState.collectAsStateWithLifecycle()

    val currentTier = entitlement.effectiveTier()
    val policy = deviceState.policy
    val tierLimit = policy.maxForTier(currentTier)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark)
            .testTag("device_management_screen")
    ) {
        MembershipTopBar(
            title = "Login & Devices",
            isRefreshing = isRefreshing,
            onBack = onBack,
            onRefresh = { viewModel.refresh(forceConfigRefresh = true) }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ActionBanner(
                    state = actionState,
                    isOffline = isOffline,
                    backendMessage = backendMessage
                )
            }

            // Tier Device Policy Summary (dynamic from backend / Firestore system_config)
            item {
                MembershipCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Devices, contentDescription = null, tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Session Policy", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        TierBadgePill(tier = currentTier)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    MembershipKeyValueRow("Policy Status", if (policy.restrictionsEnabled) "Enforced by Server" else "Unrestricted / Pending Config")
                    MembershipKeyValueRow("Your Tier Limit", tierLimit?.let { "$it device(s)" } ?: "Admin Configured")
                    MembershipKeyValueRow("Active Devices", "${deviceState.activeDevices.size}")
                    MembershipKeyValueRow("Normal Limit", policy.maxDevicesNormal?.toString() ?: "—")
                    MembershipKeyValueRow("Premium Limit", policy.maxDevicesPremium?.toString() ?: "—")
                    MembershipKeyValueRow("NP-VIP Limit", policy.maxDevicesNpVip?.toString() ?: "—")
                }
            }

            item {
                Text(
                    text = "Active Devices (${deviceState.activeDevices.size})",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (isRefreshing && deviceState.activeDevices.isEmpty()) {
                item { LoadingStateBox("Loading active devices...") }
            } else if (deviceState.activeDevices.isEmpty()) {
                item {
                    MembershipCard {
                        Text(
                            text = "No active device sessions reported yet. Sign in to manage connected devices.",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                items(deviceState.activeDevices, key = { it.sessionId }) { session ->
                    MembershipCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(session.deviceName, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    if (session.isCurrentDevice) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = com.example.ui.theme.LocalAppThemePalette.current.brandBright.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.brandBright.copy(alpha = 0.5f))
                                        ) {
                                            Text(
                                                text = "This Device",
                                                color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${session.platform} • Last Active: ${formatTimestamp(session.lastActiveAtMs)}",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            if (!session.isCurrentDevice) {
                                OutlinedButton(
                                    onClick = { viewModel.logoutDevice(session) },
                                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(6.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Log Out", color = ErrorRed, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Login History (${deviceState.loginHistory.size})",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (deviceState.loginHistory.isEmpty()) {
                item {
                    MembershipCard {
                        Text(
                            text = "Server login history will appear once backend session logging is active.",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                items(deviceState.loginHistory, key = { it.id }) { hist ->
                    MembershipCard {
                        MembershipKeyValueRow(hist.deviceName, hist.action)
                        MembershipKeyValueRow("Platform", hist.platform)
                        MembershipKeyValueRow("Status", hist.status)
                        MembershipKeyValueRow("Time", formatTimestamp(hist.timestampMs))
                    }
                }
            }
        }
    }
}
