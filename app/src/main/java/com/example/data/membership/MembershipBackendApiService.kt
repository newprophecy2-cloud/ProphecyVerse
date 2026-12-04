package com.example.data.membership

import com.example.BuildConfig
import com.example.data.remote.NetworkModule
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.net.URI
import java.util.concurrent.TimeUnit

interface MembershipBackendApiService {
    @GET("membership/me")
    suspend fun getMembershipMe(): Response<MembershipMeResponseDto>

    @GET("membership/history")
    suspend fun getMembershipHistory(
        @Query("limit") limit: Int = 50
    ): Response<MembershipHistoryListDto>

    @POST("downloads/authorize")
    suspend fun authorizeDownload(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: DownloadAuthorizeRequestDto
    ): Response<DownloadAuthorizeResponseDto>

    @GET("wallet/me")
    suspend fun getWalletMe(): Response<WalletSummaryDto>

    @GET("wallet/transactions")
    suspend fun getWalletTransactions(
        @Query("limit") limit: Int = 50
    ): Response<WalletTransactionsResponseDto>

    @GET("rewards/daily")
    suspend fun getDailyClaimState(): Response<DailyClaimStateDto>

    @POST("rewards/daily/claim")
    suspend fun claimDailyReward(
        @Header("Idempotency-Key") idempotencyKey: String
    ): Response<DailyClaimResultDto>

    @GET("rewards/watch/status")
    suspend fun getWatchEarnStatus(): Response<WatchEarnStatusDto>

    @POST("rewards/watch/heartbeat")
    suspend fun submitWatchEarnHeartbeat(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: WatchEarnHeartbeatRequestDto
    ): Response<WatchEarnHeartbeatResponseDto>

    @GET("rewards/ads/status")
    suspend fun getAdRewardStatus(): Response<AdRewardStatusDto>

    @POST("rewards/ads/verify")
    suspend fun verifyAdReward(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: AdRewardVerifyRequestDto
    ): Response<AdRewardVerifyResponseDto>

    @POST("redeem/code")
    suspend fun redeemCode(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: RedeemCodeRequestDto
    ): Response<RedeemCodeResponseDto>

    @GET("redeem/history")
    suspend fun getRedeemHistory(
        @Query("limit") limit: Int = 50
    ): Response<RedeemHistoryListDto>

    @GET("store/items")
    suspend fun getStoreItems(): Response<RedeemStoreListDto>

    @POST("store/redeem")
    suspend fun redeemStoreItem(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: StoreRedeemRequestDto
    ): Response<StoreRedeemResponseDto>

    @GET("store/history")
    suspend fun getStoreHistory(
        @Query("limit") limit: Int = 50
    ): Response<StoreRedeemHistoryListDto>

    @GET("sessions/devices")
    suspend fun getActiveDeviceSessions(): Response<DeviceSessionsResponseDto>

    @POST("sessions/register")
    suspend fun registerDeviceSession(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: SessionRegisterRequestDto
    ): Response<DeviceSessionsResponseDto>

    @DELETE("sessions/devices/{sessionId}")
    suspend fun logoutDeviceSession(
        @Path("sessionId") sessionId: String,
        @Header("Idempotency-Key") idempotencyKey: String
    ): Response<GenericActionResponseDto>

    @GET("sessions/history")
    suspend fun getLoginHistory(
        @Query("limit") limit: Int = 50
    ): Response<LoginHistoryResponseDto>

    @GET("gallery/items")
    suspend fun getGalleryItems(): Response<GalleryItemsResponseDto>

    @POST("gallery/downloads")
    suspend fun recordGalleryDownload(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: GalleryDownloadLogRequestDto
    ): Response<GenericActionResponseDto>

    @GET("gallery/downloads")
    suspend fun getGalleryDownloadHistory(): Response<GalleryDownloadHistoryListDto>
}

object MembershipApiClientFactory {
    fun normalizeValidHttpsBaseUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank()) {
            return null
        }
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    fun create(
        baseUrl: String,
        tokenProvider: () -> String?,
        installationIdProvider: () -> String
    ): MembershipBackendApiService? {
        val validBase = normalizeValidHttpsBaseUrl(baseUrl) ?: return null
        val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val builder = chain.request().newBuilder()
                    .header("User-Agent", "ProphecyVerse/${BuildConfig.VERSION_NAME} (Android)")
                    .header("Accept", "application/json")
                    .header("X-Installation-Id", installationIdProvider())
                tokenProvider()?.takeIf { it.isNotBlank() }?.let { token ->
                    builder.header("Authorization", "Bearer $token")
                }
                chain.proceed(builder.build())
            }
            .build()

        return Retrofit.Builder()
            .baseUrl(validBase)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(NetworkModule.moshi))
            .build()
            .create(MembershipBackendApiService::class.java)
    }
}
