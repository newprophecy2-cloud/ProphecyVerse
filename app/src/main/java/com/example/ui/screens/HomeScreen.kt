package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.example.ui.tv.safeOpenExternalUrl
import com.example.ui.tv.tvFocusHighlight
import com.example.ui.tv.tvFocusableClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.feature.manga.presentation.MangaModuleScreen
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.firebase.AuthManager
import com.example.data.local.AnimeEntry
import com.example.data.local.PlaybackHistory
import com.example.ui.components.AnimeCard
import com.example.ui.components.MovieBoxRankedPosterCard
import com.example.ui.components.MovieBoxUnderlineTabBar
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShimmerCard
import com.example.ui.theme.AccentGold
import com.example.ui.theme.MovieBoxBrandBlue
import com.example.ui.theme.MovieBoxHeaderGradStart
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceHighlight
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.HomeViewModel
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onAnimeClick: (String) -> Unit,
    onPlayHistoryClick: (String, String) -> Unit,
    onSearchClick: () -> Unit = {},
    onOpenTvChannels: () -> Unit = {},
    onOpenTvPlayer: (String) -> Unit = {}
) {
    val listState = rememberLazyListState()
    val tvContext = androidx.compose.ui.platform.LocalContext.current
    var tvChannels by remember { mutableStateOf<List<com.example.feature.tv.TvChannel>>(emptyList()) }
    var tvLoading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        tvLoading = true
        com.example.feature.tv.TvRepository.fetchGroupedChannels(tvContext)
            .onSuccess { data ->
                tvChannels = data.trending.ifEmpty { data.latest }.take(20)
                tvLoading = false
            }
            .onFailure {
                tvLoading = false
            }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.checkAndRefreshOnResume()
    }

    val trending by viewModel.trending.collectAsStateWithLifecycle()
    val seasonal by viewModel.seasonal.collectAsStateWithLifecycle()
    val popular by viewModel.popular.collectAsStateWithLifecycle()
    val kdramas by viewModel.kdramas.collectAsStateWithLifecycle()
    val animes by viewModel.animes.collectAsStateWithLifecycle()
    val movies by viewModel.movies.collectAsStateWithLifecycle()
    val webSeries by viewModel.webSeries.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val errorDebugCode by viewModel.errorDebugCode.collectAsStateWithLifecycle()
    val allTabsFailed by viewModel.allTabsFailed.collectAsStateWithLifecycle()
    val allTabsEmpty by viewModel.allTabsEmpty.collectAsStateWithLifecycle()
    val failedTabErrors by viewModel.failedTabErrors.collectAsStateWithLifecycle()

    val heroItems: List<AnimeEntry> = remember(
        selectedCategory, trending, seasonal, movies, webSeries, kdramas, animes
    ) {
        val pool = when (selectedCategory) {
            "KDRAMA" -> kdramas
            "MOVIES" -> movies
            "SERIES" -> webSeries
            "ANIME" -> animes
            else -> trending.ifEmpty { movies }
        }
        val withBanner = pool.filter { !it.bannerUrl.isNullOrBlank() }
        (withBanner + pool).distinctBy { it.id }.take(5)
    }

    val cyclingSearchHints = remember(trending, movies) {
        (trending + movies).map { it.preferredTitle }.distinct().take(6)
            .ifEmpty { listOf("Search movies, series, anime...") }
    }
    var hintIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(cyclingSearchHints) {
        while (true) {
            delay(3500)
            if (cyclingSearchHints.isNotEmpty()) {
                hintIndex = (hintIndex + 1) % cyclingSearchHints.size
            }
        }
    }

    var browseMoreSection by remember { mutableStateOf<Pair<String, List<AnimeEntry>>?>(null) }

    BackHandler(enabled = browseMoreSection != null) {
        browseMoreSection = null
    }

    val context = LocalContext.current
    val authManager = remember { AuthManager.getInstance(context) }
    val isGuest = authManager.isGuest
    var showAccountDialog by remember { mutableStateOf(false) }

    val categoryTabs = remember {
        listOf(
            "ALL" to "Trending",
            "MOVIES" to "Movies",
            "SERIES" to "TV Series",
            "ANIME" to "Anime",
            "KDRAMA" to "K-Drama"
        )
    }
    val selectedTabIndex = categoryTabs.indexOfFirst { it.first == selectedCategory }.coerceAtLeast(0)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark)
    ) {
        // Subtle ambient top glow matching fragment_home.xml
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MovieBoxHeaderGradStart.copy(alpha = 0.42f),
                            com.example.ui.theme.LocalAppThemePalette.current.brand.copy(alpha = 0.06f),
                            SpaceDark
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Compact single-row MovieBox Top Header (ll_tab from fragment_home.xml)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            Brush.linearGradient(listOf(MovieBoxBrandBlue, com.example.ui.theme.LocalAppThemePalette.current.brandBright))
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "ProphecyVerse",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SurfaceVariantDark.copy(alpha = 0.92f),
                    border = BorderStroke(0.5.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .tvFocusableClickable(shape = RoundedCornerShape(18.dp), onClick = onSearchClick)
                        .testTag("home_search_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            AnimatedContent(
                                targetState = cyclingSearchHints[hintIndex % cyclingSearchHints.size],
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "search_hint_cycle"
                            ) { hintTitle ->
                                Text(
                                    text = hintTitle,
                                    color = TextSecondary,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Search",
                            color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(
                    onClick = { com.example.data.notice.NoticeManager.getInstance(context).showNotice() },
                    modifier = Modifier
                        .size(34.dp)
                        .tvFocusHighlight(shape = CircleShape)
                        .testTag("open_notice_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Campaign,
                        contentDescription = "Notices",
                        tint = TextSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                IconButton(
                    onClick = { viewModel.refreshHome() },
                    modifier = Modifier
                        .size(34.dp)
                        .tvFocusHighlight(shape = CircleShape)
                        .testTag("refresh_home_button")
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            tint = TextSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                if (isGuest) {
                    IconButton(
                        onClick = { showAccountDialog = true },
                        modifier = Modifier
                            .size(34.dp)
                            .tvFocusHighlight(shape = CircleShape)
                            .testTag("topbar_login_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountCircle,
                            contentDescription = "Log In",
                            tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .padding(start = 2.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(com.example.ui.theme.LocalAppThemePalette.current.brand)
                            .tvFocusableClickable(shape = CircleShape) { showAccountDialog = true }
                            .testTag("topbar_account_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = authManager.currentUser?.email?.firstOrNull()?.uppercase() ?: "U",
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            var homeRootSection by rememberSaveable { mutableStateOf("CONTENT") }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("CONTENT" to "Content", "MANGA" to "Manga").forEach { (key, label) ->
                    val active = homeRootSection == key
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) Color(0xFF6440A4) else SurfaceVariantDark.copy(alpha = 0.7f),
                        border = BorderStroke(0.5.dp, if (active) Color(0xFFA855F7) else Color.White.copy(alpha = 0.1f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .tvFocusableClickable(shape = RoundedCornerShape(10.dp)) { homeRootSection = key }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                color = if (active) Color.White else TextSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (homeRootSection == "MANGA") {
                MangaModuleScreen()
            } else {
                // MovieBox Underline Category Tabs (magic_indicator from fragment_home.xml)
                MovieBoxUnderlineTabBar(
                    tabs = categoryTabs.map { it.second },
                    selectedIndex = selectedTabIndex,
                    onTabSelected = { idx ->
                        browseMoreSection = null
                        viewModel.selectCategory(categoryTabs[idx].first)
                    },
                    itemModifierProvider = { idx ->
                        Modifier.testTag("chip_category_${categoryTabs[idx].first}")
                    }
                )

                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = { viewModel.refreshHome() },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("home_screen")
                ) {
                if (browseMoreSection != null) {
                    val (secTitle, secItems) = browseMoreSection!!
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 90.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { browseMoreSection = null }
                                    .padding(vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = secTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = TextPrimary
                                )
                            }
                        }
                        items(secItems.chunked(3)) { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { item ->
                                    AnimeCard(
                                        anime = item,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onAnimeClick(item.id) }
                                    )
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 90.dp)
                    ) {
                        if (allTabsFailed && !isRefreshing) {
                            item {
                                Surface(
                                    color = SurfaceDark,
                                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 28.dp)
                                        .testTag("home_full_error_state")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Unable to load Home",
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = errorMessage ?: "Content temporarily unavailable. Please try again.",
                                            color = TextSecondary,
                                            fontSize = 13.sp
                                        )
                                        if (!errorDebugCode.isNullOrBlank()) {
                                            Text(
                                                text = "Code: $errorDebugCode",
                                                color = TextSecondary.copy(alpha = 0.7f),
                                                fontSize = 11.sp
                                            )
                                        }
                                        Button(
                                            onClick = { viewModel.refreshHome(force = true) },
                                            colors = ButtonDefaults.buttonColors(containerColor = MovieBoxBrandBlue),
                                            modifier = Modifier.testTag("home_retry_button")
                                        ) {
                                            Text("Retry", color = Color.White, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        } else if (allTabsEmpty && !isRefreshing) {
                            item {
                                Surface(
                                    color = SurfaceDark,
                                    border = BorderStroke(0.5.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 28.dp)
                                        .testTag("home_empty_state")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "No content available.",
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Button(
                                            onClick = { viewModel.refreshHome(force = true) },
                                            colors = ButtonDefaults.buttonColors(containerColor = MovieBoxBrandBlue)
                                        ) {
                                            Text("Retry", color = Color.White)
                                        }
                                    }
                                }
                            }
                        } else {
                            if (failedTabErrors.isNotEmpty()) {
                                item {
                                    Surface(
                                        color = SurfaceDark,
                                        border = BorderStroke(0.8.dp, Color(0xFFF59E0B).copy(alpha = 0.5f)),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                            .testTag("home_partial_error_banner")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                failedTabErrors.forEach { tab ->
                                                    Text(
                                                        text = "${tab.label}: ${tab.error?.message ?: "Unavailable"} (${tab.error?.debugCode ?: "ERROR"})",
                                                        color = TextSecondary,
                                                        fontSize = 11.5.sp
                                                    )
                                                }
                                            }
                                            Button(
                                                onClick = { viewModel.refreshHome(force = true) },
                                                colors = ButtonDefaults.buttonColors(containerColor = MovieBoxBrandBlue)
                                            ) {
                                                Text("Retry", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }

                        // Auto-Sliding Hero Carousel
                        if (heroItems.isNotEmpty()) {
                            item {
                                HeroCarouselBanner(
                                    items = heroItems,
                                    onItemClick = onAnimeClick
                                )
                            }
                        }

                        // Circular Live TV Channels Carousel directly below Hero Banner
                        if (tvLoading || tvChannels.isNotEmpty()) {
                            item(key = "tv_channels_carousel") {
                                com.example.feature.tv.TvCircularCarouselSection(
                                    channels = tvChannels,
                                    isLoading = tvLoading,
                                    onChannelClick = { ch -> onOpenTvPlayer(ch.id) },
                                    onSeeAllClick = onOpenTvChannels
                                )
                            }
                        }

                        // Continue Watching rail
                        if (continueWatching.isNotEmpty()) {
                            item {
                                SectionHeader(title = "Continue Watching", subtitle = "Resume playback")
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(continueWatching, key = { it.id }) { history ->
                                        ContinueWatchingCard(
                                            history = history,
                                            onClick = { onPlayHistoryClick(history.animeId, history.episodeId) }
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }

                        // Top 10 Trending Rail
                        if (selectedCategory == "ALL") {
                            item {
                                SectionHeader(
                                    title = "Trending Now",
                                    subtitle = "Hot picks right now",
                                    onSeeAllClick = if (trending.isNotEmpty()) {
                                        { browseMoreSection = "Trending Now" to trending }
                                    } else null
                                )
                                if (trending.isEmpty() && isRefreshing) {
                                    LoadingRail()
                                } else if (trending.isNotEmpty()) {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                                        modifier = Modifier.testTag("trending_rail")
                                    ) {
                                        itemsIndexed(trending, key = { _, it -> it.id }) { index, anime ->
                                            if (index < 10) {
                                                MovieBoxRankedPosterCard(
                                                    anime = anime,
                                                    rank = index + 1,
                                                    modifier = Modifier.width(114.dp),
                                                    onClick = { onAnimeClick(anime.id) }
                                                )
                                            } else {
                                                AnimeCard(
                                                    anime = anime,
                                                    modifier = Modifier.width(114.dp),
                                                    onClick = { onAnimeClick(anime.id) }
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }

                        item(key = "ad_slot_discovery") {
                            com.example.ads.AdPlacementSlot(com.example.ads.AdPlacementRegistry.DISCOVERY)
                        }

                        // Movies Rail
                        if (selectedCategory == "ALL" || selectedCategory == "MOVIES") {
                            item {
                                SectionHeader(
                                    title = "Movies",
                                    subtitle = "Popular films & blockbusters",
                                    onSeeAllClick = if (movies.isNotEmpty()) {
                                        { browseMoreSection = "Movies" to movies }
                                    } else null
                                )
                                if (movies.isEmpty() && isRefreshing) {
                                    LoadingRail()
                                } else if (movies.isNotEmpty()) {
                                    AnimeRail(
                                        animes = movies,
                                        onAnimeClick = onAnimeClick,
                                        testTagPrefix = "movies"
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }

                        item(key = "ad_slot_home") {
                            com.example.ads.AdPlacementSlot(com.example.ads.AdPlacementRegistry.HOME)
                        }

                        // Series Rail
                        if ((selectedCategory == "ALL" && webSeries.isNotEmpty()) || selectedCategory == "SERIES") {
                            item {
                                SectionHeader(
                                    title = "TV & Web Series",
                                    subtitle = "Binge-worthy episodes",
                                    onSeeAllClick = if (webSeries.isNotEmpty()) {
                                        { browseMoreSection = "TV & Web Series" to webSeries }
                                    } else null
                                )
                                if (webSeries.isEmpty() && isRefreshing) {
                                    LoadingRail()
                                } else if (webSeries.isNotEmpty()) {
                                    AnimeRail(
                                        animes = webSeries,
                                        onAnimeClick = onAnimeClick,
                                        testTagPrefix = "series"
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }

                        // K-Drama Rail
                        if ((selectedCategory == "ALL" && kdramas.isNotEmpty()) || selectedCategory == "KDRAMA") {
                            item {
                                SectionHeader(
                                    title = "K-Drama Hits",
                                    subtitle = "Top Korean series",
                                    onSeeAllClick = if (kdramas.isNotEmpty()) {
                                        { browseMoreSection = "K-Drama Hits" to kdramas }
                                    } else null
                                )
                                if (kdramas.isEmpty() && isRefreshing) {
                                    LoadingRail()
                                } else if (kdramas.isNotEmpty()) {
                                    AnimeRail(
                                        animes = kdramas,
                                        onAnimeClick = onAnimeClick,
                                        testTagPrefix = "kdrama"
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }

                        // Dedicated Anime & Recommended Anime Rails
                        if (selectedCategory == "ALL" || selectedCategory == "ANIME") {
                            item(key = "home_anime_section") {
                                SectionHeader(
                                    title = "Anime",
                                    subtitle = "Top Japanese anime series & films",
                                    onSeeAllClick = if (animes.isNotEmpty()) {
                                        { browseMoreSection = "Anime" to animes }
                                    } else null
                                )
                                if (animes.isEmpty() && isRefreshing) {
                                    LoadingRail()
                                } else if (animes.isNotEmpty()) {
                                    AnimeRail(
                                        animes = animes.take(16),
                                        onAnimeClick = onAnimeClick,
                                        testTagPrefix = "anime"
                                    )
                                } else if (selectedCategory == "ANIME") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text("No anime titles available right now.", color = TextSecondary, fontSize = 13.sp)
                                        Button(onClick = { viewModel.refreshHome(force = true) }) {
                                            Text("Retry")
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }

                            val recommendedAnime = if (animes.size > 8) animes.drop(8).take(16) else animes.reversed().take(16)
                            if (recommendedAnime.isNotEmpty()) {
                                item(key = "home_recommended_anime_section") {
                                    SectionHeader(
                                        title = "Recommended Anime",
                                        subtitle = "Picked for anime fans",
                                        onSeeAllClick = { browseMoreSection = "Recommended Anime" to recommendedAnime }
                                    )
                                    AnimeRail(
                                        animes = recommendedAnime,
                                        onAnimeClick = onAnimeClick,
                                        testTagPrefix = "anime_rec"
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                }
                            }
                        }

                        // Latest & Top Rated
                        if (selectedCategory == "ALL") {
                            item {
                                SectionHeader(
                                    title = "Latest Releases",
                                    subtitle = "Fresh series & drops",
                                    onSeeAllClick = if (seasonal.isNotEmpty()) {
                                        { browseMoreSection = "Latest Releases" to seasonal }
                                    } else null
                                )
                                if (seasonal.isEmpty() && isRefreshing) {
                                    LoadingRail()
                                } else if (seasonal.isNotEmpty()) {
                                    AnimeRail(
                                        animes = seasonal,
                                        onAnimeClick = onAnimeClick,
                                        testTagPrefix = "seasonal"
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }

                            item {
                                SectionHeader(
                                    title = "Top Rated",
                                    subtitle = "All-time top favorites",
                                    onSeeAllClick = if (popular.isNotEmpty()) {
                                        { browseMoreSection = "Top Rated" to popular }
                                    } else null
                                )
                                if (popular.isEmpty() && isRefreshing) {
                                    LoadingRail()
                                } else if (popular.isNotEmpty()) {
                                    AnimeRail(
                                        animes = popular,
                                        onAnimeClick = onAnimeClick,
                                        testTagPrefix = "popular"
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }
                        }
                    }
                }
            }
            }
        }
    }

    if (showAccountDialog) {
        AccountDialog(onDismissRequest = { showAccountDialog = false })
    }
}

sealed interface HeroCarouselItem {
    data class Content(val anime: AnimeEntry) : HeroCarouselItem
    data class CustomAd(val slide: com.example.ads.HeroAdSlide) : HeroCarouselItem
    data class UnityBanner(val placementId: String) : HeroCarouselItem
    data class CollabCover(val cover: com.example.data.collab.HeroCollabCover) : HeroCarouselItem
}

@Composable
fun HeroCarouselBanner(
    items: List<AnimeEntry>,
    onItemClick: (String) -> Unit
) {
    val context = LocalContext.current
    val globalAdManager = remember(context) { com.example.ads.GlobalAdManager.getInstance(context) }
    val adSnapshot by globalAdManager.snapshot.collectAsState()
    val collabState by com.example.data.collab.PartnersCollabRepository.collabConfig.collectAsState()
    val heroCollab = collabState.hero
    val heroAds = adSnapshot.heroAds
    val rule = adSnapshot.userRules[adSnapshot.effectiveTier]
        ?: adSnapshot.userRules[com.example.ads.AdAccountTier.GUEST]
    val adsAllowed = adSnapshot.config.globalEnabled &&
        !adSnapshot.config.emergencyKillSwitch &&
        (rule?.adsEnabled != false)

    var unityBannerFailed by remember(heroAds.unityPlacementId, heroAds.unityBannerEnabled) {
        mutableStateOf(false)
    }

    val slides: List<HeroCarouselItem> = remember(items, heroAds, adsAllowed, unityBannerFailed, collabState) {
        val adPool = mutableListOf<HeroCarouselItem>()
        if (adsAllowed) {
            heroAds.slides.forEach { adPool.add(HeroCarouselItem.CustomAd(it)) }
            if (heroAds.unityBannerEnabled && (rule?.allowBanner != false) && !unityBannerFailed) {
                adPool.add(HeroCarouselItem.UnityBanner(heroAds.unityPlacementId))
            }
        }
        val baseSlides: List<HeroCarouselItem> = when {
            !adsAllowed || heroAds.displayMode == com.example.ads.HeroDisplayMode.CONTENT_ONLY || adPool.isEmpty() ->
                items.map { HeroCarouselItem.Content(it) }

            heroAds.displayMode == com.example.ads.HeroDisplayMode.ADS_ONLY ->
                adPool

            else -> { // MIXED
                val mixed = mutableListOf<HeroCarouselItem>()
                val interval = heroAds.mixInterval.coerceAtLeast(1)
                var adIdx = 0
                items.forEachIndexed { index, anime ->
                    mixed.add(HeroCarouselItem.Content(anime))
                    if ((index + 1) % interval == 0) {
                        mixed.add(adPool[adIdx % adPool.size])
                        adIdx++
                    }
                }
                if (items.isEmpty()) mixed.addAll(adPool)
                mixed
            }
        }

        if (!collabState.isAuthorized) {
            baseSlides
        } else {
            val activeCovers = heroCollab.covers.map { HeroCarouselItem.CollabCover(it) }
            when (heroCollab.mode) {
                com.example.data.collab.HeroCollabMode.NORMAL -> baseSlides
                com.example.data.collab.HeroCollabMode.NORMAL_PLUS_SINGLE -> {
                    val single = activeCovers.take(1)
                    if (single.isEmpty()) baseSlides else single + baseSlides
                }
                com.example.data.collab.HeroCollabMode.NORMAL_PLUS_MULTI -> {
                    if (activeCovers.isEmpty()) baseSlides else activeCovers + baseSlides
                }
                com.example.data.collab.HeroCollabMode.COLLAB_ONLY -> {
                    if (activeCovers.isNotEmpty()) activeCovers else baseSlides
                }
            }
        }
    }

    val pagerState = rememberPagerState(pageCount = { slides.size })

    LaunchedEffect(slides.size) {
        if (slides.size > 1) {
            while (true) {
                delay(5000)
                if (!pagerState.isScrollInProgress) {
                    val nextPage = (pagerState.currentPage + 1) % slides.size
                    pagerState.animateScrollToPage(nextPage)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .testTag("hero_banner")
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 12.dp),
            pageSpacing = 10.dp
        ) { page ->
            when (val slide = slides[page]) {
                is HeroCarouselItem.Content -> HeroBannerSlide(
                    anime = slide.anime,
                    onClick = { onItemClick(slide.anime.id) }
                )
                is HeroCarouselItem.CustomAd -> HeroCustomAdSlide(
                    slide = slide.slide,
                    onClick = {
                        val url = slide.slide.clickUrl.trim()
                        if (url.startsWith("https://") || url.startsWith("http://")) {
                            safeOpenExternalUrl(context, url)
                        }
                    }
                )
                is HeroCarouselItem.UnityBanner -> HeroUnityBannerSlide(
                    unityPlacementId = slide.placementId,
                    onLoadFailed = { unityBannerFailed = true }
                )
                is HeroCarouselItem.CollabCover -> HeroCollabCoverSlide(
                    cover = slide.cover,
                    onClick = {
                        com.example.data.collab.PartnersCollabRepository.openExternalUrl(context, slide.cover.destinationUrl)
                    }
                )
            }
        }

        if (slides.size > 1) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                slides.forEachIndexed { idx, _ ->
                    val active = idx == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .width(if (active) 16.dp else 5.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (active) com.example.ui.theme.LocalAppThemePalette.current.brandBright else Color.White.copy(alpha = 0.25f))
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroCollabCoverSlide(
    cover: com.example.data.collab.HeroCollabCover,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.Black,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(195.dp)
            .tvFocusableClickable(
                enabled = com.example.data.collab.PartnersCollabRepository.isValidExternalUrl(cover.destinationUrl),
                shape = RoundedCornerShape(14.dp),
                onClick = onClick
            )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = cover.imageUrl,
                contentDescription = cover.title.ifBlank { "Collaboration Banner" },
                contentScale = if (cover.fitMode == "contain") ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun HeroCustomAdSlide(
    slide: com.example.ads.HeroAdSlide,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(10.dp))
            .tvFocusableClickable(
                enabled = slide.clickUrl.isNotBlank(),
                shape = RoundedCornerShape(10.dp),
                onClick = onClick
            ),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.5.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = slide.imageUrl,
                contentDescription = slide.title.ifBlank { "Sponsored Banner" },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (slide.title.isNotBlank() || slide.subtitle.isNotBlank() || slide.badgeText.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    SpaceDark.copy(alpha = 0.30f),
                                    SpaceDark.copy(alpha = 0.88f)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                ) {
                    if (slide.badgeText.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = com.example.ui.theme.LocalAppThemePalette.current.brand
                        ) {
                            Text(
                                text = slide.badgeText,
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (slide.title.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = slide.title,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (slide.subtitle.isNotBlank()) {
                        Text(
                            text = slide.subtitle,
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroUnityBannerSlide(
    unityPlacementId: String,
    onLoadFailed: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(10.dp)),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.5.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            com.example.ads.HeroUnityBannerView(
                unityPlacementId = unityPlacementId,
                modifier = Modifier.fillMaxSize(),
                onLoadFailed = onLoadFailed,
            )
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = com.example.ui.theme.LocalAppThemePalette.current.brand.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = "SPONSORED",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun HeroBannerSlide(
    anime: AnimeEntry,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(10.dp))
            .tvFocusableClickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.5.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val bannerUrl = anime.bannerUrl ?: anime.posterUrl
            if (!bannerUrl.isNullOrBlank()) {
                AsyncImage(
                    model = bannerUrl,
                    contentDescription = anime.preferredTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                SpaceDark.copy(alpha = 0.42f),
                                SpaceDark.copy(alpha = 0.96f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = com.example.ui.theme.LocalAppThemePalette.current.brand
                    ) {
                        Text(
                            text = if (anime.format?.equals("MOVIE", ignoreCase = true) == true) "MOVIE" else "FEATURED",
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    anime.score?.takeIf { it > 0 }?.let { score ->
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = AccentGold,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = String.format(Locale.US, "%.1f", score),
                            color = AccentGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = listOfNotNull(
                            anime.format?.takeIf { it.isNotBlank() },
                            anime.year?.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = anime.preferredTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = onClick,
                    colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.LocalAppThemePalette.current.brand),
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(32.dp)
                        .tvFocusHighlight(shape = RoundedCornerShape(18.dp))
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = Color.White
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Play Now",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
fun AnimeRail(
    animes: List<AnimeEntry>,
    onAnimeClick: (String) -> Unit,
    testTagPrefix: String
) {
    val isTv = com.example.core.device.LocalIsTvDevice.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = if (isTv) 28.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 9.dp),
        modifier = Modifier.testTag("${testTagPrefix}_rail")
    ) {
        items(animes, key = { it.id }) { anime ->
            AnimeCard(
                anime = anime,
                modifier = Modifier.width(if (isTv) 148.dp else 114.dp),
                onClick = { onAnimeClick(anime.id) }
            )
        }
    }
}

@Composable
fun ContinueWatchingCard(
    history: PlaybackHistory,
    onClick: () -> Unit
) {
    val isTv = com.example.core.device.LocalIsTvDevice.current
    Card(
        modifier = Modifier
            .width(if (isTv) 270.dp else 230.dp)
            .clip(RoundedCornerShape(8.dp))
            .tvFocusableClickable(shape = RoundedCornerShape(8.dp), onClick = onClick)
            .testTag("continue_card_${history.id}"),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(0.5.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark)
    ) {
        val isMovieHistory = history.mediaType.equals("movie", ignoreCase = true) ||
            history.seasonNumber == 0 ||
            history.episodeId.startsWith("movie_")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(50.dp)
                    .aspectRatio(0.67f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(SurfaceVariantDark),
                contentAlignment = Alignment.Center
            ) {
                if (!history.posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = history.posterUrl,
                        contentDescription = history.animeTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play",
                        tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = com.example.ui.theme.LocalAppThemePalette.current.brandDarkBg
                ) {
                    Text(
                        text = if (isMovieHistory) "Movie" else "S${history.seasonNumber}:E${history.episodeNumber}",
                        color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = history.animeTitle ?: history.episodeTitle ?: "Resume",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(6.dp))

                val progress = if (history.durationMs > 0) {
                    (history.positionMs.toFloat() / history.durationMs.toFloat()).coerceIn(0f, 1f)
                } else 0f

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(SurfaceHighlight)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(3.dp)
                            .background(com.example.ui.theme.LocalAppThemePalette.current.brandBright)
                    )
                }
            }
        }
    }
}

@Composable
fun LoadingRail() {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        items(4) {
            ShimmerCard(
                modifier = Modifier
                    .width(114.dp)
                    .height(172.dp)
            )
        }
    }
}
