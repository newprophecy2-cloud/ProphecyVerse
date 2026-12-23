package com.example.data.membership

import kotlin.math.ceil

enum class MembershipTier(val wireValue: String, val displayLabel: String) {
    NORMAL("NORMAL", "Normal"),
    PREMIUM("PREMIUM", "Premium"),
    NP_VIP("NP_VIP", "NP-VIP");

    companion object {
        fun fromWire(raw: String?): MembershipTier = when (raw?.trim()?.uppercase()) {
            "NP_VIP", "NPVIP", "NP-VIP" -> NP_VIP
            "PREMIUM", "VIP" -> PREMIUM
            else -> NORMAL
        }
    }
}

enum class MembershipStatus(val wireValue: String, val displayLabel: String) {
    ACTIVE("ACTIVE", "Active"),
    EXPIRED("EXPIRED", "Expired"),
    REVOKED("REVOKED", "Revoked"),
    UNAVAILABLE("UNAVAILABLE", "Unverified"),
    GUEST("GUEST", "Guest");

    companion object {
        fun fromWire(raw: String?): MembershipStatus = when (raw?.trim()?.uppercase()) {
            "ACTIVE" -> ACTIVE
            "EXPIRED" -> EXPIRED
            "REVOKED" -> REVOKED
            "GUEST" -> GUEST
            else -> UNAVAILABLE
        }
    }
}

enum class MembershipActivationSource(val wireValue: String, val displayLabel: String) {
    ADMIN_GRANT("ADMIN_GRANT", "Admin Grant"),
    NP_VIP_GIVEAWAY_CODE("NP_VIP_GIVEAWAY_CODE", "NP-VIP Giveaway Code"),
    REDEEM_CODE("REDEEM_CODE", "Redeem Code"),
    REDEEM_STORE("REDEEM_STORE", "Redeem Store"),
    DAILY_CLAIM("DAILY_CLAIM", "Daily Claim"),
    UNKNOWN("UNKNOWN", "Standard");

    companion object {
        fun fromWire(raw: String?): MembershipActivationSource = when (raw?.trim()?.uppercase()) {
            "ADMIN_GRANT" -> ADMIN_GRANT
            "NP_VIP_GIVEAWAY_CODE" -> NP_VIP_GIVEAWAY_CODE
            "REDEEM_CODE" -> REDEEM_CODE
            "REDEEM_STORE" -> REDEEM_STORE
            "DAILY_CLAIM" -> DAILY_CLAIM
            else -> UNKNOWN
        }
    }
}

/**
 * Backend-authoritative membership entitlement state.
 * Cached or unverified states NEVER unlock Premium/NP-VIP privileges or public downloads.
 */
data class MembershipEntitlement(
    val uid: String = "",
    val tier: MembershipTier = MembershipTier.NORMAL,
    val status: MembershipStatus = MembershipStatus.GUEST,
    val activatedAtMs: Long? = null,
    val expiresAtMs: Long? = null,
    val revokedAtMs: Long? = null,
    val remainingDays: Int? = null,
    val activationSource: MembershipActivationSource = MembershipActivationSource.UNKNOWN,
    val sourceLabel: String = "",
    val serverVerifiedAtMs: Long? = null,
    val isAuthoritative: Boolean = false
) {
    fun isRevoked(): Boolean = status == MembershipStatus.REVOKED || revokedAtMs != null

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (status == MembershipStatus.EXPIRED) return true
        val exp = expiresAtMs ?: return false
        return exp in 1L..nowMs
    }

    fun effectiveStatus(nowMs: Long = System.currentTimeMillis()): MembershipStatus = when {
        status == MembershipStatus.GUEST -> MembershipStatus.GUEST
        !isAuthoritative -> MembershipStatus.UNAVAILABLE
        isRevoked() -> MembershipStatus.REVOKED
        isExpired(nowMs) -> MembershipStatus.EXPIRED
        status == MembershipStatus.ACTIVE -> MembershipStatus.ACTIVE
        else -> MembershipStatus.UNAVAILABLE
    }

    fun effectiveTier(nowMs: Long = System.currentTimeMillis()): MembershipTier {
        if (!isAuthoritative || effectiveStatus(nowMs) != MembershipStatus.ACTIVE) {
            return MembershipTier.NORMAL
        }
        return tier
    }

    fun computedRemainingDays(nowMs: Long = System.currentTimeMillis()): Int {
        if (effectiveTier(nowMs) == MembershipTier.NORMAL) return 0
        val exp = expiresAtMs
        if (exp != null && exp > nowMs) {
            return ceil((exp - nowMs).toDouble() / 86_400_000.0).toInt().coerceAtLeast(1)
        }
        return (remainingDays ?: 0).coerceAtLeast(0)
    }

    fun canUsePremiumBenefits(nowMs: Long = System.currentTimeMillis()): Boolean {
        val eff = effectiveTier(nowMs)
        return eff == MembershipTier.PREMIUM || eff == MembershipTier.NP_VIP
    }

    fun canUseGoldenTheme(nowMs: Long = System.currentTimeMillis()): Boolean =
        canUsePremiumBenefits(nowMs)

    fun canUseNpVipPublicDownload(nowMs: Long = System.currentTimeMillis()): Boolean =
        effectiveTier(nowMs) == MembershipTier.NP_VIP

    fun canUseNpVipGallery(nowMs: Long = System.currentTimeMillis()): Boolean =
        effectiveTier(nowMs) == MembershipTier.NP_VIP
}

data class MembershipHistoryItem(
    val id: String,
    val tier: MembershipTier,
    val action: String,
    val status: String,
    val source: String,
    val sourceLabel: String,
    val startedAtMs: Long?,
    val expiresAtMs: Long?,
    val createdAtMs: Long,
    val actorNote: String? = null
)

data class PvWalletSummary(
    val uid: String = "",
    val currentBalance: Long = 0L,
    val totalEarned: Long = 0L,
    val totalSpent: Long = 0L,
    val availableBalance: Long = 0L,
    val pendingBalance: Long = 0L,
    val bonusPercent: Double? = null,
    val updatedAtMs: Long? = null,
    val isBackendVerified: Boolean = false
)

enum class PvTransactionType(val wireValue: String) {
    EARN("EARN"),
    SPEND("SPEND"),
    BONUS("BONUS"),
    REFUND("REFUND"),
    ADMIN_ADJUSTMENT("ADMIN_ADJUSTMENT");

    companion object {
        fun fromWire(raw: String?): PvTransactionType = when (raw?.trim()?.uppercase()) {
            "SPEND" -> SPEND
            "BONUS" -> BONUS
            "REFUND" -> REFUND
            "ADMIN_ADJUSTMENT" -> ADMIN_ADJUSTMENT
            else -> EARN
        }
    }
}

enum class PvTransactionSource(val wireValue: String, val displayLabel: String) {
    DAILY_CLAIM("DAILY_CLAIM", "Daily Claim"),
    WATCH_EARN("WATCH_EARN", "Watch & Earn"),
    AD_REWARD("AD_REWARD", "Watch Ads & Earn"),
    REDEEM_CODE("REDEEM_CODE", "Redeem Code"),
    REDEEM_STORE("REDEEM_STORE", "Redeem Store"),
    ADMIN_GRANT("ADMIN_GRANT", "Admin Grant"),
    UNKNOWN("UNKNOWN", "System");

    companion object {
        fun fromWire(raw: String?): PvTransactionSource = when (raw?.trim()?.uppercase()) {
            "DAILY_CLAIM" -> DAILY_CLAIM
            "WATCH_EARN" -> WATCH_EARN
            "AD_REWARD" -> AD_REWARD
            "REDEEM_CODE" -> REDEEM_CODE
            "REDEEM_STORE" -> REDEEM_STORE
            "ADMIN_GRANT" -> ADMIN_GRANT
            else -> UNKNOWN
        }
    }
}

data class PvTransaction(
    val txId: String,
    val userId: String,
    val type: PvTransactionType,
    val source: PvTransactionSource,
    val baseAmount: Long,
    val bonusAmount: Long,
    val finalAmount: Long,
    val timestampMs: Long,
    val status: String,
    val referenceId: String,
    val note: String? = null
)

enum class DailyRewardType(val wireValue: String) {
    POINTS_ONLY("POINTS_ONLY"),
    PREMIUM_ONLY("PREMIUM_ONLY"),
    BOTH("BOTH"),
    NONE("NONE");

    companion object {
        fun fromWire(raw: String?): DailyRewardType = when (raw?.trim()?.uppercase()) {
            "POINTS_ONLY" -> POINTS_ONLY
            "PREMIUM_ONLY" -> PREMIUM_ONLY
            "BOTH" -> BOTH
            else -> NONE
        }
    }
}

data class DailyRewardItem(
    val dayIndex: Int,
    val rewardType: DailyRewardType,
    val points: Long? = null,
    val premiumDays: Int? = null,
    val label: String = ""
)

data class DailyClaimHistoryItem(
    val claimId: String,
    val dayIndex: Int,
    val rewardType: DailyRewardType,
    val pointsAwarded: Long,
    val bonusPoints: Long,
    val premiumDaysAwarded: Int,
    val claimedAtMs: Long,
    val status: String
)

data class DailyClaimState(
    val enabled: Boolean = false,
    val timezone: String? = null,
    val canClaimToday: Boolean = false,
    val currentStreak: Int = 0,
    val streakResetPolicy: String = "",
    val todayReward: DailyRewardItem? = null,
    val nextReward: DailyRewardItem? = null,
    val schedule: List<DailyRewardItem> = emptyList(),
    val history: List<DailyClaimHistoryItem> = emptyList(),
    val isBackendConfigured: Boolean = false,
    val serverNowMs: Long = 0L,
    val nextClaimAtMs: Long = 0L,
    val serverClockOffsetMs: Long = 0L
)

data class DailyClaimResult(
    val success: Boolean,
    val code: String?,
    val message: String,
    val pointsAwarded: Long = 0L,
    val bonusPoints: Long = 0L,
    val premiumDaysAwarded: Int = 0,
    val newStreak: Int = 0,
    val txId: String? = null
)

data class WatchEarnConfig(
    val enabled: Boolean = false,
    val rewardDurationSeconds: Long? = null,
    val pointAmount: Long? = null,
    val minimumQualifyingSeconds: Long? = null,
    val dailyEarningLimit: Long? = null,
    val rewardMode: String = "",
    val eligibleTiers: Set<MembershipTier> = emptySet()
)

data class WatchEarnStatus(
    val enabled: Boolean = false,
    val dailyEarnedPoints: Long = 0L,
    val dailyLimitPoints: Long? = null,
    val qualifyingMinutesToday: Int = 0,
    val isBackendConfigured: Boolean = false
)

data class AdRewardConfig(
    val enabled: Boolean = false,
    val adProvider: String = "",
    val adUnitId: String = "",
    val optionalAdUrl: String? = null,
    val rewardPoints: Long? = null,
    val dailyLimit: Int? = null,
    val perUserLimit: Int? = null,
    val cooldownSeconds: Long? = null,
    val startAtMs: Long? = null,
    val expiresAtMs: Long? = null,
    val requiresServerSideVerification: Boolean = true
)

data class AdRewardStatus(
    val enabled: Boolean = false,
    val cooldownRemainingSeconds: Long = 0L,
    val cooldownExpiresAtElapsedMs: Long = 0L,
    val dailyRemainingCount: Int? = null,
    val perUserRemainingCount: Int? = null,
    val isSdkAvailable: Boolean = false,
    val isBackendConfigured: Boolean = false,
    val isTierEligible: Boolean = true,
)

enum class RedeemRewardType(val wireValue: String, val displayLabel: String) {
    POINTS("POINTS", "PV Coins"),
    PREMIUM("PREMIUM", "Premium"),
    BOTH("BOTH", "PV Coins + Premium"),
    NP_VIP("NP_VIP", "NP-VIP"),
    CUSTOM("CUSTOM", "Custom Reward");

    companion object {
        fun fromWire(raw: String?): RedeemRewardType = when (raw?.trim()?.uppercase()) {
            "POINTS", "PV_COINS" -> POINTS
            "PREMIUM" -> PREMIUM
            "BOTH" -> BOTH
            "NP_VIP", "NPVIP", "NP-VIP" -> NP_VIP
            else -> CUSTOM
        }
    }
}

enum class RedeemErrorCode(val wireValue: String, val defaultMessage: String) {
    INVALID_CODE("INVALID_CODE", "Invalid redeem code."),
    EXPIRED_CODE("EXPIRED_CODE", "This redeem code has expired."),
    ALREADY_REDEEMED("ALREADY_REDEEMED", "You have already redeemed this code."),
    USAGE_LIMIT_REACHED("USAGE_LIMIT_REACHED", "This code has reached its maximum usage limit."),
    CODE_DISABLED("CODE_DISABLED", "This redeem code is currently disabled."),
    USER_NOT_ELIGIBLE("USER_NOT_ELIGIBLE", "Your account is not eligible for this code."),
    MEMBERSHIP_CONFLICT("MEMBERSHIP_CONFLICT", "Cannot apply code due to an existing membership conflict."),
    NETWORK_ERROR("NETWORK_ERROR", "Network error while validating code. Please retry."),
    BACKEND_UNAVAILABLE("BACKEND_UNAVAILABLE", "Redeem backend service is not configured yet."),
    UNAUTHORIZED("UNAUTHORIZED", "Please sign in with an account to redeem codes."),
    UNKNOWN("UNKNOWN", "Unable to redeem this code.");

    companion object {
        fun fromWire(raw: String?): RedeemErrorCode = when (raw?.trim()?.uppercase()) {
            "INVALID_CODE" -> INVALID_CODE
            "EXPIRED_CODE" -> EXPIRED_CODE
            "ALREADY_REDEEMED" -> ALREADY_REDEEMED
            "USAGE_LIMIT_REACHED" -> USAGE_LIMIT_REACHED
            "CODE_DISABLED" -> CODE_DISABLED
            "USER_NOT_ELIGIBLE" -> USER_NOT_ELIGIBLE
            "MEMBERSHIP_CONFLICT" -> MEMBERSHIP_CONFLICT
            "NETWORK_ERROR" -> NETWORK_ERROR
            "BACKEND_UNAVAILABLE" -> BACKEND_UNAVAILABLE
            "UNAUTHORIZED" -> UNAUTHORIZED
            else -> UNKNOWN
        }
    }
}

data class RedeemCodeResult(
    val success: Boolean,
    val errorCode: RedeemErrorCode? = null,
    val message: String,
    val codeMasked: String? = null,
    val rewardType: RedeemRewardType? = null,
    val pointsAwarded: Long = 0L,
    val bonusPoints: Long = 0L,
    val premiumDaysAwarded: Int = 0,
    val npVipDaysAwarded: Int = 0,
    val customRewardLabel: String? = null,
    val referenceId: String? = null
)

data class RedeemHistoryItem(
    val id: String,
    val codeMasked: String,
    val rewardType: RedeemRewardType,
    val rewardSummary: String,
    val pointsAwarded: Long,
    val membershipDays: Int,
    val redeemedAtMs: Long,
    val status: String,
    val referenceId: String
)

enum class StoreCategory(val wireValue: String, val displayLabel: String) {
    MEMBERSHIP("MEMBERSHIP", "Membership"),
    PV_COINS("PV_COINS", "PV Coins"),
    THEMES_CUSTOMIZATION("THEMES_CUSTOMIZATION", "Themes & Customization"),
    SPECIAL_ACCESS("SPECIAL_ACCESS", "Special Access"),
    LIMITED_TIME("LIMITED_TIME", "Limited-Time Rewards");

    companion object {
        fun fromWire(raw: String?): StoreCategory = when (raw?.trim()?.uppercase()) {
            "MEMBERSHIP" -> MEMBERSHIP
            "PV_COINS", "POINTS" -> PV_COINS
            "THEMES_CUSTOMIZATION", "THEMES", "CUSTOMIZATION" -> THEMES_CUSTOMIZATION
            "SPECIAL_ACCESS" -> SPECIAL_ACCESS
            "LIMITED_TIME", "LIMITED_TIME_REWARDS" -> LIMITED_TIME
            else -> SPECIAL_ACCESS
        }
    }
}

data class RedeemStoreItem(
    val id: String,
    val name: String,
    val description: String,
    val imageUrl: String? = null,
    val category: StoreCategory,
    val rewardType: String,
    val pvCoinPrice: Long,
    val durationDays: Int? = null,
    val stockRemaining: Int? = null,
    val perUserLimit: Int? = null,
    val userRedeemedCount: Int = 0,
    val startAtMs: Long? = null,
    val expiresAtMs: Long? = null,
    val status: String = "ACTIVE",
    val approvalMode: String = "AUTO"
) {
    fun isAvailable(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!status.equals("ACTIVE", ignoreCase = true) && !status.equals("ENABLED", ignoreCase = true)) {
            return false
        }
        if (stockRemaining != null && stockRemaining <= 0) return false
        if (perUserLimit != null && userRedeemedCount >= perUserLimit) return false
        if (startAtMs != null && nowMs < startAtMs) return false
        if (expiresAtMs != null && expiresAtMs > 0L && nowMs >= expiresAtMs) return false
        return RedeemStorePolicy.isPurchasableInStore(this)
    }
}

/**
 * Non-negotiable policy: NP-VIP can ONLY come from Admin Giveaway Codes or direct Admin Grant.
 * It must NEVER appear as a purchasable item in the Redeem Store.
 */
object RedeemStorePolicy {
    fun isPurchasableInStore(item: RedeemStoreItem): Boolean {
        val normType = item.rewardType.trim().uppercase()
        val normName = item.name.trim().uppercase()
        if (normType == "NP_VIP" || normType == "NPVIP" || normType == "NP-VIP") return false
        if (normName.contains("NP-VIP") || normName.contains("NP_VIP")) return false
        return item.pvCoinPrice >= 0L
    }

    fun filterAllowedStoreItems(items: List<RedeemStoreItem>): List<RedeemStoreItem> =
        items.filter(::isPurchasableInStore)
}

data class RedeemStoreHistoryItem(
    val id: String,
    val itemId: String,
    val itemName: String,
    val pvCoinSpent: Long,
    val rewardSummary: String,
    val status: String,
    val redeemedAtMs: Long,
    val referenceId: String
)

data class DeviceSessionInfo(
    val sessionId: String,
    val installationId: String,
    val deviceName: String,
    val platform: String,
    val appVersion: String? = null,
    val lastActiveAtMs: Long,
    val isCurrentDevice: Boolean,
    val status: String = "ACTIVE"
)

data class LoginHistoryEntry(
    val id: String,
    val deviceName: String,
    val platform: String,
    val timestampMs: Long,
    val action: String,
    val status: String
)

data class DeviceLimitPolicy(
    val restrictionsEnabled: Boolean = false,
    val maxDevicesNormal: Int? = null,
    val maxDevicesPremium: Int? = null,
    val maxDevicesNpVip: Int? = null
) {
    fun maxForTier(tier: MembershipTier): Int? = when (tier) {
        MembershipTier.NORMAL -> maxDevicesNormal
        MembershipTier.PREMIUM -> maxDevicesPremium
        MembershipTier.NP_VIP -> maxDevicesNpVip
    }
}

data class DeviceManagementState(
    val policy: DeviceLimitPolicy = DeviceLimitPolicy(),
    val activeDevices: List<DeviceSessionInfo> = emptyList(),
    val loginHistory: List<LoginHistoryEntry> = emptyList(),
    val isBackendEnforced: Boolean = false
)

data class GalleryItem(
    val id: String,
    val title: String,
    val description: String = "",
    val category: String = "General",
    val imageUrl: String,
    val thumbnailUrl: String? = null,
    val downloadable: Boolean = true,
    val enabled: Boolean = true,
    val requiredTier: MembershipTier = MembershipTier.NP_VIP,
    val createdAtMs: Long = 0L
)

data class GalleryDownloadHistoryItem(
    val id: String,
    val galleryItemId: String,
    val title: String,
    val category: String,
    val localUriOrPath: String,
    val downloadedAtMs: Long
)

data class MembershipFeatureSpec(
    val tier: MembershipTier,
    val title: String,
    val description: String,
    val enabled: Boolean = true
)

data class SaveInPhoneStorageConfig(
    val globalEnabled: Boolean = true,
    val premiumEnabled: Boolean = true,
    val npVipEnabled: Boolean = true
) {
    fun isTierEligible(tier: MembershipTier): Boolean {
        if (!globalEnabled) return false
        return when (tier) {
            MembershipTier.PREMIUM -> premiumEnabled
            MembershipTier.NP_VIP -> npVipEnabled
            MembershipTier.NORMAL -> false
        }
    }
}

data class DynamicMembershipConfig(
    val configVersion: Long = 0L,
    val updatedAtMs: Long = 0L,
    val fetchedAtMs: Long = 0L,
    val isFromCache: Boolean = true,
    val membershipApiBaseUrl: String? = null,
    val enforceHdQualityGate: Boolean = false,
    val bonusPercent: Double? = null,
    val eligibleBonusSources: Set<PvTransactionSource> = emptySet(),
    val featureSpecs: List<MembershipFeatureSpec> = emptyList(),
    val dailyRewardConfig: DailyClaimState = DailyClaimState(),
    val watchEarnConfig: WatchEarnConfig = WatchEarnConfig(),
    val adRewardConfig: AdRewardConfig = AdRewardConfig(),
    val deviceLimitPolicy: DeviceLimitPolicy = DeviceLimitPolicy(),
    val saveInPhoneStorageConfig: SaveInPhoneStorageConfig = SaveInPhoneStorageConfig(),
    val npVipInfoSummary: String = ""
)

sealed interface MembershipOpResult<out T> {
    data class Success<T>(val data: T) : MembershipOpResult<T>
    data class BackendNotConfigured(val message: String) : MembershipOpResult<Nothing>
    data class Unauthorized(val message: String) : MembershipOpResult<Nothing>
    data class Error(
        val code: String?,
        val message: String,
        val retryable: Boolean = false
    ) : MembershipOpResult<Nothing>
    data class Offline(val message: String) : MembershipOpResult<Nothing>
}

object MembershipRedaction {
    fun maskRedeemCode(rawCode: String): String {
        val clean = rawCode.trim()
        if (clean.isEmpty()) return "***"
        if (clean.length <= 4) return "*".repeat(clean.length)
        return "${clean.take(2)}***${clean.takeLast(2)}"
    }
}
