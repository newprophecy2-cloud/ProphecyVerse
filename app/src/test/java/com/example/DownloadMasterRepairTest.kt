package com.example

import com.example.data.download.DownloadUiStatus
import com.example.data.repository.DownloadFailureKind
import com.example.data.repository.UserFacingErrorMapper
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the download master repair: mid-transfer source expiry must
 * be classified as refreshable (never "No playable source"), and the new active
 * states must have correct labels.
 */
class DownloadMasterRepairTest {

    @Test
    fun httpExpiryCodes_classifyAsSourceExpired() {
        for (code in listOf(400, 401, 403, 404, 410)) {
            assertEquals(
                "HTTP $code should be SOURCE_EXPIRED",
                DownloadFailureKind.SOURCE_EXPIRED,
                UserFacingErrorMapper.classify(IOException("HTTP $code"))
            )
        }
    }

    @Test
    fun midTransferExpiry_neverSaysNoPlayableSource() {
        val msg = UserFacingErrorMapper.downloadMessage(IOException("HTTP 403"), hasPartialBytes = true)
        assertFalse(msg.contains("No playable source", ignoreCase = true))
        assertTrue(msg.contains("expired", ignoreCase = true))
        assertTrue(msg.contains("Resume", ignoreCase = true))
    }

    @Test
    fun networkInterruption_saysNetworkNotSource() {
        val msg = UserFacingErrorMapper.downloadMessage(
            IOException("unexpected end of stream"), hasPartialBytes = true
        )
        assertFalse(msg.contains("No playable source", ignoreCase = true))
        assertTrue(msg.contains("Network", ignoreCase = true))
    }

    @Test
    fun serverUnavailable_classified() {
        assertEquals(
            DownloadFailureKind.SERVER_UNAVAILABLE,
            UserFacingErrorMapper.classify(IOException("HTTP 503"))
        )
    }

    @Test
    fun newActiveStates_haveLabels() {
        assertEquals("Preparing", DownloadUiStatus.labelFor("PREPARING"))
        assertEquals("Reconnecting", DownloadUiStatus.labelFor("RECONNECTING"))
        assertEquals("Refreshing source", DownloadUiStatus.labelFor("REFRESHING_SOURCE"))
        assertEquals("Finalizing", DownloadUiStatus.labelFor("FINALIZING"))
    }
}
