package com.example.ads

class AdUnitResolver {
    fun resolve(
        placementId: String,
        snapshot: RemoteAdConfigSnapshot,
        overrideTier: AdAccountTier? = null,
    ): ResolvedAdRequest? {
        val cfg = snapshot.config
        if (!cfg.globalEnabled || cfg.emergencyKillSwitch) return null

        val placement = snapshot.placements[placementId] ?: return null
        if (!placement.enabled || !placement.isScheduleActive) return null
        if (!AdConfigurationValidator.isFormatSupported(placement)) return null

        val tier = overrideTier ?: snapshot.effectiveTier
        val rule = snapshot.userRules[tier] ?: snapshot.userRules[AdAccountTier.GUEST] ?: AdUserRule(tier)
        if (!rule.allowsPlacementFormat(placement.placementId, placement.adFormat)) return null

        val countryRule = snapshot.countryRule
        if (countryRule != null) {
            if (!countryRule.enabled) return null
            if (countryRule.enabledFormats.isNotEmpty() && !countryRule.enabledFormats.contains(placement.adFormat)) {
                return null
            }
        }

        val unitId = when {
            AdConfigurationValidator.isValidAdUnitId(placement.resolvedAdUnitId) -> placement.resolvedAdUnitId.trim()
            com.example.BuildConfig.DEBUG && cfg.environment.equals("TEST", ignoreCase = true) ->
                AdPlacementRegistry.testUnitFor(placement.adFormat)
            else -> return null
        }

        return ResolvedAdRequest(
            placementId = placement.placementId,
            format = placement.adFormat,
            adUnitId = unitId,
            position = placement.position,
            frequencyCap = placement.frequencyCap,
            cooldownSec = placement.cooldownSec,
        )
    }
}
