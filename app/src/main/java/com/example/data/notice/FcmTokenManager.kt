package com.example.data.notice

import android.content.Context
import android.provider.Settings
import android.util.Log
import com.example.data.cloudflare.CloudflareApiClient
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject

object FcmTokenManager {
    private const val TAG = "FcmTokenManager"
    private const val PREFS = "pv_fcm_prefs"
    private const val KEY_LAST_TOKEN = "last_fcm_token"
    private const val KEY_LAST_UID = "last_fcm_uid"
    private const val KEY_LAST_SYNC_MS = "last_fcm_sync_ms"

    private val DEFAULT_TOPICS = listOf(
        "pv_all",
        "pv_anime_updates",
        "pv_movie_updates",
        "pv_maintenance",
        "pv_announcements"
    )

    fun deviceId(context: Context): String {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        return androidId.ifBlank { "pv_dev_${context.packageName}" }
    }

    fun syncCurrentToken(context: Context, force: Boolean = false) {
        val appCtx = context.applicationContext
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                if (!token.isNullOrBlank()) {
                    registerToken(appCtx, token, force = force)
                    subscribeDefaultTopics()
                }
            }.addOnFailureListener { e ->
                Log.w(TAG, "Unable to fetch FCM token", e)
            }
        }
    }

    fun registerToken(context: Context, fcmToken: String, force: Boolean = false) {
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val uid = CloudflareApiClient.getUid(appCtx).orEmpty()
                val lastToken = prefs.getString(KEY_LAST_TOKEN, "").orEmpty()
                val lastUid = prefs.getString(KEY_LAST_UID, "").orEmpty()
                val lastSync = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
                val sixHoursMs = 6L * 60L * 60L * 1000L

                if (!force && fcmToken == lastToken && uid == lastUid && (System.currentTimeMillis() - lastSync) < sixHoursMs) {
                    return@runCatching
                }

                val body = JSONObject().apply {
                    put("deviceId", deviceId(appCtx))
                    put("fcmToken", fcmToken)
                    put("platform", "android")
                }
                CloudflareApiClient.post(appCtx, "/v1/fcm/tokens/register", body, authenticated = false)
                prefs.edit()
                    .putString(KEY_LAST_TOKEN, fcmToken)
                    .putString(KEY_LAST_UID, uid)
                    .putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis())
                    .apply()
                Log.d(TAG, "FCM token synced with Worker (uid=${uid.ifBlank { "anonymous" }})")
            }.onFailure { e ->
                Log.w(TAG, "FCM token registration failed", e)
            }
        }
    }

    fun unregisterOnLogout(context: Context) {
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val lastToken = prefs.getString(KEY_LAST_TOKEN, "").orEmpty()
                val body = JSONObject().apply {
                    put("deviceId", deviceId(appCtx))
                    if (lastToken.isNotBlank()) put("fcmToken", lastToken)
                }
                CloudflareApiClient.post(appCtx, "/v1/fcm/tokens/unregister", body, authenticated = false)
                prefs.edit().remove(KEY_LAST_UID).remove(KEY_LAST_SYNC_MS).apply()
            }.onFailure { e ->
                Log.w(TAG, "FCM token unregister failed", e)
            }
        }
    }

    fun subscribeDefaultTopics() {
        runCatching {
            val fm = FirebaseMessaging.getInstance()
            DEFAULT_TOPICS.forEach { topic ->
                fm.subscribeToTopic(topic)
            }
        }
    }
}
