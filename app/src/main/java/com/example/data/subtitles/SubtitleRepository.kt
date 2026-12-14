package com.example.data.subtitles

import android.content.Context
import com.example.data.cloudflare.CloudflareApiClient
import com.example.player.PlayerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class SubtitleConfigInfo(
    val provider: String = "speechmatics",
    val speechmaticsEnabled: Boolean = false,
    val status: String = "MISSING_CREDENTIALS",
    val supportedFormats: List<String> = listOf("srt", "vtt"),
    val aiGenerationRequiresPremium: Boolean = true
)

data class SubtitleLanguageOption(
    val code: String,
    val name: String,
    val speechmaticsSupported: Boolean
)

data class SubtitleLibraryItem(
    val id: String,
    val titleId: String,
    val titleName: String,
    val episodeId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val language: String,
    val languageName: String,
    val source: String,
    val provider: String,
    val format: String,
    val isPremiumOnly: Boolean,
    val contentUrl: String,
    val externalUrl: String?
)

data class SubtitleJobStatus(
    val jobId: String,
    val status: String,
    val language: String = "",
    val subtitleId: String? = null,
    val subtitle: SubtitleLibraryItem? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null
)

object SubtitleRepository {
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val http: OkHttpClient get() = CloudflareApiClient.httpClient
    private val episodeSubtitlesCache = ConcurrentHashMap<String, List<SubtitleLibraryItem>>()

    suspend fun loadEpisodeSubtitles(
        context: Context,
        titleId: String,
        titleName: String,
        episodeId: String,
        episodeNumber: Int,
        language: String = "all",
        forceRefresh: Boolean = false
    ): List<SubtitleLibraryItem> = withContext(Dispatchers.IO) {
        val normLang = language.trim().lowercase(Locale.ROOT).ifBlank { "all" }
        val cacheKey = "${titleId.trim()}|${episodeId.trim()}|$episodeNumber|$normLang"
        if (!forceRefresh) {
            episodeSubtitlesCache[cacheKey]?.let { return@withContext it }
        }
        val merged = LinkedHashMap<String, SubtitleLibraryItem>()
        if (titleId.isNotBlank() || episodeId.isNotBlank()) {
            val byIds = searchSubtitles(
                context = context,
                query = "",
                language = normLang,
                episodeNumber = episodeNumber.takeIf { it > 0 },
                titleId = titleId.takeIf { it.isNotBlank() }
            )
            byIds.forEach { merged[it.id] = it }
        }
        if (titleName.isNotBlank()) {
            val byName = searchSubtitles(
                context = context,
                query = titleName.trim(),
                language = normLang,
                episodeNumber = episodeNumber.takeIf { it > 0 },
                titleId = null
            )
            byName.forEach { merged.putIfAbsent(it.id, it) }
        }
        val result = merged.values.toList()
        if (result.isNotEmpty() || forceRefresh) {
            episodeSubtitlesCache[cacheKey] = result
        }
        result
    }

    fun cacheSubtitleItem(
        titleId: String,
        episodeId: String,
        episodeNumber: Int,
        language: String,
        item: SubtitleLibraryItem
    ) {
        val normLang = language.trim().lowercase(Locale.ROOT).ifBlank { "all" }
        listOf(
            "${titleId.trim()}|${episodeId.trim()}|$episodeNumber|$normLang",
            "${titleId.trim()}|${episodeId.trim()}|$episodeNumber|all"
        ).forEach { key ->
            val current = episodeSubtitlesCache[key].orEmpty()
            if (current.none { it.id == item.id }) {
                episodeSubtitlesCache[key] = listOf(item) + current
            }
        }
    }

    suspend fun downloadUrlToLocalSubtitleFile(
        context: Context,
        cacheKey: String,
        url: String,
        lang: String
    ): File? = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return@withContext null
        if (cleanUrl.startsWith("file://")) {
            val f = runCatching { File(java.net.URI(cleanUrl)) }.getOrNull()
            return@withContext f?.takeIf { it.exists() && it.length() > 0L }
        }
        if (cleanUrl.startsWith("/")) {
            val f = File(cleanUrl)
            return@withContext f.takeIf { it.exists() && it.length() > 0L }
        }
        val cacheDir = File(context.filesDir, "subtitles_cache").apply { mkdirs() }
        val safeKey = cacheKey.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80).ifBlank { "sub" }
        val safeLang = normalizeFileLang(lang)
        val ext = if (cleanUrl.substringBefore('?').lowercase(Locale.ROOT).endsWith(".vtt")) "vtt" else "srt"
        val targetFile = File(cacheDir, "${safeKey}_${safeLang}.$ext")
        if (targetFile.exists() && targetFile.length() > 0L) {
            return@withContext targetFile
        }
        val tmpFile = File(cacheDir, "${safeKey}_${safeLang}.$ext.tmp")
        val fullUrl = if (cleanUrl.startsWith("http")) cleanUrl else "${CloudflareApiClient.BASE_URL}$cleanUrl"
        runCatching {
            val builder = Request.Builder().url(fullUrl).get()
            if (fullUrl.startsWith(CloudflareApiClient.BASE_URL)) {
                authHeaders(context, builder)
            }
            http.newCall(builder.build()).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val content = res.body?.string().orEmpty()
                if (content.isBlank()) return@withContext null
                tmpFile.writeText(content)
                if (targetFile.exists()) targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                targetFile
            }
        }.getOrElse {
            runCatching { tmpFile.delete() }
            null
        }
    }

    suspend fun downloadToLocalSubtitleFile(
        context: Context,
        subtitle: SubtitleLibraryItem,
        format: String = "srt"
    ): File? {
        val url = if (!subtitle.isPremiumOnly && !subtitle.externalUrl.isNullOrBlank()) {
            subtitle.externalUrl
        } else {
            val path = subtitle.contentUrl.let { if (it.startsWith("http")) it else "${CloudflareApiClient.BASE_URL}$it" }
            "$path?format=$format"
        }
        return downloadUrlToLocalSubtitleFile(
            context = context,
            cacheKey = "${subtitle.titleId}_${subtitle.episodeId}_${subtitle.id}",
            url = url,
            lang = subtitle.language
        )
    }

    private fun authHeaders(context: Context, builder: Request.Builder): Request.Builder {
        CloudflareApiClient.getToken(context)?.takeIf { it.isNotBlank() }?.let {
            builder.header("Authorization", "Bearer $it")
        }
        return builder
    }

    suspend fun getConfig(context: Context): SubtitleConfigInfo = withContext(Dispatchers.IO) {
        val req = authHeaders(context, Request.Builder().url("${CloudflareApiClient.BASE_URL}/v1/subtitles/config").get()).build()
        runCatching {
            http.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                val d = obj.optJSONObject("data") ?: JSONObject()
                SubtitleConfigInfo(
                    provider = d.optString("provider", "speechmatics"),
                    speechmaticsEnabled = d.optBoolean("speechmaticsEnabled", false),
                    status = d.optString("status", "MISSING_CREDENTIALS"),
                    aiGenerationRequiresPremium = d.optBoolean("aiGenerationRequiresPremium", true)
                )
            }
        }.getOrDefault(SubtitleConfigInfo())
    }

    suspend fun getLanguages(context: Context): List<SubtitleLanguageOption> = withContext(Dispatchers.IO) {
        val req = authHeaders(context, Request.Builder().url("${CloudflareApiClient.BASE_URL}/v1/subtitles/languages").get()).build()
        runCatching {
            http.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                val arr = obj.optJSONObject("data")?.optJSONArray("languages") ?: JSONArray()
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    SubtitleLanguageOption(
                        code = o.optString("code"),
                        name = o.optString("name"),
                        speechmaticsSupported = o.optBoolean("speechmaticsSupported", true)
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun searchSubtitles(
        context: Context,
        query: String,
        language: String = "all",
        episodeNumber: Int? = null,
        titleId: String? = null
    ): List<SubtitleLibraryItem> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            if (query.isNotBlank()) put("query", query.trim())
            if (language.isNotBlank()) put("language", language)
            if (episodeNumber != null && episodeNumber > 0) put("episodeNumber", episodeNumber)
            if (!titleId.isNullOrBlank()) put("titleId", titleId)
        }
        val req = authHeaders(
            context,
            Request.Builder()
                .url("${CloudflareApiClient.BASE_URL}/v1/subtitles/search")
                .post(body.toString().toRequestBody(JSON_MEDIA))
        ).build()
        runCatching {
            http.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                val arr = obj.optJSONObject("data")?.optJSONArray("items") ?: JSONArray()
                (0 until arr.length()).mapNotNull { parseItem(arr.optJSONObject(it)) }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun requestAiGeneration(
        context: Context,
        titleId: String,
        titleName: String,
        episodeId: String,
        seasonNumber: Int,
        episodeNumber: Int,
        language: String,
        mediaUrl: String
    ): SubtitleJobStatus = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("titleId", titleId)
            put("titleName", titleName)
            put("episodeId", episodeId)
            put("seasonNumber", seasonNumber)
            put("episodeNumber", episodeNumber)
            put("language", language)
            put("mediaUrl", mediaUrl)
        }
        val req = authHeaders(
            context,
            Request.Builder()
                .url("${CloudflareApiClient.BASE_URL}/v1/subtitles/request")
                .post(body.toString().toRequestBody(JSON_MEDIA))
        ).build()
        runCatching {
            http.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
                if (!obj.optBoolean("ok", false)) {
                    return@withContext SubtitleJobStatus(
                        jobId = "",
                        status = "FAILED",
                        language = language,
                        errorCode = obj.optString("code", "REQUEST_FAILED"),
                        errorMessage = obj.optString("error", "Subtitle generation unavailable")
                    )
                }
                val d = obj.optJSONObject("data") ?: JSONObject()
                SubtitleJobStatus(
                    jobId = d.optString("jobId"),
                    status = d.optString("status", "PROCESSING"),
                    language = d.optString("language", language),
                    subtitleId = d.optString("subtitleId").takeIf { it.isNotBlank() },
                    subtitle = parseItem(d.optJSONObject("subtitle")),
                    errorCode = d.optString("errorCode").takeIf { it.isNotBlank() },
                    errorMessage = d.optString("errorMessage").takeIf { it.isNotBlank() }
                )
            }
        }.getOrElse { e ->
            SubtitleJobStatus(jobId = "", status = "FAILED", language = language, errorMessage = e.message)
        }
    }

    suspend fun getJobStatus(context: Context, jobId: String): SubtitleJobStatus = withContext(Dispatchers.IO) {
        val req = authHeaders(
            context,
            Request.Builder().url("${CloudflareApiClient.BASE_URL}/v1/subtitles/status/$jobId").get()
        ).build()
        runCatching {
            http.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                val d = obj.optJSONObject("data") ?: JSONObject()
                SubtitleJobStatus(
                    jobId = d.optString("jobId", jobId),
                    status = d.optString("status", "PROCESSING"),
                    language = d.optString("language"),
                    subtitleId = d.optString("subtitleId").takeIf { it.isNotBlank() },
                    subtitle = parseItem(d.optJSONObject("subtitle")),
                    errorCode = d.optString("errorCode").takeIf { it.isNotBlank() },
                    errorMessage = d.optString("errorMessage").takeIf { it.isNotBlank() }
                )
            }
        }.getOrElse { e ->
            SubtitleJobStatus(jobId = jobId, status = "FAILED", errorMessage = e.message)
        }
    }

    suspend fun fetchSubtitleContent(context: Context, subtitle: SubtitleLibraryItem, format: String = "srt"): String? =
        withContext(Dispatchers.IO) {
            val targetUrl = if (!subtitle.isPremiumOnly && !subtitle.externalUrl.isNullOrBlank()) {
                subtitle.externalUrl
            } else {
                val path = subtitle.contentUrl.let { if (it.startsWith("http")) it else "${CloudflareApiClient.BASE_URL}$it" }
                "$path?format=$format"
            }
            val req = authHeaders(context, Request.Builder().url(targetUrl).get()).build()
            runCatching {
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@withContext null
                    res.body?.string()?.takeIf { it.isNotBlank() }
                }
            }.getOrNull()
        }

    /**
     * Automatically downloads selected/available subtitle files into the same episode folder
     * alongside the downloaded video file (never failing or cancelling the video download).
     */
    suspend fun saveSubtitlesAlongsideVideo(
        context: Context,
        videoFile: File,
        subtitles: List<Pair<String, String>> // (langCode, url)
    ): List<File> = withContext(Dispatchers.IO) {
        val saved = mutableListOf<File>()
        val parentDir = videoFile.parentFile ?: return@withContext saved
        val videoBase = videoFile.nameWithoutExtension
        val seenLangs = HashSet<String>()

        for ((rawLang, url) in subtitles) {
            if (url.isBlank()) continue
            val lang = normalizeFileLang(rawLang)
            if (!seenLangs.add(lang)) continue
            val ext = if (url.substringBefore('?').lowercase(Locale.ROOT).endsWith(".vtt")) "vtt" else "srt"
            val targetFile = File(parentDir, "$videoBase.$lang.$ext")
            if (targetFile.exists() && targetFile.length() > 0L) {
                saved += targetFile
                continue
            }
            val tmpFile = File(parentDir, "$videoBase.$lang.$ext.tmp")
            runCatching {
                val req = authHeaders(context, Request.Builder().url(url).get()).build()
                http.newCall(req).execute().use { res ->
                    if (res.isSuccessful) {
                        val content = res.body?.string().orEmpty()
                        if (content.isNotBlank()) {
                            tmpFile.writeText(content)
                            if (targetFile.exists()) targetFile.delete()
                            if (!tmpFile.renameTo(targetFile)) {
                                tmpFile.copyTo(targetFile, overwrite = true)
                                tmpFile.delete()
                            }
                            saved += targetFile
                        }
                    }
                }
            }.onFailure {
                runCatching { tmpFile.delete() }
            }
        }
        saved
    }

    /**
     * Discovers offline subtitle files saved in the same folder as the downloaded video.
     */
    fun findOfflineSubtitlesForVideo(videoFilePath: String?): List<PlayerManager.ExternalSubtitleTrack> {
        if (videoFilePath.isNullOrBlank()) return emptyList()
        val videoFile = File(videoFilePath)
        val dir = videoFile.parentFile ?: return emptyList()
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val base = videoFile.nameWithoutExtension
        val files = dir.listFiles { f ->
            f.isFile && f.length() > 0L &&
                f.name.startsWith("$base.") &&
                (f.extension.equals("srt", true) || f.extension.equals("vtt", true))
        } ?: return emptyList()

        return files.sortedBy { it.name }.map { f ->
            val langPart = f.nameWithoutExtension.removePrefix("$base.").ifBlank { "sub" }
            PlayerManager.ExternalSubtitleTrack(
                name = "Offline (${langPart.uppercase(Locale.ROOT)})",
                url = f.toURI().toString(),
                language = langPart
            )
        }
    }

    private fun normalizeFileLang(raw: String): String {
        val cleaned = raw.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9-]"), "")
        return cleaned.ifBlank { "sub" }.take(12)
    }

    private fun parseItem(o: JSONObject?): SubtitleLibraryItem? {
        if (o == null) return null
        val id = o.optString("id")
        if (id.isBlank()) return null
        return SubtitleLibraryItem(
            id = id,
            titleId = o.optString("titleId"),
            titleName = o.optString("titleName"),
            episodeId = o.optString("episodeId"),
            seasonNumber = o.optInt("seasonNumber", 0),
            episodeNumber = o.optInt("episodeNumber", 0),
            language = o.optString("language"),
            languageName = o.optString("languageName", o.optString("language").uppercase(Locale.ROOT)),
            source = o.optString("source", "PROPHECYVERSE_AI"),
            provider = o.optString("provider", "speechmatics"),
            format = o.optString("format", "srt"),
            isPremiumOnly = o.optBoolean("isPremiumOnly", true),
            contentUrl = o.optString("contentUrl"),
            externalUrl = o.optString("externalUrl").takeIf { it.isNotBlank() && it != "null" }
        )
    }
}
