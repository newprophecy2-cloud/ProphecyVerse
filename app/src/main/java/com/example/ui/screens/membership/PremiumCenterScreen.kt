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
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.download.DownloadDestination
import com.example.data.download.DownloadDestinationPolicy
import com.example.data.membership.MembershipTier
import com.example.ui.theme.AccentGold
import com.example.ui.theme.GoldenAccentBright
import com.example.ui.theme.GoldenBorder
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.MembershipViewModel

@Composable
fun PremiumCenterScreen(
    viewModel: MembershipViewModel,
    onBack: () -> Unit,
    onNavigateToRedeemCenter: () -> Unit,
    onNavigateToNpVipGallery: () -> Unit
) {
    val entitlement by viewModel.entitlement.collectAsStateWithLifecycle()
    val dynamicConfig by viewModel.dynamicConfig.collectAsStateWithLifecycle()
    val history by viewModel.membershipHistory.collectAsStateWithLifecycle()
    val goldenPreferred by viewModel.goldenThemePreferred.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val isOffline by viewModel.isOffline.collectAsStateWithLifecycle()
    val backendMessage by viewModel.backendStatusMessage.collectAsStateWithLifecycle()
    val actionState by viewModel.actionState.collectAsStateWithLifecycle()

    val effTier = entitlement.effectiveTier()
    val effStatus = entitlement.effectiveStatus()
    val downloadDest = DownloadDestinationPolicy.resolveDestination(entitlement)
    val canGolden = entitlement.canUseGoldenTheme()
    val canGallery = entitlement.canUseNpVipGallery()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark)
            .testTag("premium_center_screen")
    ) {
        MembershipTopBar(
            title = "Premium Center",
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

            item(key = "premium_ad_slot") {
                com.example.ads.AdPlacementSlot(com.example.ads.AdPlacementRegistry.PREMIUM)
            }

            // Current Membership Overview
            item {
                MembershipCard(
                    borderColor = if (effTier == MembershipTier.NP_VIP) GoldenBorder else com.example.ui.theme.LocalAppThemePalette.current.border
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Current Membership", color = TextSecondary, fontSize = 11.sp)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = effTier.displayLabel,
                                color = TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        TierBadgePill(tier = effTier)
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    MembershipKeyValueRow(label = "Status", value = effStatus.displayLabel, valueColor = MaterialTheme.colorScheme.primary)
                    MembershipKeyValueRow(label = "Activation Date", value = formatShortDate(entitlement.activatedAtMs))
                    MembershipKeyValueRow(label = "Expiry Date", value = formatShortDate(entitlement.expiresAtMs))
                    MembershipKeyValueRow(
                        label = "Remaining Days",
                        value = if (effTier == MembershipTier.NORMAL) "—" else "${entitlement.computedRemainingDays()}d"
                    )
                    MembershipKeyValueRow(
                        label = "Activation Source",
                        value = entitlement.sourceLabel.ifBlank { entitlement.activationSource.displayLabel }
                    )
                    MembershipKeyValueRow(
                        label = "Download Destination",
                        value = if (downloadDest == DownloadDestination.PUBLIC_MEDIA_STORAGE) {
                            "Movies/ProphecyVerse/ (Mobile Storage)"
                        } else {
                            "App Internal Storage"
                        },
                        valueColor = if (downloadDest == DownloadDestination.PUBLIC_MEDIA_STORAGE) {
                            GoldenAccentBright
                        } else {
                            TextPrimary
                        }
                    )
                }
            }

            // Golden Theme + Quick Actions
            item {
                MembershipCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Golden Theme", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (canGolden) {
                                    "Available for active Premium & NP-VIP accounts"
                                } else {
                                    "Requires active authoritative Premium or NP-VIP membership"
                                },
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = goldenPreferred && canGolden,
                            onCheckedChange = { viewModel.toggleGoldenTheme(it) },
                            enabled = canGolden,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = AccentGold
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onNavigateToRedeemCenter,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ConfirmationNumber, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Redeem Code", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onNavigateToNpVipGallery,
                            enabled = canGallery,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (canGallery) GoldenBorder else com.example.ui.theme.LocalAppThemePalette.current.border),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Default.Collections,
                                contentDescription = null,
                                tint = if (canGallery) GoldenAccentBright else TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "NP-VIP Gallery",
                                color = if (canGallery) GoldenAccentBright else TextMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Dynamic Benefits Section (loaded from backend / Firestore)
            item {
                MembershipCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Star, contentDescription = null, tint = AccentGold, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tier Benefits (Server Config)", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (dynamicConfig.featureSpecs.isEmpty()) {
                        Text(
                            text = "Benefits list is loaded dynamically from Firestore `membership_features` / backend once configured.",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    } else {
                        dynamicConfig.featureSpecs.filter { it.enabled }.forEach { spec ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Verified,
                                    contentDescription = null,
                                    tint = if (spec.tier == MembershipTier.NP_VIP) GoldenAccentBright else com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(spec.title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    if (spec.description.isNotBlank()) {
                                        Text(spec.description, color = TextSecondary, fontSize = 11.sp)
                                    }
                                }
                                TierBadgePill(tier = spec.tier)
                            }
                        }
                    }
                }
            }

            // NP-VIP Exclusive Information
            item {
                MembershipCard(borderColor = GoldenBorder) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, tint = GoldenAccentBright, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("NP-VIP Exclusive Information", color = GoldenAccentBright, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = dynamicConfig.npVipInfoSummary.ifBlank {
                            "NP-VIP is grant-only via official Admin giveaway codes or direct admin grant. It cannot be purchased in the Store or with PV Coins. Authorized NP-VIP downloads save videos directly to public storage (`Movies/ProphecyVerse/`) and unlock the in-app NP-VIP Gallery."
                        },
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }

            // Membership History
            item {
                Text(
                    text = "Membership History",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (isRefreshing && history.isEmpty()) {
                item { LoadingStateBox("Loading membership history...") }
            } else if (history.isEmpty()) {
                item {
                    MembershipCard {
                        Text(
                            text = "No membership history records available yet.",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                items(history, key = { it.id }) { row ->
                    MembershipCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(row.action, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            TierBadgePill(tier = row.tier)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        MembershipKeyValueRow("Source", row.sourceLabel.ifBlank { row.source })
                        MembershipKeyValueRow("Status", row.status)
                        MembershipKeyValueRow("Recorded", formatTimestamp(row.createdAtMs))
                        MembershipKeyValueRow("Expiry", formatShortDate(row.expiresAtMs))
                    }
                }
            }
        }
    }
}
