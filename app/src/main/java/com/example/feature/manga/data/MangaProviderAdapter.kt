package com.example.feature.manga.data

import android.content.Context
import android.net.Uri
import com.example.data.cloudflare.CloudflareApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Provider-independent Manga catalog & chapter adapter contract.
 * Adding a new Manga source only requires implementing this interface and registering it.
 */
interface MangaProviderAdapter {
    val providerId: String
    suspend fun fetchHome(lang: String): Result<MangaHomeData>
    suspend fun search(
        query: String,
        lang: String,
        category: String,
        status: String,
        tagId: String,
        year: String,
        sort: String,
        offset: Int,
    ): Result<Pair<List<MangaSeries>, Int>>

    suspend fun fetchSeriesDetails(mangaId: String, lang: String): Result<Pair<MangaSeries, List<MangaSeries>>>
    suspend fun fetchSeriesLanguages(mangaId: String): Result<List<SeriesLanguageOption>>
    suspend fun fetchChaptersPage(mangaId: String, lang: String, order: String, offset: Int): Result<MangaChapterPageResult>
    suspend fun fetchChapterLanguages(mangaId: String, chapterNum: String): Result<List<ChapterLanguageOption>>
    suspend fun fetchChapterPages(chapterId: String): Result<MangaChapterPages>
}

class CloudflareMangaDexAdapter(
    private val appContext: Context,
    override val providerId: String = "mangadex",
) : MangaProviderAdapter {

    override suspend fun fetchHome(lang: String): Result<MangaHomeData> = withContext(Dispatchers.IO) {
        val q = if (lang.isNotBlank() && lang != "all") "?lang=${Uri.encode(lang)}" else ""
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/manga/home$q", authenticated = false)
        }.getOrNull()
        if (raw != null && raw.optBoolean("success", false)) {
            return@withContext Result.success(parseHome(raw.optJSONObject("data")))
        }
        Result.failure(IllegalStateException(raw?.optString("error") ?: "Failed to load Manga catalog."))
    }

    override suspend fun search(
        query: String,
        lang: String,
        category: String,
        status: String,
        tagId: String,
        year: String,
        sort: String,
        offset: Int,
    ): Result<Pair<List<MangaSeries>, Int>> = withContext(Dispatchers.IO) {
        val params = buildList {
            add("provider=${Uri.encode(providerId)}")
            if (query.isNotBlank()) add("q=${Uri.encode(query.trim())}")
            if (lang.isNotBlank() && lang != "all") add("lang=${Uri.encode(lang)}")
            if (category.isNotBlank() && !category.equals("All", true)) add("category=${Uri.encode(category)}")
            if (status.isNotBlank() && !status.equals("All", true)) add("status=${Uri.encode(status)}")
            if (tagId.isNotBlank()) add("tag=${Uri.encode(tagId)}")
            if (year.isNotBlank()) add("year=${Uri.encode(year)}")
            if (sort.isNotBlank()) add("sort=${Uri.encode(sort)}")
            add("offset=$offset")
        }.joinToString("&")
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/manga/search?$params", authenticated = false)
        }.getOrNull()
        val d = raw?.optJSONObject("data")
        if (raw?.optBoolean("success", false) == true && d != null) {
            return@withContext Result.success(parseSeriesList(d.optJSONArray("items")) to d.optInt("total", 0))
        }
        Result.failure(IllegalStateException(raw?.optString("error") ?: "Search unavailable."))
    }

    override suspend fun fetchSeriesDetails(mangaId: String, lang: String): Result<Pair<MangaSeries, List<MangaSeries>>> =
        withContext(Dispatchers.IO) {
            val raw = runCatching {
                CloudflareApiClient.get(
                    appContext,
                    "/api/v1/manga/series/${Uri.encode(mangaId)}?provider=${Uri.encode(providerId)}&lang=${Uri.encode(lang)}",
                    authenticated = false
                )
            }.getOrNull()
            val d = raw?.optJSONObject("data")
            val sObj = d?.optJSONObject("series")
            if (raw?.optBoolean("success", false) == true && sObj != null) {
                return@withContext Result.success(parseSeries(sObj) to parseSeriesList(d.optJSONArray("related")))
            }
            Result.failure(IllegalStateException(raw?.optString("error") ?: "Unable to load series details."))
        }

    override suspend fun fetchSeriesLanguages(mangaId: String): Result<List<SeriesLanguageOption>> =
        withContext(Dispatchers.IO) {
            val raw = runCatching {
                CloudflareApiClient.get(
                    appContext,
                    "/api/v1/manga/series/${Uri.encode(mangaId)}/languages?provider=${Uri.encode(providerId)}",
                    authenticated = false
                )
            }.getOrNull()
            if (raw?.optBoolean("success", false) == true) {
                val arr = raw.optJSONObject("data")?.optJSONArray("languages") ?: JSONArray()
                val langs = List(arr.length()) { i ->
                    val o = arr.optJSONObject(i) ?: JSONObject()
                    val code = o.optString("code", "").trim().lowercase()
                    SeriesLanguageOption(
                        code = code,
                        name = o.optString("name", "").ifBlank { MangaLanguages.displayName(code) },
                        chapterCount = o.optInt("chapterCount", 0),
                        readableCount = o.optInt("readableCount", 0),
                    )
                }.filter { it.code.isNotBlank() }
                return@withContext Result.success(langs)
            }
            Result.failure(IllegalStateException(raw?.optString("error") ?: "Unable to fetch series languages."))
        }

    override suspend fun fetchChaptersPage(
        mangaId: String,
        lang: String,
        order: String,
        offset: Int,
    ): Result<MangaChapterPageResult> = withContext(Dispatchers.IO) {
        val langQ = if (lang.isNotBlank() && lang != "all") "&lang=${Uri.encode(lang)}" else ""
        val raw = runCatching {
            CloudflareApiClient.get(
                appContext,
                "/api/v1/manga/series/${Uri.encode(mangaId)}/chapters?provider=${Uri.encode(providerId)}&order=$order&limit=100&offset=$offset$langQ",
                authenticated = true
            )
        }.getOrNull()
        if (raw == null) {
            return@withContext Result.failure(IllegalStateException("Network error loading chapters."))
        }
        if (!raw.optBoolean("success", false)) {
            val msg = raw.optString("error").ifBlank { "Premium membership required to access chapters." }
            return@withContext Result.failure(IllegalStateException(msg))
        }
        val d = raw.optJSONObject("data") ?: return@withContext Result.failure(IllegalStateException("Empty chapter payload."))
        val arr = d.optJSONArray("items") ?: d.optJSONArray("chapters") ?: JSONArray()
        val list = List(arr.length()) { i ->
            val c = arr.optJSONObject(i) ?: JSONObject()
            val chNum = if (c.isNull("chapter")) null else c.optString("chapter", "").trim().takeIf { it.isNotBlank() }
            val disp = c.optString("displayLabel", "").trim()
            MangaChapter(
                id = c.optString("id", ""),
                providerId = c.optString("providerId", providerId),
                chapter = chNum,
                displayLabel = disp,
                volume = c.optString("volume", ""),
                title = c.optString("title", ""),
                translatedLanguage = c.optString("translatedLanguage", lang.ifBlank { "en" }),
                pagesCount = c.optInt("pagesCount", 0),
                readable = c.optBoolean("readable", c.optInt("pagesCount", 0) > 0),
                isExternal = c.optBoolean("isExternal", false),
                externalUrl = if (c.isNull("externalUrl")) null else c.optString("externalUrl", "").takeIf { it.isNotBlank() },
                publishAt = c.optString("publishAt", ""),
                scanlationGroup = c.optString("scanlationGroup", ""),
            )
        }.filter { it.id.isNotBlank() }
        val rawCount = d.optInt("rawCount", list.size)
        val hasNext = d.optBoolean("hasNext", d.optBoolean("hasMore", false))
        val nextOff = if (d.has("nextOffset") && !d.isNull("nextOffset")) d.optInt("nextOffset") else if (hasNext) offset + rawCount else null
        Result.success(
            MangaChapterPageResult(
                chapters = list,
                total = d.optInt("total", list.size),
                offset = offset,
                hasMore = hasNext,
                rawCount = rawCount,
                nextOffset = nextOff,
                externalCount = d.optInt("externalCount", 0),
                unreadableCount = d.optInt("unreadableCount", 0),
            )
        )
    }

    override suspend fun fetchChapterLanguages(mangaId: String, chapterNum: String): Result<List<ChapterLanguageOption>> =
        withContext(Dispatchers.IO) {
            val raw = runCatching {
                CloudflareApiClient.get(
                    appContext,
                    "/api/v1/manga/series/${Uri.encode(mangaId)}/chapter-languages?provider=${Uri.encode(providerId)}&chapter=${Uri.encode(chapterNum)}",
                    authenticated = true
                )
            }.getOrNull()
            if (raw?.optBoolean("success", false) == true) {
                val arr = raw.optJSONObject("data")?.optJSONArray("languages") ?: JSONArray()
                val langs = List(arr.length()) { i ->
                    val o = arr.optJSONObject(i) ?: JSONObject()
                    ChapterLanguageOption(
                        lang = o.optString("lang", ""),
                        chapterId = o.optString("chapterId", ""),
                        chapter = o.optString("chapter", chapterNum),
                        pagesCount = o.optInt("pagesCount", 0),
                    )
                }.filter { it.lang.isNotBlank() && it.chapterId.isNotBlank() }
                return@withContext Result.success(langs)
            }
            Result.failure(IllegalStateException(raw?.optString("error") ?: "Unable to fetch available chapter languages."))
        }

    override suspend fun fetchChapterPages(chapterId: String): Result<MangaChapterPages> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(
                appContext,
                "/api/v1/manga/chapter/${Uri.encode(chapterId)}/pages?provider=${Uri.encode(providerId)}",
                authenticated = true
            )
        }.getOrNull()
        if (raw == null) return@withContext Result.failure(IllegalStateException("Network error loading pages."))
        if (!raw.optBoolean("success", false)) {
            val code = raw.optString("code", "")
            val msg = when (code) {
                "EXTERNAL_CHAPTER" -> "This chapter is hosted on an external publisher site and has no readable pages here."
                "NO_PAGES" -> "No readable pages are available for this chapter."
                else -> raw.optString("error").ifBlank { "Premium membership required." }
            }
            return@withContext Result.failure(IllegalStateException(msg))
        }
        val d = raw.optJSONObject("data") ?: return@withContext Result.failure(IllegalStateException("No page metadata."))
        val pArr = d.optJSONArray("pages") ?: JSONArray()
        val sArr = d.optJSONArray("pagesDataSaver") ?: JSONArray()
        val pages = List(pArr.length()) { pArr.optString(it) }.filter { it.startsWith("https://") }
        val saver = List(sArr.length()) { sArr.optString(it) }.filter { it.startsWith("https://") }
        if (pages.isNotEmpty() || saver.isNotEmpty()) {
            Result.success(MangaChapterPages(chapterId, d.optString("providerId", providerId), pages, saver))
        } else {
            Result.failure(IllegalStateException("No verified page URLs available."))
        }
    }

    fun parseHome(d: JSONObject?): MangaHomeData {
        if (d == null) return MangaHomeData()
        return MangaHomeData(
            trending = parseSeriesList(d.optJSONArray("trending")),
            popularManga = parseSeriesList(d.optJSONArray("popularManga")),
            popularManhwa = parseSeriesList(d.optJSONArray("popularManhwa")),
            popularManhua = parseSeriesList(d.optJSONArray("popularManhua")),
            latestUpdates = parseSeriesList(d.optJSONArray("latestUpdates")),
            recentlyAdded = parseSeriesList(d.optJSONArray("recentlyAdded")),
            topRated = parseSeriesList(d.optJSONArray("topRated")),
            ongoing = parseSeriesList(d.optJSONArray("ongoing")),
            completed = parseSeriesList(d.optJSONArray("completed")),
            recommended = parseSeriesList(d.optJSONArray("recommended")),
        )
    }

    fun parseSeriesList(arr: JSONArray?): List<MangaSeries> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i -> parseSeries(arr.optJSONObject(i) ?: JSONObject()) }.filter { it.id.isNotBlank() }
    }

    fun parseSeries(o: JSONObject): MangaSeries {
        val altArr = o.optJSONArray("altTitles") ?: JSONArray()
        val genArr = o.optJSONArray("genres") ?: JSONArray()
        val langArr = o.optJSONArray("availableLanguages") ?: JSONArray()
        val langOptArr = o.optJSONArray("languageOptions") ?: JSONArray()
        val mode = runCatching {
            MangaReadingMode.valueOf(o.optString("defaultReadingMode", "VERTICAL"))
        }.getOrDefault(MangaReadingMode.VERTICAL)
        val availLangs = List(langArr.length()) { langArr.optString(it) }.filter { it.isNotBlank() }
        val langOpts = if (langOptArr.length() > 0) {
            List(langOptArr.length()) { i ->
                val lo = langOptArr.optJSONObject(i) ?: JSONObject()
                val c = lo.optString("code", "").trim().lowercase()
                SeriesLanguageOption(c, lo.optString("name", "").ifBlank { MangaLanguages.displayName(c) })
            }.filter { it.code.isNotBlank() }
        } else {
            availLangs.map { SeriesLanguageOption(it, MangaLanguages.displayName(it)) }
        }
        return MangaSeries(
            id = o.optString("id", ""),
            providerId = o.optString("providerId", providerId),
            title = o.optString("title", "Untitled"),
            altTitles = List(altArr.length()) { altArr.optString(it) }.filter { it.isNotBlank() },
            synopsis = o.optString("synopsis", ""),
            coverUrl = o.optString("coverUrl", ""),
            author = o.optString("author", ""),
            artist = o.optString("artist", ""),
            genres = List(genArr.length()) { genArr.optString(it) }.filter { it.isNotBlank() },
            originalLanguage = o.optString("originalLanguage", "ja"),
            category = o.optString("category", "Manga"),
            publicationStatus = o.optString("publicationStatus", "ongoing"),
            year = if (o.isNull("year") || o.optInt("year", 0) == 0) null else o.optInt("year"),
            availableLanguages = availLangs,
            languageOptions = langOpts,
            latestChapter = o.optString("latestChapter", ""),
            defaultReadingMode = mode,
            updatedAt = o.optString("updatedAt", ""),
        )
    }
}
