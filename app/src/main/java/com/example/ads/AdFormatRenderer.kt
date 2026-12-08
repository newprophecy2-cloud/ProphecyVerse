package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import com.unity3d.services.banners.BannerView

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun AdPlacementSlot(
    placementId: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val globalAdManager = remember(context) { GlobalAdManager.getInstance(context) }
    val activity = remember(context) { context.findActivity() }
        ?: globalAdManager.unityAdsManager.currentActivity()
        ?: return
    val snapshot by globalAdManager.snapshot.collectAsStateWithLifecycle()

    val resolved = remember(snapshot, placementId) {
        globalAdManager.resolveForPlacement(placementId)
    } ?: return

    val gameId = snapshot.config.appId.trim().ifBlank { snapshot.unityAds.gameId.trim() }
    if (!AdConfigurationValidator.isValidAppId(gameId)) return
    val isTest = snapshot.config.environment.equals("TEST", ignoreCase = true)

    when (resolved.format) {
        AdFormat.BANNER -> BannerAdSlot(
            activity = activity,
            gameId = gameId,
            placementId = resolved.placementId,
            unityPlacementId = resolved.adUnitId,
            testMode = isTest,
            globalAdManager = globalAdManager,
            modifier = modifier,
        )
        else -> Unit
    }
}

@Suppress("DEPRECATION")
@Composable
private fun BannerAdSlot(
    activity: Activity,
    gameId: String,
    placementId: String,
    unityPlacementId: String,
    testMode: Boolean,
    globalAdManager: GlobalAdManager,
    modifier: Modifier = Modifier,
) {
    var failed by remember(placementId, unityPlacementId) { mutableStateOf(false) }
    if (failed) return

    var adViewRef by remember(placementId, unityPlacementId) { mutableStateOf<BannerView?>(null) }

    DisposableEffect(placementId, unityPlacementId) {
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
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            factory = {
                globalAdManager.unityAdsManager.createBannerAdView(
                    activity = activity,
                    gameId = gameId,
                    placementId = placementId,
                    unityPlacementId = unityPlacementId,
                    testMode = testMode,
                    onLoaded = {},
                    onFailed = { failed = true },
                ).also { adViewRef = it }
            },
        )
    }
}
