package com.example.data.membership

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class MembershipMeResponseDto(
    @Json(name = "uid") val uid: String = "",
    @Json(name = "tier") val tier: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "activated_at_ms") val activatedAtMs: Long? = null,
    @Json(name = "expires_at_ms") val expiresAtMs: Long? = null,
    @Json(name = "revoked_at_ms") val revokedAtMs: Long? = null,
    @Json(name = "remaining_days") val remainingDays: Int? = null,
    @Json(name = "activation_source") val activationSource: String? = null,
    @Json(name = "source_label") val sourceLabel: String? = null,
    @Json(name = "server_verified_at_ms") val serverVerifiedAtMs: Long? = null
)

@JsonClass(generateAdapter = true)
data class MembershipHistoryItemDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "tier") val tier: String? = null,
    @Json(name = "action") val action: String = "",
    @Json(name = "status") val status: String = "",
    @Json(name = "source") val source: String = "",
    @Json(name = "source_label") val sourceLabel: String = "",
    @Json(name = "started_at_ms") val startedAtMs: Long? = null,
    @Json(name = "expires_at_ms") val expiresAtMs: Long? = null,
    @Json(name = "created_at_ms") val createdAtMs: Long = 0L,
    @Json(name = "actor_note") val actorNote: String? = null
)

@JsonClass(generateAdapter = true)
data class MembershipHistoryListDto(
    @Json(name = "items") val items: List<MembershipHistoryItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DownloadAuthorizeRequestDto(
    @Json(name = "episode_id") val episodeId: String,
    @Json(name = "media_type") val mediaType: String? = null,
    @Json(name = "requested_destination") val requestedDestination: String = "AUTO"
)

@JsonClass(generateAdapter = true)
data class DownloadAuthorizeResponseDto(
    @Json(name = "authorized") val authorized: Boolean = false,
    @Json(name = "tier") val tier: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "expires_at_ms") val expiresAtMs: Long? = null,
    @Json(name = "allowed_destination") val allowedDestination: String? = null,
    @Json(name = "reason") val reason: String? = null
)

@JsonClass(generateAdapter = true)
data class WalletSummaryDto(
    @Json(name = "uid") val uid: String = "",
    @Json(name = "current_balance") val currentBalance: Long = 0L,
    @Json(name = "total_earned") val totalEarned: Long = 0L,
    @Json(name = "total_spent") val totalSpent: Long = 0L,
    @Json(name = "available_balance") val availableBalance: Long = 0L,
    @Json(name = "pending_balance") val pendingBalance: Long = 0L,
    @Json(name = "bonus_percent") val bonusPercent: Double? = null,
    @Json(name = "updated_at_ms") val updatedAtMs: Long? = null
)

@JsonClass(generateAdapter = true)
data class WalletTransactionDto(
    @Json(name = "tx_id") val txId: String = "",
    @Json(name = "user_id") val userId: String = "",
    @Json(name = "tx_type") val txType: String = "EARN",
    @Json(name = "source") val source: String = "UNKNOWN",
    @Json(name = "base_amount") val baseAmount: Long = 0L,
    @Json(name = "bonus_amount") val bonusAmount: Long = 0L,
    @Json(name = "final_amount") val finalAmount: Long = 0L,
    @Json(name = "timestamp_ms") val timestampMs: Long = 0L,
    @Json(name = "status") val status: String = "COMPLETED",
    @Json(name = "reference_id") val referenceId: String = "",
    @Json(name = "note") val note: String? = null
)

@JsonClass(generateAdapter = true)
data class WalletTransactionsResponseDto(
    @Json(name = "items") val items: List<WalletTransactionDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DailyRewardItemDto(
    @Json(name = "day_index") val dayIndex: Int = 1,
    @Json(name = "reward_type") val rewardType: String? = null,
    @Json(name = "points") val points: Long? = null,
    @Json(name = "premium_days") val premiumDays: Int? = null,
    @Json(name = "label") val label: String = ""
)

@JsonClass(generateAdapter = true)
data class DailyClaimHistoryItemDto(
    @Json(name = "claim_id") val claimId: String = "",
    @Json(name = "day_index") val dayIndex: Int = 1,
    @Json(name = "reward_type") val rewardType: String? = null,
    @Json(name = "points_awarded") val pointsAwarded: Long = 0L,
    @Json(name = "bonus_points") val bonusPoints: Long = 0L,
    @Json(name = "premium_days_awarded") val premiumDaysAwarded: Int = 0,
    @Json(name = "claimed_at_ms") val claimedAtMs: Long = 0L,
    @Json(name = "status") val status: String = "COMPLETED"
)

@JsonClass(generateAdapter = true)
data class DailyClaimStateDto(
    @Json(name = "enabled") val enabled: Boolean = false,
    @Json(name = "timezone") val timezone: String? = null,
    @Json(name = "can_claim_today") val canClaimToday: Boolean = false,
    @Json(name = "current_streak") val currentStreak: Int = 0,
    @Json(name = "streak_reset_policy") val streakResetPolicy: String = "",
    @Json(name = "today_reward") val todayReward: DailyRewardItemDto? = null,
    @Json(name = "next_reward") val nextReward: DailyRewardItemDto? = null,
    @Json(name = "schedule") val schedule: List<DailyRewardItemDto> = emptyList(),
    @Json(name = "history") val history: List<DailyClaimHistoryItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DailyClaimResultDto(
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "code") val code: String? = null,
    @Json(name = "message") val message: String = "",
    @Json(name = "points_awarded") val pointsAwarded: Long = 0L,
    @Json(name = "bonus_points") val bonusPoints: Long = 0L,
    @Json(name = "premium_days_awarded") val premiumDaysAwarded: Int = 0,
    @Json(name = "new_streak") val newStreak: Int = 0,
    @Json(name = "tx_id") val txId: String? = null
)

@JsonClass(generateAdapter = true)
data class WatchEarnStatusDto(
    @Json(name = "enabled") val enabled: Boolean = false,
    @Json(name = "daily_earned_points") val dailyEarnedPoints: Long = 0L,
    @Json(name = "daily_limit_points") val dailyLimitPoints: Long? = null,
    @Json(name = "qualifying_minutes_today") val qualifyingMinutesToday: Int = 0
)

@JsonClass(generateAdapter = true)
data class WatchEarnHeartbeatRequestDto(
    @Json(name = "event_id") val eventId: String,
    @Json(name = "session_id") val sessionId: String,
    @Json(name = "anime_id") val animeId: String,
    @Json(name = "episode_id") val episodeId: String,
    @Json(name = "qualifying_seconds") val qualifyingSeconds: Long,
    @Json(name = "playback_position_ms") val playbackPositionMs: Long
)

@JsonClass(generateAdapter = true)
data class WatchEarnHeartbeatResponseDto(
    @Json(name = "accepted") val accepted: Boolean = false,
    @Json(name = "points_awarded") val pointsAwarded: Long = 0L,
    @Json(name = "bonus_points") val bonusPoints: Long = 0L,
    @Json(name = "daily_earned") val dailyEarned: Long = 0L,
    @Json(name = "daily_limit") val dailyLimit: Long? = null,
    @Json(name = "message") val message: String = "",
    @Json(name = "tx_id") val txId: String? = null
)

@JsonClass(generateAdapter = true)
data class AdRewardStatusDto(
    @Json(name = "enabled") val enabled: Boolean = false,
    @Json(name = "cooldown_remaining_sec") val cooldownRemainingSec: Long = 0L,
    @Json(name = "daily_remaining") val dailyRemaining: Int? = null,
    @Json(name = "per_user_remaining") val perUserRemaining: Int? = null
)

@JsonClass(generateAdapter = true)
data class AdRewardVerifyRequestDto(
    @Json(name = "ad_session_id") val adSessionId: String,
    @Json(name = "ad_provider") val adProvider: String,
    @Json(name = "ad_unit_id") val adUnitId: String,
    @Json(name = "verification_token") val verificationToken: String
)

@JsonClass(generateAdapter = true)
data class AdRewardVerifyResponseDto(
    @Json(name = "verified") val verified: Boolean = false,
    @Json(name = "points_awarded") val pointsAwarded: Long = 0L,
    @Json(name = "bonus_points") val bonusPoints: Long = 0L,
    @Json(name = "cooldown_remaining_sec") val cooldownRemainingSec: Long = 0L,
    @Json(name = "daily_remaining") val dailyRemaining: Int? = null,
    @Json(name = "message") val message: String = "",
    @Json(name = "tx_id") val txId: String? = null
)

@JsonClass(generateAdapter = true)
data class RedeemCodeRequestDto(
    @Json(name = "code") val code: String
)

@JsonClass(generateAdapter = true)
data class RedeemCodeResponseDto(
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "code") val code: String? = null,
    @Json(name = "message") val message: String = "",
    @Json(name = "code_masked") val codeMasked: String? = null,
    @Json(name = "reward_type") val rewardType: String? = null,
    @Json(name = "points_awarded") val pointsAwarded: Long = 0L,
    @Json(name = "bonus_points") val bonusPoints: Long = 0L,
    @Json(name = "premium_days_awarded") val premiumDaysAwarded: Int = 0,
    @Json(name = "np_vip_days_awarded") val npVipDaysAwarded: Int = 0,
    @Json(name = "custom_reward_label") val customRewardLabel: String? = null,
    @Json(name = "reference_id") val referenceId: String? = null
)

@JsonClass(generateAdapter = true)
data class RedeemHistoryItemDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "code_masked") val codeMasked: String = "",
    @Json(name = "reward_type") val rewardType: String? = null,
    @Json(name = "reward_summary") val rewardSummary: String = "",
    @Json(name = "points_awarded") val pointsAwarded: Long = 0L,
    @Json(name = "membership_days") val membershipDays: Int = 0,
    @Json(name = "redeemed_at_ms") val redeemedAtMs: Long = 0L,
    @Json(name = "status") val status: String = "COMPLETED",
    @Json(name = "reference_id") val referenceId: String = ""
)

@JsonClass(generateAdapter = true)
data class RedeemHistoryListDto(
    @Json(name = "items") val items: List<RedeemHistoryItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class RedeemStoreItemDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "name") val name: String = "",
    @Json(name = "description") val description: String = "",
    @Json(name = "image_url") val imageUrl: String? = null,
    @Json(name = "category") val category: String? = null,
    @Json(name = "reward_type") val rewardType: String = "",
    @Json(name = "pv_coin_price") val pvCoinPrice: Long = 0L,
    @Json(name = "duration_days") val durationDays: Int? = null,
    @Json(name = "stock_remaining") val stockRemaining: Int? = null,
    @Json(name = "per_user_limit") val perUserLimit: Int? = null,
    @Json(name = "user_redeemed_count") val userRedeemedCount: Int = 0,
    @Json(name = "start_at_ms") val startAtMs: Long? = null,
    @Json(name = "expires_at_ms") val expiresAtMs: Long? = null,
    @Json(name = "status") val status: String = "ACTIVE",
    @Json(name = "approval_mode") val approvalMode: String = "AUTO"
)

@JsonClass(generateAdapter = true)
data class RedeemStoreListDto(
    @Json(name = "items") val items: List<RedeemStoreItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class StoreRedeemRequestDto(
    @Json(name = "item_id") val itemId: String
)

@JsonClass(generateAdapter = true)
data class StoreRedeemResponseDto(
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "code") val code: String? = null,
    @Json(name = "message") val message: String = "",
    @Json(name = "pv_coin_spent") val pvCoinSpent: Long = 0L,
    @Json(name = "reward_summary") val rewardSummary: String = "",
    @Json(name = "reference_id") val referenceId: String? = null
)

@JsonClass(generateAdapter = true)
data class StoreRedeemHistoryItemDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "item_id") val itemId: String = "",
    @Json(name = "item_name") val itemName: String = "",
    @Json(name = "pv_coin_spent") val pvCoinSpent: Long = 0L,
    @Json(name = "reward_summary") val rewardSummary: String = "",
    @Json(name = "status") val status: String = "",
    @Json(name = "redeemed_at_ms") val redeemedAtMs: Long = 0L,
    @Json(name = "reference_id") val referenceId: String = ""
)

@JsonClass(generateAdapter = true)
data class StoreRedeemHistoryListDto(
    @Json(name = "items") val items: List<StoreRedeemHistoryItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DeviceSessionDto(
    @Json(name = "session_id") val sessionId: String = "",
    @Json(name = "installation_id") val installationId: String = "",
    @Json(name = "device_name") val deviceName: String = "",
    @Json(name = "platform") val platform: String = "Android",
    @Json(name = "app_version") val appVersion: String? = null,
    @Json(name = "last_active_at_ms") val lastActiveAtMs: Long = 0L,
    @Json(name = "is_current_device") val isCurrentDevice: Boolean = false,
    @Json(name = "status") val status: String = "ACTIVE"
)

@JsonClass(generateAdapter = true)
data class LoginHistoryEntryDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "device_name") val deviceName: String = "",
    @Json(name = "platform") val platform: String = "Android",
    @Json(name = "timestamp_ms") val timestampMs: Long = 0L,
    @Json(name = "action") val action: String = "",
    @Json(name = "status") val status: String = ""
)

@JsonClass(generateAdapter = true)
data class DeviceSessionsResponseDto(
    @Json(name = "restrictions_enabled") val restrictionsEnabled: Boolean = false,
    @Json(name = "max_devices_normal") val maxDevicesNormal: Int? = null,
    @Json(name = "max_devices_premium") val maxDevicesPremium: Int? = null,
    @Json(name = "max_devices_np_vip") val maxDevicesNpVip: Int? = null,
    @Json(name = "active_devices") val activeDevices: List<DeviceSessionDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class LoginHistoryResponseDto(
    @Json(name = "items") val items: List<LoginHistoryEntryDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SessionRegisterRequestDto(
    @Json(name = "installation_id") val installationId: String,
    @Json(name = "device_name") val deviceName: String,
    @Json(name = "platform") val platform: String,
    @Json(name = "app_version") val appVersion: String
)

@JsonClass(generateAdapter = true)
data class GenericActionResponseDto(
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "code") val code: String? = null,
    @Json(name = "message") val message: String = ""
)

@JsonClass(generateAdapter = true)
data class GalleryItemDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "title") val title: String = "",
    @Json(name = "description") val description: String = "",
    @Json(name = "category") val category: String = "General",
    @Json(name = "image_url") val imageUrl: String = "",
    @Json(name = "thumbnail_url") val thumbnailUrl: String? = null,
    @Json(name = "downloadable") val downloadable: Boolean = true,
    @Json(name = "enabled") val enabled: Boolean = true,
    @Json(name = "required_tier") val requiredTier: String? = "NP_VIP",
    @Json(name = "created_at_ms") val createdAtMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class GalleryItemsResponseDto(
    @Json(name = "items") val items: List<GalleryItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GalleryDownloadLogRequestDto(
    @Json(name = "gallery_item_id") val galleryItemId: String,
    @Json(name = "title") val title: String,
    @Json(name = "category") val category: String
)

@JsonClass(generateAdapter = true)
data class GalleryDownloadHistoryItemDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "gallery_item_id") val galleryItemId: String = "",
    @Json(name = "title") val title: String = "",
    @Json(name = "category") val category: String = "",
    @Json(name = "local_uri_or_path") val localUriOrPath: String = "",
    @Json(name = "downloaded_at_ms") val downloadedAtMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class GalleryDownloadHistoryListDto(
    @Json(name = "items") val items: List<GalleryDownloadHistoryItemDto> = emptyList()
)
