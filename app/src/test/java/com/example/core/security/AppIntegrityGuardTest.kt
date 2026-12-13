package com.example.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppIntegrityGuardTest {

    @Test
    fun `normalizeSha256 strips colons and lowercases`() {
        val raw = "12:92:EE:05:82:14:73:24:5F:09:9C:EA:3A:E6:35:54:1F:0C:E8:EC:33:A3:95:72:7B:64:E6:19:A0:F3:2F:0D"
        assertEquals(AppIntegrityGuard.OFFICIAL_CERT_SHA256, AppIntegrityGuard.normalizeSha256(raw))
    }

    @Test
    fun `evaluate passes for valid release package and official cert`() {
        val report = AppIntegrityGuard.evaluate(
            packageName = "com.prophecy.verse",
            isDebuggableFlagSet = false,
            signingCertSha256 = AppIntegrityGuard.OFFICIAL_CERT_SHA256,
            isDebugBuild = false,
        )
        assertTrue(report.isPackageValid)
        assertTrue(report.isSignatureTrusted)
        assertFalse(report.isDebuggableFlagSet)
        assertFalse(report.isTamperDetected)
    }

    @Test
    fun `evaluate flags repackaged or debuggable release build`() {
        val repackaged = AppIntegrityGuard.evaluate(
            packageName = "com.fake.clone",
            isDebuggableFlagSet = false,
            signingCertSha256 = AppIntegrityGuard.OFFICIAL_CERT_SHA256,
            isDebugBuild = false,
        )
        assertTrue(repackaged.isTamperDetected)

        val debugTampered = AppIntegrityGuard.evaluate(
            packageName = "com.prophecy.verse",
            isDebuggableFlagSet = true,
            signingCertSha256 = AppIntegrityGuard.OFFICIAL_CERT_SHA256,
            isDebugBuild = false,
        )
        assertTrue(debugTampered.isTamperDetected)

        val wrongSig = AppIntegrityGuard.evaluate(
            packageName = "com.prophecy.verse",
            isDebuggableFlagSet = false,
            signingCertSha256 = "0000000000000000000000000000000000000000000000000000000000000000",
            isDebugBuild = false,
        )
        assertTrue(wrongSig.isTamperDetected)
    }
}
