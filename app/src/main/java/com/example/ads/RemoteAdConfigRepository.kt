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

    suspend fun createRewardSession(
        placementId: String,
        adUnitId: String,
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("placementId", placementId)
                put("adUnitId", adUnitId)
            }
            val resp = CloudflareApiClient.post(appContext, "/v1/ads/reward/session", body, authenticated = true)
            if (resp.optBoolean("ok", false)) resp.optString("adSessionId").takeIf { it.isNotBlank() } else null
        }.getOrNull()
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
            provider = cfgObj.optString("provider", "UNITY_ADS"),
            appId = cfgObj.optString("appId", ""),
            globalEnabled = cfgObj.optBoolean("globalEnabled", true),
            emergencyKillSwitch = cfgObj.optBoolean("emergencyKillSwitch", false),
            environment = cfgObj.optString("environment", "PROD"),
            configVersion = cfgObj.optInt("configVersion", json.optInt("version", 1)),
            consentRequired = cfgObj.optBoolean("consentRequired", true),
            preloadEnabled = cfgObj.optBoolean("preloadEnabled", true),
            requestTimeoutMs = cfgObj.optLong("requestTimeoutMs", 8000L),
            retryMaxAttempts = cfgObj.optInt("retryMaxAttempts", 2),
            interstitialMinIntervalSec = cfgObj.optInt("interstitialMinIntervalSec", 90),
            appOpenMinIntervalSec = cfgObj.optInt("appOpenMinIntervalSec", 120),
            appOpenDailyCap = cfgObj.optInt("appOpenDailyCap", 4),
        )

        val uaObj = json.optJSONObject("unityAds") ?: JSONObject()
        val unityAdsCfg = AdUnityNetworkConfig(
            enabled = uaObj.optBoolean("enabled", false),
            gameId = uaObj.optString("gameId", "").trim(),
            rewardedPlacement = uaObj.optString("rewardedPlacement", "").trim(),
            interstitialPlacement = uaObj.optString("interstitialPlacement", "").trim(),
            bannerPlacement = uaObj.optString("bannerPlacement", "").trim(),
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
            val unitId = p.optString("resolvedAdUnitId", "").trim()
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
            val fArr = crObj.optJSONArray("enabledFormats") ?: JSONArray()
            AdCountryRule(
                countryCode = crObj.optString("countryCode", country),
                countryName = crObj.optString("countryName", country),
                enabled = crObj.optBoolean("enabled", true),
                enabledFormats = List(fArr.length()) { AdFormat.fromString(fArr.optString(it)) }.toSet(),
                frequencyMultiplier = crObj.optDouble("frequencyMultiplier", 1.0),
                dailyCap = crObj.optInt("dailyCap", 40),
            )
        } else null

        val heroObj = json.optJSONObject("heroAds")
        val heroSlides = mutableListOf<HeroAdSlide>()
        if (heroObj != null) {
            val sArr = heroObj.optJSONArray("slides") ?: JSONArray()
            for (i in 0 until sArr.length()) {
                val s = sArr.optJSONObject(i) ?: continue
                val img = s.optString("imageUrl", "").trim()
                if (img.isBlank()) continue
                heroSlides.add(
                    HeroAdSlide(
                        id = s.optString("id", "hero_ad_$i"),
                        title = s.optString("title", ""),
                        subtitle = s.optString("subtitle", ""),
                        badgeText = s.optString("badgeText", "SPONSORED").ifBlank { "SPONSORED" },
                        imageUrl = img,
                        clickUrl = s.optString("clickUrl", "").trim(),
                        enabled = s.optBoolean("enabled", true),
                        sortOrder = s.optInt("sortOrder", i),
                    )
                )
            }
        }
        val heroAds = HeroAdConfig(
            displayMode = HeroDisplayMode.fromString(heroObj?.optString("displayMode")),
            mixInterval = (heroObj?.optInt("mixInterval", 2) ?: 2).coerceIn(1, 10),
            unityBannerEnabled = heroObj?.optBoolean("unityBannerEnabled", false) ?: false,
            unityPlacementId = heroObj?.optString("unityPlacementId", "BP_Banner_Android")?.trim()?.ifBlank { "BP_Banner_Android" } ?: "BP_Banner_Android",
            slides = heroSlides.filter { it.enabled }.sortedBy { it.sortOrder },
        )

        return RemoteAdConfigSnapshot(
            version = json.optInt("version", cfg.configVersion),
            effectiveTier = AdAccountTier.fromString(json.optString("effectiveTier", "GUEST")),
            config = cfg,
            unityAds = unityAdsCfg,
            rewardConfig = rewardCfg,
            placements = placementsMap.ifEmpty { AdPlacementRegistry.defaultSnapshot().placements },
            userRules = rulesMap.ifEmpty { AdPlacementRegistry.defaultSnapshot().userRules },
            cooldown = cooldown,
            serverNowMs = serverNowMs,
            expiresAtMs = json.optLong("expiresAtMs", 0L),
            country = country,
            countryRule = countryRule,
            heroAds = heroAds,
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
