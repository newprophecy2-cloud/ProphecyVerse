package com.example.feature.manga.presentation

import android.app.Application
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

class MangaViewModel(application: Application) : AndroidViewModel(application) {

    val repository = MangaRepository(application)
    val downloadManager = MangaDownloadManager(application)

    private val authManager = AuthManager.getInstance(application)
    private fun accountKey(): String = authManager.currentUid.takeIf { it.isNotBlank() } ?: "guest"

    private val _selectedDest = MutableStateFlow(MangaSidebarDest.DISCOVER)
    val selectedDest: StateFlow<MangaSidebarDest> = _selectedDest.asStateFlow()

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

    // Search & Filters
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

    private val _searchLoading = MutableStateFlow(false)
    val searchLoading: StateFlow<Boolean> = _searchLoading.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    private val _searchHistory = MutableStateFlow(repository.getSearchHistory())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    // Library & Updates
    private val _library = MutableStateFlow(repository.getLocalLibrary(accountKey()))
    val library: StateFlow<List<MangaLibraryEntry>> = _library.asStateFlow()

    private val _updates = MutableStateFlow<List<MangaUpdateEvent>>(emptyList())
    val updates: StateFlow<List<MangaUpdateEvent>> = _updates.asStateFlow()

    // Series Detail
    private val _detailSeries = MutableStateFlow<MangaSeries?>(null)
    val detailSeries: StateFlow<MangaSeries?> = _detailSeries.asStateFlow()

    private val _detailRelated = MutableStateFlow<List<MangaSeries>>(emptyList())
    val detailRelated: StateFlow<List<MangaSeries>> = _detailRelated.asStateFlow()

    private val _detailChapters = MutableStateFlow<List<MangaChapter>>(emptyList())
    val detailChapters: StateFlow<List<MangaChapter>> = _detailChapters.asStateFlow()

    private val _detailChapterLang = MutableStateFlow(repository.getSelectedLanguage())
    val detailChapterLang: StateFlow<String> = _detailChapterLang.asStateFlow()

    private val _chaptersAsc = MutableStateFlow(false)
    val chaptersAsc: StateFlow<Boolean> = _chaptersAsc.asStateFlow()

    private val _detailLoading = MutableStateFlow(false)
    val detailLoading: StateFlow<Boolean> = _detailLoading.asStateFlow()

    // Reader
    private val _activeChapter = MutableStateFlow<MangaChapter?>(null)
    val activeChapter: StateFlow<MangaChapter?> = _activeChapter.asStateFlow()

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
    private var searchSeq = 0L

    init {
        loadHome()
        viewModelScope.launch {
            _tags.value = repository.fetchTags()
        }
        viewModelScope.launch {
            repository.syncLibraryFromServer(accountKey())?.let { _library.value = it }
        }
        viewModelScope.launch {
            _updates.value = repository.fetchUpdates()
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
        viewModelScope.launch {
            _searchLoading.value = true
            repository.searchManga("", _selectedLang.value, category = cat, sort = "followedCount")
                .onSuccess { (items, _) -> _searchResults.value = items }
            _searchLoading.value = false
        }
    }

    fun loadHome(force: Boolean = false) {
        viewModelScope.launch {
            val lang = _selectedLang.value
            if (!force && _home.value.trending.isEmpty()) {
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
        _selectedLang.value = code
        repository.saveSelectedLanguage(code)
        _detailChapterLang.value = code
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
            executeSearch(seq)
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
        searchJob = viewModelScope.launch { executeSearch(seq) }
    }

    private suspend fun executeSearch(seq: Long) {
        _searchLoading.value = true
        _searchError.value = null
        repository.searchManga(
            query = _searchQuery.value,
            lang = _selectedLang.value,
            category = _filterCategory.value,
            status = _filterStatus.value,
            tagId = _filterTagId.value,
            sort = _filterSort.value,
        ).onSuccess { (items, _) ->
            if (seq == searchSeq) _searchResults.value = items
        }.onFailure { err ->
            if (seq == searchSeq) _searchError.value = err.message
        }
        if (seq == searchSeq) _searchLoading.value = false
    }

    fun clearSearchHistory() {
        repository.clearSearchHistory()
        _searchHistory.value = emptyList()
    }

    fun openSeries(series: MangaSeries) {
        _detailSeries.value = series
        _detailChapterLang.value = _selectedLang.value
        _detailChapters.value = emptyList()
        repository.recordRecentlyViewed(series)
        _recentlyViewed.value = repository.getRecentlyViewed()
        viewModelScope.launch {
            _detailLoading.value = true
            repository.fetchSeriesDetails(series.id, _detailChapterLang.value).onSuccess { (full, rel) ->
                _detailSeries.value = full
                _detailRelated.value = rel
            }
            loadChaptersForDetail(series.id, _detailChapterLang.value)
            _detailLoading.value = false
        }
    }

    fun openSeriesById(mangaId: String, chapterIdToOpen: String? = null) {
        viewModelScope.launch {
            _detailLoading.value = true
            repository.fetchSeriesDetails(mangaId, _selectedLang.value).onSuccess { (full, rel) ->
                _detailSeries.value = full
                _detailRelated.value = rel
                repository.recordRecentlyViewed(full)
                _recentlyViewed.value = repository.getRecentlyViewed()
                loadChaptersForDetail(full.id, _detailChapterLang.value)
                if (!chapterIdToOpen.isNullOrBlank()) {
                    _detailChapters.value.firstOrNull { it.id == chapterIdToOpen }?.let { ch ->
                        openChapter(ch)
                    }
                }
            }
            _detailLoading.value = false
        }
    }

    fun setDetailLanguage(lang: String) {
        _detailChapterLang.value = lang
        val s = _detailSeries.value ?: return
        viewModelScope.launch { loadChaptersForDetail(s.id, lang) }
    }

    fun toggleChapterOrder() {
        _chaptersAsc.value = !_chaptersAsc.value
        val s = _detailSeries.value ?: return
        viewModelScope.launch { loadChaptersForDetail(s.id, _detailChapterLang.value) }
    }

    private suspend fun loadChaptersForDetail(mangaId: String, lang: String) {
        repository.fetchChapters(mangaId, lang, order = if (_chaptersAsc.value) "asc" else "desc")
            .onSuccess { _detailChapters.value = it }
    }

    fun closeSeries() {
        _detailSeries.value = null
        _detailChapters.value = emptyList()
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

    fun openChapter(chapter: MangaChapter) {
        val series = _detailSeries.value ?: return
        val libEntry = _library.value.firstOrNull { it.mangaId == series.id }
        val startPage = if (libEntry?.lastChapterId == chapter.id) libEntry.lastPage else 0
        val mode = libEntry?.readingMode ?: series.defaultReadingMode
        _readerMode.value = mode
        _readerInitialPage.value = startPage
        _activeChapter.value = chapter
        _readerPages.value = emptyList()
        _readerError.value = null

        val offlinePages = downloadManager.getDownloadedPages(chapter.id)
        if (offlinePages != null) {
            _readerPages.value = offlinePages.map { "file://$it" }
            return
        }

        viewModelScope.launch {
            _readerLoading.value = true
            repository.fetchChapterPages(chapter.id).onSuccess { cp ->
                val list = if (_readerPrefs.value.dataSaver && cp.pagesDataSaver.isNotEmpty()) {
                    cp.pagesDataSaver
                } else cp.pages
                _readerPages.value = list
            }.onFailure { err ->
                _readerError.value = err.message ?: "Failed to load chapter pages."
            }
            _readerLoading.value = false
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
            selectedLang = _detailChapterLang.value,
            lastChapterId = chapter.id,
            lastChapterNum = chapter.chapter,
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
    }

    fun downloadChapter(series: MangaSeries, chapter: MangaChapter) {
        viewModelScope.launch {
            repository.fetchChapterPages(chapter.id).onSuccess { cp ->
                val urls = if (_readerPrefs.value.dataSaver && cp.pagesDataSaver.isNotEmpty()) {
                    cp.pagesDataSaver
                } else cp.pages
                downloadManager.downloadChapter(
                    mangaId = series.id,
                    mangaTitle = series.title,
                    chapterId = chapter.id,
                    chapterNum = chapter.chapter,
                    pageUrls = urls,
                    wifiOnly = _readerPrefs.value.wifiOnlyDownload,
                )
            }
        }
    }

    fun refreshUpdates() {
        viewModelScope.launch {
            _updates.value = repository.fetchUpdates()
        }
    }
}
