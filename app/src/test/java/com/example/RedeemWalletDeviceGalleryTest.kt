package com.example

import com.example.data.download.DownloadUiStatus
import com.example.data.membership.DailyRewardType
import com.example.data.membership.DeviceLimitPolicy
import com.example.data.membership.MembershipRedaction
import com.example.data.membership.MembershipTier
import com.example.data.membership.PvTransaction
import com.example.data.membership.PvTransactionSource
import com.example.data.membership.PvTransactionType
import com.example.data.membership.RedeemErrorCode
import com.example.data.membership.RedeemStoreItem
import com.example.data.membership.RedeemStorePolicy
import com.example.data.membership.StoreCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedeemWalletDeviceGalleryTest {

    @Test
    fun redeemErrorCodesAndMaskingNeverExposeRawCode() {
        val codes = listOf(
            "INVALID_CODE", "EXPIRED_CODE", "ALREADY_REDEEMED", "USAGE_LIMIT_REACHED",
            "CODE_DISABLED", "USER_NOT_ELIGIBLE", "MEMBERSHIP_CONFLICT", "NETWORK_ERROR"
        )
        codes.forEach { wire ->
            val mapped = RedeemErrorCode.fromWire(wire)
            assertEquals(wire, mapped.wireValue)
            assertTrue(mapped.defaultMessage.isNotBlank())
        }
        val masked = MembershipRedaction.maskRedeemCode("NPVIP-2026-GIVEAWAY-9988")
        assertEquals("NP***88", masked)
        assertFalse(masked.contains("GIVEAWAY"))
    }

    @Test
    fun redeemStoreExcludesNpVipAndValidatesStockWindowAndPerUserLimit() {
        val now = 1_765_000_000_000L
        val normalItem = RedeemStoreItem(
            id = "prem_30",
            name = "30 Days Premium",
            description = "Unlock 1080p, Golden Theme, 2% Bonus",
            category = StoreCategory.MEMBERSHIP,
            rewardType = "PREMIUM",
            pvCoinPrice = 400L,
            durationDays = 30,
            stockRemaining = 10,
            perUserLimit = 2,
            userRedeemedCount = 1,
            startAtMs = now - 1000L,
            expiresAtMs = now + 86_400_000L,
            status = "ACTIVE"
        )
        val outOfStock = normalItem.copy(id = "oos", stockRemaining = 0)
        val limitReached = normalItem.copy(id = "lim", userRedeemedCount = 2)
        val expiredItem = normalItem.copy(id = "exp", expiresAtMs = now - 1L)
        val forbiddenNpVip = normalItem.copy(id = "vip", name = "NP-VIP Pass", rewardType = "NP_VIP")

        assertTrue(normalItem.isAvailable(now))
        assertFalse(outOfStock.isAvailable(now))
        assertFalse(limitReached.isAvailable(now))
        assertFalse(expiredItem.isAvailable(now))
        assertFalse(forbiddenNpVip.isAvailable(now))
        assertFalse(RedeemStorePolicy.isPurchasableInStore(forbiddenNpVip))

        val filtered = RedeemStorePolicy.filterAllowedStoreItems(listOf(normalItem, forbiddenNpVip))
        assertEquals(listOf(normalItem), filtered)
    }

    @Test
    fun walletTransactionContainsRequiredAuditFieldsAndBonusArithmetic() {
        val tx = PvTransaction(
            txId = "tx_001",
            userId = "uid_1",
            type = PvTransactionType.EARN,
            source = PvTransactionSource.WATCH_EARN,
            baseAmount = 100L,
            bonusAmount = 2L,
            finalAmount = 102L,
            timestampMs = 1_765_000_000_000L,
            status = "COMPLETED",
            referenceId = "watch_sess_1"
        )
        assertEquals(tx.baseAmount + tx.bonusAmount, tx.finalAmount)
        assertEquals("tx_001", tx.txId)
        assertEquals("COMPLETED", tx.status)
        assertEquals(DailyRewardType.BOTH, DailyRewardType.fromWire("BOTH"))
        assertEquals(DailyRewardType.POINTS_ONLY, DailyRewardType.fromWire("POINTS_ONLY"))
        assertEquals(DailyRewardType.PREMIUM_ONLY, DailyRewardType.fromWire("PREMIUM_ONLY"))
        assertEquals(DailyRewardType.NONE, DailyRewardType.fromWire("NONE"))
    }

    @Test
    fun deviceLimitPolicyAndGalleryFilteringAndDownloadLabels() {
        val policy = DeviceLimitPolicy(
            restrictionsEnabled = true,
            maxDevicesNormal = 1,
            maxDevicesPremium = 3,
            maxDevicesNpVip = 6
        )
        assertEquals(1, policy.maxForTier(MembershipTier.NORMAL))
        assertEquals(3, policy.maxForTier(MembershipTier.PREMIUM))
        assertEquals(6, policy.maxForTier(MembershipTier.NP_VIP))

        /* FirebaseMembershipConfigRepository removed in Firestore-to-D1 migration
        val gallery = FirebaseMembershipConfigRepository.parseGalleryItemsFromMaps(
            listOf(
                mapOf("id" to "g1", "title" to "Art 1", "image_url" to "https://cdn.example.com/art1.png", "enabled" to true, "downloadable" to true),
                mapOf("id" to "g2", "title" to "Disabled", "image_url" to "https://cdn.example.com/art2.png", "enabled" to false),
                mapOf("id" to "g3", "title" to "HttpBlocked", "image_url" to "http://insecure.example.com/art3.png", "enabled" to true)
            )
        )
        assertEquals(1, gallery.size)
        assertEquals("g1", gallery.first().id)
        */

        assertEquals("Preparing Download", DownloadUiStatus.labelFor("PENDING_RESOLUTION"))
        assertEquals("Downloading", DownloadUiStatus.labelFor("DOWNLOADING"))
        assertEquals("Download Paused", DownloadUiStatus.labelFor("PAUSED"))
        assertEquals("Download Resuming", DownloadUiStatus.labelFor("RESUMING"))
        assertEquals("Saving to Mobile Storage", DownloadUiStatus.labelFor("SAVING_TO_STORAGE"))
        assertEquals("Download Completed", DownloadUiStatus.labelFor("COMPLETED"))
        assertEquals("Download Failed", DownloadUiStatus.labelFor("FAILED"))
        assertEquals("Video saved to Movies/ProphecyVerse", DownloadUiStatus.PUBLIC_MOVIES_SUCCESS_MESSAGE)
    }
}
