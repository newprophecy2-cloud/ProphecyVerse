package com.example.data.firebase

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.example.data.cloudflare.CloudflareApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.UUID

class InstallationManager private constructor(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("prophecy_install_prefs", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(Dispatchers.IO)
    private val syncMutex = Mutex()

    val installationId: String
    val currentSessionId: String = UUID.randomUUID().toString()
    val sessionStartTimestamp: Long = System.currentTimeMillis()

    init {
        var existing = prefs.getString("installation_uuid", null)
        if (existing.isNullOrBlank()) {
            existing = UUID.randomUUID().toString()
            prefs.edit().putString("installation_uuid", existing).apply()
        }
        installationId = existing
    }

    @Volatile
    private var syncedUidInSession: String? = null

    fun needsSync(): Boolean {
        val uid = CloudflareApiClient.getUid(context)
        return prefs.getBoolean(KEY_PENDING_SYNC, true) || (uid != null && syncedUidInSession != uid)
    }

    fun initializeAndSync() {
        scope.launch { initializeAndSyncSuspend() }
    }

    fun recordHeartbeat() = initializeAndSync()

    suspend fun ensureInstallationSynced(): Boolean {
        if (!needsSync()) return true
        return initializeAndSyncSuspend()
    }

    suspend fun initializeAndSyncSuspend(): Boolean = syncMutex.withLock {
        try {
            val token = CloudflareApiClient.ensureSession(context) ?: return@withLock false
            if (token.isBlank()) return@withLock false
            val body = JSONObject().apply {
                put("installationId", installationId)
                put("deviceBrand", Build.BRAND)
                put("deviceModel", Build.MODEL)
                put("androidVersion", Build.VERSION.RELEASE)
                put("appVersionName", BuildConfig.VERSION_NAME)
            }
            val res = CloudflareApiClient.post(context, "/v1/devices/register", body)
            val ok = res.optBoolean("ok", false)
            if (ok) {
                syncedUidInSession = CloudflareApiClient.getUid(context)
                prefs.edit().putBoolean(KEY_PENDING_SYNC, false).apply()
            }
            ok
        } catch (e: Exception) {
            Log.w(TAG, "Installation sync error: ${e.message}")
            false
        }
    }

    companion object {
        private const val TAG = "InstallationManager"
        private const val KEY_PENDING_SYNC = "pending_sync"

        @Volatile
        private var instance: InstallationManager? = null

        fun getInstance(context: Context): InstallationManager {
            return instance ?: synchronized(this) {
                instance ?: InstallationManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
