package com.example.data.firebase

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.example.BuildConfig
import com.example.data.cloudflare.CloudflareApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RemoteAppIconConfig(
    val activePreset: String = "default",
    val iconUrl: String = "",
    val fallbackIconUrl: String = DEFAULT_FALLBACK_ICON_URL,
    val updatedAtMs: Long = 0L,
) {
    companion object {
        const val DEFAULT_FALLBACK_ICON_URL =
            "https://cdn.phototourl.com/anon/2026-12-18-4bb57c76-ffe0-44ff-b9b8-db1eaeb4f748.jpg"
    }
}

class AppIconManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _iconConfig = MutableStateFlow(loadCachedConfig())
    val iconConfig: StateFlow<RemoteAppIconConfig> = _iconConfig.asStateFlow()

    private val _activeIconUrl = MutableStateFlow(
        _iconConfig.value.iconUrl.takeIf { it.startsWith("https://") }
    )
    val activeIconUrl: StateFlow<String?> = _activeIconUrl.asStateFlow()

    fun syncIconConfigAsync() {
        scope.launch {
            runCatching {
                val res = CloudflareApiClient.get(appContext, "/v1/app-config/icon", authenticated = false)
                if (!res.optBoolean("ok", false)) return@runCatching
                val obj = res.optJSONObject("iconConfig") ?: return@runCatching
                val preset = obj.optString("activePreset", "default").trim().ifBlank { "default" }
                val url = obj.optString("iconUrl", "").trim()
                val fallback = obj.optString("fallbackIconUrl", RemoteAppIconConfig.DEFAULT_FALLBACK_ICON_URL).trim()
                val updatedAt = obj.optLong("updatedAtMs", 0L)

                val next = RemoteAppIconConfig(
                    activePreset = preset,
                    iconUrl = url,
                    fallbackIconUrl = fallback.ifBlank { RemoteAppIconConfig.DEFAULT_FALLBACK_ICON_URL },
                    updatedAtMs = updatedAt,
                )
                saveCachedConfig(next)
                _iconConfig.value = next
                _activeIconUrl.value = next.iconUrl.takeIf { it.startsWith("https://") }
                applyLauncherAlias(next)
            }.onFailure { err ->
                Log.w(TAG, "Failed to sync remote app icon config; keeping safe fallback", err)
            }
        }
    }

    internal fun shouldUseNewLogoAlias(config: RemoteAppIconConfig): Boolean {
        val preset = config.activePreset.lowercase()
        if (preset == "new_logo") return true
        if (preset == "custom" && config.iconUrl.isNotBlank()) return true
        return false
    }

    private fun applyLauncherAlias(config: RemoteAppIconConfig) {
        val pm = appContext.packageManager
        val pkg = BuildConfig.APPLICATION_ID
        val defaultAlias = ComponentName(pkg, ALIAS_DEFAULT)
        val newLogoAlias = ComponentName(pkg, ALIAS_NEW_LOGO)

        val useNewLogo = shouldUseNewLogoAlias(config)
        val desiredDefaultState = if (useNewLogo) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        val desiredNewState = if (useNewLogo) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }

        runCatching {
            val curDefault = pm.getComponentEnabledSetting(defaultAlias)
            val curNew = pm.getComponentEnabledSetting(newLogoAlias)
            if (useNewLogo) {
                if (curNew != desiredNewState) {
                    pm.setComponentEnabledSetting(newLogoAlias, desiredNewState, PackageManager.DONT_KILL_APP)
                }
                if (curDefault != desiredDefaultState) {
                    pm.setComponentEnabledSetting(defaultAlias, desiredDefaultState, PackageManager.DONT_KILL_APP)
                }
            } else {
                if (curDefault != desiredDefaultState) {
                    pm.setComponentEnabledSetting(defaultAlias, desiredDefaultState, PackageManager.DONT_KILL_APP)
                }
                if (curNew != desiredNewState) {
                    pm.setComponentEnabledSetting(newLogoAlias, desiredNewState, PackageManager.DONT_KILL_APP)
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Launcher alias switch failed; restoring default alias", err)
            runCatching {
                pm.setComponentEnabledSetting(
                    defaultAlias,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }

    private fun loadCachedConfig(): RemoteAppIconConfig {
        return RemoteAppIconConfig(
            activePreset = prefs.getString(KEY_PRESET, "default") ?: "default",
            iconUrl = prefs.getString(KEY_URL, "") ?: "",
            fallbackIconUrl = prefs.getString(KEY_FALLBACK, RemoteAppIconConfig.DEFAULT_FALLBACK_ICON_URL)
                ?: RemoteAppIconConfig.DEFAULT_FALLBACK_ICON_URL,
            updatedAtMs = prefs.getLong(KEY_UPDATED_AT, 0L),
        )
    }

    private fun saveCachedConfig(cfg: RemoteAppIconConfig) {
        prefs.edit()
            .putString(KEY_PRESET, cfg.activePreset)
            .putString(KEY_URL, cfg.iconUrl)
            .putString(KEY_FALLBACK, cfg.fallbackIconUrl)
            .putLong(KEY_UPDATED_AT, cfg.updatedAtMs)
            .apply()
    }

    companion object {
        private const val TAG = "AppIconManager"
        private const val PREFS_NAME = "app_icon_prefs"
        private const val KEY_PRESET = "active_preset"
        private const val KEY_URL = "icon_url"
        private const val KEY_FALLBACK = "fallback_url"
        private const val KEY_UPDATED_AT = "updated_at_ms"
        private const val ALIAS_DEFAULT = "com.example.MainActivityDefault"
        private const val ALIAS_NEW_LOGO = "com.example.MainActivityNewLogo"

        @Volatile
        private var instance: AppIconManager? = null

        fun getInstance(context: Context): AppIconManager {
            return instance ?: synchronized(this) {
                instance ?: AppIconManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
