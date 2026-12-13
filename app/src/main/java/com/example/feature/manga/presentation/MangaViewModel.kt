package com.example.feature.manga.presentation

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.AuthManager
import com.example.feature.manga.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ChapterDownloadGateState(
    val chapter: MangaChapter,
    val lang: String,
    val isDownloading: Boolean = false,
    val error: String? = null,
)

class MangaViewModel(application: Application) : AndroidViewModel(application) {

    val repository = MangaRepository(application)
    val downloadManager = MangaDownloadManager(application)

    private val authManager = AuthManager.getInstance(application)
    private fun accountKey(): String = authManager.currentUid.takeIf { it.isNotBlank() } ?: "guest"

    private val _selectedDest = MutableStateFlow(MangaSidebarDest.DISCOVER)
    val selectedDest: StateFlow<MangaSidebarDest> = _selectedDest.asStateFlow()

    // Default download/reading language is English ("en")
    private val _selectedLang = MutableStateFlow(repository.getSelectedLanguage())
    val selectedLang: StateFlow<String> = _selectedLang.asStateFlow()

    private val _readerPrefs = MutableStateFlow(repository.getReaderPrefs())
    val readerPrefs: StateFlow<MangaReaderPrefs> = _readerPrefs.asStateFlow()

    private val _home = MutableStateFlow(MangaHomeData())
    val home: StateFlow<MangaHomeData> = _home.asStateFlow()

    private val _homeLoading = MutableStateFlow(false)
    val homeLoading: StateFlow<Boolean> = _homeLoading.asStateFlow()

    private val _homeError = MutableStateFlow<String?>(null)
    val homeError: StateFlow<String?> = _homeError.asStateFlow()

    private val _tags = MutableStateFlow<List<MangaTag>>(emptyList())
    val tags: StateFlow<List<MangaTag>> = _tags.asStateFlow()

    private val _recentlyViewed = MutableStateFlow(repository.getRecentlyViewed())
    val recentlyViewed: StateFlow<List<MangaSeries>> = _recentlyViewed.asStateFlow()

    // Search & Paginated Catalog
    private val _searchOpen = MutableStateFlow(false)
    val searchOpen: StateFlow<Boolean> = _searchOpen.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _filterCategory = MutableStateFlow("All")
    val filterCategory: StateFlow<String> = _filterCategory.asStateFlow()

    private val _filterStatus = MutableStateFlow("All")
    val filterStatus: StateFlow<String> = _filterStatus.asStateFlow()

    private val _filterTagId = MutableStateFlow("")
    val filterTagId: StateFlow<String> = _filterTagId.asStateFlow()

    private val _filterSort = MutableStateFlow("followedCount")
    val filterSort: StateFlow<String> = _filterSort.asStateFlow()

    private val _searchResults = MutableStateFlow<List<MangaSeries>>(emptyList())
    val searchResults: StateFlow<List<MangaSeries>> = _searchResults.asStateFlow()

    private val _searchTotal = MutableStateFlow(0)
    val searchTotal: StateFlow<Int> = _searchTotal.asStateFlow()

    private val _searchLoading = MutableStateFlow(false)
    val searchLoading: StateFlow<Boolean> = _searchLoading.asStateFlow()

    private val _searchLoadingMore = MutableStateFlow(false)
    val searchLoadingMore: StateFlow<Boolean> = _searchLoadingMore.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    private val _searchHistory = MutableStateFlow(repository.getSearchHistory())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    // Library & Updates
    private val _library = MutableStateFlow(repository.getLocalLibrary(accountKey()))
    val library: StateFlow<List<MangaLibraryEntry>> = _library.asStateFlow()

    private val _updates = MutableStateFlow<List<MangaUpdateEvent>>(emptyList())
    val updates: StateFlow<List<MangaUpdateEvent>> = _updates.asStateFlow()

    // Series Detail & Paginated Chapters
    private val _detailSeries = MutableStateFlow<MangaSeries?>(null)
    val detailSeries: StateFlow<MangaSeries?> = _detailSeries.asStateFlow()

    private val _detailRelated = MutableStateFlow<List<MangaSeries>>(emptyList())
    val detailRelated: StateFlow<List<MangaSeries>> = _detailRelated.asStateFlow()

    private val _detailChapters = MutableStateFlow<List<MangaChapter>>(emptyList())
    val detailChapters: StateFlow<List<MangaChapter>> = _detailChapters.asStateFlow()

    private val _chaptersTotal = MutableStateFlow(0)
    val chaptersTotal: StateFlow<Int> = _chaptersTotal.asStateFlow()

    private val _chaptersHasMore = MutableStateFlow(false)
    val chaptersHasMore: StateFlow<Boolean> = _chaptersHasMore.asStateFlow()

    private val _chaptersLoadingMore = MutableStateFlow(false)
    val chaptersLoadingMore: StateFlow<Boolean> = _chaptersLoadingMore.asStateFlow()

    private val _chaptersError = MutableStateFlow<String?>(null)
    val chaptersError: StateFlow<String?> = _chaptersError.asStateFlow()

    private val _chaptersAsc = MutableStateFlow(false)
    val chaptersAsc: StateFlow<Boolean> = _chaptersAsc.asStateFlow()

    private val _seriesLanguages = MutableStateFlow<List<SeriesLanguageOption>>(emptyList())
    val seriesLanguages: StateFlow<List<SeriesLanguageOption>> = _seriesLanguages.asStateFlow()

    private val _activeSeriesLang = MutableStateFlow(repository.getSelectedLanguage())
    val activeSeriesLang: StateFlow<String> = _activeSeriesLang.asStateFlow()

    private val _chaptersExternalCount = MutableStateFlow(0)
    val chaptersExternalCount: StateFlow<Int> = _chaptersExternalCount.asStateFlow()

    private var chaptersNextOffset: Int? = null

    private val _detailLoading = MutableStateFlow(false)
    val detailLoading: StateFlow<Boolean> = _detailLoading.asStateFlow()

    // Download-First Gate & Reader
    private val _downloadGate = MutableStateFlow<ChapterDownloadGateState?>(null)
    val downloadGate: StateFlow<ChapterDownloadGateState?> = _downloadGate.asStateFlow()

    private val _activeChapter = MutableStateFlow<MangaChapter?>(null)
    val activeChapter: StateFlow<MangaChapter?> = _activeChapter.asStateFlow()

    private val _activeChapterLang = MutableStateFlow(repository.getSelectedLanguage())
    val activeChapterLang: StateFlow<String> = _activeChapterLang.asStateFlow()

    private val _availableChapterLanguages = MutableStateFlow<List<ChapterLanguageOption>>(emptyList())
    val availableChapterLanguages: StateFlow<List<ChapterLanguageOption>> = _availableChapterLanguages.asStateFlow()

    private val _readerPages = MutableStateFlow<List<String>>(emptyList())
    val readerPages: StateFlow<List<String>> = _readerPages.asStateFlow()

    private val _readerInitialPage = MutableStateFlow(0)
    val readerInitialPage: StateFlow<Int> = _readerInitialPage.asStateFlow()

    private val _readerMode = MutableStateFlow(MangaReadingMode.VERTICAL)
    val readerMode: StateFlow<MangaReadingMode> = _readerMode.asStateFlow()

    private val _readerLoading = MutableStateFlow(false)
    val readerLoading: StateFlow<Boolean> = _readerLoading.asStateFlow()

    private val _readerError = MutableStateFlow<String?>(null)
    val readerError: StateFlow<String?> = _readerError.asStateFlow()

    private var searchJob: Job? = null
    private var homeJob: Job? = null
    private var chapterDownloadJob: Job? = null
    private var searchSeq = 0L

    private val connectivityManager =
        application.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            downloadManager.onNetworkTransition()
            resumePendingNetworkDownloads()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                downloadManager.onNetworkTransition()
                resumePendingNetworkDownloads()
            }
        }

        override fun onLost(network: Network) {
            downloadManager.onNetworkTransition()
        }
    }

    init {
        loadHome()
        viewModelScope.launch { _tags.value = repository.fetchTags() }
        viewModelScope.launch { repository.syncLibraryFromServer(accountKey())?.let { _library.value = it } }
        viewModelScope.launch { _updates.value = repository.fetchUpdates() }
        runCatching { connectivityManager?.registerDefaultNetworkCallback(networkCallback) }
        if (downloadManager.hasInternetConnectivity()) {
            resumePendingNetworkDownloads()
        }
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
    }

    private fun resumePendingNetworkDownloads() {
        val pending = downloadManager.pendingAutoResumeDownloads()
        if (pending.isEmpty()) return
        pending.forEach { dl ->
            val s = MangaSeries(id = dl.mangaId, providerId = dl.providerId, title = dl.mangaTitle)
            val c = MangaChapter(id = dl.chapterId, providerId = dl.providerId, chapter = dl.chapterNum, translatedLanguage = dl.lang)
            downloadChapter(s, c, dl.lang)
        }
    }

    fun selectDestination(dest: MangaSidebarDest) {
        _selectedDest.value = dest
        _searchOpen.value = false
        when (dest) {
            MangaSidebarDest.CAT_MANGA -> runCategoryBrowse("Manga")
            MangaSidebarDest.CAT_MANHWA -> runCategoryBrowse("Manhwa")
            MangaSidebarDest.CAT_MANHUA -> runCategoryBrowse("Manhua")
            MangaSidebarDest.CAT_WEBTOON -> runCategoryBrowse("Manhwa")
            MangaSidebarDest.CAT_COMICS -> runCategoryBrowse("All")
            MangaSidebarDest.NEW_CHAPTERS, MangaSidebarDest.UPDATE_HISTORY -> refreshUpdates()
            else -> Unit
        }
    }

    private fun runCategoryBrowse(cat: String) {
        _filterCategory.value = cat
        _searchQuery.value = ""
        triggerSearch()
    }

    fun loadHome(force: Boolean = false) {
        if (!force && homeJob?.isActive == true) return
        if (force) homeJob?.cancel()
        homeJob = viewModelScope.launch {
            val lang = _selectedLang.value
            if (_home.value.trending.isEmpty()) {
                repository.getCachedHome(lang)?.let { _home.value = it }
            }
            if (_home.value.trending.isEmpty()) _homeLoading.value = true
            _homeError.value = null
            repository.fetchHome(lang).onSuccess { (data, _) ->
                _home.value = data
            }.onFailure { err ->
                if (_home.value.trending.isEmpty()) _homeError.value = err.message
            }
            _homeLoading.value = false
        }
    }

    fun setLanguage(code: String) {
        val clean = code.takeIf { it.isNotBlank() && it != "all" } ?: "en"
        _selectedLang.value = clean
        _activeChapterLang.value = clean
        repository.saveSelectedLanguage(clean)
        loadHome(force = true)
        if (_searchOpen.value) triggerSearch()
    }

    fun updateReaderPrefs(prefs: MangaReaderPrefs) {
        _readerPrefs.value = prefs
        repository.saveReaderPrefs(prefs)
    }

    fun openSearch(open: Boolean) {
        _searchOpen.value = open
        if (open && _searchResults.value.isEmpty() && _searchQuery.value.isNotBlank()) {
            triggerSearch()
        }
    }

    fun onSearchQueryChange(q: String) {
        _searchQuery.value = q
        searchJob?.cancel()
        val seq = ++searchSeq
        searchJob = viewModelScope.launch {
            delay(250L)
            if (seq != searchSeq) return@launch
            if (q.isNotBlank()) {
                repository.addSearchHistory(q)
                _searchHistory.value = repository.getSearchHistory()
            }
            executeSearch(seq, offset = 0, append = false)
        }
    }

    fun updateFilters(category: String? = null, status: String? = null, tagId: String? = null, sort: String? = null) {
        category?.let { _filterCategory.value = it }
        status?.let { _filterStatus.value = it }
        tagId?.let { _filterTagId.value = it }
        sort?.let { _filterSort.value = it }
        triggerSearch()
    }

    fun triggerSearch() {
        searchJob?.cancel()
        val seq = ++searchSeq
        searchJob = viewModelScope.launch { executeSearch(seq, offset = 0, append = false) }
    }

    fun loadMoreSearchResults() {
        val current = _searchResults.value
        if (_searchLoading.value || _searchLoadingMore.value || current.size >= _searchTotal.value) return
        val seq = searchSeq
        viewModelScope.launch {
            _searchLoadingMore.value = true
            executeSearch(seq, offset = current.size, append = true)
            _searchLoadingMore.value = false
        }
    }

    private suspend fun executeSearch(seq: Long, offset: Int, append: Boolean) {
        if (!append) _searchLoading.value = true
        _searchError.value = null
        repository.searchManga(
            query = _searchQuery.value,
            lang = _selectedLang.value,
            category = _filterCategory.value,
            status = _filterStatus.value,
            tagId = _filterTagId.value,
            sort = _filterSort.value,
            offset = offset,
        ).onSuccess { (items, total) ->
            if (seq == searchSeq) {
                _searchTotal.value = total
                _searchResults.value = if (append) {
                    (_searchResults.value + items).distinctBy { it.id }
                } else items
            }
        }.onFailure { err ->
            if (seq == searchSeq && !append) _searchError.value = err.message
        }
        if (seq == searchSeq && !append) _searchLoading.value = false
    }

    fun clearSearchHistory() {
        repository.clearSearchHistory()
        _searchHistory.value = emptyList()
    }

    private fun resolveInitialSeriesLang(series: MangaSeries): String {
        val avail = series.availableLanguages
        val pref = _selectedLang.value
        if (avail.isEmpty()) return pref.ifBlank { "en" }
        avail.firstOrNull { it.equals(pref, ignoreCase = true) }?.let { return it }
        avail.firstOrNull { it.equals("en", ignoreCase = true) }?.let { return it }
        return avail.first()
    }

    fun selectSeriesLanguage(lang: String) {
        val s = _detailSeries.value ?: return
        val clean = lang.trim().lowercase().ifBlank { "en" }
        if (_activeSeriesLang.value == clean && _detailChapters.value.isNotEmpty()) return
        _activeSeriesLang.value = clean
        _activeChapterLang.value = clean
        _detailChapters.value = emptyList()
        _chaptersHasMore.value = false
        chaptersNextOffset = null
        viewModelScope.launch {
            _detailLoading.value = true
            loadChaptersFirstPage(s.id, s.providerId, clean)
            _detailLoading.value = false
        }
    }

    fun openSeries(series: MangaSeries) {
        _detailSeries.value = series
        _detailChapters.value = emptyList()
        _chaptersHasMore.value = false
        _chaptersError.value = null
        _chaptersExternalCount.value = 0
        chaptersNextOffset = null
        _seriesLanguages.value = series.languageOptions
        val initialLang = resolveInitialSeriesLang(series)
        _activeSeriesLang.value = initialLang
        repository.recordRecentlyViewed(series)
        _recentlyViewed.value = repository.getRecentlyViewed()
        viewModelScope.launch {
            _detailLoading.value = true
            launch {
                repository.fetchSeriesLanguages(series.id, series.providerId).onSuccess { langs ->
                    if (langs.isNotEmpty()) _seriesLanguages.value = langs
                }
            }
            repository.fetchSeriesDetails(series.id, initialLang, series.providerId).onSuccess { (full, rel) ->
                _detailSeries.value = full
                _detailRelated.value = rel
                if (_seriesLanguages.value.isEmpty()) {
                    _seriesLanguages.value = full.languageOptions
                }
            }
            loadChaptersFirstPage(series.id, series.providerId, initialLang)
            _detailLoading.value = false
        }
    }

    fun openSeriesById(mangaId: String, chapterIdToOpen: String? = null) {
        viewModelScope.launch {
            _detailLoading.value = true
            _chaptersExternalCount.value = 0
            chaptersNextOffset = null
            launch {
                repository.fetchSeriesLanguages(mangaId).onSuccess { langs ->
                    if (langs.isNotEmpty()) _seriesLanguages.value = langs
                }
            }
            repository.fetchSeriesDetails(mangaId, _selectedLang.value).onSuccess { (full, rel) ->
                _detailSeries.value = full
                _detailRelated.value = rel
                if (_seriesLanguages.value.isEmpty()) _seriesLanguages.value = full.languageOptions
                val initialLang = resolveInitialSeriesLang(full)
                _activeSeriesLang.value = initialLang
                repository.recordRecentlyViewed(full)
                _recentlyViewed.value = repository.getRecentlyViewed()
                loadChaptersFirstPage(full.id, full.providerId, initialLang)
                if (!chapterIdToOpen.isNullOrBlank()) {
                    _detailChapters.value.firstOrNull { it.id == chapterIdToOpen }?.let { ch ->
                        openChapterDownloadFirst(ch)
                    }
                }
            }
            _detailLoading.value = false
        }
    }

    fun openOfflineChapter(dl: MangaChapterDownload) {
        val localPages = downloadManager.getVerifiedLocalPages(dl.providerId, dl.chapterId, dl.lang) ?: return
        val series = _detailSeries.value ?: MangaSeries(
            id = dl.mangaId,
            providerId = dl.providerId,
            title = dl.mangaTitle,
        )
        val ch = MangaChapter(
            id = dl.chapterId,
            providerId = dl.providerId,
            chapter = dl.chapterNum.takeIf { it.isNotBlank() },
            translatedLanguage = dl.lang,
            pagesCount = dl.totalPages,
        )
        _detailSeries.value = series
        _activeChapterLang.value = dl.lang
        _activeChapter.value = ch
        val libEntry = _library.value.firstOrNull { it.mangaId == series.id }
        val langProg = repository.getLanguageProgress(accountKey(), series.id, dl.lang)
        _readerInitialPage.value = if (langProg?.first == ch.id) langProg.second else if (libEntry?.lastChapterId == ch.id) libEntry.lastPage else 0
        _readerMode.value = libEntry?.readingMode ?: _readerPrefs.value.defaultMode
        _readerPages.value = localPages.map { "file://$it" }
        _readerError.value = null
        _readerLoading.value = false
    }

    private suspend fun loadChaptersFirstPage(
        mangaId: String,
        providerId: String = "mangadex",
        lang: String = _activeSeriesLang.value,
    ) {
        _chaptersError.value = null
        repository.fetchChaptersPage(
            mangaId = mangaId,
            lang = lang,
            order = if (_chaptersAsc.value) "asc" else "desc",
            offset = 0,
            providerId = providerId
        ).onSuccess { page ->
            _detailChapters.value = page.chapters.distinctBy { it.id }
            _chaptersTotal.value = page.total
            _chaptersHasMore.value = page.hasMore
            _chaptersExternalCount.value = page.externalCount
            chaptersNextOffset = page.nextOffset ?: if (page.hasMore) page.offset + page.rawCount else null
        }.onFailure { err ->
            _chaptersError.value = err.message ?: "Failed to load chapters."
        }
    }

    fun loadMoreChapters() {
        val s = _detailSeries.value ?: return
        if (_chaptersLoadingMore.value || !_chaptersHasMore.value) return
        val nextOffset = chaptersNextOffset ?: return
        viewModelScope.launch {
            _chaptersLoadingMore.value = true
            repository.fetchChaptersPage(
                mangaId = s.id,
                lang = _activeSeriesLang.value,
                order = if (_chaptersAsc.value) "asc" else "desc",
                offset = nextOffset,
                providerId = s.providerId
            ).onSuccess { page ->
                _detailChapters.value = (_detailChapters.value + page.chapters).distinctBy { it.id }
                _chaptersTotal.value = page.total
                _chaptersHasMore.value = page.hasMore
                _chaptersExternalCount.value += page.externalCount
                chaptersNextOffset = page.nextOffset ?: if (page.hasMore) page.offset + page.rawCount else null
            }.onFailure { err ->
                _chaptersError.value = err.message
            }
            _chaptersLoadingMore.value = false
        }
    }

    fun retryLoadChapters() {
        val s = _detailSeries.value ?: return
        viewModelScope.launch {
            _detailLoading.value = true
            loadChaptersFirstPage(s.id, s.providerId, _activeSeriesLang.value)
            _detailLoading.value = false
        }
    }

    fun toggleChapterOrder() {
        _chaptersAsc.value = !_chaptersAsc.value
        retryLoadChapters()
    }

    fun closeSeries() {
        _detailSeries.value = null
        _detailChapters.value = emptyList()
        _seriesLanguages.value = emptyList()
        _chaptersExternalCount.value = 0
        chaptersNextOffset = null
        _downloadGate.value = null
    }

    fun toggleBookmark(series: MangaSeries) {
        val key = accountKey()
        val list = _library.value.toMutableList()
        val idx = list.indexOfFirst { it.mangaId == series.id }
        val updated = if (idx >= 0) {
            list[idx].copy(bookmarked = !list[idx].bookmarked)
        } else {
            MangaLibraryEntry(
                mangaId = series.id,
                providerId = series.providerId,
                title = series.title,
                coverUrl = series.coverUrl,
                status = MangaReadingStatus.READING,
                bookmarked = true,
                selectedLang = _selectedLang.value,
                readingMode = series.defaultReadingMode,
            )
        }
        if (idx >= 0) list[idx] = updated else list.add(0, updated)
        _library.value = list
        repository.saveLocalLibrary(key, list)
        viewModelScope.launch { repository.upsertLibraryRemote(updated) }
    }

    fun setLibraryStatus(series: MangaSeries, status: MangaReadingStatus) {
        val key = accountKey()
        val list = _library.value.toMutableList()
        val idx = list.indexOfFirst { it.mangaId == series.id }
        val updated = if (idx >= 0) {
            list[idx].copy(status = status, bookmarked = true)
        } else {
            MangaLibraryEntry(
                mangaId = series.id,
                providerId = series.providerId,
                title = series.title,
                coverUrl = series.coverUrl,
                status = status,
                bookmarked = true,
                selectedLang = _selectedLang.value,
                readingMode = series.defaultReadingMode,
            )
        }
        if (idx >= 0) list[idx] = updated else list.add(0, updated)
        _library.value = list
        repository.saveLocalLibrary(key, list)
        viewModelScope.launch { repository.upsertLibraryRemote(updated) }
    }

    fun toggleSeriesNotifications(series: MangaSeries) {
        val key = accountKey()
        val list = _library.value.toMutableList()
        val idx = list.indexOfFirst { it.mangaId == series.id }
        if (idx < 0) return
        val updated = list[idx].copy(notifyEnabled = !list[idx].notifyEnabled)
        list[idx] = updated
        _library.value = list
        repository.saveLocalLibrary(key, list)
        viewModelScope.launch { repository.upsertLibraryRemote(updated) }
    }

    /**
     * Fast Online + Offline-Ready Reading Architecture:
     * 1. If a verified local copy exists -> open Reader immediately from disk (zero network).
     * 2. Otherwise -> fetch chapter page URLs and open Reader immediately for lazy progressive loading.
     */
    fun openChapterDownloadFirst(chapter: MangaChapter, langOverride: String? = null) {
        val series = _detailSeries.value ?: return
        val targetLang = (langOverride ?: chapter.translatedLanguage.ifBlank { _activeSeriesLang.value }).ifBlank { "en" }

        val verifiedLocal = downloadManager.getVerifiedLocalPages(series.providerId, chapter.id, targetLang)
        if (verifiedLocal != null) {
            launchReaderWithPages(series, chapter, targetLang, verifiedLocal.map { "file://$it" })
            return
        }

        chapterDownloadJob?.cancel()
        _downloadGate.value = null
        val libEntry = _library.value.firstOrNull { it.mangaId == series.id }
        val langProg = repository.getLanguageProgress(accountKey(), series.id, targetLang)
        val startPage = if (langProg?.first == chapter.id) langProg.second else if (libEntry?.lastChapterId == chapter.id) libEntry.lastPage else 0
        _readerMode.value = libEntry?.readingMode ?: series.defaultReadingMode
        _readerInitialPage.value = startPage
        _activeChapterLang.value = targetLang
        _activeChapter.value = chapter
        _readerPages.value = emptyList()
        _readerError.value = null
        _readerLoading.value = true

        chapterDownloadJob = viewModelScope.launch {
            val pagesRes = repository.fetchChapterPages(chapter.id, series.providerId)
            val cp = pagesRes.getOrNull()
            if (cp == null) {
                _readerLoading.value = false
                _readerError.value = pagesRes.exceptionOrNull()?.message ?: "Unable to fetch chapter pages."
                return@launch
            }
            val urls = if (_readerPrefs.value.dataSaver && cp.pagesDataSaver.isNotEmpty()) cp.pagesDataSaver else cp.pages
            if (urls.isEmpty()) {
                _readerLoading.value = false
                _readerError.value = "No readable pages are available for this chapter."
                return@launch
            }
            launchReaderWithPages(series, chapter, targetLang, urls)
        }
    }

    fun dismissDownloadGate() {
        chapterDownloadJob?.cancel()
        _downloadGate.value = null
    }

    private fun launchReaderWithPages(
        series: MangaSeries,
        chapter: MangaChapter,
        lang: String,
        pageUrls: List<String>,
    ) {
        val libEntry = _library.value.firstOrNull { it.mangaId == series.id }
        val langProg = repository.getLanguageProgress(accountKey(), series.id, lang)
        val startPage = if (langProg?.first == chapter.id) langProg.second else if (libEntry?.lastChapterId == chapter.id) libEntry.lastPage else 0
        val mode = libEntry?.readingMode ?: series.defaultReadingMode
        _readerMode.value = mode
        _readerInitialPage.value = startPage
        _activeChapterLang.value = lang
        _activeChapter.value = chapter
        _readerError.value = null
        _readerLoading.value = false
        _readerPages.value = pageUrls
        loadActiveChapterLanguages(series.id, chapter.chapter.orEmpty(), series.providerId)
    }

    private fun loadActiveChapterLanguages(mangaId: String, chapterNum: String, providerId: String) {
        viewModelScope.launch {
            repository.fetchChapterLanguages(mangaId, chapterNum, providerId)
                .onSuccess { _availableChapterLanguages.value = it }
        }
    }

    fun switchReaderLanguage(option: ChapterLanguageOption) {
        val series = _detailSeries.value ?: return
        val ch = _activeChapter.value ?: return
        val verifiedLocal = downloadManager.getVerifiedLocalPages(series.providerId, option.chapterId, option.lang)
        if (verifiedLocal != null) {
            _selectedLang.value = option.lang
            repository.saveSelectedLanguage(option.lang)
            launchReaderWithPages(
                series,
                ch.copy(id = option.chapterId, translatedLanguage = option.lang),
                option.lang,
                verifiedLocal.map { "file://$it" }
            )
            return
        }
        viewModelScope.launch {
            _readerLoading.value = true
            _readerError.value = null
            val pagesRes = repository.fetchChapterPages(option.chapterId, series.providerId)
            val cp = pagesRes.getOrNull()
            if (cp == null) {
                _readerLoading.value = false
                _readerError.value = pagesRes.exceptionOrNull()?.message ?: "Language unavailable."
                return@launch
            }
            val urls = if (_readerPrefs.value.dataSaver && cp.pagesDataSaver.isNotEmpty()) cp.pagesDataSaver else cp.pages
            _selectedLang.value = option.lang
            repository.saveSelectedLanguage(option.lang)
            launchReaderWithPages(
                series,
                ch.copy(id = option.chapterId, translatedLanguage = option.lang),
                option.lang,
                urls
            )
        }
    }

    fun setReaderMode(mode: MangaReadingMode) {
        _readerMode.value = mode
        val s = _detailSeries.value ?: return
        val ch = _activeChapter.value ?: return
        saveProgress(s, ch, _readerInitialPage.value, 0f, mode)
    }

    fun saveProgress(
        series: MangaSeries,
        chapter: MangaChapter,
        pageIndex: Int,
        percent: Float,
        mode: MangaReadingMode = _readerMode.value,
    ) {
        val key = accountKey()
        val lang = _activeChapterLang.value.ifBlank { _activeSeriesLang.value }
        repository.saveLanguageProgress(key, series.id, lang, chapter.id, pageIndex)
        val list = _library.value.toMutableList()
        val idx = list.indexOfFirst { it.mangaId == series.id }
        val now = System.currentTimeMillis()
        val existing = if (idx >= 0) list[idx] else null
        val updated = (existing ?: MangaLibraryEntry(
            mangaId = series.id,
            providerId = series.providerId,
            title = series.title,
            coverUrl = series.coverUrl,
        )).copy(
            selectedLang = lang,
            lastChapterId = chapter.id,
            lastChapterNum = chapter.chapter ?: chapter.displayLabel,
            lastPage = pageIndex,
            readingPercent = percent,
            readingMode = mode,
            lastReadMs = now,
            unreadCount = 0,
            readChapterIds = (existing?.readChapterIds ?: emptySet()) + chapter.id,
        )
        if (idx >= 0) list[idx] = updated else list.add(0, updated)
        _library.value = list
        repository.saveLocalLibrary(key, list)
        viewModelScope.launch { repository.syncReadingProgressRemote(updated) }
    }

    fun closeReader() {
        _activeChapter.value = null
        _readerPages.value = emptyList()
        _availableChapterLanguages.value = emptyList()
    }

    fun downloadChapter(series: MangaSeries, chapter: MangaChapter, lang: String = _activeSeriesLang.value) {
        viewModelScope.launch {
            repository.fetchChapterPages(chapter.id, series.providerId).onSuccess { cp ->
                val urls = if (_readerPrefs.value.dataSaver && cp.pagesDataSaver.isNotEmpty()) cp.pagesDataSaver else cp.pages
                downloadManager.downloadChapter(
                    providerId = series.providerId,
                    mangaId = series.id,
                    mangaTitle = series.title,
                    chapterId = chapter.id,
                    chapterNum = chapter.chapter ?: chapter.displayLabel,
                    lang = lang,
                    pageUrls = urls,
                ).onSuccess { done ->
                    repository.syncDownloadMetadataRemote(done)
                }
            }
        }
    }

    fun deleteDownload(dl: MangaChapterDownload) {
        downloadManager.deleteByKey(dl.key)
        viewModelScope.launch { repository.deleteDownloadMetadataRemote(dl.chapterId, dl.lang) }
    }

    fun retryDownload(dl: MangaChapterDownload) {
        val s = MangaSeries(id = dl.mangaId, providerId = dl.providerId, title = dl.mangaTitle)
        val c = MangaChapter(id = dl.chapterId, providerId = dl.providerId, chapter = dl.chapterNum, translatedLanguage = dl.lang)
        downloadChapter(s, c, dl.lang)
    }

    fun refreshUpdates() {
        viewModelScope.launch { _updates.value = repository.fetchUpdates() }
    }
}
