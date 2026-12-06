package com.example.ads

import java.util.concurrent.ConcurrentHashMap

class AdRoutingEngine(
    private val adapters: Map<String, AdProviderAdapter>,
) {
    private val failureCounts = ConcurrentHashMap<String, Int>()
    private val circuitOpenUntilMs = ConcurrentHashMap<String, Long>()
    private val healthMap = ConcurrentHashMap<String, ProviderHealth>()

    fun getHealth(providerId: String): ProviderHealth {
        val openUntil = circuitOpenUntilMs[providerId] ?: 0L
        if (openUntil > System.currentTimeMillis()) return ProviderHealth.UNAVAILABLE
        val adapter = adapters[providerId] ?: return ProviderHealth.SDK_UNAVAILABLE
        if (!adapter.isSdkAvailable()) return ProviderHealth.SDK_UNAVAILABLE
        return healthMap[providerId] ?: ProviderHealth.HEALTHY
    }

    fun recordSuccess(providerId: String) {
        failureCounts.remove(providerId)
        circuitOpenUntilMs.remove(providerId)
        healthMap[providerId] = ProviderHealth.HEALTHY
    }

    fun recordFailure(providerId: String, isNoFill: Boolean, policy: RoutingPolicyConfig) {
        val count = (failureCounts[providerId] ?: 0) + 1
        failureCounts[providerId] = count
        if (count >= policy.circuitBreakerThreshold) {
            circuitOpenUntilMs[providerId] = System.currentTimeMillis() + policy.circuitBreakerCooldownSec * 1000L
            healthMap[providerId] = if (isNoFill) ProviderHealth.NO_FILL else ProviderHealth.UNAVAILABLE
        } else {
            healthMap[providerId] = if (isNoFill) ProviderHealth.NO_FILL else ProviderHealth.DEGRADED
        }
    }

    fun resolveProviderChain(
        format: AdFormat,
        snapshot: RemoteAdConfigSnapshot,
    ): List<AdProviderAdapter> {
        val countryRule = snapshot.countryRule
        if (countryRule != null) {
            if (!countryRule.enabled) return emptyList()
            if (countryRule.enabledFormats.isNotEmpty() && !countryRule.enabledFormats.contains(format)) {
                return emptyList()
            }
        }

        val routing = snapshot.routing
        val priorityOrder = when {
            countryRule != null && countryRule.providerPriority.isNotEmpty() -> countryRule.providerPriority
            routing.providerPriority.isNotEmpty() -> routing.providerPriority
            else -> listOf("admob")
        }

        val remoteEnabledMap = snapshot.enabledProviders.associateBy { it.platformId }
        val nowMs = System.currentTimeMillis()

        val candidates = mutableListOf<AdProviderAdapter>()
        for (pid in priorityOrder) {
            val adapter = adapters[pid] ?: continue
            if (!adapter.isSdkAvailable()) continue
            if (!adapter.supportedFormats.contains(format)) continue

            val remoteCfg = remoteEnabledMap[pid]
            if (remoteCfg != null) {
                if (!remoteCfg.enabled) continue
                if (remoteCfg.integrationStatus == "NOT_INTEGRATED") continue
            } else if (pid != "admob") {
                continue
            }

            val openUntil = circuitOpenUntilMs[pid] ?: 0L
            if (openUntil > nowMs) continue

            candidates.add(adapter)
        }
        return candidates
    }
}
