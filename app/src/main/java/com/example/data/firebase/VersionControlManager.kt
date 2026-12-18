package com.example.data.firebase

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.data.cloudflare.CloudflareApiClient
import com.example.data.metrics.DatabaseMetricsTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import org.json.JSONArray
import org.json.JSONObject

data class DownloadSource(
    val id: String = "",
    val enabled: Boolean = true,
    val label: String = "",
    val url: String = "",
    val priority: Int = 1,
    val isDirectApk: Boolean = false
)

data class ReleaseNotes(
    val bn: String = "",
    val en: String = ""
)

data class VersionControlConfig(
    val enabled: Boolean = true,
    val forceUpdate: Boolean = false,
    val latestVersionName: String = "3.0.1",
    val latestVersionCode: Int = 6,
    val minSupportedVersionCode: Int = 6,
    val packageName: String = "com.prophecy.verse",
    val downloads: List<DownloadSource> = emptyList(),
    val sha256: String = "",
    val signingCertificateSha256: String = "",
    val releaseNotes: ReleaseNotes = ReleaseNotes(),
    val updatedAt: Long = 0L,
    val updatedBy: String = ""
)

internal sealed class VersionConfigParseResult {
    data class Valid(val config: VersionControlConfig) : VersionConfigParseResult()
    data class Invalid(val field: String, val reason: String) : VersionConfigParseResult()
}

private fun parseFlexibleBoolean(value: Any?): Boolean? = when (value) {
    is Boolean -> value
    is Number -> when (value.toInt()) {
        1 -> true
        0 -> false
        else -> null
    }
    is String -> when (value.trim().lowercase()) {
        "true", "1", "yes" -> true
        "false", "0", "no" -> false
        else -> null
    }
    else -> null
}

private fun parsePositiveVersionInt(value: Any?): Int? {
    val numericLong: Long? = when (value) {
        is Int -> value.toLong()
        is Long -> value
        is Short -> value.toLong()
        is Byte -> value.toLong()
        is Double -> if (value.isFinite() && value % 1.0 == 0.0) value.toLong() else null
        is Float -> if (value.isFinite() && value % 1.0f == 0.0f) value.toLong() else null
        is Number -> value.toLong()
        is String -> value.trim().toLongOrNull()
        else -> null
    }
    return numericLong?.takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.toInt()
}

private fun parseDownloadPriority(value: Any?, defaultValue: Int = 10): Int = when (value) {
    is Number -> value.toInt()
    is String -> value.trim().toIntOrNull() ?: defaultValue
    else -> defaultValue
}

private fun parseValidHttpsUri(rawUrl: String): java.net.URI? {
    val clean = rawUrl.trim()
        .replace(Regex("\\s*\\(opens in a new tab\\)\\s*$", RegexOption.IGNORE_CASE), "")
        .trim()
        .replace(" ", "%20")
    if (clean.isEmpty()) return null
    val uri = runCatching { java.net.URI(clean) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    if (uri.host.isNullOrBlank()) return null
    return uri
}

private fun extractDownloadSourceFromMap(
    fallbackId: String,
    itemMap: Map<*, *>
): DownloadSource? {
    val isSourceEnabled = parseFlexibleBoolean(itemMap["enabled"]) ?: true
    if (!isSourceEnabled) return null
    val url = itemMap["url"]?.toString()?.trim().orEmpty()
    val uri = parseValidHttpsUri(url) ?: return null
    val id = itemMap["id"]?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackId
    val label = itemMap["label"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        ?: id.replaceFirstChar { it.uppercase() }
    val priority = parseDownloadPriority(itemMap["priority"], 10)
    val isDirect = parseFlexibleBoolean(
        itemMap["isDirectApk"] ?: itemMap["is_direct_apk"] ?: itemMap["direct_apk"] ?: itemMap["direct"]
    ) == true || uri.path?.endsWith(".apk", ignoreCase = true) == true
    return DownloadSource(
        id = id,
        enabled = true,
        label = label,
        url = url,
        priority = priority,
        isDirectApk = isDirect
    )
}

internal fun parseVersionControlConfig(
    rawData: Map<String, Any?>?,
    expectedPackageName: String = BuildConfig.APPLICATION_ID,
    currentVersionCode: Int = BuildConfig.VERSION_CODE,
    currentVersionName: String = BuildConfig.VERSION_NAME
): VersionConfigParseResult {
    if (rawData.isNullOrEmpty()) {
        return VersionConfigParseResult.Invalid("document", "Version configuration document is empty or missing")
    }

    val rawEnabled = rawData["popup_enabled"] ?: rawData["popupEnabled"] ?: rawData["enabled"]
    val enabled = if (rawEnabled != null) {
        parseFlexibleBoolean(rawEnabled)
            ?: return VersionConfigParseResult.Invalid("enabled", "Malformed enabled flag")
    } else {
        true
    }

    val expectedPkg = expectedPackageName.trim()
    val pkgName = (rawData["package_name"] ?: rawData["packageName"])
        ?.toString()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: return VersionConfigParseResult.Invalid(
            "package_name",
            "Missing package_name (expected $expectedPkg)"
        )

    if (pkgName != expectedPkg) {
        return VersionConfigParseResult.Invalid(
            "package_name",
            "Package mismatch: expected=$expectedPkg actual=$pkgName"
        )
    }

    val rawForce = rawData["force_update"] ?: rawData["forceUpdate"]
    val forceUpdate = if (rawForce != null) {
        parseFlexibleBoolean(rawForce) ?: false
    } else {
        false
    }

    if (!enabled) {
        val disabledLatest = parsePositiveVersionInt(
            rawData["latest_version_code"]
                ?: rawData["latestVersionCode"]
                ?: rawData["version_code"]
                ?: rawData["versionCode"]
        ) ?: currentVersionCode.coerceAtLeast(1)
        val disabledName = (rawData["latest_version_name"] ?: rawData["latestVersionName"])
            ?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: currentVersionName
        return VersionConfigParseResult.Valid(
            VersionControlConfig(
                enabled = false,
                forceUpdate = false,
                latestVersionName = disabledName,
                latestVersionCode = disabledLatest,
                minSupportedVersionCode = disabledLatest.coerceAtMost(currentVersionCode.coerceAtLeast(1)),
                packageName = pkgName
            )
        )
    }

    val latestCode = parsePositiveVersionInt(
        rawData["latest_version_code"]
            ?: rawData["latestVersionCode"]
            ?: rawData["version_code"]
            ?: rawData["versionCode"]
    ) ?: return VersionConfigParseResult.Invalid(
        "latest_version_code",
        "Missing or invalid latest_version_code"
    )

    val rawMinCode = rawData["min_supported_version_code"]
        ?: rawData["minSupportedVersionCode"]
        ?: rawData["minimum_version_code"]
        ?: rawData["minimumVersionCode"]
    val minCode = if (rawMinCode != null) {
        parsePositiveVersionInt(rawMinCode)
            ?: return VersionConfigParseResult.Invalid(
                "min_supported_version_code",
                "Invalid min_supported_version_code"
            )
    } else {
        1
    }

    if (minCode > latestCode) {
        return VersionConfigParseResult.Invalid(
            "min_supported_version_code",
            "min_supported_version_code ($minCode) exceeds latest_version_code ($latestCode)"
        )
    }

    val latestName = (rawData["latest_version_name"]
        ?: rawData["latestVersionName"]
        ?: rawData["version_name"]
        ?: rawData["versionName"])
        ?.toString()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: if (latestCode == currentVersionCode) currentVersionName else "v$latestCode"

    val sha256 = (rawData["artifact_sha256"] ?: rawData["sha256"])?.toString()?.trim().orEmpty()
    val signingCertificateSha256 = (rawData["signing_certificate_sha256"] ?: rawData["signingCertificateSha256"])
        ?.toString()?.trim().orEmpty()
    val updatedAt = parseAdminUpdatedAtMillis(rawData["updated_at"] ?: rawData["updatedAt"])
        .takeIf { it > 0L } ?: System.currentTimeMillis()
    val updatedBy = (rawData["updated_by"] ?: rawData["updatedBy"])?.toString()?.trim().orEmpty()

    if (!requiresDownloadMetadata(currentVersionCode, latestCode, minCode)) {
        return VersionConfigParseResult.Valid(
            VersionControlConfig(
                enabled = true,
                forceUpdate = forceUpdate,
                latestVersionName = latestName,
                latestVersionCode = latestCode,
                minSupportedVersionCode = minCode,
                packageName = pkgName,
                sha256 = sha256,
                signingCertificateSha256 = signingCertificateSha256,
                updatedAt = updatedAt,
                updatedBy = updatedBy
            )
        )
    }

    val releaseNotesRaw = (rawData["release_notes"] ?: rawData["releaseNotes"]) as? Map<*, *>
    val releaseNotesString = ((rawData["release_notes"] ?: rawData["releaseNotes"]) as? String)
        ?.trim()?.takeIf { it.isNotEmpty() }
    val bnNotes = releaseNotesRaw?.get("bn")?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        ?: rawData["release_notes_bn"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        ?: "Prophecy Verse V3"
    val enNotes = releaseNotesRaw?.get("en")?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        ?: rawData["release_notes_en"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        ?: rawData["update_message"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        ?: releaseNotesString
        ?: "A new version of Prophecy Verse is available."

    val downloadsList = mutableListOf<DownloadSource>()
    val rawDownloads = rawData["downloads"] ?: rawData["update_sources"] ?: rawData["updateSources"]
    when (rawDownloads) {
        is Map<*, *> -> {
            if (rawDownloads.containsKey("url")) {
                extractDownloadSourceFromMap("direct", rawDownloads)?.let(downloadsList::add)
            } else {
                rawDownloads.forEach { (key, value) ->
                    val itemMap = value as? Map<*, *> ?: return@forEach
                    val id = key?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: "source"
                    extractDownloadSourceFromMap(id, itemMap)?.let(downloadsList::add)
                }
            }
        }
        is List<*> -> {
            rawDownloads.forEachIndexed { idx, value ->
                val itemMap = value as? Map<*, *> ?: return@forEachIndexed
                extractDownloadSourceFromMap("source_${idx + 1}", itemMap)?.let(downloadsList::add)
            }
        }
    }

    if (downloadsList.isEmpty()) {
        val fallbackUrl = (rawData["apk_url"]
            ?: rawData["direct_apk_url"]
            ?: rawData["download_url"]
            ?: rawData["url"])?.toString()?.trim().orEmpty()
        val fallbackUri = parseValidHttpsUri(fallbackUrl)
        if (fallbackUri != null) {
            val isDirect = rawData["apk_url"] != null ||
                rawData["direct_apk_url"] != null ||
                fallbackUri.path?.endsWith(".apk", ignoreCase = true) == true
            downloadsList.add(
                DownloadSource(
                    id = "primary",
                    enabled = true,
                    label = if (isDirect) "Direct APK Download" else "Official Download",
                    url = fallbackUrl,
                    priority = 1,
                    isDirectApk = isDirect
                )
            )
        }
    }

    val telegramUrl = (rawData["telegram_url"] ?: rawData["telegramUrl"])?.toString()?.trim().orEmpty()
    if (parseValidHttpsUri(telegramUrl) != null && downloadsList.none { it.url == telegramUrl }) {
        downloadsList.add(
            DownloadSource(
                id = "telegram",
                enabled = true,
                label = "Go to Telegram",
                url = telegramUrl,
                priority = 50,
                isDirectApk = false
            )
        )
    }
    val websiteUrl = (rawData["website_url"] ?: rawData["websiteUrl"])?.toString()?.trim().orEmpty()
    if (parseValidHttpsUri(websiteUrl) != null && downloadsList.none { it.url == websiteUrl }) {
        downloadsList.add(
            DownloadSource(
                id = "website",
                enabled = true,
                label = "Go to Website",
                url = websiteUrl,
                priority = 60,
                isDirectApk = false
            )
        )
    }

    val dedupedDownloads = downloadsList
        .distinctBy { it.url }
        .sortedBy { it.priority }

    if (dedupedDownloads.isEmpty()) {
        return VersionConfigParseResult.Invalid(
            "downloads",
            "Version configuration for code $latestCode has no enabled HTTPS download sources"
        )
    }

    return VersionConfigParseResult.Valid(
        VersionControlConfig(
            enabled = true,
            forceUpdate = forceUpdate,
            latestVersionName = latestName,
            latestVersionCode = latestCode,
            minSupportedVersionCode = minCode,
            packageName = pkgName,
            downloads = dedupedDownloads,
            sha256 = sha256,
            signingCertificateSha256 = signingCertificateSha256,
            releaseNotes = ReleaseNotes(bn = bnNotes, en = enNotes),
            updatedAt = updatedAt,
            updatedBy = updatedBy
        )
    )
}

internal fun parseAdminUpdatedAtMillis(value: Any?): Long = when (value) {
    is Number -> value.toLong()
    else -> 0L
}

internal fun requiresDownloadMetadata(currentCode: Int, latestCode: Int, minimumCode: Int): Boolean =
    currentCode < latestCode || currentCode < minimumCode

internal fun verificationFailureFallback(
    cachedState: VersionCheckState?,
    defaultConfig: VersionControlConfig
): VersionCheckState = cachedState ?: VersionCheckState.UpToDate(defaultConfig)

sealed class VersionCheckState {
    data object Checking : VersionCheckState()
    data class UpToDate(val config: VersionControlConfig) : VersionCheckState()
    data class OptionalUpdate(val config: VersionControlConfig) : VersionCheckState()
    data class ForceUpdate(val config: VersionControlConfig) : VersionCheckState()
    data class VerificationFailed(
        val message: String,
        val isNetworkError: Boolean
    ) : VersionCheckState()
}

internal enum class VersionVerificationFailureKind {
    RESOURCE_EXHAUSTED, PERMISSION, UNAVAILABLE, NETWORK, TIMEOUT, AUTHENTICATION, CONFIGURATION,
    NOT_FOUND, CANCELLED, PARSING, UNEXPECTED
}

internal data class VersionVerificationFailure(
    val kind: VersionVerificationFailureKind,
    val userMessage: String,
    val isNetworkError: Boolean,
    val firebaseCode: String?,
    val exceptionClass: String,
    val rootCauseClass: String
)

internal fun classifyVersionVerificationFailure(error: Throwable): VersionVerificationFailure {
    if (error is CancellationException) throw error
    val rootCause = generateSequence(error) { it.cause }.last()
    val kind = when {
        rootCause is SocketTimeoutException -> VersionVerificationFailureKind.TIMEOUT
        rootCause is UnknownHostException || rootCause is ConnectException -> VersionVerificationFailureKind.NETWORK
        rootCause is SSLException || rootCause is CertificateException -> VersionVerificationFailureKind.NETWORK
        error is IllegalArgumentException -> VersionVerificationFailureKind.PARSING
        else -> VersionVerificationFailureKind.UNEXPECTED
    }
    val message = when (kind) {
        VersionVerificationFailureKind.NETWORK -> "Unable to reach the version service. Check your connection and retry."
        VersionVerificationFailureKind.TIMEOUT -> "The version service timed out. Check your connection and retry."
        VersionVerificationFailureKind.PARSING -> "Version configuration is invalid. Retry later."
        else -> "Version verification failed unexpectedly. Retry later."
    }
    return VersionVerificationFailure(
        kind, message,
        kind == VersionVerificationFailureKind.NETWORK || kind == VersionVerificationFailureKind.TIMEOUT,
        null, error.javaClass.simpleName, rootCause.javaClass.simpleName
    )
}

sealed class ApkDownloadState {
    data object Idle : ApkDownloadState()
    data class Downloading(val progressPercent: Int, val bytesDownloaded: Long, val totalBytes: Long) : ApkDownloadState()
    data object Verifying : ApkDownloadState()
    data class ReadyToInstall(val apkFile: File) : ApkDownloadState()
    data class Error(val message: String) : ApkDownloadState()
}

class VersionControlManager private constructor(private val context: Context) {
    private val metricsTracker: DatabaseMetricsTracker = DatabaseMetricsTracker.getInstance()
    private val scope = CoroutineScope(Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val _versionState = MutableStateFlow<VersionCheckState>(VersionCheckState.Checking)
    val versionState: StateFlow<VersionCheckState> = _versionState.asStateFlow()
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private var networkCallbackRegistered = false
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            checkForUpdates(force = false)
        }
    }

    init {
        readCachedVerification()?.let { _versionState.value = it }
        try {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "Could not register background version-refresh callback", e)
        }
    }

    fun stopMonitoring() {
        if (networkCallbackRegistered) {
            runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
            networkCallbackRegistered = false
        }
        activeCheckJob?.cancel()
        activeCheckJob = null
        activeDownloadJob?.cancel()
        activeDownloadJob = null
    }

    private val _apkDownloadState = MutableStateFlow<ApkDownloadState>(ApkDownloadState.Idle)
    val apkDownloadState: StateFlow<ApkDownloadState> = _apkDownloadState.asStateFlow()

    private var activeDownloadJob: Job? = null
    private var activeCheckJob: Job? = null
    @Volatile
    private var lastServerCheckCompletedElapsedMs: Long = -1L

    val currentVersionCode: Int
        get() = BuildConfig.VERSION_CODE

    val currentVersionName: String
        get() = BuildConfig.VERSION_NAME

    fun getDefaultConfig(): VersionControlConfig {
        return VersionControlConfig(
            enabled = false,
            forceUpdate = false,
            latestVersionName = BuildConfig.VERSION_NAME,
            latestVersionCode = BuildConfig.VERSION_CODE,
            minSupportedVersionCode = BuildConfig.VERSION_CODE,
            packageName = BuildConfig.APPLICATION_ID,
            downloads = emptyList(),
            sha256 = "",
            releaseNotes = ReleaseNotes(),
            updatedAt = System.currentTimeMillis(),
            updatedBy = "system_default"
        )
    }

    fun checkForUpdates(force: Boolean = false) {
        if (activeCheckJob?.isActive == true) {
            metricsTracker.recordDuplicateRequestPrevented()
            return
        }
        if (!force && hasFreshSessionCheck()) {
            val freshCached = readFreshCachedVerification()
            if (freshCached != null) {
                if (_versionState.value != freshCached) {
                    _versionState.value = freshCached
                }
                metricsTracker.recordFirestoreCacheHit()
                return
            }
        }
        activeCheckJob = scope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            logVersionCheck("START", startedAt)
            try {
                val resp = CloudflareApiClient.get(context, "/v1/app-config/version-control", authenticated = false)
                val vcJson = resp.optJSONObject("versionControl")
                if (!resp.optBoolean("ok", false) || vcJson == null) {
                    logVersionCheck("FAILED", startedAt, message = resp.optString("error", "DOCUMENT_NOT_FOUND"))
                    _versionState.value = readCachedVerification()
                        ?: VersionCheckState.UpToDate(getDefaultConfig())
                    return@launch
                }
                val rawMap = jsonObjectToMap(vcJson)
                when (val parsed = parseVersionControlConfig(
                    rawData = rawMap,
                    expectedPackageName = BuildConfig.APPLICATION_ID,
                    currentVersionCode = currentVersionCode,
                    currentVersionName = currentVersionName
                )) {
                    is VersionConfigParseResult.Invalid -> {
                        Log.w(
                            TAG,
                            "[VERSION_CHECK] invalid_config field=${parsed.field} reason=${parsed.reason} installedCode=$currentVersionCode expectedPackage=${BuildConfig.APPLICATION_ID}"
                        )
                        logVersionCheck("INVALID_CONFIG", startedAt, message = "${parsed.field}:${parsed.reason}")
                        _versionState.value = verificationFailureFallback(readCachedVerification(), getDefaultConfig())
                    }
                    is VersionConfigParseResult.Valid -> {
                        lastServerCheckCompletedElapsedMs = SystemClock.elapsedRealtime()
                        val evaluated = evaluateVersionState(currentVersionCode, parsed.config)
                        publishVerifiedState(evaluated)
                        logVersionCheck(
                            "SUCCESS",
                            startedAt,
                            message = "${evaluated::class.simpleName}_latest_${parsed.config.latestVersionCode}_min_${parsed.config.minSupportedVersionCode}"
                        )
                    }
                }
            } catch (e: CancellationException) {
                logVersionCheck("CANCELLED", startedAt, message = "CancellationException")
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to verify version configuration", e)
                val failure = classifyVersionVerificationFailure(e)
                logVersionCheck("FAILED", startedAt, failure)
                _versionState.value = verificationFailureFallback(readCachedVerification(), getDefaultConfig())
            }
        }
    }

    private fun jsonObjectToMap(obj: JSONObject): Map<String, Any?> {
        val map = mutableMapOf<String, Any?>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            map[k] = when (v) {
                JSONObject.NULL -> null
                is JSONObject -> jsonObjectToMap(v)
                is JSONArray -> (0 until v.length()).map { i ->
                    val item = v.opt(i)
                    if (item is JSONObject) jsonObjectToMap(item) else item
                }
                else -> v
            }
        }
        return map
    }

    private fun logVersionCheck(
        result: String,
        startedAt: Long,
        failure: VersionVerificationFailure? = null,
        message: String? = null
    ) {
        val duration = SystemClock.elapsedRealtime() - startedAt
        Log.i(
            TAG,
            "[VERSION_CHECK] result=$result provider=cloudflare package=${BuildConfig.APPLICATION_ID} " +
                "path=/v1/app-config/version-control durationMs=$duration " +
                "exception=${failure?.exceptionClass ?: "none"} " +
                "installedCode=$currentVersionCode finalState=${message ?: failure?.kind?.name ?: "CHECKING"}"
        )
    }

    /**
     * Downloads an APK file from a direct link, validates APK package ID & numeric version code,
     * and delegates signing continuity checks to Android's package installer.
     */
    fun startDirectApkDownload(source: DownloadSource, expectedConfig: VersionControlConfig) {
        val sourceUri = runCatching { Uri.parse(source.url) }.getOrNull()
        if (sourceUri?.scheme != "https" || sourceUri.host.isNullOrBlank()) {
            _apkDownloadState.value = ApkDownloadState.Error("Update sources must use HTTPS.")
            return
        }
        if (!source.isDirectApk && sourceUri.path?.endsWith(".apk", ignoreCase = true) != true) {
            openExternalUrl(source.url)
            return
        }
        activeDownloadJob?.cancel()
        activeDownloadJob = scope.launch {
            _apkDownloadState.value = ApkDownloadState.Downloading(0, 0, 0)
            try {
                val apkDir = File(context.cacheDir, "updates").apply { if (!exists()) mkdirs() }
                val targetFile = File(apkDir, "ProphecyVerse_v${expectedConfig.latestVersionName}.apk")
                val partFile = File(apkDir, "ProphecyVerse_v${expectedConfig.latestVersionName}.apk.part")
                if (targetFile.exists()) targetFile.delete()

                val existingBytes = if (partFile.exists() && partFile.length() > 0L) partFile.length() else 0L
                val requestBuilder = Request.Builder()
                    .url(source.url)
                    .header("User-Agent", "ProphecyVerse/${BuildConfig.VERSION_NAME} (Android)")
                if (existingBytes > 0L) {
                    requestBuilder.header("Range", "bytes=$existingBytes-")
                }

                var downloaded = 0L
                var totalBytes = -1L

                com.example.data.remote.NetworkModule.downloadOkHttpClient.newCall(requestBuilder.build()).execute().use { initialResponse ->
                    val response = if (initialResponse.code == 416 && existingBytes > 0L) {
                        initialResponse.close()
                        partFile.delete()
                        val retryReq = Request.Builder()
                            .url(source.url)
                            .header("User-Agent", "ProphecyVerse/${BuildConfig.VERSION_NAME} (Android)")
                            .build()
                        com.example.data.remote.NetworkModule.downloadOkHttpClient.newCall(retryReq).execute()
                    } else {
                        initialResponse
                    }

                    if (!response.isSuccessful) {
                        _apkDownloadState.value = ApkDownloadState.Error("Download server returned HTTP ${response.code}.")
                        return@launch
                    }
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    if (contentType.contains("text/html")) {
                        _apkDownloadState.value = ApkDownloadState.Error("Download link returned a web page instead of an APK file.")
                        return@launch
                    }

                    val body = response.body ?: throw IllegalStateException("Empty download body")
                    val isPartial = response.code == 206 && existingBytes > 0L
                    if (!isPartial && partFile.exists()) {
                        partFile.delete()
                    }
                    val baseOffset = if (isPartial) existingBytes else 0L
                    val remainingLength = body.contentLength()
                    totalBytes = if (remainingLength > 0L) baseOffset + remainingLength else -1L
                    downloaded = baseOffset

                    var lastUiUpdateMs = 0L
                    body.byteStream().use { inputStream ->
                        java.io.BufferedOutputStream(FileOutputStream(partFile, isPartial), 64 * 1024).use { outputStream ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = inputStream.read(buffer)
                                if (read == -1) break
                                outputStream.write(buffer, 0, read)
                                downloaded += read

                                val now = SystemClock.elapsedRealtime()
                                if (now - lastUiUpdateMs >= 250L) {
                                    lastUiUpdateMs = now
                                    val percent = if (totalBytes > 0L) ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
                                    _apkDownloadState.value = ApkDownloadState.Downloading(percent, downloaded, totalBytes)
                                }
                            }
                            outputStream.flush()
                        }
                    }

                    val finalPercent = if (totalBytes > 0L) ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100) else 100
                    _apkDownloadState.value = ApkDownloadState.Downloading(finalPercent, downloaded, totalBytes)

                    if (downloaded <= 0L || (totalBytes > 0L && downloaded < totalBytes)) {
                        _apkDownloadState.value = ApkDownloadState.Error("Download interrupted (${downloaded}/${totalBytes} bytes). Tap Retry to resume.")
                        return@launch
                    }
                }

                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                _apkDownloadState.value = ApkDownloadState.Verifying

                // Verify package ID using package manager
                val pm = context.packageManager
                val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(targetFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(targetFile.absolutePath, 0)
                }

                if (archiveInfo == null) {
                    targetFile.delete()
                    _apkDownloadState.value = ApkDownloadState.Error("Downloaded file is not a valid Android APK.")
                    return@launch
                }

                val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    archiveInfo.longVersionCode
                } else {
                    @Suppress("DEPRECATION") archiveInfo.versionCode.toLong()
                }
                if (archiveInfo.packageName != expectedConfig.packageName) {
                    targetFile.delete()
                    _apkDownloadState.value = ApkDownloadState.Error(
                        "Package mismatch: expected ${expectedConfig.packageName}, found ${archiveInfo.packageName}."
                    )
                    return@launch
                }
                if (archiveVersionCode < currentVersionCode.toLong()) {
                    targetFile.delete()
                    _apkDownloadState.value = ApkDownloadState.Error(
                        "Downloaded APK version ($archiveVersionCode) is older than installed ($currentVersionCode)."
                    )
                    return@launch
                }

                // The Android package installer verifies signing-certificate continuity when
                // installing over this app. Do not require an admin-maintained certificate hash.
                _apkDownloadState.value = ApkDownloadState.ReadyToInstall(targetFile)
                withContext(Dispatchers.Main) {
                    launchPackageInstaller(targetFile)
                }

            } catch (e: Exception) {
                Log.e(TAG, "Direct APK download failed", e)
                _apkDownloadState.value = ApkDownloadState.Error(e.localizedMessage ?: "Download failed.")
            }
        }
    }

    fun cancelApkDownload() {
        activeDownloadJob?.cancel()
        _apkDownloadState.value = ApkDownloadState.Idle
    }

    fun openExternalUrl(url: String) {
        if (url.isBlank()) return
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open URL: $url", e)
        }
    }

    fun launchPackageInstaller(apkFile: File) {
        if (!apkFile.exists()) {
            _apkDownloadState.value = ApkDownloadState.Error("Verified APK file is no longer available. Download it again.")
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                val permIntent = Intent(
                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(permIntent)
                _apkDownloadState.value = ApkDownloadState.Error("Please allow 'Install unknown apps' for Prophecy Verse, then tap Install again.")
                return
            }
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch package installer", e)
            _apkDownloadState.value = ApkDownloadState.Error(
                "Android could not open the package installer: ${e.localizedMessage ?: "unknown installer error"}"
            )
        }
    }

    companion object {
        private const val TAG = "VersionControlManager"
        private const val VERSION_CHECK_TTL_MS = 5 * 60 * 1000L

        @Volatile
        private var instance: VersionControlManager? = null

        fun getInstance(context: Context): VersionControlManager {
            return instance ?: synchronized(this) {
                instance ?: VersionControlManager(context.applicationContext).also { instance = it }
            }
        }

        fun evaluateVersionState(currentCode: Int, config: VersionControlConfig?): VersionCheckState {
            if (config == null) {
                return VersionCheckState.VerificationFailed(
                    message = "Version configuration is unavailable or invalid",
                    isNetworkError = false
                )
            }
            if (!config.enabled) return VersionCheckState.UpToDate(config)
            return when {
                currentCode < config.minSupportedVersionCode -> VersionCheckState.ForceUpdate(config)
                config.forceUpdate && currentCode < config.latestVersionCode -> VersionCheckState.ForceUpdate(config)
                currentCode < config.latestVersionCode -> VersionCheckState.OptionalUpdate(config)
                else -> VersionCheckState.UpToDate(config)
            }
        }
    }

    private fun hasFreshSessionCheck(): Boolean {
        val last = lastServerCheckCompletedElapsedMs
        return last >= 0L && (SystemClock.elapsedRealtime() - last) < VERSION_CHECK_TTL_MS
    }

    private fun publishVerifiedState(state: VersionCheckState) {
        _versionState.value = state
        val config = when (state) {
            is VersionCheckState.UpToDate -> state.config
            is VersionCheckState.OptionalUpdate -> state.config
            is VersionCheckState.ForceUpdate -> state.config
            else -> return
        }
        val downloads = JSONArray().apply {
            config.downloads.forEach { source -> put(JSONObject()
                .put("id", source.id).put("enabled", source.enabled).put("label", source.label)
                .put("url", source.url).put("priority", source.priority).put("direct", source.isDirectApk))
        } }
        context.getSharedPreferences("version_control_verification", Context.MODE_PRIVATE).edit()
            .putString("state", when (state) {
                is VersionCheckState.ForceUpdate -> "force"
                is VersionCheckState.OptionalUpdate -> "optional"
                else -> "current"
            })
            .putBoolean("enabled", config.enabled).putBoolean("force", config.forceUpdate)
            .putString("name", config.latestVersionName).putInt("code", config.latestVersionCode)
            .putInt("minimum", config.minSupportedVersionCode).putString("package", config.packageName)
            .putString("downloads", downloads.toString()).putString("notesBn", config.releaseNotes.bn)
            .putString("notesEn", config.releaseNotes.en).putString("sha256", config.sha256)
            .putString("cert", config.signingCertificateSha256).putLong("updated", config.updatedAt)
            .putString("updatedBy", config.updatedBy)
            .putLong("checkedAt", System.currentTimeMillis())
            .putInt("installedCode", currentVersionCode)
            .apply()
    }

    private fun readFreshCachedVerification(now: Long = System.currentTimeMillis()): VersionCheckState? {
        val prefs = context.getSharedPreferences("version_control_verification", Context.MODE_PRIVATE)
        val checkedAt = prefs.getLong("checkedAt", 0L)
        val installedCode = prefs.getInt("installedCode", -1)
        if (checkedAt <= 0L || installedCode != currentVersionCode) return null
        if (now - checkedAt >= VERSION_CHECK_TTL_MS) return null
        return readCachedVerification()
    }

    private fun readCachedVerification(): VersionCheckState? = runCatching {
        val prefs = context.getSharedPreferences("version_control_verification", Context.MODE_PRIVATE)
        val type = prefs.getString("state", null) ?: return null
        if (type !in setOf("force", "optional", "current")) return null
        val pkgName = prefs.getString("package", BuildConfig.APPLICATION_ID)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: BuildConfig.APPLICATION_ID
        if (pkgName != BuildConfig.APPLICATION_ID) return null
        val items = JSONArray(prefs.getString("downloads", "[]"))
        val downloads = (0 until items.length()).mapNotNull { i -> items.optJSONObject(i)?.let { item ->
            val url = item.optString("url").trim()
            if (parseValidHttpsUri(url) == null) return@let null
            DownloadSource(item.optString("id"), item.optBoolean("enabled", true), item.optString("label"),
                url, item.optInt("priority", 10), item.optBoolean("direct", false))
        } }
        val config = VersionControlConfig(
            enabled = prefs.getBoolean("enabled", true), forceUpdate = prefs.getBoolean("force", false),
            latestVersionName = prefs.getString("name", currentVersionName) ?: currentVersionName,
            latestVersionCode = prefs.getInt("code", currentVersionCode),
            minSupportedVersionCode = prefs.getInt("minimum", currentVersionCode),
            packageName = pkgName,
            downloads = downloads, sha256 = prefs.getString("sha256", "") ?: "",
            signingCertificateSha256 = prefs.getString("cert", "") ?: "",
            releaseNotes = ReleaseNotes(prefs.getString("notesBn", "") ?: "", prefs.getString("notesEn", "") ?: ""),
            updatedAt = prefs.getLong("updated", 0L), updatedBy = prefs.getString("updatedBy", "") ?: ""
        )
        if (requiresDownloadMetadata(currentVersionCode, config.latestVersionCode, config.minSupportedVersionCode) &&
            config.enabled && downloads.isEmpty()
        ) {
            return null
        }
        evaluateVersionState(currentVersionCode, config)
    }.getOrNull()
}
