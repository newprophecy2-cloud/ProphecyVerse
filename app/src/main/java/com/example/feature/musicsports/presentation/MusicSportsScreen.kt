package com.example.feature.musicsports.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ads.GlobalAdManager
import com.example.data.membership.MembershipRepository
import com.example.data.membership.MembershipStatus
import com.example.data.membership.MembershipTier
import com.example.ui.theme.LocalAppThemePalette
import kotlinx.coroutines.launch

@Composable
fun MusicSportsScreen(
    vm: MusicSportsViewModel = viewModel(),
    onUpgradeToPremium: () -> Unit = {},
) {
    val palette = LocalAppThemePalette.current
    val context = LocalContext.current
    val membershipRepo = remember { MembershipRepository.getInstance(context) }
    val entitlement by membershipRepo.entitlement.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        membershipRepo.refreshAll(forceConfigRefresh = false)
    }

    val effectiveTier = entitlement.effectiveTier()
    val isExpiredOrRevoked = entitlement.status == MembershipStatus.EXPIRED || entitlement.status == MembershipStatus.REVOKED
    val hasPremiumAccess = !isExpiredOrRevoked && (effectiveTier == MembershipTier.PREMIUM || effectiveTier == MembershipTier.NP_VIP)

    val rootTab by vm.rootTab.collectAsState()
    val config by vm.config.collectAsState()
    val playerState by vm.playbackController.state.collectAsState()
    val nowPlayingOpen by vm.nowPlayingOpen.collectAsState()
    val isSportsVideoPlaying by vm.isSportsVideoPlaying.collectAsState()
    val rewardMsg by vm.musicRewardMessage.collectAsState()

    val scope = rememberCoroutineScope()

    // Enforce Premium-only access for Music & Sports
    if (!hasPremiumAccess) {
        LaunchedEffect(Unit) {
            vm.playbackController.stop()
        }
        PremiumMusicSportsLockScreen(
            isMusicSection = rootTab == MusicSportsRootTab.MUSIC,
            isExpired = isExpiredOrRevoked,
            onSelectTab = { vm.selectRootTab(it) },
            onUpgrade = onUpgradeToPremium,
            onRefreshEntitlement = {
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).let {
                    scope.launch { membershipRepo.refreshAll(forceConfigRefresh = true) }
                }
            }
        )
        return
    }

    val isMusicSection = rootTab == MusicSportsRootTab.MUSIC
    val showBannerAd = remember(config, isMusicSection, nowPlayingOpen, isSportsVideoPlaying) {
        vm.adController.canShowBanner(
            cfg = config.ads,
            isMusicSection = isMusicSection,
            isFullScreenPlayerActive = nowPlayingOpen || isSportsVideoPlaying,
        )
    }

    // Rolling 60-minute window Interstitial trigger (never interrupts active music or live sports video)
    LaunchedEffect(rootTab) {
        val eligible = vm.adController.canShowInterstitial(
            cfg = config.ads,
            isMusicSection = isMusicSection,
            isMusicPlaying = playerState.isPlaying,
            isSportsVideoPlaying = isSportsVideoPlaying,
            isFullScreenPlayerActive = nowPlayingOpen,
        )
        if (eligible) {
            val globalAds = GlobalAdManager.getInstance(context)
            val snap = globalAds.snapshot.value
            val gameId = snap.config.appId.trim().ifBlank { snap.unityAds.gameId.trim() }
            if (gameId.isNotBlank()) {
                val isTest = snap.config.environment.equals("TEST", ignoreCase = true)
                globalAds.unityAdsManager.showPreloadedInterstitialIfReady(
                    gameId = gameId,
                    placementId = "music_sports_browse",
                    unityPlacementId = config.ads.interstitialPlacementId,
                    testMode = isTest,
                    onShown = { vm.adController.recordConfirmedImpression() },
                    onContinue = {},
                )
            }
        }
    }

    if (nowPlayingOpen && playerState.currentTrack != null) {
        MusicNowPlayingScreen(
            vm = vm,
            state = playerState,
            onClose = { vm.setNowPlayingOpen(false) }
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top-level Music & Sports switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf(
                    Triple(MusicSportsRootTab.MUSIC, "Music", Icons.Default.MusicNote),
                    Triple(MusicSportsRootTab.SPORTS, "Sports", Icons.Default.SportsSoccer),
                ).forEach { (tab, title, icon) ->
                    val active = rootTab == tab
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (active) palette.brand else palette.cardBg,
                        border = BorderStroke(0.5.dp, if (active) palette.brandBright else palette.border),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { vm.selectRootTab(tab) }
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, contentDescription = title, tint = if (active) Color.White else Color(0xFFB0B8C4), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = title,
                                color = if (active) Color.White else Color(0xFFB0B8C4),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                IconButton(onClick = { vm.refreshAll() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color(0xFFB0B8C4))
                }
            }

            if (!rewardMsg.isNullOrBlank()) {
                Surface(
                    color = Color(0xFF143D23),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clickable { vm.clearMusicRewardMessage() }
                ) {
                    Text(
                        text = rewardMsg!!,
                        color = Color(0xFF1DB954),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                when (rootTab) {
                    MusicSportsRootTab.MUSIC -> MusicSectionScreen(
                        vm = vm,
                        playerState = playerState,
                        config = config,
                        showBannerAd = showBannerAd,
                    )
                    MusicSportsRootTab.SPORTS -> SportsSectionScreen(
                        vm = vm,
                        config = config,
                        showBannerAd = showBannerAd,
                    )
                }
            }
        }

        // Persistent Mini-Player across Music & Sports
        if (playerState.currentTrack != null) {
            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                MusicMiniPlayer(
                    state = playerState,
                    onOpenNowPlaying = { vm.setNowPlayingOpen(true) },
                    onTogglePlayPause = { vm.playbackController.togglePlayPause() },
                    onNext = { vm.playbackController.next() },
                )
            }
        }
    }
}

@Composable
private fun PremiumMusicSportsLockScreen(
    isMusicSection: Boolean,
    isExpired: Boolean,
    onSelectTab: (MusicSportsRootTab) -> Unit,
    onUpgrade: () -> Unit,
    onRefreshEntitlement: () -> Unit,
) {
    val palette = LocalAppThemePalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1015))
            .statusBarsPadding()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            listOf(
                MusicSportsRootTab.MUSIC to "Music",
                MusicSportsRootTab.SPORTS to "Sports"
            ).forEach { (tab, label) ->
                val active = (tab == MusicSportsRootTab.MUSIC) == isMusicSection
                Surface(
                    color = if (active) palette.brand else palette.cardBg,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).clickable { onSelectTab(tab) }
                ) {
                    Box(modifier = Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(Color(0xFF241B35)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFFFC300), modifier = Modifier.size(36.dp))
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (isMusicSection) "Prophecy Music is Premium Only" else "Prophecy Sports is Premium Only",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (isExpired) {
                "Your Premium subscription has expired. Renew your plan to unlock Music & Sports."
            } else {
                "Upgrade to Premium or NP-VIP to unlock full-length music streaming, live sports match center, and Watch-to-Earn music rewards."
            },
            color = Color(0xFFB0B8C4),
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        Surface(
            color = palette.cardBg,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.5.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    "Full-duration music playback & synced lyrics",
                    "Live Sports Match Center, countdowns & reminders",
                    "Earn PV Coins for active music listening",
                    "All NP-VIP benefits preserved"
                ).forEach { benefit ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF1DB954), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(benefit, color = Color.White, fontSize = 12.5.sp)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = onUpgrade,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFC300), contentColor = Color.Black),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.WorkspacePremium, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(if (isExpired) "Renew Premium" else "Upgrade to Premium", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
        }
        Spacer(modifier = Modifier.height(10.dp))
        TextButton(onClick = onRefreshEntitlement) {
            Text("Already Premium? Refresh Status", color = palette.brandBright, fontSize = 12.5.sp)
        }
    }
}
