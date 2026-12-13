package com.example.core.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import java.security.MessageDigest
import java.util.Locale

/**
 * Runtime APK integrity & tamper verification guard.
 * Verifies package identity, release non-debuggable flag, and signing certificate SHA-256
 * against the authorized ProphecyVerse signing identity without breaking valid official builds.
 */
object AppIntegrityGuard {
    private const val TAG = "AppIntegrityGuard"
    const val EXPECTED_PACKAGE_ID = "com.prophecy.verse"
    const val OFFICIAL_CERT_SHA256 = "1292ee05821473245f099cea3ae635541f0ce8ec33a395727b64e619a0f32f0d"

    data class IntegrityReport(
        val packageName: String,
        val isPackageValid: Boolean,
        val isDebuggableFlagSet: Boolean,
        val signingCertSha256: String,
        val isSignatureTrusted: Boolean,
        val isTamperDetected: Boolean,
    )

    @Volatile
    var lastReport: IntegrityReport? = null
        private set

    fun normalizeSha256(raw: String?): String =
        raw.orEmpty().trim().replace(":", "").lowercase(Locale.ROOT)

    fun evaluate(
        packageName: String,
        isDebuggableFlagSet: Boolean,
        signingCertSha256: String,
        isDebugBuild: Boolean = BuildConfig.DEBUG,
        trustedCertSha256: String = OFFICIAL_CERT_SHA256,
    ): IntegrityReport {
        val normCert = normalizeSha256(signingCertSha256)
        val normTrusted = normalizeSha256(trustedCertSha256)
        val packageOk = packageName == EXPECTED_PACKAGE_ID
        val sigOk = normCert.isNotEmpty() && normCert == normTrusted
        val debugTamper = !isDebugBuild && isDebuggableFlagSet
        val tampered = !packageOk || debugTamper || (!isDebugBuild && !sigOk)
        return IntegrityReport(
            packageName = packageName,
            isPackageValid = packageOk,
            isDebuggableFlagSet = isDebuggableFlagSet,
            signingCertSha256 = normCert,
            isSignatureTrusted = sigOk,
            isTamperDetected = tampered,
        )
    }

    @Suppress("DEPRECATION")
    fun readSigningCertSha256(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            }
            val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                pkgInfo.signatures?.firstOrNull()?.toByteArray()
            } ?: return ""
            val digest = MessageDigest.getInstance("SHA-256").digest(sigBytes)
            digest.joinToString("") { "%02x".format(it) }
        }.getOrDefault("")
    }

    fun verify(context: Context): IntegrityReport {
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val certSha = readSigningCertSha256(context)
        val report = evaluate(
            packageName = context.packageName,
            isDebuggableFlagSet = debuggable,
            signingCertSha256 = certSha,
        )
        lastReport = report
        if (report.isTamperDetected) {
            Log.w(
                TAG,
                "Integrity warning: pkgOk=${report.isPackageValid} debugFlag=${report.isDebuggableFlagSet} sigOk=${report.isSignatureTrusted}"
            )
        }
        return report
    }
}
