package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.example.ui.tv.tvFocusHighlight
import com.example.ui.tv.tvFocusableClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.local.AnimeEntry
import com.example.ui.components.AnimeCard
import com.example.ui.components.EmptyState
import com.example.ui.components.MovieBoxUnderlineTabBar
import com.example.ui.components.ShimmerCard
import com.example.ui.theme.AccentGold
import com.example.ui.theme.MovieBoxRankCoral
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceHighlight
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.SearchViewModel
import java.util.Locale

private const val SEARCH_HISTORY_PREFS = "prophecy_search_history"
private const val SEARCH_HISTORY_KEY = "recent_queries"

private fun loadRecentQueries(context: Context): List<String> {
    val raw = context.getSharedPreferences(SEARCH_HISTORY_PREFS, Context.MODE_PRIVATE)
        .getString(SEARCH_HISTORY_KEY, null).orEmpty()
    return raw.split('\u001F').map { it.trim() }.filter { it.isNotEmpty() }.take(10)
}

private fun saveRecentQuery(context: Context, query: String): List<String> {
    val clean = query.trim()
    if (clean.isEmpty()) return loadRecentQueries(context)
    val updated = (listOf(clean) + loadRecentQueries(context).filterNot { it.equals(clean, ignoreCase = true) })
        .take(10)
    context.getSharedPreferences(SEARCH_HISTORY_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(SEARCH_HISTORY_KEY, updated.joinToString("\u001F"))
        .apply()
    return updated
}

private fun clearRecentQueries(context: Context): List<String> {
    context.getSharedPreferences(SEARCH_HISTORY_PREFS, Context.MODE_PRIVATE)
        .edit()
        .remove(SEARCH_HISTORY_KEY)
        .apply()
    return emptyList()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onAnimeClick: (String) -> Unit,
    onOpenOriginalProduction: (String) -> Unit = {},
    onOpenStudio: (String) -> Unit = {},
    onOpenArtist: (String) -> Unit = {},
    onOpenCharacter: (String) -> Unit = {},
    onOpenMusicSports: () -> Unit = {},
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val results by viewModel.searchResults.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.isLoadingMore.collectAsStateWithLifecycle()
    val hasNextPage by viewModel.hasNextPage.collectAsStateWithLifecycle()
    val selectedGenre by viewModel.selectedGenre.collectAsStateWithLifecycle()
    val selectedFormat by viewModel.selectedFormat.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()

    var originalsResult by remember { mutableStateOf<com.example.data.originals.OriginalSearchResult?>(null) }
    var unifiedMsResult by remember { mutableStateOf(com.example.core.search.UnifiedMusicSportsResults()) }
    var msSearching by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(query) {
        val clean = query.trim()
        if (clean.length >= 2) {
            msSearching = true
            kotlinx.coroutines.delay(250)
            com.example.data.originals.OriginalsRepository.search(context, clean).onSuccess {
                originalsResult = it
            }
            unifiedMsResult = runCatching {
                com.example.core.search.UnifiedSmartSearchEngine.searchMusicAndSports(context, clean)
            }.getOrDefault(com.example.core.search.UnifiedMusicSportsResults())
            msSearching = false
        } else {
            originalsResult = null
            unifiedMsResult = com.example.core.search.UnifiedMusicSportsResults()
            msSearching = false
        }
    }

    var recentQueries by remember { mutableStateOf(loadRecentQueries(context)) }
    var activeCategoryFilter by remember { mutableStateOf<String?>(null) } // null=All, MUSIC, SPORTS, or format

    val genres = listOf("Action", "Adventure", "Comedy", "Drama", "Fantasy", "Romance", "Sci-Fi", "Thriller")
    val formatTabs = listOf(
        null to "All",
        "MOVIE" to "Movies",
        "SERIES" to "Series",
        "ANIME" to "Anime",
        "KDRAMA" to "K-Drama",
        "MUSIC" to "Music",
        "SPORTS" to "Sports"
    )
    val selectedFormatIndex = formatTabs.indexOfFirst { it.first == activeCategoryFilter }.coerceAtLeast(0)

    fun submitQuery(raw: String) {
        val clean = raw.trim()
        if (clean.isNotEmpty()) {
            recentQueries = saveRecentQuery(context, clean)
        }
        keyboardController?.hide()
        viewModel.onQueryChange(raw)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark)
            .statusBarsPadding()
            .testTag("search_screen")
    ) {
        // MovieBox Search Bar Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.onQueryChange(it) },
                placeholder = {
                    Text(
                        text = "Search movies, series, anime...",
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        if (isSearching) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                strokeWidth = 2.dp
                            )
                        } else if (query.isNotBlank()) {
                            IconButton(
                                onClick = { viewModel.onQueryChange("") },
                                modifier = Modifier
                                    .size(28.dp)
                                    .tvFocusHighlight(shape = RoundedCornerShape(14.dp))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Clear",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        if (query.isNotBlank()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Search",
                                color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .tvFocusableClickable(shape = RoundedCornerShape(6.dp)) { submitQuery(query) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { submitQuery(query) }
                ),
                shape = RoundedCornerShape(22.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = SurfaceVariantDark,
                    unfocusedContainerColor = SurfaceVariantDark,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedIndicatorColor = com.example.ui.theme.LocalAppThemePalette.current.brand,
                    unfocusedIndicatorColor = SurfaceHighlight,
                    cursorColor = com.example.ui.theme.LocalAppThemePalette.current.brandBright
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_input")
            )
        }

        if (query.isBlank()) {
            // MovieBox Empty-State Discovery Hub (fragment_hot_search.xml)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (recentQueries.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recent Searches",
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { recentQueries = clearRecentQueries(context) }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Clear",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "Clear",
                                        color = TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                recentQueries.forEach { term ->
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = SurfaceVariantDark,
                                        border = BorderStroke(0.5.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { submitQuery(term) }
                                    ) {
                                        Text(
                                            text = term,
                                            color = TextPrimary,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Everyone's Searching (2-column trending keywords)
                val keywordSuggestions = results.map { it.preferredTitle }.distinct().take(8)
                if (keywordSuggestions.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Whatshot,
                                    contentDescription = null,
                                    tint = MovieBoxRankCoral,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Everyone's Searching",
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                keywordSuggestions.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        pair.forEach { kw ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = SurfaceDark,
                                                border = BorderStroke(0.5.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { submitQuery(kw) }
                                            ) {
                                                Text(
                                                    text = kw,
                                                    color = TextSecondary,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                                )
                                            }
                                        }
                                        if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                // Hot Search Ranking (Top 10 numbered vertical list)
                val hotRankList = results.take(10)
                if (hotRankList.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.LocalFireDepartment,
                                    contentDescription = null,
                                    tint = AccentGold,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Hot Search Ranking",
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            HorizontalDivider(thickness = 0.5.dp, color = com.example.ui.theme.LocalAppThemePalette.current.border)
                        }
                    }

                    itemsIndexed(hotRankList, key = { _, it -> "hot_${it.id}" }) { idx, item ->
                        HotSearchRankRow(
                            rank = idx + 1,
                            anime = item,
                            onClick = { onAnimeClick(item.id) }
                        )
                    }
                } else {
                    item {
                        EmptyState(
                            title = "Discover Movies, Series & Anime",
                            message = "Search directly above for instant HD streaming & downloads."
                        )
                    }
                }
            }
        } else {
            // Active Search Query View: Format Underline Tabs + Genre Chips + 3-Col Results
            MovieBoxUnderlineTabBar(
                tabs = formatTabs.map { it.second },
                selectedIndex = selectedFormatIndex,
                onTabSelected = { idx ->
                    val chosen = formatTabs[idx].first
                    activeCategoryFilter = chosen
                    if (chosen != "MUSIC" && chosen != "SPORTS") {
                        viewModel.selectFormat(chosen)
                    }
                }
            )

            HorizontalDivider(thickness = 0.5.dp, color = com.example.ui.theme.LocalAppThemePalette.current.border)

            if (activeCategoryFilter != "MUSIC" && activeCategoryFilter != "SPORTS") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    genres.forEach { genre ->
                        FilterChip(
                            selected = selectedGenre == genre,
                            onClick = { viewModel.selectGenre(genre) },
                            label = { Text(text = genre, fontSize = 11.5.sp, fontWeight = FontWeight.Medium) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceDark,
                                labelColor = TextSecondary,
                                selectedContainerColor = com.example.ui.theme.LocalAppThemePalette.current.brandDarkBg,
                                selectedLabelColor = com.example.ui.theme.LocalAppThemePalette.current.brandBright
                            ),
                            border = BorderStroke(
                                0.5.dp,
                                if (selectedGenre == genre) com.example.ui.theme.LocalAppThemePalette.current.brand else com.example.ui.theme.LocalAppThemePalette.current.border
                            ),
                            shape = RoundedCornerShape(16.dp)
                        )
                    }
                }
            }

            com.example.ads.AdPlacementSlot(com.example.ads.AdPlacementRegistry.SEARCH)

            if (error != null && activeCategoryFilter != "MUSIC" && activeCategoryFilter != "SPORTS") {
                Surface(
                    color = SurfaceDark,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = error!!,
                        color = TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            val showAnimeSection = activeCategoryFilter != "MUSIC" && activeCategoryFilter != "SPORTS"
            val showMusicSection = activeCategoryFilter == null || activeCategoryFilter == "MUSIC"
            val showSportsSection = activeCategoryFilter == null || activeCategoryFilter == "SPORTS"
            val rankedAnime = remember(query, results) {
                com.example.core.search.UnifiedSmartSearchEngine.rankAnimeResults(query, results)
            }
            val hasOriginalsMatches = showAnimeSection && originalsResult?.let {
                it.productions.isNotEmpty() || it.studios.isNotEmpty() || it.artists.isNotEmpty() || it.characters.isNotEmpty() || it.episodes.isNotEmpty()
            } == true
            val hasMusicMatches = showMusicSection && unifiedMsResult.tracks.isNotEmpty()
            val hasSportsMatches = showSportsSection && (unifiedMsResult.matches.isNotEmpty() || unifiedMsResult.teams.isNotEmpty())
            val hasAnyResults = (showAnimeSection && rankedAnime.isNotEmpty()) || hasOriginalsMatches || hasMusicMatches || hasSportsMatches

            if (!hasAnyResults) {
                val isTv = com.example.core.device.LocalIsTvDevice.current
                if (isSearching || msSearching) {
                    LazyVerticalGrid(
                        columns = if (isTv) GridCells.Adaptive(minSize = 160.dp) else GridCells.Fixed(3),
                        contentPadding = PaddingValues(start = if (isTv) 28.dp else 12.dp, end = if (isTv) 28.dp else 12.dp, bottom = 90.dp, top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 9.dp),
                        verticalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(6) {
                            ShimmerCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.67f)
                            )
                        }
                    }
                } else {
                    EmptyState(
                        title = "No titles found",
                        message = "Try: ${unifiedMsResult.suggestions.ifEmpty { listOf("One Piece", "Lo-Fi", "Champions League", "Cricket") }.joinToString(", ")}"
                    )
                }
            } else {
                val isTv = com.example.core.device.LocalIsTvDevice.current
                LazyVerticalGrid(
                    columns = if (isTv) GridCells.Adaptive(minSize = 160.dp) else GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = if (isTv) 28.dp else 12.dp, end = if (isTv) 28.dp else 12.dp, bottom = 90.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 9.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("search_results_grid")
                ) {
                    if (hasMusicMatches) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Music Matches (${unifiedMsResult.tracks.size})", color = Color(0xFF1DB954), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                unifiedMsResult.tracks.take(6).forEach { t ->
                                    Surface(
                                        color = com.example.ui.theme.LocalAppThemePalette.current.surfaceBg,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().tvFocusableClickable { onOpenMusicSports() }
                                    ) {
                                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                            AsyncImage(model = t.artworkUrl, contentDescription = t.title, modifier = Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)))
                                            Spacer(Modifier.width(10.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(t.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${t.artistName} • Full Audio", color = TextSecondary, fontSize = 11.sp, maxLines = 1)
                                            }
                                            Text("Open", color = Color(0xFF1DB954), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (hasSportsMatches) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Sports Matches (${unifiedMsResult.matches.size + unifiedMsResult.teams.size})", color = Color(0xFFFFD166), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                unifiedMsResult.matches.take(5).forEach { m ->
                                    Surface(
                                        color = com.example.ui.theme.LocalAppThemePalette.current.surfaceBg,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().tvFocusableClickable { onOpenMusicSports() }
                                    ) {
                                        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text("${m.homeTeam} vs ${m.awayTeam}", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${m.competition} • ${m.status}", color = TextSecondary, fontSize = 11.sp, maxLines = 1)
                                            }
                                            Text(m.sport, color = Color(0xFFFFD166), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    val orig = if (showAnimeSection) originalsResult else null
                    if (orig != null && (orig.productions.isNotEmpty() || orig.studios.isNotEmpty() || orig.artists.isNotEmpty() || orig.characters.isNotEmpty() || orig.episodes.isNotEmpty())) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Prophecy Verse Originals Matches",
                                    color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                orig.productions.forEach { p ->
                                    Surface(
                                        color = com.example.ui.theme.LocalAppThemePalette.current.surfaceBg,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().tvFocusableClickable { onOpenOriginalProduction(p.productionId) }
                                    ) {
                                        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${p.displayTitle} (${p.primaryDubLanguage})", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Original", color = com.example.ui.theme.LocalAppThemePalette.current.brandBright, fontSize = 11.sp)
                                        }
                                    }
                                }
                                orig.studios.forEach { s ->
                                    Surface(
                                        color = com.example.ui.theme.LocalAppThemePalette.current.surfaceBg,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().tvFocusableClickable { onOpenStudio(s.studioId) }
                                    ) {
                                        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(s.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Studio", color = com.example.ui.theme.LocalAppThemePalette.current.brandBright, fontSize = 11.sp)
                                        }
                                    }
                                }
                                orig.artists.forEach { a ->
                                    Surface(
                                        color = com.example.ui.theme.LocalAppThemePalette.current.surfaceBg,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().tvFocusableClickable { onOpenArtist(a.artistId) }
                                    ) {
                                        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(a.displayName, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Voice Artist", color = com.example.ui.theme.LocalAppThemePalette.current.brandBright, fontSize = 11.sp)
                                        }
                                    }
                                }
                                orig.characters.forEach { c ->
                                    Surface(
                                        color = com.example.ui.theme.LocalAppThemePalette.current.surfaceBg,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().tvFocusableClickable { onOpenCharacter(c.characterId) }
                                    ) {
                                        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${c.name} · ${c.productionTitle}", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Character", color = com.example.ui.theme.LocalAppThemePalette.current.brandBright, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (showAnimeSection) {
                        items(rankedAnime, key = { it.id }) { anime ->
                            AnimeCard(
                                anime = anime,
                                onClick = {
                                    recentQueries = saveRecentQuery(context, query)
                                    onAnimeClick(anime.id)
                                }
                            )
                        }
                        if (hasNextPage) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Button(
                                    onClick = { viewModel.loadNextPage() },
                                    enabled = !isLoadingMore,
                                    colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.LocalAppThemePalette.current.brand),
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.testTag("search_load_more_button")
                                ) {
                                    if (isLoadingMore) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Loading more...", color = Color.White, fontSize = 12.5.sp)
                                    } else {
                                        Text("Load More", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun HotSearchRankRow(
    rank: Int,
    anime: AnimeEntry,
    onClick: () -> Unit
) {
    val rankColor = when (rank) {
        1 -> MovieBoxRankCoral
        2 -> AccentGold
        3 -> com.example.ui.theme.LocalAppThemePalette.current.brandBright
        else -> TextMuted
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .tvFocusableClickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$rank",
            color = rankColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.width(26.dp)
        )

        Box(
            modifier = Modifier
                .width(44.dp)
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(6.dp))
                .background(SurfaceVariantDark)
        ) {
            if (!anime.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = anime.posterUrl,
                    contentDescription = anime.preferredTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = anime.preferredTitle,
                color = TextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = SurfaceVariantDark
                ) {
                    Text(
                        text = anime.format ?: "TITLE",
                        color = TextSecondary,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                    )
                }
                anime.year?.takeIf { it.isNotBlank() }?.let { y ->
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = y, color = TextMuted, fontSize = 11.sp)
                }
            }
        }

        anime.score?.takeIf { it > 0 }?.let { score ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = AccentGold,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = String.format(Locale.US, "%.1f", score),
                    color = AccentGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
