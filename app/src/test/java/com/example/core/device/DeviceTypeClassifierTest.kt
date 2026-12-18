package com.example.core.device

import android.content.res.Configuration
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceTypeClassifierTest {

    @Test
    fun `classifies television uiMode as TV`() {
        val result = DeviceTypeClassifier.classify(
            uiModeType = Configuration.UI_MODE_TYPE_TELEVISION,
            hasLeanbackFeature = false,
            hasTelevisionFeature = false,
            smallestScreenWidthDp = 360
        )
        assertEquals(DeviceFormFactor.TV, result)
    }

    @Test
    fun `classifies leanback system feature as TV`() {
        val result = DeviceTypeClassifier.classify(
            uiModeType = Configuration.UI_MODE_TYPE_NORMAL,
            hasLeanbackFeature = true,
            hasTelevisionFeature = false,
            smallestScreenWidthDp = 540
        )
        assertEquals(DeviceFormFactor.TV, result)
    }

    @Test
    fun `classifies legacy television feature as TV`() {
        val result = DeviceTypeClassifier.classify(
            uiModeType = Configuration.UI_MODE_TYPE_NORMAL,
            hasLeanbackFeature = false,
            hasTelevisionFeature = true,
            smallestScreenWidthDp = 480
        )
        assertEquals(DeviceFormFactor.TV, result)
    }

    @Test
    fun `classifies sw600dp without TV signals as TABLET`() {
        val result = DeviceTypeClassifier.classify(
            uiModeType = Configuration.UI_MODE_TYPE_NORMAL,
            hasLeanbackFeature = false,
            hasTelevisionFeature = false,
            smallestScreenWidthDp = 600
        )
        assertEquals(DeviceFormFactor.TABLET, result)
    }

    @Test
    fun `classifies normal phone screen as PHONE`() {
        val result = DeviceTypeClassifier.classify(
            uiModeType = Configuration.UI_MODE_TYPE_NORMAL,
            hasLeanbackFeature = false,
            hasTelevisionFeature = false,
            smallestScreenWidthDp = 390
        )
        assertEquals(DeviceFormFactor.PHONE, result)
    }
}
