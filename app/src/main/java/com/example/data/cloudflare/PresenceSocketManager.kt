package com.example.data.cloudflare

import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

/**
 * Ephemeral Real-Time APK Presence Client (Zero-D1 Durable Object WebSocket).
 * Connects on app foreground and closes on background/exit.
 */
object PresenceSocketManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var activeSocket: WebSocket? = null
    @Volatile
    private var loopJob: Job? = null
    @Volatile
    private var started = false

    fun start(context: Context) {
        val appCtx = context.applicationContext
        if (started) return
        started = true
        loopJob?.cancel()
        loopJob = scope.launch {
            while (isActive && started) {
                if (activeSocket == null) {
                    connectOnce(appCtx)
                }
                delay(25_000L)
                activeSocket?.let { ws ->
                    val appVer = runCatching {
                        appCtx.packageManager.getPackageInfo(appCtx.packageName, 0).versionName ?: "1.0.2"
                    }.getOrDefault("1.0.2")
                    val hb = JSONObject().put("type", "heartbeat").put("appVersion", appVer).toString()
                    runCatching { ws.send(hb) }
                }
            }
        }
    }

    fun stop() {
        started = false
        loopJob?.cancel()
        loopJob = null
        activeSocket?.let { runCatching { it.close(1000, "App backgrounded") } }
        activeSocket = null
    }

    private suspend fun connectOnce(context: Context) {
        if (CloudflareApiClient.getToken(context).isNullOrBlank()) return
        val deviceId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "android"
        }.getOrDefault("android")
        val appVersion = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.2"
        }.getOrDefault("1.0.2")
        val isTv = runCatching {
            com.example.core.device.DeviceTypeClassifier.isTv(context)
        }.getOrDefault(false)

        val body = JSONObject()
            .put("deviceId", deviceId)
            .put("appVersion", appVersion)
            .put("platform", if (isTv) "android-tv" else "android")

        val tokRes = runCatching {
            CloudflareApiClient.post(context, "/v1/presence/token", body, authenticated = true)
        }.getOrNull() ?: return

        val wsUrl = tokRes.optString("wsUrl", "").trim()
        if (!tokRes.optBoolean("ok", false) || wsUrl.isBlank()) return

        val req = Request.Builder().url(wsUrl).build()
        activeSocket = CloudflareApiClient.httpClient.newWebSocket(req, object : WebSocketListener() {
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (activeSocket === webSocket) activeSocket = null
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (activeSocket === webSocket) activeSocket = null
            }
        })
    }
}
