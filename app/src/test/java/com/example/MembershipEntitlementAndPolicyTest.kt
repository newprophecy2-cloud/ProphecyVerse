package com.example

import com.example.data.download.DownloadDestination
import com.example.data.download.DownloadDestinationPolicy
import com.example.data.membership.MembershipActivationSource
import com.example.data.membership.MembershipEntitlement
import com.example.data.membership.MembershipStatus
import com.example.data.membership.MembershipTier
import com.example.data.membership.RedeemStorePolicy
import com.example.data.membership.WatchEarnTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test

class MembershipEntitlementAndPolicyTest {

    private val now = 1_765_000_000_000L

    @Test
    fun normalMembershipHasStandardAccessAndInternalStorageOnly() {
        val ent = MembershipEntitlement(
            uid = "u_normal",
            tier = MembershipTier.NORMAL,
            status = MembershipStatus.ACTIVE,
            isAuthoritative = true,
            serverVerifiedAtMs = now
        )
        assertEquals(MembershipTier.NORMAL, ent.effectiveTier(now))
        assertFalse(ent.canUsePremiumBenefits(now))
        assertFalse(ent.canUseGoldenTheme(now))
        assertFalse(ent.canUseNpVipPublicDownload(now))
        assertFalse(ent.canUseNpVipGallery(now))
        assertEquals(
            DownloadDestination.INTERNAL_APP_STORAGE,
            DownloadDestinationPolicy.resolveDestination(ent, now)
        )
    }

    @Test
    fun premiumMembershipUnlocksGoldenThemeAndBonus_notPublicDownloadOrGallery() {
        val ent = MembershipEntitlement(
            uid = "u_prem",
            tier = MembershipTier.PREMIUM,
            status = MembershipStatus.ACTIVE,
            activatedAtMs = now - 86_400_000L,
            expiresAtMs = now + 10L * 86_400_000L,
            activationSource = MembershipActivationSource.REDEEM_STORE,
            isAuthoritative = true,
            serverVerifiedAtMs = now
        )
        assertEquals(MembershipTier.PREMIUM, ent.effectiveTier(now))
        assertTrue(ent.canUsePremiumBenefits(now))
        assertTrue(ent.canUseGoldenTheme(now))
        assertFalse(ent.canUseNpVipPublicDownload(now))
        assertFalse(ent.canUseNpVipGallery(now))
        assertEquals(10, ent.computedRemainingDays(now))
        assertEquals(
            DownloadDestination.INTERNAL_APP_STORAGE,
            DownloadDestinationPolicy.resolveDestination(ent, now)
        )
    }

    @Test
    fun npVipMembershipUnlocksPremiumGoldenThemeGalleryAndPublicDownload() {
        val ent = MembershipEntitlement(
            uid = "u_vip",
            tier = MembershipTier.NP_VIP,
            status = MembershipStatus.ACTIVE,
            activatedAtMs = now - 86_400_000L,
            expiresAtMs = now + 30L * 86_400_000L,
            activationSource = MembershipActivationSource.NP_VIP_GIVEAWAY_CODE,
            isAuthoritative = true,
            serverVerifiedAtMs = now
        )
        assertEquals(MembershipTier.NP_VIP, ent.effectiveTier(now))
        assertTrue(ent.canUsePremiumBenefits(now))
        assertTrue(ent.canUseGoldenTheme(now))
        assertTrue(ent.canUseNpVipPublicDownload(now))
        assertTrue(ent.canUseNpVipGallery(now))
        assertEquals(
            DownloadDestination.PUBLIC_MEDIA_STORAGE,
            DownloadDestinationPolicy.resolveDestination(ent, now)
        )
    }

    @Test
    fun expiredPremiumAndExpiredOrRevokedNpVipImmediatelyLosePrivileges() {
        val expiredPremium = MembershipEntitlement(
            uid = "u1",
            tier = MembershipTier.PREMIUM,
            status = MembershipStatus.ACTIVE,
            expiresAtMs = now - 1L,
            isAuthoritative = true
        )
        assertEquals(MembershipTier.NORMAL, expiredPremium.effectiveTier(now))
        assertEquals(MembershipStatus.EXPIRED, expiredPremium.effectiveStatus(now))
        assertFalse(expiredPremium.canUseGoldenTheme(now))

        val expiredNpVip = MembershipEntitlement(
            uid = "u2",
            tier = MembershipTier.NP_VIP,
            status = MembershipStatus.ACTIVE,
            expiresAtMs = now - 5_000L,
            isAuthoritative = true
        )
        assertEquals(MembershipTier.NORMAL, expiredNpVip.effectiveTier(now))
        assertFalse(expiredNpVip.canUseNpVipPublicDownload(now))
        assertFalse(expiredNpVip.canUseNpVipGallery(now))
        assertEquals(
            DownloadDestination.INTERNAL_APP_STORAGE,
            DownloadDestinationPolicy.resolveDestination(expiredNpVip, now)
        )

        val revokedNpVip = MembershipEntitlement(
            uid = "u3",
            tier = MembershipTier.NP_VIP,
            status = MembershipStatus.REVOKED,
            expiresAtMs = now + 90L * 86_400_000L,
            revokedAtMs = now - 1_000L,
            isAuthoritative = true
        )
        assertEquals(MembershipTier.NORMAL, revokedNpVip.effectiveTier(now))
        assertFalse(revokedNpVip.canUseNpVipPublicDownload(now))
        assertFalse(revokedNpVip.canUseNpVipGallery(now))
        assertEquals(
            DownloadDestination.INTERNAL_APP_STORAGE,
            DownloadDestinationPolicy.resolveDestination(revokedNpVip, now)
        )
    }

    @Test
    fun unverifiedOrCachedEntitlementNeverAuthorizesNpVipOrPremium() {
        val unverified = MembershipEntitlement(
            uid = "u_spoof",
            tier = MembershipTier.NP_VIP,
            status = MembershipStatus.ACTIVE,
            expiresAtMs = now + 90L * 86_400_000L,
            isAuthoritative = false
        )
        assertEquals(MembershipTier.NORMAL, unverified.effectiveTier(now))
        assertEquals(MembershipStatus.UNAVAILABLE, unverified.effectiveStatus(now))
        assertFalse(unverified.canUseNpVipPublicDownload(now))
        assertFalse(unverified.canUseGoldenTheme(now))
        assertEquals(
            DownloadDestination.INTERNAL_APP_STORAGE,
            DownloadDestinationPolicy.resolveDestination(unverified, now)
        )
    }

    @Ignore("FirebaseMembershipConfigRepository removed in Firestore-to-D1 migration")
    @Test
    fun firestoreEntitlementParserHandlesSuspendedExpiredAndValidNpVip() {
        /*
        val suspended = FirebaseMembershipConfigRepository.parseEntitlementFromMap(
            uid = "u1",
            data = mapOf("status" to "suspended", "membership_tier" to "NP_VIP"),
            isAuthoritative = true,
            nowMs = now
        )
        assertEquals(MembershipTier.NORMAL, suspended.effectiveTier(now))
        assertEquals(MembershipStatus.REVOKED, suspended.effectiveStatus(now))

        val validVip = FirebaseMembershipConfigRepository.parseEntitlementFromMap(
            uid = "u2",
            data = mapOf(
                "status" to "active",
                "membership_tier" to "NP_VIP",
                "membership_status" to "ACTIVE",
                "membership_expires_at_ms" to (now + 7L * 86_400_000L),
                "membership_source" to "ADMIN_GRANT"
            ),
            isAuthoritative = true,
            nowMs = now
        )
        assertEquals(MembershipTier.NP_VIP, validVip.effectiveTier(now))
        assertTrue(validVip.canUseNpVipPublicDownload(now))
        */
    }

    @Ignore("FirebaseMembershipConfigRepository removed in Firestore-to-D1 migration")
    @Test
    fun dynamicConfigParserLoadsServerValuesWithoutHardcodingAndExcludesNpVipFromStore() {
        /*
        val config = FirebaseMembershipConfigRepository.parseDynamicConfigFromMaps(
            systemDocs = mapOf(
                "runtime" to mapOf(
                    "config_version" to 12L,
                    "updated_at_ms" to now,
                    "membership_api_base_url" to "https://api.example.com/pv",
                    "device_limits" to mapOf(
                        "restrictions_enabled" to true,
                        "max_devices_normal" to 1,
                        "max_devices_premium" to 3,
                        "max_devices_np_vip" to 5
                    )
                )
            ),
            pointDoc = mapOf(
                "premium_bonus_percent" to 2.0,
                "eligible_bonus_sources" to listOf("DAILY_CLAIM", "WATCH_EARN")
            ),
            dailyDoc = mapOf(
                "enabled" to true,
                "timezone" to "Asia/Dhaka",
                "schedule" to listOf(
                    mapOf("day_index" to 1, "reward_type" to "POINTS_ONLY", "points" to 25L, "label" to "Day 1")
                )
            ),
            watchDoc = mapOf("enabled" to true, "reward_duration_seconds" to 120L, "point_amount" to 15L, "daily_earning_limit" to 300L),
            adDoc = mapOf("enabled" to true, "ad_provider" to "admob", "ad_unit_id" to "ca-app-pub-123", "reward_points" to 40L),
            npVipDoc = mapOf("summary" to "Giveaway exclusive tier"),
            featureDocs = listOf(mapOf("tier" to "PREMIUM", "title" to "Golden Theme", "enabled" to true)),
            fetchedAtMs = now,
            isFromCache = false
        )

        assertEquals(12L, config.configVersion)
        assertEquals("https://api.example.com/pv/", config.membershipApiBaseUrl)
        assertEquals(2.0, config.bonusPercent ?: 0.0, 0.001)
        assertEquals("Asia/Dhaka", config.dailyRewardConfig.timezone)
        assertEquals(1, config.deviceLimitPolicy.maxForTier(MembershipTier.NORMAL))
        assertEquals(3, config.deviceLimitPolicy.maxForTier(MembershipTier.PREMIUM))
        assertEquals(5, config.deviceLimitPolicy.maxForTier(MembershipTier.NP_VIP))
        assertEquals(120L, config.watchEarnConfig.rewardDurationSeconds)
        assertEquals(40L, config.adRewardConfig.rewardPoints)

        val storeItems = FirebaseMembershipConfigRepository.parseStoreItemsFromMaps(
            listOf(
                mapOf("id" to "s1", "name" to "Premium 30D", "category" to "MEMBERSHIP", "reward_type" to "PREMIUM", "pv_coin_price" to 500L),
                mapOf("id" to "s2", "name" to "NP-VIP 30D", "category" to "MEMBERSHIP", "reward_type" to "NP_VIP", "pv_coin_price" to 9999L)
            )
        )
        assertEquals(1, storeItems.size)
        assertEquals("s1", storeItems.first().id)
        assertTrue(storeItems.none { !RedeemStorePolicy.isPurchasableInStore(it) })
        */
    }

    @Test
    fun watchEarnTrackerIgnoresPausedTimeSeeksAndEmitsUniqueEventIds() {
        val tracker = WatchEarnTracker(defaultIntervalSeconds = 60L)
        val t0 = 1_000_000L

        assertNull(tracker.onPlaybackTick("a1", "e1", isPlaying = true, positionMs = 0L, nowMs = t0))
        // 30s real playing
        assertNull(tracker.onPlaybackTick("a1", "e1", isPlaying = true, positionMs = 30_000L, nowMs = t0 + 30_000L))
        // Paused for 120s -> must NOT accrue watch time
        assertNull(tracker.onPlaybackTick("a1", "e1", isPlaying = false, positionMs = 30_000L, nowMs = t0 + 150_000L))
        // Large timeline seek jump (+300s in 5s wall clock) -> ignored
        assertNull(tracker.onPlaybackTick("a1", "e1", isPlaying = true, positionMs = 330_000L, nowMs = t0 + 155_000L))
        // 31s more real continuous play from 330s -> crosses 60s total (30s + 31s)
        val ev1 = tracker.onPlaybackTick("a1", "e1", isPlaying = true, positionMs = 361_000L, nowMs = t0 + 186_000L)
        assertNotNull(ev1)
        assertTrue(ev1!!.qualifyingSeconds >= 60L)

        // Second qualifying window gets a distinct eventId for replay protection
        val ev2 = tracker.onPlaybackTick("a1", "e1", isPlaying = true, positionMs = 422_000L, nowMs = t0 + 247_000L)
        assertNotNull(ev2)
        assertNotEquals(ev1.eventId, ev2!!.eventId)
    }
}
