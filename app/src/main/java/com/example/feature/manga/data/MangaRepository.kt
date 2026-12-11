package com.example.feature.manga.data

import android.content.Context
import android.net.Uri
import com.example.data.cloudflare.CloudflareApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class MangaRepository(private val appContext: Context) {

    private val prefs = appContext.getSharedPreferences("pv_manga_cache", Context.MODE_PRIVATE)

    fun getSelectedLanguage(): String = prefs.getString("selected_lang", "en") ?: "en"

    fun saveSelectedLanguage(code: String) {
        prefs.edit().putString("selected_lang", code).apply()
    }

    fun getReaderPrefs(): MangaReaderPrefs {
        val mode = runCatching {
            MangaReadingMode.valueOf(prefs.getString("reader_mode", MangaReadingMode.VERTICAL.name) ?: MangaReadingMode.VERTICAL.name)
        }.getOrDefault(MangaReadingMode.VERTICAL)
        val bg = runCatching {
            MangaReaderBg.valueOf(prefs.getString("reader_bg", MangaReaderBg.BLACK.name) ?: MangaReaderBg.BLACK.name)
        }.getOrDefault(MangaReaderBg.BLACK)
        return MangaReaderPrefs(
            defaultMode = mode,
            dataSaver = prefs.getBoolean("reader_data_saver", false),
            background = bg,
            autoNextChapter = prefs.getBoolean("reader_auto_next", true),
            brightness = prefs.getFloat("reader_brightness", 1.0f),
            wifiOnlyDownload = prefs.getBoolean("wifi_only_dl", true),
        )
    }

    fun saveReaderPrefs(p: MangaReaderPrefs) {
        prefs.edit()
            .putString("reader_mode", p.defaultMode.name)
            .putBoolean("reader_data_saver", p.dataSaver)
            .putString("reader_bg", p.background.name)
            .putBoolean("reader_auto_next", p.autoNextChapter)
            .putFloat("reader_brightness", p.brightness)
            .putBoolean("wifi_only_dl", p.wifiOnlyDownload)
            .apply()
    }

    fun getSearchHistory(): List<String> {
        val raw = prefs.getString("search_history_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun addSearchHistory(q: String) {
        val clean = q.trim()
        if (clean.isBlank()) return
        val next = (listOf(clean) + getSearchHistory().filterNot { it.equals(clean, true) }).take(15)
        prefs.edit().putString("search_history_json", JSONArray(next).toString()).apply()
    }

    fun clearSearchHistory() {
        prefs.edit().remove("search_history_json").apply()
    }

    fun getRecentlyViewed(): List<MangaSeries> {
        val raw = prefs.getString("recently_viewed_json", null) ?: return emptyList()
        return runCatching { parseSeriesList(JSONArray(raw)) }.getOrDefault(emptyList())
    }

    fun recordRecentlyViewed(series: MangaSeries) {
        val next = (listOf(series) + getRecentlyViewed().filterNot { it.id == series.id }).take(20)
        val arr = JSONArray()
        next.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("providerId", s.providerId)
                put("title", s.title)
                put("coverUrl", s.coverUrl)
                put("category", s.category)
                put("publicationStatus", s.publicationStatus)
                put("latestChapter", s.latestChapter)
                put("defaultReadingMode", s.defaultReadingMode.name)
            })
        }
        prefs.edit().putString("recently_viewed_json", arr.toString()).apply()
    }

    suspend fun getCachedHome(lang: String): MangaHomeData? = withContext(Dispatchers.IO) {
        val raw = prefs.getString("manga_home_${lang}", null) ?: return@withContext null
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return@withContext null
        val parsed = parseHome(o.optJSONObject("data"))
        if (parsed.trending.isNotEmpty() || parsed.popularManhwa.isNotEmpty()) parsed else null
    }

    suspend fun fetchHome(lang: String): Result<Pair<MangaHomeData, Boolean>> = withContext(Dispatchers.IO) {
        val q = if (lang.isNotBlank() && lang != "all") "?lang=${Uri.encode(lang)}" else ""
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/manga/home$q", authenticated = false)
        }.getOrNull()
        if (raw != null && raw.optBoolean("success", false)) {
            val parsed = parseHome(raw.optJSONObject("data"))
            if (parsed.trending.isNotEmpty() || parsed.popularManhwa.isNotEmpty() || parsed.latestUpdates.isNotEmpty()) {
                prefs.edit().putString("manga_home_${lang}", raw.toString()).apply()
                return@withContext Result.success(parsed to false)
            }
        }
        val cached = getCachedHome(lang)
        if (cached != null) return@withContext Result.success(cached to true)
        Result.failure(IllegalStateException("Unable to load Manga catalog. Check your connection."))
    }

    suspend fun fetchTags(): List<MangaTag> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/manga/tags", authenticated = false)
        }.getOrNull()
        val arr = raw?.optJSONArray("data") ?: return@withContext emptyList()
        List(arr.length()) { i ->
            val o = arr.optJSONObject(i) ?: JSONObject()
            MangaTag(
                id = o.optString("id", ""),
                name = o.optString("name", ""),
                group = o.optString("group", "genre"),
            )
        }.filter { it.id.isNotBlank() && it.name.isNotBlank() }
    }

    suspend fun searchManga(
        query: String,
        lang: String,
        category: String = "",
        status: String = "",
        tagId: String = "",
        year: String = "",
        sort: String = "followedCount",
        offset: Int = 0,
    ): Result<Pair<List<MangaSeries>, Int>> = withContext(Dispatchers.IO) {
        val params = buildList {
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
        Result.failure(IllegalStateException("Search failed. Please retry."))
    }

    suspend fun fetchSeriesDetails(mangaId: String, lang: String): Result<Pair<MangaSeries, List<MangaSeries>>> =
        withContext(Dispatchers.IO) {
            val raw = runCatching {
                CloudflareApiClient.get(
                    appContext,
                    "/api/v1/manga/series/${Uri.encode(mangaId)}?lang=${Uri.encode(lang)}",
                    authenticated = false
                )
            }.getOrNull()
            val d = raw?.optJSONObject("data")
            val sObj = d?.optJSONObject("series")
            if (raw?.optBoolean("success", false) == true && sObj != null) {
                return@withContext Result.success(parseSeries(sObj) to parseSeriesList(d.optJSONArray("related")))
            }
            Result.failure(IllegalStateException("Unable to load Manga details."))
        }

    suspend fun fetchChapters(
        mangaId: String,
        lang: String,
        order: String = "desc",
    ): Result<List<MangaChapter>> = withContext(Dispatchers.IO) {
        val langQ = if (lang.isNotBlank() && lang != "all") "&lang=${Uri.encode(lang)}" else ""
        val raw = runCatching {
            CloudflareApiClient.get(
                appContext,
                "/api/v1/manga/series/${Uri.encode(mangaId)}/chapters?order=$order$langQ",
                authenticated = false
            )
        }.getOrNull()
        val d = raw?.optJSONObject("data")
        if (raw?.optBoolean("success", false) == true && d != null) {
            val arr = d.optJSONArray("chapters") ?: JSONArray()
            val list = List(arr.length()) { i ->
                val c = arr.optJSONObject(i) ?: JSONObject()
                MangaChapter(
                    id = c.optString("id", ""),
                    chapter = c.optString("chapter", "0"),
                    volume = c.optString("volume", ""),
                    title = c.optString("title", ""),
                    translatedLanguage = c.optString("translatedLanguage", "en"),
                    pagesCount = c.optInt("pagesCount", 0),
                    publishAt = c.optString("publishAt", ""),
                    scanlationGroup = c.optString("scanlationGroup", ""),
                )
            }.filter { it.id.isNotBlank() }
            return@withContext Result.success(list)
        }
        Result.failure(IllegalStateException("Failed to load chapters."))
    }

    suspend fun fetchChapterPages(chapterId: String): Result<MangaChapterPages> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(
                appContext,
                "/api/v1/manga/chapter/${Uri.encode(chapterId)}/pages",
                authenticated = false
            )
        }.getOrNull()
        val d = raw?.optJSONObject("data")
        if (raw?.optBoolean("success", false) == true && d != null) {
            val pArr = d.optJSONArray("pages") ?: JSONArray()
            val sArr = d.optJSONArray("pagesDataSaver") ?: JSONArray()
            val pages = List(pArr.length()) { pArr.optString(it) }.filter { it.startsWith("https://") }
            val saver = List(sArr.length()) { sArr.optString(it) }.filter { it.startsWith("https://") }
            if (pages.isNotEmpty() || saver.isNotEmpty()) {
                return@withContext Result.success(MangaChapterPages(chapterId, pages, saver))
            }
        }
        Result.failure(IllegalStateException("Chapter pages unavailable right now."))
    }

    suspend fun fetchUpdates(): List<MangaUpdateEvent> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/manga/updates", authenticated = false)
        }.getOrNull()
        val arr = raw?.optJSONObject("data")?.optJSONArray("updates") ?: return@withContext emptyList()
        List(arr.length()) { i ->
            val u = arr.optJSONObject(i) ?: JSONObject()
            MangaUpdateEvent(
                id = u.optString("id", ""),
                mangaId = u.optString("manga_id", ""),
                mangaTitle = u.optString("manga_title", ""),
                chapterId = u.optString("chapter_id", ""),
                chapterNum = u.optString("chapter_num", ""),
                lang = u.optString("lang", "en"),
                coverUrl = u.optString("cover_url", ""),
                detectedAtMs = u.optLong("detected_at_ms", 0L),
            )
        }.filter { it.mangaId.isNotBlank() }
    }

    // ==================== LIBRARY & LAST READ (Account-Isolated + Cloud Sync) ====================

    fun getLocalLibrary(accountKey: String): List<MangaLibraryEntry> {
        val raw = prefs.getString("library_$accountKey", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> parseLibraryEntry(arr.optJSONObject(i) ?: JSONObject()) }
                .filter { it.mangaId.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun saveLocalLibrary(accountKey: String, items: List<MangaLibraryEntry>) {
        val arr = JSONArray()
        items.forEach { e ->
            arr.put(JSONObject().apply {
                put("manga_id", e.mangaId)
                put("provider_id", e.providerId)
                put("title", e.title)
                put("cover_url", e.coverUrl)
                put("status", e.status.name)
                put("bookmarked", if (e.bookmarked) 1 else 0)
                put("notify_enabled", if (e.notifyEnabled) 1 else 0)
                put("selected_lang", e.selectedLang)
                put("last_chapter_id", e.lastChapterId)
                put("last_chapter_num", e.lastChapterNum)
                put("last_page", e.lastPage)
                put("reading_percent", e.readingPercent.toDouble())
                put("reading_mode", e.readingMode.name)
                put("last_read_ms", e.lastReadMs)
                put("latest_known_chapter_id", e.latestKnownChapterId)
                put("latest_known_chapter_num", e.latestKnownChapterNum)
                put("unread_count", e.unreadCount)
                put("read_chapter_ids", JSONArray(e.readChapterIds.toList()))
            })
        }
        prefs.edit().putString("library_$accountKey", arr.toString()).apply()
    }

    suspend fun syncLibraryFromServer(accountKey: String): List<MangaLibraryEntry>? = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/manga/library", authenticated = true)
        }.getOrNull() ?: return@withContext null
        if (!raw.optBoolean("success", false)) return@withContext null
        val arr = raw.optJSONObject("data")?.optJSONArray("items") ?: return@withContext null
        val localMap = getLocalLibrary(accountKey).associateBy { it.mangaId }
        val merged = List(arr.length()) { i ->
            val srv = parseLibraryEntry(arr.optJSONObject(i) ?: JSONObject())
            val loc = localMap[srv.mangaId]
            if (loc != null && loc.lastReadMs > srv.lastReadMs) {
                srv.copy(
                    lastChapterId = loc.lastChapterId,
                    lastChapterNum = loc.lastChapterNum,
                    lastPage = loc.lastPage,
                    readingPercent = loc.readingPercent,
                    readChapterIds = loc.readChapterIds,
                )
            } else {
                srv.copy(readChapterIds = (loc?.readChapterIds ?: emptySet()) + srv.readChapterIds)
            }
        }
        saveLocalLibrary(accountKey, merged)
        merged
    }

    suspend fun upsertLibraryRemote(entry: MangaLibraryEntry) = withContext(Dispatchers.IO) {
        runCatching {
            CloudflareApiClient.post(
                appContext,
                "/api/v1/manga/library",
                JSONObject().apply {
                    put("mangaId", entry.mangaId)
                    put("providerId", entry.providerId)
                    put("title", entry.title)
                    put("coverUrl", entry.coverUrl)
                    put("status", entry.status.name)
                    put("bookmarked", entry.bookmarked)
                    put("notifyEnabled", entry.notifyEnabled)
                    put("selectedLang", entry.selectedLang)
                    put("lastChapterId", entry.lastChapterId)
                    put("lastChapterNum", entry.lastChapterNum)
                    put("lastPage", entry.lastPage)
                    put("readingPercent", entry.readingPercent.toDouble())
                    put("readingMode", entry.readingMode.name)
                    put("lastReadMs", entry.lastReadMs)
                },
                authenticated = true
            )
        }
    }

    suspend fun syncReadingProgressRemote(entry: MangaLibraryEntry) = withContext(Dispatchers.IO) {
        if (entry.lastChapterId.isBlank()) return@withContext
        runCatching {
            CloudflareApiClient.post(
                appContext,
                "/api/v1/manga/progress",
                JSONObject().apply {
                    put("mangaId", entry.mangaId)
                    put("providerId", entry.providerId)
                    put("title", entry.title)
                    put("coverUrl", entry.coverUrl)
                    put("selectedLang", entry.selectedLang)
                    put("chapterId", entry.lastChapterId)
                    put("chapterNum", entry.lastChapterNum)
                    put("lastPage", entry.lastPage)
                    put("readingPercent", entry.readingPercent.toDouble())
                    put("readingMode", entry.readingMode.name)
                },
                authenticated = true
            )
        }
    }

    private fun parseHome(d: JSONObject?): MangaHomeData {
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

    private fun parseSeriesList(arr: JSONArray?): List<MangaSeries> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i -> parseSeries(arr.optJSONObject(i) ?: JSONObject()) }.filter { it.id.isNotBlank() }
    }

    private fun parseSeries(o: JSONObject): MangaSeries {
        val altArr = o.optJSONArray("altTitles") ?: JSONArray()
        val genArr = o.optJSONArray("genres") ?: JSONArray()
        val langArr = o.optJSONArray("availableLanguages") ?: JSONArray()
        val mode = runCatching {
            MangaReadingMode.valueOf(o.optString("defaultReadingMode", "VERTICAL"))
        }.getOrDefault(MangaReadingMode.VERTICAL)
        return MangaSeries(
            id = o.optString("id", ""),
            providerId = o.optString("providerId", "mangadex"),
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
            availableLanguages = List(langArr.length()) { langArr.optString(it) }.filter { it.isNotBlank() },
            latestChapter = o.optString("latestChapter", ""),
            defaultReadingMode = mode,
            updatedAt = o.optString("updatedAt", ""),
        )
    }

    private fun parseLibraryEntry(o: JSONObject): MangaLibraryEntry {
        val st = runCatching {
            MangaReadingStatus.valueOf(o.optString("status", "READING"))
        }.getOrDefault(MangaReadingStatus.READING)
        val mode = runCatching {
            MangaReadingMode.valueOf(o.optString("reading_mode", "VERTICAL"))
        }.getOrDefault(MangaReadingMode.VERTICAL)
        val readArr = o.optJSONArray("read_chapter_ids") ?: JSONArray()
        val readSet = buildSet {
            for (i in 0 until readArr.length()) {
                val id = readArr.optString(i)
                if (id.isNotBlank()) add(id)
            }
            val lastId = o.optString("last_chapter_id", "")
            if (lastId.isNotBlank()) add(lastId)
        }
        return MangaLibraryEntry(
            mangaId = o.optString("manga_id", ""),
            providerId = o.optString("provider_id", "mangadex"),
            title = o.optString("title", "Untitled"),
            coverUrl = o.optString("cover_url", ""),
            status = st,
            bookmarked = o.optInt("bookmarked", 0) == 1 || o.optBoolean("bookmarked", false),
            notifyEnabled = o.optInt("notify_enabled", 1) == 1,
            selectedLang = o.optString("selected_lang", "en"),
            lastChapterId = o.optString("last_chapter_id", ""),
            lastChapterNum = o.optString("last_chapter_num", ""),
            lastPage = o.optInt("last_page", 0),
            readingPercent = o.optDouble("reading_percent", 0.0).toFloat(),
            readingMode = mode,
            lastReadMs = o.optLong("last_read_ms", 0L),
            latestKnownChapterId = o.optString("latest_known_chapter_id", ""),
            latestKnownChapterNum = o.optString("latest_known_chapter_num", ""),
            unreadCount = o.optInt("unread_count", 0),
            readChapterIds = readSet,
        )
    }
}
