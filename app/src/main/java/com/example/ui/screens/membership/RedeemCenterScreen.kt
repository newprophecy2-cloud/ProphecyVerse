package com.example.ui.screens.membership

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.SurfaceHighlight
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.ActionBannerState
import com.example.ui.viewmodels.MembershipViewModel

@Composable
fun RedeemCenterScreen(
    viewModel: MembershipViewModel,
    onBack: () -> Unit
) {
    val history by viewModel.redeemHistory.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val isOffline by viewModel.isOffline.collectAsStateWithLifecycle()
    val backendMessage by viewModel.backendStatusMessage.collectAsStateWithLifecycle()
    val actionState by viewModel.actionState.collectAsStateWithLifecycle()

    var codeInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark)
            .testTag("redeem_center_screen")
    ) {
        MembershipTopBar(
            title = "Redeem Center",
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

            item {
                MembershipCard {
                    Text("Enter Redeem Code", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Supports authorized PV Coins, Premium, Combined, Custom, and Admin NP-VIP Giveaway codes.",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it.uppercase() },
                        label = { Text("Redeem Code") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = SurfaceHighlight,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("redeem_code_input")
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { viewModel.submitRedeemCode(codeInput) },
                        enabled = codeInput.trim().isNotEmpty() && actionState !is ActionBannerState.Loading,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("redeem_submit_button")
                    ) {
                        Text("Redeem Now", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }

            item {
                Text(
                    text = "Redeem History (${history.size})",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (isRefreshing && history.isEmpty()) {
                item { LoadingStateBox("Loading redeem history...") }
            } else if (history.isEmpty()) {
                item {
                    MembershipCard {
                        Text("No code redemptions recorded yet.", color = TextMuted, fontSize = 12.sp)
                    }
                }
            } else {
                items(history, key = { it.id }) { item ->
                    MembershipCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item.codeMasked, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(item.rewardType.displayLabel, color = com.example.ui.theme.LocalAppThemePalette.current.brandBright, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        MembershipKeyValueRow("Reward", item.rewardSummary)
                        MembershipKeyValueRow("Status", item.status)
                        MembershipKeyValueRow("Date", formatTimestamp(item.redeemedAtMs))
                        MembershipKeyValueRow("Reference", item.referenceId)
                    }
                }
            }
        }
    }
}
