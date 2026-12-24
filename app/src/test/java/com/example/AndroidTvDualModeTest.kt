package com.example

import android.content.res.Configuration
import com.example.core.device.DeviceFormFactor
import com.example.core.device.DeviceTypeClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AndroidTvDualModeTest {

    @Test
    fun `DeviceTypeClassifier detects TV via uiMode leanback or television feature`() {
        assertEquals(
            DeviceFormFactor.TV,
            DeviceTypeClassifier.classify(
                uiModeType = Configuration.UI_MODE_TYPE_TELEVISION,
                hasLeanbackFeature = false,
                hasTelevisionFeature = false,
                smallestScreenWidthDp = 540
            )
        )
        assertEquals(
            DeviceFormFactor.TV,
            DeviceTypeClassifier.classify(
                uiModeType = Configuration.UI_MODE_TYPE_NORMAL,
                hasLeanbackFeature = true,
                hasTelevisionFeature = false,
                smallestScreenWidthDp = 540
            )
        )
        assertEquals(
            DeviceFormFactor.TV,
            DeviceTypeClassifier.classify(
                uiModeType = Configuration.UI_MODE_TYPE_NORMAL,
                hasLeanbackFeature = false,
                hasTelevisionFeature = true,
                smallestScreenWidthDp = 540
            )
        )
    }

    @Test
    fun `DeviceTypeClassifier preserves Phone and Tablet classification for mobile devices`() {
        assertEquals(
            DeviceFormFactor.PHONE,
            DeviceTypeClassifier.classify(
                uiModeType = Configuration.UI_MODE_TYPE_NORMAL,
                hasLeanbackFeature = false,
                hasTelevisionFeature = false,
                smallestScreenWidthDp = 390
            )
        )
        assertEquals(
            DeviceFormFactor.TABLET,
            DeviceTypeClassifier.classify(
                uiModeType = Configuration.UI_MODE_TYPE_NORMAL,
                hasLeanbackFeature = false,
                hasTelevisionFeature = false,
                smallestScreenWidthDp = 720
            )
        )
    }

    @Test
    fun `AndroidManifest declares dual-mode Leanback touchscreen optional banner PiP and launcher`() {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        )
        val manifestFile = candidates.firstOrNull { it.exists() }
        if (manifestFile != null) {
            val xml = manifestFile.readText()
            assertTrue(xml.contains("android.hardware.touchscreen"))
            assertTrue(xml.contains("android.software.leanback"))
            assertTrue(xml.contains("android:required=\"false\""))
            assertTrue(xml.contains("android:banner=\"@drawable/tv_banner\""))
            assertTrue(xml.contains("android.intent.category.LEANBACK_LAUNCHER"))
            assertTrue(xml.contains("android.intent.category.LAUNCHER"))
            assertTrue(xml.contains("android:supportsPictureInPicture=\"true\""))
        }
    }
}
