package com.example.ads

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unity3d.mediation.banner.LevelPlayBannerAdView

@Composable
fun AdPlacementSlot(
    placementId: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val globalAdManager = remember(context) { GlobalAdManager.getInstance(context) }
    val snapshot by globalAdManager.snapshot.collectAsStateWithLifecycle()

    val resolved = remember(snapshot, placementId) {
        globalAdManager.resolveForPlacement(placementId)
    } ?: return

    val appKey = snapshot.config.appId.trim()
    if (!AdConfigurationValidator.isValidAppId(appKey)) return

    when (resolved.format) {
        AdFormat.BANNER -> BannerAdSlot(
            appKey = appKey,
            placementId = resolved.placementId,
            adUnitId = resolved.adUnitId,
            globalAdManager = globalAdManager,
            modifier = modifier,
        )
        else -> Unit
    }
}

@Composable
private fun BannerAdSlot(
    appKey: String,
    placementId: String,
    adUnitId: String,
    globalAdManager: GlobalAdManager,
    modifier: Modifier = Modifier,
) {
    var failed by remember(placementId, adUnitId) { mutableStateOf(false) }
    var loaded by remember(placementId, adUnitId) { mutableStateOf(false) }
    if (failed) return

    var adViewRef by remember(placementId, adUnitId) { mutableStateOf<LevelPlayBannerAdView?>(null) }

    DisposableEffect(placementId, adUnitId) {
        onDispose {
            adViewRef?.destroy()
            adViewRef = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { ctx ->
                globalAdManager.levelPlayManager.createBannerAdView(
                    context = ctx,
                    appKey = appKey,
                    placementId = placementId,
                    adUnitId = adUnitId,
                    onLoaded = { loaded = true },
                    onFailed = { failed = true },
                ).also { adViewRef = it }
            },
        )
    }
}
