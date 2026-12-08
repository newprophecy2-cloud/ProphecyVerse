package com.example.ads

object AdConfigurationValidator {
    private val GAME_ID_REGEX = Regex("^\\d{5,15}$")
    private val PLACEMENT_ID_REGEX = Regex("^[a-zA-Z0-9_-]{3,64}$")

    fun isValidAppId(appId: String?): Boolean {
        if (appId.isNullOrBlank()) return false
        return GAME_ID_REGEX.matches(appId.trim())
    }

    fun isValidAdUnitId(adUnitId: String?): Boolean {
        if (adUnitId.isNullOrBlank()) return false
        return PLACEMENT_ID_REGEX.matches(adUnitId.trim())
    }

    fun isFormatSupported(placement: AdPlacementConfig): Boolean {
        return placement.supportedFormats.isEmpty() || placement.supportedFormats.contains(placement.adFormat)
    }

    fun validatePlacement(placement: AdPlacementConfig): Boolean {
        if (placement.placementId.isBlank()) return false
        if (!isFormatSupported(placement)) return false
        return isValidAdUnitId(placement.resolvedAdUnitId)
    }
}
