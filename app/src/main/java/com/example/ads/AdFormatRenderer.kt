package com.example.ads

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView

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
    }

    if (resolved == null) return

    when (resolved.format) {
        AdFormat.BANNER -> BannerAdSlot(
            placementId = resolved.placementId,
            adUnitId = resolved.adUnitId,
            globalAdManager = globalAdManager,
            modifier = modifier,
        )
        AdFormat.NATIVE -> NativeAdSlot(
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
    placementId: String,
    adUnitId: String,
    globalAdManager: GlobalAdManager,
    modifier: Modifier = Modifier,
) {
    var failed by remember(placementId, adUnitId) { mutableStateOf(false) }
    var loaded by remember(placementId, adUnitId) { mutableStateOf(false) }
    if (failed) return

    var adViewRef by remember(placementId, adUnitId) { mutableStateOf<AdView?>(null) }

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
                val provider = globalAdManager.resolveActiveProvider(AdFormat.BANNER)
                val act = globalAdManager.adMobManager.currentActivity()
                if (provider != null && provider.providerId != "admob" && act != null) {
                    provider.createBannerView(
                        activity = act,
                        placementId = placementId,
                        unitId = adUnitId,
                        onLoaded = { loaded = true },
                        onImpression = {},
                        onClicked = {},
                        onFailed = { failed = true },
                    ) ?: android.view.View(ctx)
                } else {
                    globalAdManager.adMobManager.createBannerAdView(
                        context = ctx,
                        placementId = placementId,
                        adUnitId = adUnitId,
                        onLoaded = { loaded = true },
                        onFailed = { failed = true },
                    ).also { adViewRef = it }
                }
            },
        )
    }
}

@Composable
private fun NativeAdSlot(
    placementId: String,
    adUnitId: String,
    globalAdManager: GlobalAdManager,
    modifier: Modifier = Modifier,
) {
    var nativeAd by remember(placementId, adUnitId) { mutableStateOf<NativeAd?>(null) }
    var failed by remember(placementId, adUnitId) { mutableStateOf(false) }

    LaunchedEffect(placementId, adUnitId) {
        failed = false
        globalAdManager.adMobManager.loadNativeAd(
            placementId = placementId,
            adUnitId = adUnitId,
            onLoaded = { loadedAd ->
                nativeAd?.destroy()
                nativeAd = loadedAd
            },
            onFailed = { failed = true },
        )
    }

    DisposableEffect(placementId, adUnitId) {
        onDispose {
            nativeAd?.destroy()
            nativeAd = null
        }
    }

    val currentAd = nativeAd ?: return
    if (failed) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF14171F))
            .border(1.dp, Color(0xFF262B38), RoundedCornerShape(14.dp))
            .padding(10.dp),
    ) {
        Text(
            text = "Sponsored",
            color = Color(0xFF94A3B8),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { ctx -> buildProgrammaticNativeAdView(ctx) },
            update = { adView -> populateNativeAdView(adView, currentAd) },
        )
    }
}

private fun buildProgrammaticNativeAdView(context: Context): NativeAdView {
    val root = NativeAdView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }
    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }
    val icon = ImageView(context).apply {
        id = View.generateViewId()
        val size = (44 * context.resources.displayMetrics.density).toInt()
        layoutParams = LinearLayout.LayoutParams(size, size).apply {
            marginEnd = (10 * context.resources.displayMetrics.density).toInt()
        }
    }
    val textCol = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    val headline = TextView(context).apply {
        id = View.generateViewId()
        setTextColor(android.graphics.Color.WHITE)
        textSize = 14f
        maxLines = 1
    }
    val body = TextView(context).apply {
        id = View.generateViewId()
        setTextColor(android.graphics.Color.parseColor("#94A3B8"))
        textSize = 12f
        maxLines = 2
    }
    textCol.addView(headline)
    textCol.addView(body)

    val cta = Button(context).apply {
        id = View.generateViewId()
        textSize = 11f
        isAllCaps = false
        setTextColor(android.graphics.Color.WHITE)
        setBackgroundColor(android.graphics.Color.parseColor("#3B82F6"))
        val padH = (12 * context.resources.displayMetrics.density).toInt()
        val padV = (4 * context.resources.displayMetrics.density).toInt()
        setPadding(padH, padV, padH, padV)
    }

    row.addView(icon)
    row.addView(textCol)
    row.addView(cta)
    root.addView(row)

    root.iconView = icon
    root.headlineView = headline
    root.bodyView = body
    root.callToActionView = cta
    return root
}

private fun populateNativeAdView(adView: NativeAdView, nativeAd: NativeAd) {
    (adView.headlineView as? TextView)?.text = nativeAd.headline ?: ""
    (adView.bodyView as? TextView)?.text = nativeAd.body ?: nativeAd.advertiser ?: ""
    val ctaView = adView.callToActionView as? Button
    if (nativeAd.callToAction != null) {
        ctaView?.visibility = View.VISIBLE
        ctaView?.text = nativeAd.callToAction
    } else {
        ctaView?.visibility = View.GONE
    }
    val iconView = adView.iconView as? ImageView
    if (nativeAd.icon != null) {
        iconView?.visibility = View.VISIBLE
        iconView?.setImageDrawable(nativeAd.icon?.drawable)
    } else {
        iconView?.visibility = View.GONE
    }
    adView.setNativeAd(nativeAd)
}
