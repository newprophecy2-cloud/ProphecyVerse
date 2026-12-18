package com.example.data.notice

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.data.cloudflare.CloudflareApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** A notice as published by the Admin APK in notices/{noticeId}. */
data class PublishedNotice(
    val id: String,
    val title: String,
    val message: String,
    val severity: String,
    val priority: Long,
    val actionUrl: String?,
    val actionLabel: String?,
    val imageUrl: String? = null,
    val imageAspectRatio: String = "16:9",
    val imageFit: String = "cover",
    val imageMaxHeightDp: Int = 240,
)

data class NoticeContent(
    val notices: List<PublishedNotice> = emptyList(),
    val isLoading: Boolean = true,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null
)

/** Pure parser shared by the Firestore listener and JVM tests. */
internal fun parsePublishedNotice(id: String, data: Map<String, Any?>): PublishedNotice? {
    val published = data["published"] as? Boolean ?: false
    if (!published) return null
    val active = data["active"] as? Boolean ?: published
    if (!active) return null

    val title = (data["title"] as? String).orEmpty().trim()
    val message = ((data["message"] as? String) ?: (data["content"] as? String)).orEmpty().trim()
    val imageUrl = ((data["imageUrl"] as? String) ?: (data["image_url"] as? String))
        ?.trim()?.takeIf { it.isNotBlank() && it != "null" }
    if (title.isBlank() && message.isBlank() && imageUrl.isNullOrBlank()) return null

    val severity = ((data["severity"] as? String) ?: (data["type"] as? String) ?: "info").trim()
    val priority = (data["priority"] as? Number)?.toLong() ?: 0L
    val actionUrl = ((data["actionUrl"] as? String) ?: (data["action_url"] as? String))
        ?.trim()?.takeIf(String::isNotBlank)
    val actionLabel = ((data["actionLabel"] as? String) ?: (data["action_label"] as? String))
        ?.trim()?.takeIf(String::isNotBlank)
    val aspectRatio = ((data["imageAspectRatio"] as? String) ?: (data["image_aspect_ratio"] as? String) ?: "16:9").trim()
    val fit = ((data["imageFit"] as? String) ?: (data["image_fit"] as? String) ?: "cover").trim()
    val maxHeight = ((data["imageMaxHeightDp"] as? Number) ?: (data["image_max_height_dp"] as? Number))?.toInt() ?: 240

    return PublishedNotice(
        id = id,
        title = title.ifBlank { "Notice" },
        message = message,
        severity = severity,
        priority = priority,
        actionUrl = actionUrl,
        actionLabel = actionLabel,
        imageUrl = imageUrl,
        imageAspectRatio = aspectRatio,
        imageFit = fit,
        imageMaxHeightDp = maxHeight.coerceIn(120, 480),
    )
}

class NoticeManager private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .callTimeout(4, TimeUnit.SECONDS)
        .build()

    private val _isNoticeVisible = MutableStateFlow(false)
    val isNoticeVisible: StateFlow<Boolean> = _isNoticeVisible.asStateFlow()

    private val _noticeContent = MutableStateFlow(NoticeContent())
    val noticeContent: StateFlow<NoticeContent> = _noticeContent.asStateFlow()

    // Used by InstallationManager for country metadata; retained independently from notice content.
    private val _detectedCountry = MutableStateFlow<String?>(null)
    val detectedCountry: StateFlow<String?> = _detectedCountry.asStateFlow()

    private val listenerLock = Any()
    private var activeJob: kotlinx.coroutines.Job? = null
    @Volatile
    private var lastNoticeFetchAtMs = 0L
    private var sessionDismissed = false

    suspend fun checkAndPrepareNotice(forceShow: Boolean = false) = withContext(Dispatchers.IO) {
        _detectedCountry.value = resolveCountryCode()
        startNoticeListener(force = forceShow)
        if (forceShow) _isNoticeVisible.value = true
    }

    private fun detachListenerLocked() {
        activeJob?.cancel()
        activeJob = null
    }

    fun stopObservingNotices() {
        synchronized(listenerLock) {
            detachListenerLocked()
        }
    }

    private fun startNoticeListener(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force &&
            _noticeContent.value.hasLoaded &&
            _noticeContent.value.errorMessage == null &&
            (now - lastNoticeFetchAtMs) < NOTICE_CACHE_TTL_MS
        ) {
            return
        }
        _noticeContent.value = _noticeContent.value.copy(isLoading = true, errorMessage = null)
        activeJob?.cancel()
        activeJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                val res = CloudflareApiClient.get(context, "/v1/notices", authenticated = false)
                if (!res.optBoolean("ok", false)) {
                    _noticeContent.value = _noticeContent.value.copy(
                        isLoading = false,
                        errorMessage = res.optString("error", "Unable to load notices.")
                    )
                    return@launch
                }
                lastNoticeFetchAtMs = System.currentTimeMillis()
                val arr = res.optJSONArray("notices")
                val notices = mutableListOf<PublishedNotice>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        val title = obj.optString("title").trim()
                        val msg = obj.optString("message").trim()
                        val imgUrl = obj.optString("image_url").trim().takeIf { it.isNotBlank() && it != "null" }
                        if (title.isBlank() && msg.isBlank() && imgUrl.isNullOrBlank()) continue
                        notices.add(
                            PublishedNotice(
                                id = id,
                                title = title.ifBlank { "Notice" },
                                message = msg,
                                severity = obj.optString("severity", "info"),
                                priority = obj.optLong("priority", 0L),
                                actionUrl = obj.optString("action_url").trim().takeIf { it.isNotBlank() && it != "null" },
                                actionLabel = obj.optString("action_label").trim().takeIf { it.isNotBlank() && it != "null" },
                                imageUrl = imgUrl,
                                imageAspectRatio = obj.optString("image_aspect_ratio", "16:9").trim().ifBlank { "16:9" },
                                imageFit = obj.optString("image_fit", "cover").trim().ifBlank { "cover" },
                                imageMaxHeightDp = obj.optInt("image_max_height_dp", 240).coerceIn(120, 480)
                            )
                        )
                    }
                }
                val sorted = notices.sortedWith(compareByDescending<PublishedNotice> { it.priority }.thenBy { it.id })
                _noticeContent.value = NoticeContent(
                    notices = sorted,
                    isLoading = false,
                    hasLoaded = true,
                    errorMessage = null
                )
                if (sorted.isNotEmpty() && !sessionDismissed) {
                    _isNoticeVisible.value = true
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load notices from Cloudflare", e)
                _noticeContent.value = _noticeContent.value.copy(
                    isLoading = false,
                    errorMessage = "Unable to load notices. Retry later."
                )
            }
        }
    }

    fun displayFcmNotification(
        ctx: Context,
        notificationId: String,
        title: String,
        body: String,
        imageUrl: String?,
        deepLink: String?,
        category: String = "general_announcement"
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val hasNotifPermission = if (Build.VERSION.SDK_INT >= 33) {
                    androidx.core.content.ContextCompat.checkSelfPermission(
                        ctx,
                        android.Manifest.permission.POST_NOTIFICATIONS
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                } else true

                if (!hasNotifPermission) return@runCatching

                val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    nm.createNotificationChannel(
                        NotificationChannel(
                            "prophecy_verse_notifications",
                            "Prophecy Verse Push",
                            NotificationManager.IMPORTANCE_HIGH
                        ).apply {
                            enableVibration(true)
                            description = "Prophecy Verse announcements, releases, and updates"
                        }
                    )
                }

                val intent = Intent(ctx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    if (!deepLink.isNullOrBlank()) {
                        putExtra("pv_destination", deepLink)
                        putExtra("pv_action_url", deepLink)
                    }
                    putExtra("pv_notification_id", notificationId)
                    putExtra("pv_category", category)
                }
                val notifId = notificationId.hashCode()
                val pi = PendingIntent.getActivity(
                    ctx,
                    notifId,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val builder = NotificationCompat.Builder(ctx, "prophecy_verse_notifications")
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setAutoCancel(true)
                    .setContentIntent(pi)

                val bitmap = imageUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                    ?.let { fetchNotificationBitmap(it) }
                if (bitmap != null) {
                    builder.setLargeIcon(bitmap)
                    builder.setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(bitmap)
                            .setBigContentTitle(title)
                            .setSummaryText(body)
                    )
                } else {
                    builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
                }

                nm.notify(notifId, builder.build())

                runCatching {
                    val ackBody = JSONObject().apply { put("notificationId", notificationId) }
                    CloudflareApiClient.post(ctx, "/v1/fcm/ack", ackBody, authenticated = false)
                }
            }.onFailure { e ->
                Log.w(TAG, "Failed to display FCM notification", e)
            }
        }
    }

    suspend fun checkPendingPushNotifications(ctx: Context) {
        runCatching {
            val uid = CloudflareApiClient.getUid(ctx).orEmpty().ifBlank { "guest" }
            val lastSeen = prefs.getLong("last_push_seen_ms", 0L)
            val seenIds = prefs.getStringSet("seen_push_ids", emptySet())?.toMutableSet() ?: mutableSetOf()
            val res = CloudflareApiClient.get(
                ctx,
                "/v1/push/pending?uid=${java.net.URLEncoder.encode(uid, "UTF-8")}&since=$lastSeen",
                authenticated = false
            )
            val arr = res.optJSONArray("pushes") ?: return
            if (arr.length() == 0) return

            val hasNotifPermission = if (Build.VERSION.SDK_INT >= 33) {
                androidx.core.content.ContextCompat.checkSelfPermission(
                    ctx,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            } else true

            var maxTs = lastSeen
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        "prophecy_verse_notifications",
                        "Prophecy Verse Push",
                        NotificationManager.IMPORTANCE_HIGH
                    )
                )
            }
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val pushId = p.optString("id").takeIf { it.isNotBlank() } ?: "push_${p.optLong("created_at", i.toLong())}"
                val ts = p.optLong("created_at", 0L)
                if (ts > maxTs) maxTs = ts
                if (!seenIds.add(pushId)) continue

                if (!hasNotifPermission) {
                    sendPushAck(ctx, pushId, uid, "PERMISSION_DENIED", "POST_NOTIFICATIONS permission not granted")
                    continue
                }

                val title = p.optString("title", "Prophecy Verse")
                val body = p.optString("message", "")
                val imageUrl = p.optString("image_url").takeIf { it.isNotBlank() && it != "null" }
                val destination = p.optString("destination").takeIf { it.isNotBlank() && it != "null" }
                val actionUrl = p.optString("action_url").takeIf { it.isNotBlank() && it != "null" }

                val intent = Intent(ctx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    if (!destination.isNullOrBlank()) putExtra("pv_destination", destination)
                    if (!actionUrl.isNullOrBlank()) putExtra("pv_action_url", actionUrl)
                }
                val notifId = pushId.hashCode()
                val pi = PendingIntent.getActivity(
                    ctx,
                    notifId,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val builder = NotificationCompat.Builder(ctx, "prophecy_verse_notifications")
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setAutoCancel(true)
                    .setContentIntent(pi)

                val bitmap = imageUrl?.let { fetchNotificationBitmap(it) }
                if (bitmap != null) {
                    builder.setLargeIcon(bitmap)
                    builder.setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(bitmap)
                            .setBigContentTitle(title)
                            .setSummaryText(body)
                    )
                } else {
                    builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
                }

                val delivered = runCatching {
                    nm.notify(notifId, builder.build())
                    true
                }.getOrElse { ex ->
                    sendPushAck(ctx, pushId, uid, "FAILED", ex.message)
                    false
                }
                if (delivered) {
                    sendPushAck(ctx, pushId, uid, "DELIVERED", null)
                }
            }
            prefs.edit()
                .putStringSet("seen_push_ids", seenIds.toList().takeLast(200).toSet())
                .apply { if (maxTs > lastSeen) putLong("last_push_seen_ms", maxTs) }
                .commit()
        }
    }

    private fun fetchNotificationBitmap(url: String): android.graphics.Bitmap? = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", "ProphecyVerse/${BuildConfig.VERSION_NAME}").build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            resp.body?.byteStream()?.use { android.graphics.BitmapFactory.decodeStream(it) }
        }
    }.getOrNull()

    private suspend fun sendPushAck(ctx: Context, pushId: String, uid: String, status: String, reason: String?) {
        runCatching {
            CloudflareApiClient.post(
                ctx,
                "/v1/push/ack",
                JSONObject().apply {
                    put("pushId", pushId)
                    put("uid", uid.ifBlank { "guest" })
                    put("status", status)
                    if (!reason.isNullOrBlank()) put("errorReason", reason)
                },
                authenticated = false
            )
        }
    }

    fun retryNotices() {
        synchronized(listenerLock) {
            detachListenerLocked()
            lastNoticeFetchAtMs = 0L
        }
        _noticeContent.value = NoticeContent()
        startNoticeListener(force = true)
    }

    fun showNotice() {
        sessionDismissed = false
        _isNoticeVisible.value = true
        startNoticeListener(force = false)
    }

    fun dismissNotice() {
        sessionDismissed = true
        _isNoticeVisible.value = false
    }

    fun openNoticeAction(url: String, activityContext: Context = context) {
        val uri = runCatching { Uri.parse(url) }.getOrNull()
        if (uri?.scheme != "https" || uri.host.isNullOrBlank()) return
        try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            activityContext.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to open notice action", e)
        }
    }

    private suspend fun resolveCountryCode(): String {
        countryOverrideForTesting?.let { return it.trim().uppercase() }
        val cachedCountry = prefs.getString(KEY_CACHED_COUNTRY, null)
        val cacheTimestamp = prefs.getLong(KEY_CACHE_TIME, 0L)
        val now = System.currentTimeMillis()
        if (!cachedCountry.isNullOrBlank() && now - cacheTimestamp < CACHE_TTL_MS) return cachedCountry

        val remoteCountry = fetchCountryFromIp()
        if (!remoteCountry.isNullOrBlank()) {
            val sanitized = remoteCountry.trim().uppercase()
            prefs.edit().putString(KEY_CACHED_COUNTRY, sanitized).putLong(KEY_CACHE_TIME, now).apply()
            return sanitized
        }
        return cachedCountry ?: DEFAULT_COUNTRY
    }

    private fun fetchCountryFromIp(): String? {
        try {
            val request = Request.Builder()
                .url("https://api.country.is/")
                .header("User-Agent", "ProphecyVerse/${BuildConfig.VERSION_NAME}")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val json = response.body?.string()
                    val country = if (!json.isNullOrBlank()) JSONObject(json).optString("country") else ""
                    if (country.isNotBlank()) return country
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Primary IP geolocation unavailable: ${e.message}")
        }
        try {
            val request = Request.Builder()
                .url("https://ipapi.co/country/")
                .header("User-Agent", "ProphecyVerse/${BuildConfig.VERSION_NAME}")
                .build()
            httpClient.newCall(request).execute().use { response ->
                val country = if (response.isSuccessful) response.body?.string()?.trim() else null
                if (!country.isNullOrBlank() && country.length <= 3) return country
            }
        } catch (e: Exception) {
            Log.d(TAG, "Fallback IP geolocation unavailable: ${e.message}")
        }
        return null
    }

    fun initNotice(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) { checkAndPrepareNotice(forceShow = false) }
    }

    fun clearCacheForTesting() {
        synchronized(listenerLock) {
            detachListenerLocked()
            lastNoticeFetchAtMs = 0L
        }
        prefs.edit().clear().apply()
        sessionDismissed = false
        countryOverrideForTesting = null
        _isNoticeVisible.value = false
        _detectedCountry.value = null
        _noticeContent.value = NoticeContent()
    }

    companion object {
        const val TELEGRAM_URL = "https://t.me/newprophecyverse"
        private const val PREFS_NAME = "prophecy_notice_prefs"
        private const val KEY_CACHED_COUNTRY = "cached_country_code"
        private const val KEY_CACHE_TIME = "cached_country_timestamp"
        private const val CACHE_TTL_MS = 24 * 60 * 60 * 1000L
        private const val NOTICE_CACHE_TTL_MS = 15 * 60 * 1000L
        private const val DEFAULT_COUNTRY = "US"
        private const val TAG = "NoticeManager"
        private const val NOTICES_COLLECTION = "notices"

        @Volatile
        private var instance: NoticeManager? = null
        var countryOverrideForTesting: String? = null

        fun getInstance(context: Context): NoticeManager {
            return instance ?: synchronized(this) {
                instance ?: NoticeManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
