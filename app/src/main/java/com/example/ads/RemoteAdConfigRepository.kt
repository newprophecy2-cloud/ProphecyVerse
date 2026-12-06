package com.example.ads

import android.content.Context
import android.util.Log
import com.example.data.cloudflare.CloudflareApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class RemoteAdConfigRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _snapshot = MutableStateFlow(loadCachedOrDefault())
    val snapshot: StateFlow<RemoteAdConfigSnapshot> = _snapshot.asStateFlow()

    suspend fun refresh(force: Boolean = false): RemoteAdConfigSnapshot = withContext(Dispatchers.IO) {
        val current = _snapshot.value
        val ageMs = System.currentTimeMillis() - current.fetchedAtMs
        if (!force && current.fetchedAtMs > 0L && ageMs < CACHE_TTL_MS) {
            return@withContext current
        }

        val resp = runCatching {
            CloudflareApiClient.get(appContext, "/v1/ads/config", authenticated = false)
        }.getOrNull()

        if (resp != null && resp.optBoolean("ok", false)) {
            val parsed = parseSnapshot(resp, System.currentTimeMillis())
            if (parsed.placements.isNotEmpty()) {
                prefs.edit().putString(KEY_CACHED_JSON, resp.toString()).apply()
                _snapshot.value = parsed
                return@withContext parsed
            }
        }
        current
    }

    suspend fun reportEvent(
        placementId: String,
        format: AdFormat,
        adUnitId: String,
        eventType: AdEventType,
        errorCode: String? = null,
        errorMessage: String? = null,
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("placementId", placementId)
                put("adFormat", format.name)
                put("adUnitId", adUnitId)
                put("eventType", eventType.name)
                put("accountTier", _snapshot.value.effectiveTier.name)
                if (!errorCode.isNullOrBlank()) put("errorCode", errorCode)
                if (!errorMessage.isNullOrBlank()) put("errorMessage", errorMessage.take(180))
            }
            CloudflareApiClient.post(appContext, "/v1/ads/events", body, authenticated = false)
        }.onFailure {
            Log.d(TAG, "Ad event report skipped: ${it.message}")
        }
    }

    suspend fun verifyRewardCompletion(
        adSessionId: String,
        placementId: String,
        adUnitId: String,
        rewardAmount: Int,
    ): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("adSessionId", adSessionId)
            put("placementId", placementId)
            put("adUnitId", adUnitId)
            put("rewardAmount", rewardAmount)
        }
        CloudflareApiClient.post(appContext, "/v1/ads/reward/verify", body, authenticated = true)
    }

    private fun loadCachedOrDefault(): RemoteAdConfigSnapshot {
        val raw = prefs.getString(KEY_CACHED_JSON, null)
        if (!raw.isNullOrBlank()) {
            val parsed = runCatching { parseSnapshot(JSONObject(raw), 0L) }.getOrNull()
            if (parsed != null && parsed.placements.isNotEmpty()) return parsed
        }
        return AdPlacementRegistry.defaultSnapshot()
    }

    private fun parseSnapshot(json: JSONObject, fetchedAtMs: Long): RemoteAdConfigSnapshot {
        val cfgObj = json.optJSONObject("config") ?: JSONObject()
        val cfg = AdGlobalConfig(
            appId = cfgObj.optString("appId", "ca-app-pub-3940256099942544~3347511713"),
            globalEnabled = cfgObj.optBoolean("globalEnabled", true),
            emergencyKillSwitch = cfgObj.optBoolean("emergencyKillSwitch", false),
            environment = cfgObj.optString("environment", "TEST"),
            configVersion = cfgObj.optInt("configVersion", json.optInt("version", 1)),
            consentRequired = cfgObj.optBoolean("consentRequired", true),
            preloadEnabled = cfgObj.optBoolean("preloadEnabled", true),
            requestTimeoutMs = cfgObj.optLong("requestTimeoutMs", 8000L),
            retryMaxAttempts = cfgObj.optInt("retryMaxAttempts", 2),
            interstitialMinIntervalSec = cfgObj.optInt("interstitialMinIntervalSec", 90),
            appOpenMinIntervalSec = cfgObj.optInt("appOpenMinIntervalSec", 120),
            appOpenDailyCap = cfgObj.optInt("appOpenDailyCap", 4),
        )

        val rcObj = json.optJSONObject("rewardConfig") ?: JSONObject()
        val rewardCfg = AdRewardConfig(
            enabled = rcObj.optBoolean("enabled", true),
            rewardPoints = rcObj.optInt("rewardPoints", 50),
            dailyLimit = rcObj.optInt("dailyLimit", 5),
            cooldownSeconds = rcObj.optInt("cooldownSeconds", 60),
            perUserLimit = rcObj.optInt("perUserLimit", 500),
            premiumBonusPercent = rcObj.optInt("premiumBonusPercent", 25),
        )

        val placementsMap = linkedMapOf<String, AdPlacementConfig>()
        val placementsArr = json.optJSONArray("placements") ?: JSONArray()
        for (i in 0 until placementsArr.length()) {
            val p = placementsArr.optJSONObject(i) ?: continue
            val id = p.optString("placementId")
            if (id.isBlank()) continue
            val suppArr = p.optJSONArray("supportedFormats") ?: JSONArray()
            val supported = mutableListOf<AdFormat>()
            for (j in 0 until suppArr.length()) {
                supported.add(AdFormat.fromString(suppArr.optString(j)))
            }
            val fmt = AdFormat.fromString(p.optString("adFormat"))
            val unitId = p.optString("resolvedAdUnitId").ifBlank { AdPlacementRegistry.testUnitFor(fmt) }
            placementsMap[id] = AdPlacementConfig(
                placementId = id,
                screenName = p.optString("screenName", id),
                enabled = p.optBoolean("enabled", true),
                adFormat = fmt,
                supportedFormats = supported,
                resolvedAdUnitId = unitId,
                position = p.optString("position", "INLINE"),
                frequencyCap = p.optInt("frequencyCap", 20),
                cooldownSec = p.optInt("cooldownSec", 0),
                minItemsBetweenAds = p.optInt("minItemsBetweenAds", 0),
                priority = p.optInt("priority", 50),
                isScheduleActive = p.optBoolean("isScheduleActive", true),
            )
        }

        val rulesMap = linkedMapOf<AdAccountTier, AdUserRule>()
        val rulesObj = json.optJSONObject("userRules") ?: JSONObject()
        val keys = rulesObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val r = rulesObj.optJSONObject(k) ?: continue
            val tier = AdAccountTier.fromString(k)
            rulesMap[tier] = AdUserRule(
                accountTier = tier,
                adsEnabled = r.optBoolean("adsEnabled", true),
                allowBanner = r.optBoolean("allowBanner", true),
                allowNative = r.optBoolean("allowNative", true),
                allowInterstitial = r.optBoolean("allowInterstitial", true),
                allowAppOpen = r.optBoolean("allowAppOpen", true),
                allowRewarded = r.optBoolean("allowRewarded", true),
                allowRewardedInterstitial = r.optBoolean("allowRewardedInterstitial", true),
                allowWatchToEarn = r.optBoolean("allowWatchToEarn", r.optBoolean("allowRewarded", true)),
                frequencyMultiplier = r.optDouble("frequencyMultiplier", 1.0),
                dailyAdCap = r.optInt("dailyAdCap", 40),
            )
        }

        val serverNowMs = json.optLong("serverNowMs", 0L)
        val cdObj = json.optJSONObject("cooldown")
        val cooldown = if (cdObj != null) {
            AdServerCooldown(
                cooldownSeconds = cdObj.optInt("cooldownSeconds", rewardCfg.cooldownSeconds),
                lastAdAtMs = cdObj.optLong("lastAdAtMs", 0L),
                expiresAtMs = cdObj.optLong("expiresAtMs", 0L),
                remainingSeconds = cdObj.optInt("remainingSeconds", 0),
                serverNowMs = serverNowMs,
            )
        } else null

        val country = json.optString("country", "DEFAULT")
        val crObj = json.optJSONObject("countryRule")
        val countryRule = if (crObj != null) {
            val pArr = crObj.optJSONArray("providerPriority") ?: JSONArray()
            val fArr = crObj.optJSONArray("enabledFormats") ?: JSONArray()
            CountryRuleConfig(
                countryCode = crObj.optString("countryCode", country),
                countryName = crObj.optString("countryName", country),
                enabled = crObj.optBoolean("enabled", true),
                providerPriority = List(pArr.length()) { pArr.optString(it) }.filter { it.isNotBlank() },
                enabledFormats = List(fArr.length()) { AdFormat.fromString(fArr.optString(it)) }.toSet(),
                frequencyMultiplier = crObj.optDouble("frequencyMultiplier", 1.0),
                dailyCap = crObj.optInt("dailyCap", 40),
                fallbackEnabled = crObj.optBoolean("fallbackEnabled", true),
            )
        } else null

        val rtObj = json.optJSONObject("routing")
        val routing = if (rtObj != null) {
            val pArr = rtObj.optJSONArray("providerPriority") ?: JSONArray()
            RoutingPolicyConfig(
                providerPriority = List(pArr.length()) { pArr.optString(it) }.filter { it.isNotBlank() }.ifEmpty { listOf("admob") },
                timeoutMs = rtObj.optLong("timeoutMs", 8000L),
                retryLimit = rtObj.optInt("retryLimit", 2),
                cooldownSec = rtObj.optInt("cooldownSec", 60),
                circuitBreakerThreshold = rtObj.optInt("circuitBreakerThreshold", 4),
                circuitBreakerCooldownSec = rtObj.optInt("circuitBreakerCooldownSec", 120),
            )
        } else RoutingPolicyConfig()

        val epArr = json.optJSONArray("enabledProviders") ?: JSONArray()
        val enabledProviders = mutableListOf<EnabledProviderConfig>()
        for (i in 0 until epArr.length()) {
            val ep = epArr.optJSONObject(i) ?: continue
            val fArr = ep.optJSONArray("supportedFormats") ?: JSONArray()
            enabledProviders.add(
                EnabledProviderConfig(
                    platformId = ep.optString("platformId"),
                    name = ep.optString("name"),
                    integrationStatus = ep.optString("integrationStatus", "NOT_INTEGRATED"),
                    enabled = ep.optBoolean("enabled", false),
                    priority = ep.optInt("priority", 10),
                    healthStatus = runCatching { ProviderHealth.valueOf(ep.optString("healthStatus", "HEALTHY")) }.getOrDefault(ProviderHealth.HEALTHY),
                    supportedFormats = List(fArr.length()) { AdFormat.fromString(fArr.optString(it)) }.toSet(),
                    appId = ep.optString("appId").takeIf { it.isNotBlank() && it != "null" },
                    testMode = ep.optBoolean("testMode", true),
                )
            )
        }

        return RemoteAdConfigSnapshot(
            version = json.optInt("version", cfg.configVersion),
            effectiveTier = AdAccountTier.fromString(json.optString("effectiveTier", "GUEST")),
            config = cfg,
            rewardConfig = rewardCfg,
            placements = placementsMap.ifEmpty { AdPlacementRegistry.defaultSnapshot().placements },
            userRules = rulesMap.ifEmpty { AdPlacementRegistry.defaultSnapshot().userRules },
            cooldown = cooldown,
            serverNowMs = serverNowMs,
            expiresAtMs = json.optLong("expiresAtMs", 0L),
            country = country,
            countryRule = countryRule,
            routing = routing,
            enabledProviders = enabledProviders,
            fetchedAtMs = fetchedAtMs,
        )
    }

    companion object {
        private const val TAG = "RemoteAdConfigRepo"
        private const val PREFS_NAME = "pv_remote_ads_cache"
        private const val KEY_CACHED_JSON = "ad_config_json"
        private const val CACHE_TTL_MS = 60_000L
    }
}
