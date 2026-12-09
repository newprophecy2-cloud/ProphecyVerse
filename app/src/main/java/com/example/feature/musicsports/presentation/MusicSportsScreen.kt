package com.example.feature.musicsports.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ads.GlobalAdManager
import com.example.ui.theme.LocalAppThemePalette

@Composable
fun MusicSportsScreen(
    vm: MusicSportsViewModel = viewModel()
) {
    val palette = LocalAppThemePalette.current
    val context = LocalContext.current
    val rootTab by vm.rootTab.collectAsState()
    val config by vm.config.collectAsState()
    val playerState by vm.playbackController.state.collectAsState()
    val nowPlayingOpen by vm.nowPlayingOpen.collectAsState()
    val isSportsVideoPlaying by vm.isSportsVideoPlaying.collectAsState()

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
                        color = if (active) palette.brand else palette.surfaceCard,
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
                            Icon(icon, contentDescription = title, tint = if (active) Color.White else palette.textSecondary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = title,
                                color = if (active) Color.White else palette.textSecondary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                IconButton(onClick = { vm.refreshAll() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = palette.textSecondary)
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
