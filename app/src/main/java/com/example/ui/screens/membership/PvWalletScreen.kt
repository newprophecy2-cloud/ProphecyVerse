package com.example.ui.screens.membership

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.membership.PvTransaction
import com.example.data.membership.PvTransactionType
import com.example.ui.theme.AccentGold
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.MembershipViewModel

@Composable
fun PvWalletScreen(
    viewModel: MembershipViewModel,
    onBack: () -> Unit
) {
    val wallet by viewModel.wallet.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val dailyState by viewModel.dailyClaimState.collectAsStateWithLifecycle()
    val watchStatus by viewModel.watchEarnStatus.collectAsStateWithLifecycle()
    val adStatus by viewModel.adRewardStatus.collectAsStateWithLifecycle()
    val dynamicConfig by viewModel.dynamicConfig.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val isOffline by viewModel.isOffline.collectAsStateWithLifecycle()
    val backendMessage by viewModel.backendStatusMessage.collectAsStateWithLifecycle()
    val actionState by viewModel.actionState.collectAsStateWithLifecycle()

    val ctx = androidx.compose.ui.platform.LocalContext.current
    val adManager = remember(ctx) { com.example.data.membership.AdRewardManager.getInstance(ctx) }
    val adState by adManager.state.collectAsStateWithLifecycle()
    val watchTracker = remember(ctx) { com.example.data.membership.WatchTimeTracker.getInstance(ctx) }
    val watchMilestones by watchTracker.state.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        watchTracker.refreshMilestones()
    }

    var selectedTx by remember { mutableStateOf<PvTransaction?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark)
            .testTag("pv_wallet_screen")
    ) {
        MembershipTopBar(
            title = "PV Wallet & Rewards",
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

            // Wallet Balances (Server-verified only)
            item {
                MembershipCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.MonetizationOn, contentDescription = null, tint = AccentGold, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Current PV Coin Balance", color = TextSecondary, fontSize = 11.sp)
                            Text(
                                text = "${wallet.currentBalance} PV",
                                color = AccentGold,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (wallet.bonusPercent != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border)
                            ) {
                                Text(
                                    text = "+${wallet.bonusPercent}% Bonus",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    MembershipKeyValueRow("Available Balance", "${wallet.availableBalance} PV")
                    MembershipKeyValueRow("Pending Balance", "${wallet.pendingBalance} PV")
                    MembershipKeyValueRow("Total Earned", "${wallet.totalEarned} PV", valueColor = com.example.ui.theme.LocalAppThemePalette.current.brandBright)
                    MembershipKeyValueRow("Total Spent", "${wallet.totalSpent} PV")
                    MembershipKeyValueRow("Verification", if (wallet.isBackendVerified) "Server Ledger Verified" else "Awaiting Backend")
                }
            }

            // Daily Bonus — 7-Day Reward Calendar & Server-Synced Countdown
            item {
                val palette = com.example.ui.theme.LocalAppThemePalette.current
                val isGolden = com.example.ui.theme.LocalGoldenThemeActive.current
                var nowServerMs by remember(dailyState.serverNowMs, dailyState.serverClockOffsetMs) {
                    mutableStateOf(
                        if (dailyState.serverNowMs > 0L) System.currentTimeMillis() + dailyState.serverClockOffsetMs
                        else System.currentTimeMillis()
                    )
                }
                androidx.compose.runtime.LaunchedEffect(dailyState.nextClaimAtMs, dailyState.canClaimToday) {
                    while (!dailyState.canClaimToday && dailyState.nextClaimAtMs > 0L) {
                        nowServerMs = System.currentTimeMillis() + dailyState.serverClockOffsetMs
                        kotlinx.coroutines.delay(30_000L)
                    }
                }
                val remainingMs = (dailyState.nextClaimAtMs - nowServerMs).coerceAtLeast(0L)
                val remHours = (remainingMs / 3_600_000L)
                val remMins = ((remainingMs % 3_600_000L) / 60_000L)

                MembershipCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.CalendarToday,
                                contentDescription = null,
                                tint = if (isGolden) AccentGold else palette.brandBright,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("7-Day Daily Bonus Calendar", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "Streak: ${dailyState.currentStreak}d",
                            color = if (isGolden) AccentGold else palette.brandBright,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))

                    val schedule = dailyState.schedule
                    if (schedule.isEmpty()) {
                        Text(
                            text = if (!dailyState.isBackendConfigured) "Loading 7-day reward calendar..." else "Daily Bonus schedule is not configured.",
                            color = TextMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        val completedCount = if (dailyState.canClaimToday) {
                            dailyState.currentStreak % schedule.size
                        } else {
                            val mod = dailyState.currentStreak % schedule.size
                            if (dailyState.currentStreak > 0 && mod == 0) schedule.size else mod
                        }
                        val todayIndex = if (dailyState.canClaimToday) completedCount else -1

                        androidx.compose.foundation.lazy.LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        ) {
                            items(schedule.size) { idx ->
                                val dayItem = schedule[idx]
                                val isClaimed = idx < completedCount
                                val isToday = idx == todayIndex
                                val isFinal = idx == schedule.lastIndex
                                val cardBorder = when {
                                    isToday -> AccentGold
                                    isFinal -> AccentGold.copy(alpha = 0.65f)
                                    isClaimed -> palette.brandBright.copy(alpha = 0.55f)
                                    else -> palette.border
                                }
                                val cardBg = when {
                                    isToday -> Color(0xFF2E2308)
                                    isFinal -> Color(0xFF231C09)
                                    isClaimed -> palette.brandDarkBg.copy(alpha = 0.55f)
                                    else -> SurfaceVariantDark
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = cardBg,
                                    border = BorderStroke(if (isToday || isFinal) 1.5.dp else 1.dp, cardBorder),
                                    modifier = Modifier.width(88.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = if (isFinal) "Day ${dayItem.dayIndex} ★" else "Day ${dayItem.dayIndex}",
                                            color = if (isToday || isFinal) AccentGold else TextPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = buildString {
                                                val pts = dayItem.points ?: 0L
                                                if (pts > 0L) append("$pts PV")
                                                val premDays = dayItem.premiumDays ?: 0
                                                if (premDays > 0) {
                                                    if (pts > 0L) append("\n")
                                                    append("+${premDays}d VIP")
                                                }
                                            }.ifBlank { dayItem.label },
                                            color = TextPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = when {
                                                isClaimed -> "✓ Claimed"
                                                isToday -> "Today"
                                                isFinal -> "Final"
                                                else -> "Upcoming"
                                            },
                                            color = when {
                                                isClaimed -> palette.brandBright
                                                isToday -> AccentGold
                                                isFinal -> AccentGold.copy(alpha = 0.85f)
                                                else -> TextMuted
                                            },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val isLoggedInUser = remember(wallet.uid) {
                        val uid = com.example.data.cloudflare.CloudflareApiClient.getUid(ctx) ?: wallet.uid
                        val email = com.example.data.cloudflare.CloudflareApiClient.getEmail(ctx)
                        val isGuest = com.example.data.cloudflare.CloudflareApiClient.isGuest(ctx)
                        uid.isNotBlank() && !isGuest && !email.isNullOrBlank()
                    }

                    if (!isLoggedInUser) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Please sign in to an account to claim Daily Bonus rewards.",
                            color = AccentGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    } else if (!dailyState.canClaimToday && dailyState.nextClaimAtMs > 0L && dailyState.enabled) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Next Claim Available In: ${remHours}h ${remMins}m",
                            color = AccentGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    var showGuestDailyLockDialog by remember { mutableStateOf(false) }
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            if (!isLoggedInUser) {
                                showGuestDailyLockDialog = true
                            } else {
                                viewModel.claimDailyReward()
                            }
                        },
                        enabled = !isLoggedInUser || (dailyState.enabled && dailyState.canClaimToday && dailyState.isBackendConfigured),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!isLoggedInUser) Color(0xFF2B2F36) else if (isGolden) AccentGold else palette.brand
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = when {
                                !isLoggedInUser -> "Locked • Sign In to Claim"
                                !dailyState.isBackendConfigured -> "Daily Claim Backend Pending"
                                !dailyState.enabled -> "Daily Claim Disabled"
                                !dailyState.canClaimToday -> "Already Claimed Today"
                                else -> "Claim Today's Reward"
                            },
                            color = if (!isLoggedInUser) AccentGold else if (isGolden) Color(0xFF1A1200) else Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                    com.example.ui.components.FeatureLockDialog(
                        lockInfo = if (showGuestDailyLockDialog) com.example.ui.components.FeatureLockInfo(
                            title = "Daily Claim Locked",
                            requirementBadge = "Requires: Registered Account",
                            message = "Guest accounts cannot claim Daily Bonus coins. Sign in or create a free account from the Profile tab to unlock Daily Claim!",
                            primaryActionLabel = "Go to Profile",
                            isGoldAccent = false
                        ) else null,
                        onDismiss = { showGuestDailyLockDialog = false },
                        onPrimaryAction = onBack
                    )
                }
            }

            // Watch to Earn — All Package Reward Roadmap (Shared Verified Time)
            item {
                val cfg = dynamicConfig.watchEarnConfig
                val palette = com.example.ui.theme.LocalAppThemePalette.current
                val isGolden = com.example.ui.theme.LocalGoldenThemeActive.current
                val activeSec = maxOf(watchMilestones.watchedSecondsToday, watchStatus.qualifyingMinutesToday.toLong() * 60L)
                val activeMin = activeSec / 60L

                MembershipCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.PlayCircle,
                                contentDescription = null,
                                tint = if (isGolden) AccentGold else palette.brandBright,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Watch to Earn Roadmap", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "${activeMin}m ${activeSec % 60L}s today",
                            color = if (isGolden) AccentGold else palette.brandBright,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    MembershipKeyValueRow("Mode", watchMilestones.mode)
                    MembershipKeyValueRow("Daily Earned / Limit", "${watchStatus.dailyEarnedPoints} / ${watchStatus.dailyLimitPoints ?: cfg.dailyEarningLimit ?: "—"} PV")

                    when {
                        watchMilestones.loading && watchMilestones.rewards.isEmpty() -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            com.example.ui.components.SkeletonWatchPackages(count = 3)
                        }
                        watchMilestones.errorMessage != null && watchMilestones.rewards.isEmpty() -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(watchMilestones.errorMessage ?: "Unable to load packages", color = ErrorRed, fontSize = 12.sp)
                            Spacer(modifier = Modifier.height(6.dp))
                            Button(
                                onClick = { watchTracker.refreshMilestones() },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.brand),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Retry", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        watchMilestones.rewards.isEmpty() -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("No Active Packages", color = TextMuted, fontSize = 12.sp)
                        }
                        else -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            watchMilestones.rewards.forEach { milestone ->
                                val cycleTarget = milestone.cycleTargetSeconds.coerceAtLeast(60L)
                                val cycleWatched = if (milestone.claimed || milestone.unlocked) {
                                    cycleTarget
                                } else {
                                    (activeSec - milestone.cycleStartSeconds).coerceIn(0L, cycleTarget)
                                }
                                val pctFloat = (cycleWatched.toFloat() / cycleTarget.toFloat()).coerceIn(0f, 1f)
                                val pctInt = if (milestone.claimed || milestone.unlocked) 100 else (pctFloat * 100f).toInt().coerceIn(0, 99)
                                val cycleTargetMin = (cycleTarget / 60L).coerceAtLeast(1L)
                                val cappedMin = (cycleWatched / 60L).coerceAtMost(cycleTargetMin)
                                val remMin = (cycleTargetMin - cappedMin).coerceAtLeast(0L)
                                val statusLabel = when (milestone.status) {
                                    "CLAIMED" -> "Claimed"
                                    "EXPIRED" -> "Expired"
                                    "READY_TO_CLAIM" -> "Claim Available"
                                    "IN_PROGRESS" -> "In Progress"
                                    else -> "Upcoming"
                                }
                                val deadlineRemMs = milestone.claimDeadlineMs?.let { dl ->
                                    (dl - (System.currentTimeMillis() + watchMilestones.serverClockOffsetMs)).coerceAtLeast(0L)
                                }
                                val dlHours = (deadlineRemMs ?: 0L) / 3_600_000L
                                val dlMins = ((deadlineRemMs ?: 0L) % 3_600_000L) / 60_000L

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = SurfaceVariantDark,
                                    border = BorderStroke(
                                        1.dp,
                                        when (milestone.status) {
                                            "READY_TO_CLAIM" -> AccentGold
                                            "EXPIRED" -> ErrorRed.copy(alpha = 0.6f)
                                            "CLAIMED" -> palette.brandBright.copy(alpha = 0.5f)
                                            else -> palette.border
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(milestone.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                Text(
                                                    "Reward: +${milestone.rewardPv} PV • $statusLabel",
                                                    color = when (milestone.status) {
                                                        "READY_TO_CLAIM" -> AccentGold
                                                        "EXPIRED" -> ErrorRed
                                                        else -> TextSecondary
                                                    },
                                                    fontSize = 11.sp
                                                )
                                                if (milestone.status == "READY_TO_CLAIM" && deadlineRemMs != null) {
                                                    Text(
                                                        "Claim Deadline: ${dlHours}h ${dlMins}m",
                                                        color = AccentGold,
                                                        fontSize = 10.sp
                                                    )
                                                }
                                            }
                                            Button(
                                                onClick = { watchTracker.claimMilestone(milestone.id) },
                                                enabled = milestone.claimable && !watchMilestones.loading,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = when {
                                                        milestone.claimed -> SurfaceDark
                                                        milestone.expired -> ErrorRed.copy(alpha = 0.25f)
                                                        milestone.claimable -> if (isGolden) AccentGold else palette.brand
                                                        else -> SurfaceDark
                                                    }
                                                ),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = when {
                                                        milestone.claimed -> "Claimed"
                                                        milestone.expired -> "Expired"
                                                        milestone.claimable -> "Claim"
                                                        else -> "$pctInt%"
                                                    },
                                                    fontSize = 11.sp,
                                                    color = if (milestone.claimable && isGolden) Color(0xFF1A1200) else Color.White,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        androidx.compose.material3.LinearProgressIndicator(
                                            progress = { pctFloat },
                                            modifier = Modifier.fillMaxWidth().height(6.dp),
                                            color = if (isGolden || milestone.claimable) AccentGold else palette.brandBright,
                                            trackColor = SurfaceDark
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "$cappedMin/$cycleTargetMin min ($pctInt%)",
                                                color = TextSecondary,
                                                fontSize = 10.sp
                                            )
                                            Text(
                                                text = if (remMin == 0L) "Completed" else "$remMin min left",
                                                color = if (remMin == 0L) palette.brandBright else TextMuted,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    watchMilestones.message?.let { msg ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(msg, color = palette.brandBright, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Watch Ads & Earn Card (Optimized Ad Lifecycle + SSV verification + Live Monotonic Cooldown)
            item {
                val adCfg = dynamicConfig.adRewardConfig
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val globalAdMgr = remember(ctx) { com.example.ads.GlobalAdManager.getInstance(ctx) }
                val adSnap by globalAdMgr.snapshot.collectAsStateWithLifecycle()
                val resolvedEarn = remember(adSnap) { globalAdMgr.resolveForPlacement(com.example.ads.AdPlacementRegistry.ADS_EARN) }

                var liveCooldownSec by remember(adStatus.cooldownExpiresAtElapsedMs, adStatus.cooldownRemainingSeconds) {
                    mutableStateOf(adStatus.cooldownRemainingSeconds)
                }
                androidx.compose.runtime.LaunchedEffect(adStatus.cooldownExpiresAtElapsedMs, adStatus.cooldownRemainingSeconds) {
                    val deadline = adStatus.cooldownExpiresAtElapsedMs
                    if (deadline > 0L) {
                        while (true) {
                            val rem = ((deadline - android.os.SystemClock.elapsedRealtime() + 999L) / 1000L).coerceAtLeast(0L)
                            liveCooldownSec = rem
                            if (rem <= 0L) {
                                viewModel.refresh()
                                break
                            }
                            kotlinx.coroutines.delay(1000L)
                        }
                    } else {
                        liveCooldownSec = adStatus.cooldownRemainingSeconds.coerceAtLeast(0L)
                    }
                }

                val isCooldownActive = liveCooldownSec > 0L
                val isEarnAvailable = adCfg.enabled && adStatus.isBackendConfigured && resolvedEarn != null
                val adBusy = adState is com.example.data.membership.AdLifecycleState.Loading ||
                    adState is com.example.data.membership.AdLifecycleState.Showing ||
                    adState is com.example.data.membership.AdLifecycleState.Verifying

                val statusText = when {
                    !isEarnAvailable -> "Temporarily unavailable"
                    adState is com.example.data.membership.AdLifecycleState.Loading -> "Ad loading..."
                    adState is com.example.data.membership.AdLifecycleState.Showing -> "Ad currently showing"
                    adState is com.example.data.membership.AdLifecycleState.Verifying -> "Reward verification pending..."
                    isCooldownActive -> "Cooldown active (${liveCooldownSec}s)"
                    adState is com.example.data.membership.AdLifecycleState.Success -> "Reward completed"
                    else -> "Available to watch"
                }

                MembershipCard(
                    borderColor = if (isCooldownActive) AccentGold else com.example.ui.theme.LocalAppThemePalette.current.border
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.OndemandVideo, contentDescription = null, tint = AccentGold, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Watch Ads & Earn", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    MembershipKeyValueRow("Status", statusText)
                    MembershipKeyValueRow("Reward", "+${adCfg.rewardPoints} PV Coins")
                    MembershipKeyValueRow(
                        "Cooldown Remaining",
                        if (isCooldownActive) "${liveCooldownSec}s (Active)" else "Ready (0s)"
                    )
                    MembershipKeyValueRow("Daily Remaining", adStatus.dailyRemainingCount?.toString() ?: "—")
                    if (isCooldownActive) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            color = AccentGold.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Cooldown active — next ad available in ${liveCooldownSec}s",
                                color = AccentGold,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { adManager.startRewardedAdFlow() },
                        enabled = !adBusy && !isCooldownActive && isEarnAvailable && !isOffline,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isCooldownActive) Color(0xFF475569) else com.example.ui.theme.LocalAppThemePalette.current.brand
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val btnLabel = when (adState) {
                            is com.example.data.membership.AdLifecycleState.Loading -> "Loading Ad..."
                            is com.example.data.membership.AdLifecycleState.Showing -> "Watching Ad..."
                            is com.example.data.membership.AdLifecycleState.Verifying -> "Verifying Reward..."
                            else -> if (isCooldownActive) "Cooldown (${liveCooldownSec}s)" else if (!isEarnAvailable) "Temporarily Unavailable" else "Watch Ad (+${adCfg.rewardPoints} PV)"
                        }
                        Text(btnLabel, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    when (val st = adState) {
                        is com.example.data.membership.AdLifecycleState.Success -> {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(st.message, color = com.example.ui.theme.LocalAppThemePalette.current.brandBright, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        is com.example.data.membership.AdLifecycleState.Failed -> {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(st.message, color = com.example.ui.theme.ErrorRed, fontSize = 11.sp)
                        }
                        else -> Unit
                    }
                }
            }

            // Transaction History
            item {
                Text(
                    text = "Point Transaction History (${transactions.size})",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (isRefreshing && transactions.isEmpty()) {
                item { LoadingStateBox("Loading wallet ledger...") }
            } else if (transactions.isEmpty()) {
                item {
                    MembershipCard {
                        Text(
                            text = "No PV Coin transactions recorded yet.",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                items(transactions, key = { it.txId }) { tx ->
                    val isCredit = tx.type != PvTransactionType.SPEND
                    MembershipCard(modifier = Modifier.clickable { selectedTx = tx }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tx.source.displayLabel, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${tx.type.wireValue} • ${formatTimestamp(tx.timestampMs)}",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                text = "${if (isCredit) "+" else "-"}${kotlin.math.abs(tx.finalAmount)} PV",
                                color = if (isCredit) com.example.ui.theme.LocalAppThemePalette.current.brandBright else ErrorRed,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    selectedTx?.let { tx ->
        AlertDialog(
            onDismissRequest = { selectedTx = null },
            containerColor = SurfaceDark,
            title = { Text("Transaction Details", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MembershipKeyValueRow("Transaction ID", tx.txId)
                    MembershipKeyValueRow("User ID", tx.userId)
                    MembershipKeyValueRow("Type", tx.type.wireValue)
                    MembershipKeyValueRow("Source", tx.source.displayLabel)
                    MembershipKeyValueRow("Base Amount", "${tx.baseAmount} PV")
                    MembershipKeyValueRow("Bonus Amount", "${tx.bonusAmount} PV")
                    MembershipKeyValueRow("Final Amount", "${tx.finalAmount} PV", valueColor = AccentGold)
                    MembershipKeyValueRow("Timestamp", formatTimestamp(tx.timestampMs))
                    MembershipKeyValueRow("Status", tx.status)
                    MembershipKeyValueRow("Reference ID", tx.referenceId)
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedTx = null }) {
                    Text("Close", color = MaterialTheme.colorScheme.primary)
                }
            }
        )
    }
}
