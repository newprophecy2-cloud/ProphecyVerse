package com.example.ads

object AdConfigurationValidator {
    private val APP_KEY_REGEX = Regex("^[a-zA-Z0-9_-]{6,32}$")
    private val UNIT_ID_REGEX = Regex("^[a-zA-Z0-9_-]{6,32}$")

    fun isValidAppId(appId: String?): Boolean {
        if (appId.isNullOrBlank()) return false
        return APP_KEY_REGEX.matches(appId.trim())
    }

    fun isValidAdUnitId(adUnitId: String?): Boolean {
        if (adUnitId.isNullOrBlank()) return false
        return UNIT_ID_REGEX.matches(adUnitId.trim())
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
