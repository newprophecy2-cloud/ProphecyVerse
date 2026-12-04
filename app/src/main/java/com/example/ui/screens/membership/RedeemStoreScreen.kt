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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.membership.RedeemStoreItem
import com.example.data.membership.RedeemStorePolicy
import com.example.data.membership.StoreCategory
import com.example.ui.theme.AccentGold
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.MembershipViewModel

@Composable
fun RedeemStoreScreen(
    viewModel: MembershipViewModel,
    onBack: () -> Unit
) {
    val wallet by viewModel.wallet.collectAsStateWithLifecycle()
    val rawStoreItems by viewModel.storeItems.collectAsStateWithLifecycle()
    val storeHistory by viewModel.storeHistory.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val isOffline by viewModel.isOffline.collectAsStateWithLifecycle()
    val backendMessage by viewModel.backendStatusMessage.collectAsStateWithLifecycle()
    val actionState by viewModel.actionState.collectAsStateWithLifecycle()

    var selectedCategory by remember { mutableStateOf<StoreCategory?>(null) }
    var confirmItem by remember { mutableStateOf<RedeemStoreItem?>(null) }

    val safeItems = remember(rawStoreItems, selectedCategory) {
        val allowed = RedeemStorePolicy.filterAllowedStoreItems(rawStoreItems)
        if (selectedCategory == null) allowed else allowed.filter { it.category == selectedCategory }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark)
            .testTag("redeem_store_screen")
    ) {
        MembershipTopBar(
            title = "Redeem Store",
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

            // Wallet balance pill
            item {
                MembershipCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.MonetizationOn, contentDescription = null, tint = AccentGold, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Available Balance", color = TextSecondary, fontSize = 12.sp)
                        }
                        Text("${wallet.availableBalance} PV", color = AccentGold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Categories
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("All") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                    items(StoreCategory.entries) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.displayLabel) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }

            // Items
            if (isRefreshing && safeItems.isEmpty()) {
                item { LoadingStateBox("Loading store catalog...") }
            } else if (safeItems.isEmpty()) {
                item {
                    MembershipCard {
                        Text(
                            text = "No rewards available in this category yet. Store items load dynamically from the admin backend / Firestore `redeem_store`.",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                items(safeItems, key = { it.id }) { item ->
                    val available = item.isAvailable()
                    val canAfford = wallet.availableBalance >= item.pvCoinPrice && wallet.isBackendVerified
                    MembershipCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!item.imageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = item.imageUrl,
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(SurfaceVariantDark)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(item.description, color = TextSecondary, fontSize = 11.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = AccentGold.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border)
                                    ) {
                                        Text(
                                            text = "${item.pvCoinPrice} PV",
                                            color = AccentGold,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    item.stockRemaining?.let { stock ->
                                        Text("Stock: $stock", color = TextMuted, fontSize = 11.sp)
                                    }
                                    item.durationDays?.let { d ->
                                        Text("${d}d", color = com.example.ui.theme.LocalAppThemePalette.current.brandBright, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { confirmItem = item },
                            enabled = available && canAfford,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = when {
                                    !available -> "Unavailable"
                                    !wallet.isBackendVerified -> "Backend Verification Required"
                                    !canAfford -> "Insufficient PV Coins (${item.pvCoinPrice} PV)"
                                    else -> "Redeem for ${item.pvCoinPrice} PV"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Store Redemption History
            item {
                Text(
                    text = "Store Redemption History (${storeHistory.size})",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (storeHistory.isEmpty()) {
                item {
                    MembershipCard {
                        Text("No store redemptions yet.", color = TextMuted, fontSize = 12.sp)
                    }
                }
            } else {
                items(storeHistory, key = { it.id }) { hist ->
                    MembershipCard {
                        MembershipKeyValueRow("Reward", hist.itemName)
                        MembershipKeyValueRow("Spent", "${hist.pvCoinSpent} PV")
                        MembershipKeyValueRow("Status", hist.status)
                        MembershipKeyValueRow("Date", formatTimestamp(hist.redeemedAtMs))
                        MembershipKeyValueRow("Reference", hist.referenceId)
                    }
                }
            }
        }
    }

    confirmItem?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmItem = null },
            containerColor = SurfaceDark,
            title = { Text("Confirm Redemption", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Spend ${target.pvCoinPrice} PV Coins to redeem \"${target.name}\"?",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.redeemStoreItem(target)
                        confirmItem = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Confirm", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmItem = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}
