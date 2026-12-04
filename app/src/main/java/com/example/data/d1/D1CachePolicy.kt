package com.example.data.d1

import android.content.Context
import com.example.data.cloudflare.CloudflareApiClient
import org.json.JSONObject

/**
 * Admin-controlled policy for D1 anime/source fetch cache and D1 data saving.
 * Controlled from Admin Panel -> /v1/admin/config -> d1AnimeCacheConfig.
 */
object D1CachePolicy {
    private const val PREFS_NAME = "pv_d1_cache_policy"
    private const val KEY_FETCH_ENABLED = "fetch_cache_enabled"
    private const val KEY_SAVE_ENABLED = "save_enabled"

    @Volatile
    private var fetchEnabled: Boolean = true

    @Volatile
    private var saveEnabled: Boolean = true

    @Volatile
    private var initialized: Boolean = false

    fun init(context: Context) {
        if (initialized) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        fetchEnabled = prefs.getBoolean(KEY_FETCH_ENABLED, true)
        saveEnabled = prefs.getBoolean(KEY_SAVE_ENABLED, true)
        initialized = true
    }

    fun isFetchEnabled(): Boolean = fetchEnabled

    fun isSaveEnabled(): Boolean = saveEnabled

    fun applyFromConfigJson(context: Context, configObj: JSONObject?) {
        if (configObj == null) return
        val cacheCfg = configObj.optJSONObject("d1AnimeCacheConfig") ?: return
        val nextFetch = cacheCfg.optBoolean("fetchCacheEnabled", true)
        val nextSave = cacheCfg.optBoolean("saveEnabled", true)
        fetchEnabled = nextFetch
        saveEnabled = nextSave
        initialized = true
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_FETCH_ENABLED, nextFetch)
            .putBoolean(KEY_SAVE_ENABLED, nextSave)
            .apply()
    }

    suspend fun refreshFromServer(context: Context) {
        init(context)
        runCatching {
            val res = CloudflareApiClient.get(context, "/v1/config/public", authenticated = false)
            if (res.optBoolean("ok", false)) {
                applyFromConfigJson(context, res.optJSONObject("config"))
            }
        }
    }
}
