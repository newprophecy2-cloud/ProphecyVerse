package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Gravity
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import kotlin.math.roundToInt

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
    var loaded by remember(placementId, unityPlacementId) { mutableStateOf(false) }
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
            .padding(vertical = if (loaded) 6.dp else 0.dp),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = Modifier
                .width(320.dp)
                .height(if (loaded) 50.dp else 1.dp),
            factory = { ctx ->
                val density = ctx.resources.displayMetrics.density
                val wPx = (320f * density).roundToInt()
                val hPx = (50f * density).roundToInt()
                val container = FrameLayout(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(wPx, hPx, Gravity.CENTER)
                }
                val banner = globalAdManager.unityAdsManager.createBannerAdView(
                    activity = activity,
                    gameId = gameId,
                    placementId = placementId,
                    unityPlacementId = unityPlacementId,
                    testMode = testMode,
                    onLoaded = {
                        loaded = true
                        container.post {
                            adViewRef?.requestLayout()
                            container.requestLayout()
                        }
                    },
                    onFailed = { failed = true },
                )
                adViewRef = banner
                container.addView(banner, FrameLayout.LayoutParams(wPx, hPx, Gravity.CENTER))
                container
            },
            update = { container ->
                if (loaded) {
                    container.requestLayout()
                }
            },
        )
    }
}

@Composable
fun HeroUnityBannerView(
    unityPlacementId: String,
    modifier: Modifier = Modifier,
    onLoadedState: (Boolean) -> Unit = {},
    onLoadFailed: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return
    val globalAdManager = remember(context) { GlobalAdManager.getInstance(context) }
    val snapshot by globalAdManager.snapshot.collectAsState()

    val gameId = snapshot.config.appId.trim().ifBlank { snapshot.unityAds.gameId.trim() }
    if (!AdConfigurationValidator.isValidAppId(gameId)) {
        LaunchedEffect(Unit) { onLoadFailed() }
        return
    }
    val cleanPlacement = unityPlacementId.trim().ifBlank { snapshot.unityAds.bannerPlacement.trim() }
    if (!AdConfigurationValidator.isValidAdUnitId(cleanPlacement)) {
        LaunchedEffect(Unit) { onLoadFailed() }
        return
    }
    val isTest = snapshot.config.environment.equals("TEST", ignoreCase = true)

    var failed by remember(cleanPlacement) { mutableStateOf(false) }
    var loaded by remember(cleanPlacement) { mutableStateOf(false) }
    var adViewRef by remember(cleanPlacement) { mutableStateOf<BannerView?>(null) }

    DisposableEffect(cleanPlacement) {
        onDispose {
            adViewRef?.destroy()
            adViewRef = null
        }
    }

    if (failed) return

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = Modifier
                .width(320.dp)
                .height(50.dp),
            factory = { ctx ->
                val density = ctx.resources.displayMetrics.density
                val wPx = (320f * density).roundToInt()
                val hPx = (50f * density).roundToInt()
                val container = FrameLayout(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(wPx, hPx, Gravity.CENTER)
                }
                val banner = globalAdManager.unityAdsManager.createBannerAdView(
                    activity = activity,
                    gameId = gameId,
                    placementId = "hero_banner",
                    unityPlacementId = cleanPlacement,
                    testMode = isTest,
                    onLoaded = {
                        loaded = true
                        onLoadedState(true)
                        container.post {
                            adViewRef?.requestLayout()
                            container.requestLayout()
                        }
                    },
                    onFailed = {
                        failed = true
                        onLoadFailed()
                    },
                )
                adViewRef = banner
                container.addView(banner, FrameLayout.LayoutParams(wPx, hPx, Gravity.CENTER))
                container
            },
            update = { container ->
                if (loaded) container.requestLayout()
            },
        )
    }
}
