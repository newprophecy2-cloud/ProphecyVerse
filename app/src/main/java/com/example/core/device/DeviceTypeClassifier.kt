package com.example.core.device

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.staticCompositionLocalOf

enum class DeviceFormFactor {
    PHONE,
    TABLET,
    TV
}

object DeviceTypeClassifier {

    fun classify(
        uiModeType: Int,
        hasLeanbackFeature: Boolean,
        hasTelevisionFeature: Boolean,
        smallestScreenWidthDp: Int
    ): DeviceFormFactor {
        if (uiModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            hasLeanbackFeature ||
            hasTelevisionFeature
        ) {
            return DeviceFormFactor.TV
        }
        return if (smallestScreenWidthDp >= 600) {
            DeviceFormFactor.TABLET
        } else {
            DeviceFormFactor.PHONE
        }
    }

    fun classify(context: Context): DeviceFormFactor {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val uiModeType = uiModeManager?.currentModeType
            ?: (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK)
        val pm = context.packageManager
        val hasLeanback = pm?.hasSystemFeature(PackageManager.FEATURE_LEANBACK) == true
        @Suppress("DEPRECATION")
        val hasTvFeature = pm?.hasSystemFeature(PackageManager.FEATURE_TELEVISION) == true
        val smallestSwDp = context.resources.configuration.smallestScreenWidthDp
        return classify(
            uiModeType = uiModeType,
            hasLeanbackFeature = hasLeanback,
            hasTelevisionFeature = hasTvFeature,
            smallestScreenWidthDp = smallestSwDp
        )
    }

    fun isTv(context: Context): Boolean = classify(context) == DeviceFormFactor.TV
}

val LocalIsTvDevice = staticCompositionLocalOf { false }
