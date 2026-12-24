package com.example.feature.manga.presentation

import com.example.core.device.LocalIsTvDevice
import com.example.ui.tv.tvFocusHighlight
import com.example.ui.tv.tvFocusableClickable
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.data.membership.MembershipRepository
import com.example.data.membership.MembershipStatus
import com.example.data.membership.MembershipTier
import com.example.feature.manga.data.*
import kotlinx.coroutines.launch

private val MgBg = Color(0xFF0E0D14)
private val MgCard = Color(0xFF171522)
private val MgPurple = Color(0xFF6440A4)
private val MgAccent = Color(0xFFA855F7)
private val MgMuted = Color(0xFFA1A1B5)

@Composable
fun MangaPremiumLockView(
    isExpired: Boolean,
    onUpgrade: () -> Unit,
    onRefresh: suspend () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MgBg)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding()
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
        }
        Surface(
            color = MgCard,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MgAccent.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = MgAccent, modifier = Modifier.size(44.dp))
                Text(
                    text = if (isExpired) "Premium Subscription Expired" else "Manga is Premium-Only",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Upgrade to Premium or NP-VIP to unlock full Manga & Manhwa chapters, multi-language downloads, and offline reading.",
                    color = MgMuted,
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onUpgrade,
                    colors = ButtonDefaults.buttonColors(containerColor = MgPurple),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Upgrade to Premium", color = Color.White, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { scope.launch { onRefresh() } },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Refresh Entitlement", color = Color.White)
                }
            }
        }
    }
}

@Composable
fun MangaModuleScreen(
    initialDeepLinkMangaId: String? = null,
    initialDeepLinkChapterId: String? = null,
    onUpgradeToPremium: () -> Unit = {},
    vm: MangaViewModel = viewModel(),
) {
    val context = LocalContext.current
    val membershipRepo = remember { MembershipRepository.getInstance(context) }
    val entitlement by membershipRepo.entitlement.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        membershipRepo.refreshAll(forceConfigRefresh = false)
    }

    val effectiveTier = entitlement.effectiveTier()
    val isExpiredOrRevoked = entitlement.status == MembershipStatus.EXPIRED || entitlement.status == MembershipStatus.REVOKED
    val hasPremiumAccess = !isExpiredOrRevoked && (effectiveTier == MembershipTier.PREMIUM || effectiveTier == MembershipTier.NP_VIP)

    if (!hasPremiumAccess) {
        MangaPremiumLockView(
            isExpired = isExpiredOrRevoked,
            onUpgrade = onUpgradeToPremium,
            onRefresh = { membershipRepo.refreshAll(forceConfigRefresh = true) },
        )
        return
    }

    val selectedDest by vm.selectedDest.collectAsState()
    val selectedLang by vm.selectedLang.collectAsState()
    val readerPrefs by vm.readerPrefs.collectAsState()
    val home by vm.home.collectAsState()
    val homeLoading by vm.homeLoading.collectAsState()
    val homeError by vm.homeError.collectAsState()
    val recentlyViewed by vm.recentlyViewed.collectAsState()
    val library by vm.library.collectAsState()
    val updates by vm.updates.collectAsState()
    val downloads by vm.downloadManager.downloads.collectAsState()
    val tags by vm.tags.collectAsState()

    val searchOpen by vm.searchOpen.collectAsState()
    val searchQuery by vm.searchQuery.collectAsState()
    val searchResults by vm.searchResults.collectAsState()
    val searchTotal by vm.searchTotal.collectAsState()
    val searchLoading by vm.searchLoading.collectAsState()
    val searchLoadingMore by vm.searchLoadingMore.collectAsState()
    val searchError by vm.searchError.collectAsState()
    val searchHistory by vm.searchHistory.collectAsState()
    val filterCategory by vm.filterCategory.collectAsState()
    val filterStatus by vm.filterStatus.collectAsState()

    val detailSeries by vm.detailSeries.collectAsState()
    val detailRelated by vm.detailRelated.collectAsState()
    val detailChapters by vm.detailChapters.collectAsState()
    val chaptersTotal by vm.chaptersTotal.collectAsState()
    val chaptersHasMore by vm.chaptersHasMore.collectAsState()
    val chaptersLoadingMore by vm.chaptersLoadingMore.collectAsState()
    val chaptersError by vm.chaptersError.collectAsState()
    val chaptersAsc by vm.chaptersAsc.collectAsState()
    val seriesLanguages by vm.seriesLanguages.collectAsState()
    val activeSeriesLang by vm.activeSeriesLang.collectAsState()
    val chaptersExternalCount by vm.chaptersExternalCount.collectAsState()
    val detailLoading by vm.detailLoading.collectAsState()

    val downloadGate by vm.downloadGate.collectAsState()
    val activeChapter by vm.activeChapter.collectAsState()
    val activeChapterLang by vm.activeChapterLang.collectAsState()
    val availableChapterLanguages by vm.availableChapterLanguages.collectAsState()
    val readerPages by vm.readerPages.collectAsState()
    val readerInitialPage by vm.readerInitialPage.collectAsState()
    val readerMode by vm.readerMode.collectAsState()
    val readerLoading by vm.readerLoading.collectAsState()
    val readerError by vm.readerError.collectAsState()

    LaunchedEffect(initialDeepLinkMangaId, initialDeepLinkChapterId) {
        if (!initialDeepLinkMangaId.isNullOrBlank()) {
            vm.openSeriesById(initialDeepLinkMangaId, initialDeepLinkChapterId)
        }
    }

    // Download-First Gate Modal (downloads & verifies full chapter before opening Reader)
    if (downloadGate != null) {
        val gate = downloadGate!!
        val activeDl = downloads.firstOrNull {
            it.chapterId == gate.chapter.id && it.lang.equals(gate.lang, ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = vm::dismissDownloadGate,
            title = { Text("Preparing Chapter ${gate.chapter.chapter}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (gate.error != null) gate.error
                        else "Downloading ${MangaLanguages.displayName(gate.lang)} pages for verified offline reading...",
                        fontSize = 13.sp,
                        color = if (gate.error != null) Color(0xFFFF5C77) else Color.Unspecified
                    )
                    if (activeDl != null && gate.error == null) {
                        LinearProgressIndicator(
                            progress = { activeDl.progressFraction },
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                        Text(
                            text = "${activeDl.downloadedPages} / ${activeDl.totalPages} pages (${(activeDl.progressFraction * 100).toInt()}%)",
                            fontSize = 12.sp
                        )
                    } else if (gate.isDownloading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp))
                    }
                }
            },
            confirmButton = {
                if (gate.error != null) {
                    Button(onClick = { vm.openChapterDownloadFirst(gate.chapter, gate.lang) }) {
                        Text("Retry Download")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = vm::dismissDownloadGate) { Text("Cancel") }
            }
        )
    }

    // Full-screen Reader when a chapter is open
    if (detailSeries != null && activeChapter != null) {
        MangaReaderScreen(
            series = detailSeries!!,
            chapter = activeChapter!!,
            activeLang = activeChapterLang,
            availableLanguages = availableChapterLanguages,
            downloadedKeys = downloads.filter { it.completed }.map { it.key }.toSet(),
            allChapters = detailChapters,
            pages = readerPages,
            initialPage = readerInitialPage,
            mode = readerMode,
            prefs = readerPrefs,
            loading = readerLoading,
            error = readerError,
            onModeChange = vm::setReaderMode,
            onPrefsChange = vm::updateReaderPrefs,
            onSelectChapter = { ch -> vm.openChapterDownloadFirst(ch) },
            onSelectLanguage = vm::switchReaderLanguage,
            onProgressChanged = { pageIdx, pct ->
                vm.saveProgress(detailSeries!!, activeChapter!!, pageIdx, pct, readerMode)
            },
            onRetry = { vm.openChapterDownloadFirst(activeChapter!!, activeChapterLang) },
            onBack = vm::closeReader,
        )
        return
    }

    // Series Details Screen
    if (detailSeries != null) {
        BackHandler { vm.closeSeries() }
        MangaSeriesDetailScreen(
            series = detailSeries!!,
            related = detailRelated,
            chapters = detailChapters,
            chaptersTotal = chaptersTotal,
            chaptersHasMore = chaptersHasMore,
            chaptersLoadingMore = chaptersLoadingMore,
            chaptersError = chaptersError,
            chaptersAsc = chaptersAsc,
            seriesLanguages = seriesLanguages,
            activeSeriesLang = activeSeriesLang,
            chaptersExternalCount = chaptersExternalCount,
            loading = detailLoading,
            libraryEntry = library.firstOrNull { it.mangaId == detailSeries!!.id },
            downloads = downloads,
            onToggleOrder = vm::toggleChapterOrder,
            onSelectSeriesLanguage = vm::selectSeriesLanguage,
            onLoadMoreChapters = vm::loadMoreChapters,
            onRetryChapters = vm::retryLoadChapters,
            onStartOrContinue = {
                val lib = library.firstOrNull { it.mangaId == detailSeries!!.id }
                val target = detailChapters.firstOrNull { it.id == lib?.lastChapterId }
                    ?: detailChapters.lastOrNull()
                if (target != null) vm.openChapterDownloadFirst(target, activeSeriesLang)
            },
            onToggleBookmark = { vm.toggleBookmark(detailSeries!!) },
            onSetStatus = { st -> vm.setLibraryStatus(detailSeries!!, st) },
            onToggleNotify = { vm.toggleSeriesNotifications(detailSeries!!) },
            onOpenChapter = { ch -> vm.openChapterDownloadFirst(ch, activeSeriesLang) },
            onDownloadChapter = { ch -> vm.downloadChapter(detailSeries!!, ch, activeSeriesLang) },
            onOpenRelated = vm::openSeries,
            onBack = vm::closeSeries,
        )
        return
    }

    val unreadCount = library.sumOf { it.unreadCount }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val isWideScreen = LocalConfiguration.current.screenWidthDp >= 840
    var showDesktopSidebar by remember { mutableStateOf(true) }

    val mainBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MgBg)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF14121D))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (isWideScreen) showDesktopSidebar = !showDesktopSidebar
                        else scope.launch { drawerState.open() }
                    }
                ) {
                    Icon(Icons.Default.Menu, contentDescription = "Manga Menu", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (searchOpen) "Search Manga" else selectedDest.label,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = "Default Language: ${MangaLanguages.displayName(selectedLang)}",
                        color = MgMuted,
                        fontSize = 11.sp,
                    )
                }
                IconButton(onClick = { vm.openSearch(!searchOpen) }) {
                    Icon(
                        imageVector = if (searchOpen) Icons.Default.Close else Icons.Default.Search,
                        contentDescription = "Search",
                        tint = Color.White
                    )
                }
                IconButton(onClick = { vm.selectDestination(MangaSidebarDest.NEW_CHAPTERS) }) {
                    BadgedBox(
                        badge = {
                            if (unreadCount > 0) {
                                Badge(containerColor = Color(0xFFE21B24)) {
                                    Text(unreadCount.toString(), color = Color.White, fontSize = 9.sp)
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Default.Notifications, contentDescription = "Updates", tint = Color.White)
                    }
                }
            }

            if (searchOpen) {
                MangaSearchView(
                    query = searchQuery,
                    results = searchResults,
                    total = searchTotal,
                    loading = searchLoading,
                    loadingMore = searchLoadingMore,
                    error = searchError,
                    history = searchHistory,
                    category = filterCategory,
                    status = filterStatus,
                    onQueryChange = vm::onSearchQueryChange,
                    onFilterChange = vm::updateFilters,
                    onClearHistory = vm::clearSearchHistory,
                    onLoadMore = vm::loadMoreSearchResults,
                    onRetry = vm::triggerSearch,
                    onOpenSeries = vm::openSeries,
                )
            } else {
                when (selectedDest) {
                    MangaSidebarDest.DISCOVER -> MangaDiscoveryView(
                        home = home,
                        library = library,
                        recentlyViewed = recentlyViewed,
                        loading = homeLoading,
                        error = homeError,
                        onRetry = { vm.loadHome(force = true) },
                        onOpenSeries = vm::openSeries,
                        onContinueEntry = { entry -> vm.openSeriesById(entry.mangaId, entry.lastChapterId) },
                    )
                    MangaSidebarDest.TRENDING -> MangaGridScreen("Trending Manga", home.trending, vm::openSeries)
                    MangaSidebarDest.POPULAR -> MangaGridScreen("Popular Manga & Manhwa", home.popularManhwa + home.popularManga, vm::openSeries)
                    MangaSidebarDest.LATEST_UPDATES -> MangaGridScreen("Latest Updates", home.latestUpdates, vm::openSeries)
                    MangaSidebarDest.RECENTLY_ADDED -> MangaGridScreen("Recently Added", home.recentlyAdded, vm::openSeries)
                    MangaSidebarDest.RECOMMENDED -> MangaGridScreen("Recommended for You", home.recommended, vm::openSeries)
                    MangaSidebarDest.CAT_MANGA,
                    MangaSidebarDest.CAT_MANHWA,
                    MangaSidebarDest.CAT_MANHUA,
                    MangaSidebarDest.CAT_WEBTOON,
                    MangaSidebarDest.CAT_COMICS -> MangaGridScreen(
                        selectedDest.label,
                        searchResults,
                        vm::openSeries,
                        loading = searchLoading,
                        hasMore = searchResults.size < searchTotal,
                        onLoadMore = vm::loadMoreSearchResults
                    )
                    MangaSidebarDest.BOOKMARKS -> MangaLibraryView(
                        title = "Bookmarks",
                        entries = library.filter { it.bookmarked },
                        onOpenEntry = { e -> vm.openSeriesById(e.mangaId, e.lastChapterId.takeIf { it.isNotBlank() }) }
                    )
                    MangaSidebarDest.READING -> MangaLibraryView(
                        title = "Reading",
                        entries = library.filter { it.status == MangaReadingStatus.READING },
                        onOpenEntry = { e -> vm.openSeriesById(e.mangaId, e.lastChapterId.takeIf { it.isNotBlank() }) }
                    )
                    MangaSidebarDest.COMPLETED -> MangaLibraryView(
                        title = "Completed",
                        entries = library.filter { it.status == MangaReadingStatus.COMPLETED },
                        onOpenEntry = { e -> vm.openSeriesById(e.mangaId) }
                    )
                    MangaSidebarDest.ON_HOLD -> MangaLibraryView(
                        title = "On Hold",
                        entries = library.filter { it.status == MangaReadingStatus.ON_HOLD },
                        onOpenEntry = { e -> vm.openSeriesById(e.mangaId) }
                    )
                    MangaSidebarDest.PLAN_TO_READ -> MangaLibraryView(
                        title = "Plan to Read",
                        entries = library.filter { it.status == MangaReadingStatus.PLAN_TO_READ },
                        onOpenEntry = { e -> vm.openSeriesById(e.mangaId) }
                    )
                    MangaSidebarDest.DROPPED -> MangaLibraryView(
                        title = "Dropped",
                        entries = library.filter { it.status == MangaReadingStatus.DROPPED },
                        onOpenEntry = { e -> vm.openSeriesById(e.mangaId) }
                    )
                    MangaSidebarDest.HISTORY -> MangaLibraryView(
                        title = "Reading History",
                        entries = library.filter { it.lastReadMs > 0L }.sortedByDescending { it.lastReadMs },
                        onOpenEntry = { e -> vm.openSeriesById(e.mangaId, e.lastChapterId.takeIf { it.isNotBlank() }) }
                    )
                    MangaSidebarDest.DOWNLOADS -> MangaDownloadManagerScreen(
                        vm = vm,
                        onUpgradeToPremium = onUpgradeToPremium,
                    )
                    MangaSidebarDest.NEW_CHAPTERS,
                    MangaSidebarDest.UPDATE_HISTORY -> MangaUpdatesView(
                        updates = updates,
                        onRefresh = vm::refreshUpdates,
                        onOpenUpdate = { u -> vm.openSeriesById(u.mangaId, u.chapterId) },
                    )
                    MangaSidebarDest.LANGUAGES -> MangaLanguagesView(
                        selectedLang = selectedLang,
                        onSelectLang = vm::setLanguage,
                    )
                    MangaSidebarDest.READER_SETTINGS -> MangaReaderPrefsView(
                        prefs = readerPrefs,
                        onSave = vm::updateReaderPrefs,
                    )
                }
            }
        }
    }

    if (isWideScreen) {
        Row(modifier = Modifier.fillMaxSize()) {
            if (showDesktopSidebar) {
                MangaSidebarContent(
                    selected = selectedDest,
                    unreadCount = unreadCount,
                    onSelect = vm::selectDestination,
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                mainBody()
            }
        }
    } else {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(drawerContainerColor = Color(0xFF100E18)) {
                    MangaSidebarContent(
                        selected = selectedDest,
                        unreadCount = unreadCount,
                        onSelect = { d ->
                            vm.selectDestination(d)
                            scope.launch { drawerState.close() }
                        }
                    )
                }
            }
        ) {
            mainBody()
        }
    }
}

@Composable
private fun MangaDiscoveryView(
    home: MangaHomeData,
    library: List<MangaLibraryEntry>,
    recentlyViewed: List<MangaSeries>,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onOpenSeries: (MangaSeries) -> Unit,
    onContinueEntry: (MangaLibraryEntry) -> Unit,
) {
    if (loading && home.trending.isEmpty() && home.popularManhwa.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MgAccent)
        }
        return
    }
    if (error != null && home.trending.isEmpty() && home.popularManhwa.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Text(error, color = MgMuted, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(10.dp))
                Button(onClick = onRetry) { Text("Retry") }
            }
        }
        return
    }

    val continueList = library.filter { it.lastChapterId.isNotBlank() }.sortedByDescending { it.lastReadMs }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 90.dp)
    ) {
        if (continueList.isNotEmpty()) {
            item { MangaSectionTitle("Continue Reading") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(continueList, key = { "cr_${it.mangaId}" }) { entry ->
                        Surface(
                            color = MgCard,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f)),
                            modifier = Modifier.width(220.dp).clickable { onContinueEntry(entry) }
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(
                                    model = entry.coverUrl,
                                    contentDescription = entry.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(56.dp, 76.dp).clip(RoundedCornerShape(8.dp))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.title, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("Ch. ${entry.lastChapterNum} • Pg ${entry.lastPage + 1}", color = MgAccent, fontSize = 11.sp)
                                    LinearProgressIndicator(
                                        progress = { entry.readingPercent.coerceIn(0.05f, 1f) },
                                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(4.dp),
                                        color = MgAccent,
                                        trackColor = Color.White.copy(alpha = 0.1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val sections = listOf(
            "Trending Manga" to home.trending,
            "Popular Manhwa" to home.popularManhwa,
            "Popular Manga" to home.popularManga,
            "Popular Manhua" to home.popularManhua,
            "Latest Updates" to home.latestUpdates,
            "Recently Added" to home.recentlyAdded,
            "Top Rated" to home.topRated,
            "Ongoing Series" to home.ongoing,
            "Completed Series" to home.completed,
            "Recommended for You" to home.recommended,
            "Recently Viewed" to recentlyViewed,
        )
        sections.forEach { (title, items) ->
            if (items.isNotEmpty()) {
                item(key = "hdr_$title") { MangaSectionTitle(title) }
                item(key = "row_$title") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(items, key = { "${title}_${it.id}" }) { s ->
                            MangaPosterCard(s, onClick = { onOpenSeries(s) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaSectionTitle(title: String) {
    Text(
        text = title,
        color = Color.White,
        fontSize = 16.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
    )
}

@Composable
private fun MangaPosterCard(series: MangaSeries, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(124.dp)
            .tvFocusableClickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.70f)
                .clip(RoundedCornerShape(10.dp))
                .background(MgCard)
        ) {
            AsyncImage(
                model = series.coverUrl,
                contentDescription = series.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
            ) {
                Text(
                    text = series.category,
                    color = Color(0xFFD8B4FE),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(series.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (series.latestChapter.isNotBlank()) {
            Text("Ch. ${series.latestChapter}", color = MgMuted, fontSize = 10.5.sp)
        }
    }
}

@Composable
private fun MangaGridScreen(
    title: String,
    items: List<MangaSeries>,
    onOpenSeries: (MangaSeries) -> Unit,
    loading: Boolean = false,
    hasMore: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
) {
    if (loading && items.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MgAccent)
        }
        return
    }
    val gridState = rememberLazyGridState()
    LaunchedEffect(gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index, items.size, hasMore) {
        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (hasMore && onLoadMore != null && items.isNotEmpty() && lastVisible >= items.size - 6) {
            onLoadMore()
        }
    }
    val isTv = LocalIsTvDevice.current
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = if (isTv) 156.dp else 116.dp),
        contentPadding = PaddingValues(if (isTv) 24.dp else 14.dp),
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 18.dp else 14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(items, key = { "${title}_${it.id}" }) { s ->
            MangaPosterCard(s, onClick = { onOpenSeries(s) })
        }
    }
}

@Composable
private fun MangaSearchView(
    query: String,
    results: List<MangaSeries>,
    total: Int,
    loading: Boolean,
    loadingMore: Boolean,
    error: String?,
    history: List<String>,
    category: String,
    status: String,
    onQueryChange: (String) -> Unit,
    onFilterChange: (category: String?, status: String?, tagId: String?, sort: String?) -> Unit,
    onClearHistory: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenSeries: (MangaSeries) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("Search manga, manhwa, author...", color = MgMuted) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = MgMuted) },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear", tint = MgMuted)
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            shape = RoundedCornerShape(12.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(listOf("All", "Manga", "Manhwa", "Manhua")) { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { onFilterChange(cat, null, null, null) },
                    label = { Text(cat, fontSize = 11.sp) }
                )
            }
            items(listOf("All", "ongoing", "completed")) { st ->
                FilterChip(
                    selected = status == st,
                    onClick = { onFilterChange(null, st, null, null) },
                    label = { Text(st.replaceFirstChar { it.uppercase() }, fontSize = 11.sp) }
                )
            }
        }

        if (query.isBlank() && history.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recent Searches", color = MgMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onClearHistory) { Text("Clear", fontSize = 11.sp) }
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(history) { h ->
                    AssistChip(onClick = { onQueryChange(h) }, label = { Text(h, fontSize = 11.sp) })
                }
            }
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MgAccent)
            }
        } else if (error != null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error, color = MgMuted, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = onRetry) { Text("Retry") }
                }
            }
        } else if (results.isEmpty() && query.isNotBlank()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No results found for \"$query\".", color = MgMuted, fontSize = 13.sp)
            }
        } else {
            MangaGridScreen(
                title = "Search Results",
                items = results,
                onOpenSeries = onOpenSeries,
                loading = loadingMore,
                hasMore = results.size < total,
                onLoadMore = onLoadMore
            )
        }
    }
}

@Composable
private fun MangaSeriesDetailScreen(
    series: MangaSeries,
    related: List<MangaSeries>,
    chapters: List<MangaChapter>,
    chaptersTotal: Int,
    chaptersHasMore: Boolean,
    chaptersLoadingMore: Boolean,
    chaptersError: String?,
    chaptersAsc: Boolean,
    seriesLanguages: List<SeriesLanguageOption>,
    activeSeriesLang: String,
    chaptersExternalCount: Int,
    loading: Boolean,
    libraryEntry: MangaLibraryEntry?,
    downloads: List<MangaChapterDownload>,
    onToggleOrder: () -> Unit,
    onSelectSeriesLanguage: (String) -> Unit,
    onLoadMoreChapters: () -> Unit,
    onRetryChapters: () -> Unit,
    onStartOrContinue: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSetStatus: (MangaReadingStatus) -> Unit,
    onToggleNotify: () -> Unit,
    onOpenChapter: (MangaChapter) -> Unit,
    onDownloadChapter: (MangaChapter) -> Unit,
    onOpenRelated: (MangaSeries) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var showStatusMenu by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MgBg),
        contentPadding = PaddingValues(bottom = 90.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(series.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "Read ${series.title} on ProphecyVerse")
                    }
                    ctx.startActivity(Intent.createChooser(shareIntent, "Share Manga"))
                }) {
                    Icon(Icons.Default.Share, contentDescription = "Share", tint = Color.White)
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                AsyncImage(
                    model = series.coverUrl,
                    contentDescription = series.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.width(120.dp).aspectRatio(0.70f).clip(RoundedCornerShape(10.dp))
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(series.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    if (series.author.isNotBlank()) {
                        Text("Author: ${series.author}", color = MgMuted, fontSize = 12.sp)
                    }
                    Text("${series.category} • ${series.publicationStatus.replaceFirstChar { it.uppercase() }}", color = MgAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    if (series.year != null) {
                        Text("Year: ${series.year}", color = MgMuted, fontSize = 11.sp)
                    }
                    val langDisplay = MangaLanguages.displayName(activeSeriesLang)
                    Text(
                        if (chaptersTotal > chapters.size) "${chapters.size} readable of $chaptersTotal entries ($langDisplay)"
                        else "${chapters.size} readable chapters ($langDisplay)",
                        color = MgMuted,
                        fontSize = 11.sp
                    )
                }
            }
        }

        if (seriesLanguages.isNotEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(seriesLanguages, key = { "sl_${it.code}" }) { opt ->
                        val selected = opt.code.equals(activeSeriesLang, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectSeriesLanguage(opt.code) },
                            label = {
                                Text(
                                    opt.name,
                                    fontSize = 11.5.sp,
                                    color = if (selected) Color.White else MgMuted
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MgPurple,
                                containerColor = MgCard
                            )
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onStartOrContinue,
                    enabled = chapters.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = MgPurple),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (libraryEntry?.lastChapterNum?.isNotBlank() == true)
                            "Continue Ch. ${libraryEntry.lastChapterNum}"
                        else "Start Reading",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedButton(onClick = onToggleBookmark) {
                    Icon(
                        imageVector = if (libraryEntry?.bookmarked == true) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        contentDescription = "Bookmark",
                        tint = if (libraryEntry?.bookmarked == true) MgAccent else Color.White
                    )
                }
                Box {
                    OutlinedButton(onClick = { showStatusMenu = true }) {
                        Text(libraryEntry?.status?.label ?: "Status", fontSize = 11.sp, color = Color.White)
                    }
                    DropdownMenu(expanded = showStatusMenu, onDismissRequest = { showStatusMenu = false }) {
                        MangaReadingStatus.entries.forEach { st ->
                            DropdownMenuItem(
                                text = { Text(st.label) },
                                onClick = {
                                    showStatusMenu = false
                                    onSetStatus(st)
                                }
                            )
                        }
                    }
                }
                if (libraryEntry?.bookmarked == true) {
                    OutlinedButton(onClick = onToggleNotify) {
                        Icon(
                            imageVector = if (libraryEntry.notifyEnabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                            contentDescription = "Notify",
                            tint = if (libraryEntry.notifyEnabled) MgAccent else MgMuted
                        )
                    }
                }
            }
        }

        if (series.synopsis.isNotBlank()) {
            item {
                Text(
                    text = series.synopsis,
                    color = Color(0xFFD1D5DB),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Chapters (${chapters.size})", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onToggleOrder) {
                    Text(if (chaptersAsc) "Oldest First" else "Newest First", color = MgAccent, fontSize = 12.sp)
                }
            }
        }

        if (loading && chapters.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MgAccent)
                }
            }
        } else if (chaptersError != null && chapters.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(chaptersError, color = Color(0xFFFF5C77), fontSize = 12.5.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = onRetryChapters) { Text("Retry Chapters") }
                }
            }
        } else if (!loading && chapters.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        if (chaptersExternalCount > 0)
                            "No hosted pages in ${MangaLanguages.displayName(activeSeriesLang)} ($chaptersExternalCount external publisher links). Try another language above."
                        else
                            "No readable chapters available in ${MangaLanguages.displayName(activeSeriesLang)}.",
                        color = MgMuted,
                        fontSize = 12.5.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        items(chapters, key = { it.id }) { ch ->
            val isRead = libraryEntry?.readChapterIds?.contains(ch.id) == true
            val dl = downloads.firstOrNull { it.chapterId == ch.id && it.lang.equals(activeSeriesLang, ignoreCase = true) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenChapter(ch) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ch.formattedTitle(),
                        color = if (isRead) MgMuted else Color.White,
                        fontSize = 13.sp,
                        fontWeight = if (isRead) FontWeight.Normal else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOf("${ch.pagesCount} pages", ch.scanlationGroup, if (dl?.completed == true) "Downloaded" else "").filter { it.isNotBlank() }.joinToString(" • "),
                        color = if (dl?.completed == true) Color(0xFF10B981) else MgMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { onDownloadChapter(ch) }) {
                    Icon(
                        imageVector = if (dl?.completed == true) Icons.Default.DownloadDone else Icons.Default.Download,
                        contentDescription = "Download Chapter",
                        tint = if (dl?.completed == true) Color(0xFF10B981) else MgMuted
                    )
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
        }

        if (chaptersHasMore) {
            item(key = "load_more_chapters") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (chaptersLoadingMore) {
                        CircularProgressIndicator(color = MgAccent, modifier = Modifier.size(24.dp))
                    } else {
                        OutlinedButton(onClick = onLoadMoreChapters) {
                            Text("Load More Chapters (${chapters.size}/$chaptersTotal)", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (related.isNotEmpty()) {
            item { MangaSectionTitle("Similar Recommendations") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(related, key = { "rel_${it.id}" }) { r ->
                        MangaPosterCard(r, onClick = { onOpenRelated(r) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaLibraryView(
    title: String,
    entries: List<MangaLibraryEntry>,
    onOpenEntry: (MangaLibraryEntry) -> Unit,
) {
    if (entries.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No entries in $title yet.", color = MgMuted, fontSize = 13.sp)
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(entries, key = { "${title}_${it.mangaId}" }) { e ->
            Surface(
                color = MgCard,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().clickable { onOpenEntry(e) }
            ) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = e.coverUrl,
                        contentDescription = e.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(54.dp, 74.dp).clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(e.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Status: ${e.status.label}", color = MgMuted, fontSize = 11.sp)
                        if (e.lastChapterNum.isNotBlank()) {
                            Text("Last read: Ch. ${e.lastChapterNum} • Page ${e.lastPage + 1}", color = MgAccent, fontSize = 11.sp)
                        }
                    }
                    if (e.unreadCount > 0) {
                        Badge(containerColor = Color(0xFFE21B24)) {
                            Text("${e.unreadCount} new", color = Color.White, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaUpdatesView(
    updates: List<MangaUpdateEvent>,
    onRefresh: () -> Unit,
    onOpenUpdate: (MangaUpdateEvent) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Chapter Updates (${updates.size})", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = onRefresh) { Text("Refresh", color = MgAccent) }
        }
        if (updates.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No new chapter updates detected yet. Bookmark series to track updates.", color = MgMuted, fontSize = 12.5.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(updates, key = { it.id }) { u ->
                    Surface(
                        color = MgCard,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenUpdate(u) }
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(model = u.coverUrl, contentDescription = u.mangaTitle, modifier = Modifier.size(46.dp, 64.dp).clip(RoundedCornerShape(6.dp)))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(u.mangaTitle, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text("Chapter ${u.chapterNum} (${MangaLanguages.displayName(u.lang)})", color = MgAccent, fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaLanguagesView(
    selectedLang: String,
    onSelectLang: (String) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(MangaLanguages.ALL, key = { it.code }) { opt ->
            val active = selectedLang.equals(opt.code, ignoreCase = true)
            Surface(
                color = if (active) MgPurple.copy(alpha = 0.25f) else MgCard,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.8.dp, if (active) MgAccent else Color.Transparent),
                modifier = Modifier.fillMaxWidth().clickable { onSelectLang(opt.code) }
            ) {
                Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(opt.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(opt.nativeName, color = MgMuted, fontSize = 11.5.sp)
                    }
                    if (active) Icon(Icons.Default.Check, contentDescription = null, tint = MgAccent)
                }
            }
        }
    }
}

@Composable
private fun MangaReaderPrefsView(
    prefs: MangaReaderPrefs,
    onSave: (MangaReaderPrefs) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Default Reading Mode", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        items(MangaReadingMode.entries) { m ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onSave(prefs.copy(defaultMode = m)) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = prefs.defaultMode == m, onClick = { onSave(prefs.copy(defaultMode = m)) })
                Text(m.label, color = Color.White, fontSize = 13.sp)
            }
        }
        item {
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Data Saver Mode", color = Color.White, fontSize = 13.sp)
                Switch(checked = prefs.dataSaver, onCheckedChange = { onSave(prefs.copy(dataSaver = it)) })
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Auto Next Chapter", color = Color.White, fontSize = 13.sp)
                Switch(checked = prefs.autoNextChapter, onCheckedChange = { onSave(prefs.copy(autoNextChapter = it)) })
            }
        }
    }
}
