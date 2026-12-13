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
    private val defaultAdapter = CloudflareMangaDexAdapter(appContext, "mangadex")
    private val namicomiAdapter = CloudflareMangaDexAdapter(appContext, "namicomi")
    private val adapters: Map<String, MangaProviderAdapter> = mapOf(
        defaultAdapter.providerId to defaultAdapter,
        namicomiAdapter.providerId to namicomiAdapter,
    )

    private data class CachedSearch(val items: List<MangaSeries>, val total: Int, val ts: Long)
    private val searchCacheLock = Any()
    private val searchCache = object : LinkedHashMap<String, CachedSearch>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSearch>?): Boolean = size > 25
    }

    fun adapterFor(providerId: String): MangaProviderAdapter = adapters[providerId] ?: defaultAdapter

    fun getSelectedLanguage(): String = prefs.getString("selected_lang", "en")?.takeIf { it.isNotBlank() && it != "all" } ?: "en"

    fun saveSelectedLanguage(code: String) {
        val clean = code.takeIf { it.isNotBlank() && it != "all" } ?: "en"
        prefs.edit().putString("selected_lang", clean).apply()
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
        )
    }

    fun saveReaderPrefs(p: MangaReaderPrefs) {
        prefs.edit()
            .putString("reader_mode", p.defaultMode.name)
            .putBoolean("reader_data_saver", p.dataSaver)
            .putString("reader_bg", p.background.name)
            .putBoolean("reader_auto_next", p.autoNextChapter)
            .putFloat("reader_brightness", p.brightness)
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
        return runCatching { defaultAdapter.parseSeriesList(JSONArray(raw)) }.getOrDefault(emptyList())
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
        val parsed = defaultAdapter.parseHome(o.optJSONObject("data"))
        if (parsed.trending.isNotEmpty() || parsed.popularManhwa.isNotEmpty()) parsed else null
    }

    suspend fun fetchHome(lang: String): Result<Pair<MangaHomeData, Boolean>> = withContext(Dispatchers.IO) {
        val q = if (lang.isNotBlank() && lang != "all") "?lang=${Uri.encode(lang)}" else ""
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/manga/home$q", authenticated = false)
        }.getOrNull()
        if (raw != null && raw.optBoolean("success", false)) {
            val parsed = defaultAdapter.parseHome(raw.optJSONObject("data"))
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
        providerId: String = "mangadex",
    ): Result<Pair<List<MangaSeries>, Int>> = withContext(Dispatchers.IO) {
        val key = "${providerId}|${query.trim().lowercase()}|$lang|$category|$status|$tagId|$year|$sort|$offset"
        val now = System.currentTimeMillis()
        synchronized(searchCacheLock) {
            val hit = searchCache[key]
            if (hit != null && (now - hit.ts) < 5 * 60_000L) {
                return@withContext Result.success(hit.items to hit.total)
            }
        }
        val res = adapterFor(providerId).search(query, lang, category, status, tagId, year, sort, offset)
        res.onSuccess { (items, total) ->
            if (items.isNotEmpty()) {
                synchronized(searchCacheLock) {
                    searchCache[key] = CachedSearch(items, total, System.currentTimeMillis())
                }
            }
        }
        res
    }

    suspend fun fetchSeriesDetails(mangaId: String, lang: String, providerId: String = "mangadex"): Result<Pair<MangaSeries, List<MangaSeries>>> =
        adapterFor(providerId).fetchSeriesDetails(mangaId, lang)

    suspend fun fetchSeriesLanguages(mangaId: String, providerId: String = "mangadex"): Result<List<SeriesLanguageOption>> =
        adapterFor(providerId).fetchSeriesLanguages(mangaId)

    fun saveLanguageProgress(accountKey: String, mangaId: String, lang: String, chapterId: String, pageIndex: Int) {
        prefs.edit().putString("prog_${accountKey}_${mangaId}_${lang.lowercase()}", "$chapterId|$pageIndex").apply()
    }

    fun getLanguageProgress(accountKey: String, mangaId: String, lang: String): Pair<String, Int>? {
        val raw = prefs.getString("prog_${accountKey}_${mangaId}_${lang.lowercase()}", null) ?: return null
        val parts = raw.split("|")
        if (parts.size < 2) return null
        return parts[0] to (parts[1].toIntOrNull() ?: 0)
    }

    suspend fun fetchChaptersPage(
        mangaId: String,
        lang: String,
        order: String = "desc",
        offset: Int = 0,
        providerId: String = "mangadex",
    ): Result<MangaChapterPageResult> =
        adapterFor(providerId).fetchChaptersPage(mangaId, lang, order, offset)

    suspend fun fetchChapterLanguages(
        mangaId: String,
        chapterNum: String,
        providerId: String = "mangadex",
    ): Result<List<ChapterLanguageOption>> =
        adapterFor(providerId).fetchChapterLanguages(mangaId, chapterNum)

    suspend fun fetchChapterPages(
        chapterId: String,
        providerId: String = "mangadex",
    ): Result<MangaChapterPages> =
        adapterFor(providerId).fetchChapterPages(chapterId)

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

    // ==================== D1 DOWNLOAD METADATA SYNC ====================

    suspend fun syncDownloadMetadataRemote(dl: MangaChapterDownload) = withContext(Dispatchers.IO) {
        runCatching {
            CloudflareApiClient.post(
                appContext,
                "/api/v1/manga/downloads",
                JSONObject().apply {
                    put("providerId", dl.providerId)
                    put("seriesId", dl.mangaId)
                    put("seriesTitle", dl.mangaTitle)
                    put("chapterId", dl.chapterId)
                    put("chapterNum", dl.chapterNum)
                    put("lang", dl.lang)
                    put("pageCount", dl.totalPages)
                    put("bytesSize", dl.bytesSize)
                    put("downloadStatus", dl.status.name)
                    put("integrityStatus", dl.integrityStatus.name)
                },
                authenticated = true
            )
        }
    }

    suspend fun deleteDownloadMetadataRemote(chapterId: String, lang: String) = withContext(Dispatchers.IO) {
        runCatching {
            CloudflareApiClient.delete(
                appContext,
                "/api/v1/manga/downloads/${Uri.encode(chapterId)}?lang=${Uri.encode(lang)}"
            )
        }
    }

    // ==================== LIBRARY & LAST READ ====================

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
