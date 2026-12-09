package com.example.feature.musicsports.presentation

import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.ads.HeroUnityBannerView
import com.example.feature.musicsports.data.*
import com.example.ui.theme.LocalAppThemePalette
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
fun SportsSectionScreen(
    vm: MusicSportsViewModel,
    config: MusicSportsConfig,
    showBannerAd: Boolean,
) {
    val palette = LocalAppThemePalette.current
    val tab by vm.sportsTab.collectAsState()
    val selectedSport by vm.selectedSport.collectAsState()
    val home by vm.sportsHome.collectAsState()
    val loading by vm.sportsLoading.collectAsState()
    val offline by vm.sportsOffline.collectAsState()
    val error by vm.sportsError.collectAsState()
    val favTeams by vm.favoriteTeams.collectAsState()
    val teamResults by vm.teamSearchResults.collectAsState()
    val matchDetail by vm.selectedMatchDetail.collectAsState()
    val matchVideo by vm.selectedMatchVideo.collectAsState()

    if (config.sportsMaintenance || !config.sportsEnabled) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Sports is currently undergoing maintenance.",
                color = palette.textSecondary,
                fontSize = 14.sp
            )
        }
        return
    }

    if (matchDetail != null) {
        SportsMatchDetailScreen(
            detail = matchDetail!!,
            videoInfo = matchVideo,
            onBack = { vm.closeMatch() },
            onVideoPlayingChanged = { playing -> vm.setSportsVideoPlaying(playing) },
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Sports Sub-tabs: Live | Upcoming | Results | Favorites
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                SportsSubTab.LIVE to "Live (${home.live.size})",
                SportsSubTab.UPCOMING to "Upcoming",
                SportsSubTab.RESULTS to "Results",
                SportsSubTab.FAVORITES to "Favorites",
            ).forEach { (id, label) ->
                val active = tab == id
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (active) palette.brand else palette.surfaceCard,
                    border = BorderStroke(0.5.dp, if (active) palette.brandBright else palette.border),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { vm.selectSportsTab(id) }
                ) {
                    Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            color = if (active) Color.White else palette.textSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (offline) {
            Surface(
                color = Color(0xFF3A2A10),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "Offline mode — showing last cached scores (may be stale)",
                    color = Color(0xFFFFD166),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        if (tab != SportsSubTab.FAVORITES) {
            val sportChips = listOf("All") + home.supportedSports
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(sportChips) { sp ->
                    FilterChip(
                        selected = selectedSport.equals(sp, ignoreCase = true),
                        onClick = { vm.selectSport(sp) },
                        label = { Text(sp, fontSize = 11.5.sp) }
                    )
                }
            }
        }

        when (tab) {
            SportsSubTab.LIVE, SportsSubTab.UPCOMING, SportsSubTab.RESULTS -> {
                val list = when (tab) {
                    SportsSubTab.LIVE -> home.live
                    SportsSubTab.UPCOMING -> home.upcoming
                    SportsSubTab.RESULTS -> home.results
                    else -> emptyList()
                }
                if (loading && list.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = palette.brand)
                    }
                } else if (error != null && list.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error ?: "Error", color = palette.textSecondary, fontSize = 13.sp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(onClick = { vm.loadSportsHome() }) { Text("Retry") }
                        }
                    }
                } else if (list.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = when (tab) {
                                    SportsSubTab.LIVE -> "No live matches right now."
                                    SportsSubTab.UPCOMING -> "No upcoming fixtures found for this filter."
                                    else -> "No recent match results found."
                                },
                                color = palette.textSecondary,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(onClick = { vm.loadSportsHome() }) { Text("Refresh") }
                        }
                    }
                } else {
                    val grouped = remember(list) { list.groupBy { it.competition.ifBlank { it.sport } } }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 90.dp)
                    ) {
                        var groupIdx = 0
                        grouped.forEach { (comp, matches) ->
                            item(key = "hdr_$comp") {
                                Text(
                                    text = comp,
                                    color = palette.brandBright,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                            items(matches, key = { it.id }) { match ->
                                SportsMatchCard(match = match, onClick = { vm.openMatch(match) })
                            }
                            if (showBannerAd && groupIdx == 0 && tab != SportsSubTab.LIVE) {
                                item(key = "ad_sports_banner") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        HeroUnityBannerView(unityPlacementId = config.ads.bannerPlacementId)
                                    }
                                }
                            }
                            groupIdx++
                        }
                    }
                }
            }

            SportsSubTab.FAVORITES -> {
                var teamQuery by remember { mutableStateOf("") }
                Column(modifier = Modifier.fillMaxSize()) {
                    OutlinedTextField(
                        value = teamQuery,
                        onValueChange = {
                            teamQuery = it
                            if (it.length >= 2) vm.searchTeams(it)
                        },
                        placeholder = { Text("Search teams to follow...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp)
                    )
                    LazyColumn(contentPadding = PaddingValues(bottom = 90.dp)) {
                        if (teamResults.isNotEmpty()) {
                            item {
                                Text(
                                    "Search Results",
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                            items(teamResults, key = { "ts_${it.id}" }) { t ->
                                val isFav = favTeams.any { it.id == t.id }
                                SportsTeamRow(t, isFav) { vm.toggleFavoriteTeam(t) }
                            }
                        }
                        item {
                            Text(
                                "Favorite Teams (${favTeams.size})",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        items(favTeams, key = { "fav_${it.id}" }) { t ->
                            SportsTeamRow(t, true) { vm.toggleFavoriteTeam(t) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SportsMatchCard(match: SportsMatch, onClick: () -> Unit) {
    val palette = LocalAppThemePalette.current
    Surface(
        color = palette.surfaceCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.5.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Status / Time column
            Column(
                modifier = Modifier.width(64.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val isLive = match.matchState == MatchState.LIVE
                Text(
                    text = if (isLive) "LIVE" else match.status.ifBlank { formatUtcToLocal(match.startTimeUtc) },
                    color = if (isLive) Color(0xFFFF4D6D) else palette.textSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = if (isLive) FontWeight.ExtraBold else FontWeight.Medium,
                    maxLines = 2
                )
                if (match.hasLiveVideo) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(color = Color(0xFFE63946), shape = RoundedCornerShape(4.dp)) {
                        Text(
                            "VIDEO",
                            color = Color.White,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            // Teams & Scores
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TeamScoreLine(match.homeTeam, match.homeBadge, match.homeScore)
                TeamScoreLine(match.awayTeam, match.awayBadge, match.awayScore)
            }
        }
    }
}

@Composable
private fun TeamScoreLine(name: String, badgeUrl: String, score: Int?) {
    val palette = LocalAppThemePalette.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (badgeUrl.isNotBlank()) {
            AsyncImage(
                model = badgeUrl,
                contentDescription = name,
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = name,
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = score?.toString() ?: "-",
            color = palette.textPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SportsTeamRow(team: SportsTeam, isFav: Boolean, onToggle: () -> Unit) {
    val palette = LocalAppThemePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = team.badgeUrl,
            contentDescription = team.name,
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(palette.surfaceCard)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(team.name, color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(listOf(team.sport, team.league).filter { it.isNotBlank() }.joinToString(" • "), color = palette.textSecondary, fontSize = 11.sp)
        }
        IconButton(onClick = onToggle) {
            Icon(
                imageVector = if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = "Favorite",
                tint = if (isFav) Color(0xFFFFC300) else palette.textSecondary
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun SportsMatchDetailScreen(
    detail: MatchDetailData,
    videoInfo: SportsVideoInfo?,
    onBack: () -> Unit,
    onVideoPlayingChanged: (Boolean) -> Unit,
) {
    val palette = LocalAppThemePalette.current
    val match = detail.match
    var activeTab by remember { mutableStateOf(0) } // 0 = Match Info, 1 = Live Video

    DisposableEffect(Unit) {
        onDispose { onVideoPlayingChanged(false) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.textPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(match.competition.ifBlank { match.sport }, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(listOf(detail.round, match.venue).filter { it.isNotBlank() }.joinToString(" • "), color = palette.textSecondary, fontSize = 11.sp, maxLines = 1)
            }
        }

        // Scoreboard Header
        Surface(
            color = palette.surfaceCard,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(0.5.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    if (match.homeBadge.isNotBlank()) {
                        AsyncImage(model = match.homeBadge, contentDescription = match.homeTeam, modifier = Modifier.size(44.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    Text(match.homeTeam, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text(
                        text = if (match.homeScore != null && match.awayScore != null) "${match.homeScore} : ${match.awayScore}" else "vs",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(match.status.ifBlank { formatUtcToLocal(match.startTimeUtc) }, color = palette.brandBright, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    if (match.awayBadge.isNotBlank()) {
                        AsyncImage(model = match.awayBadge, contentDescription = match.awayTeam, modifier = Modifier.size(44.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    Text(match.awayTeam, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                }
            }
        }

        TabRow(selectedTabIndex = activeTab, containerColor = Color.Transparent, contentColor = palette.brandBright) {
            Tab(selected = activeTab == 0, onClick = { activeTab = 0; onVideoPlayingChanged(false) }, text = { Text("Match Details") })
            Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("Live Video") })
        }

        if (activeTab == 0) {
            LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                if (detail.goals.isNotEmpty()) {
                    item {
                        Text("Match Events", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    items(detail.goals) { g ->
                        Surface(
                            color = palette.surfaceCard,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${g.minute ?: "-"}'", color = palette.brandBright, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.width(36.dp))
                                Text(g.scorer.ifBlank { "Goal" }, color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                Text(g.score, color = palette.textSecondary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            }
                        }
                    }
                } else {
                    item {
                        Text(
                            text = detail.description.ifBlank { "No additional match events available from provider." },
                            color = palette.textSecondary,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
        } else {
            val streamUrl = videoInfo?.streamUrl
            if (videoInfo?.available != true || streamUrl.isNullOrBlank()) {
                onVideoPlayingChanged(false)
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Default.VideocamOff, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(44.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = videoInfo?.message ?: "Live video is currently unavailable.",
                            color = palette.textSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            } else {
                val context = LocalContext.current
                val exoPlayer = remember(streamUrl) {
                    ExoPlayer.Builder(context).build().apply {
                        setMediaItem(MediaItem.fromUri(streamUrl))
                        prepare()
                        playWhenReady = true
                    }
                }
                DisposableEffect(exoPlayer) {
                    val listener = object : Player.Listener {
                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            onVideoPlayingChanged(isPlaying)
                        }
                    }
                    exoPlayer.addListener(listener)
                    onDispose {
                        onVideoPlayingChanged(false)
                        exoPlayer.removeListener(listener)
                        exoPlayer.release()
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = true
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                )
            }
        }
    }
}

private fun formatUtcToLocal(raw: String): String {
    if (raw.isBlank()) return "TBD"
    val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd")
    for (p in patterns) {
        val parsed = runCatching {
            SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(raw)
        }.getOrNull()
        if (parsed != null) {
            return SimpleDateFormat("MMM dd HH:mm", Locale.getDefault()).format(parsed)
        }
    }
    return raw.take(10)
}
