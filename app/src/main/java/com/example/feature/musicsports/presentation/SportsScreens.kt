package com.example.feature.musicsports.presentation

import com.example.ui.tv.tvFocusHighlight
import com.example.ui.tv.tvFocusableClickable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ads.HeroUnityBannerView
import com.example.feature.musicsports.data.*
import com.example.feature.musicsports.notifications.SportsCountdown
import com.example.feature.musicsports.player.SportsPlayerScreen
import kotlinx.coroutines.delay

// Spotify-inspired Dark Sports Palette
private val SpBg = Color(0xFF121212)
private val SpCard = Color(0xFF181818)
private val SpElevated = Color(0xFF242424)
private val SpGreen = Color(0xFF1DB954)
private val SpLiveRed = Color(0xFFFF3B5C)
private val SpTextPrimary = Color(0xFFFFFFFF)
private val SpTextMuted = Color(0xFFB3B3B3)
private val SpBorder = Color(0xFF2A2A2A)

@Composable
fun SportsSectionScreen(
    vm: MusicSportsViewModel,
    config: MusicSportsConfig,
    showBannerAd: Boolean,
) {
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
    val reminders by vm.reminders.collectAsState()
    val notifPrefs by vm.notificationPrefs.collectAsState()
    val teamDetail by vm.selectedTeamDetail.collectAsState()

    var showNotifDialog by remember { mutableStateOf(false) }
    var openVideoTabDirectly by remember { mutableStateOf(false) }

    if (config.sportsMaintenance || !config.sportsEnabled) {
        Box(modifier = Modifier.fillMaxSize().background(SpBg), contentAlignment = Alignment.Center) {
            Text(
                text = "Sports is currently undergoing maintenance.",
                color = SpTextMuted,
                fontSize = 14.sp
            )
        }
        return
    }

    if (teamDetail != null) {
        SportsTeamDetailScreen(
            detail = teamDetail!!,
            isFavorite = favTeams.any { it.id == teamDetail!!.team.id },
            onToggleFavorite = { vm.toggleFavoriteTeam(teamDetail!!.team) },
            onOpenMatch = { m ->
                vm.closeTeam()
                openVideoTabDirectly = false
                vm.openMatch(m)
            },
            onBack = { vm.closeTeam() }
        )
        return
    }

    if (matchDetail != null) {
        SportsMatchDetailScreen(
            detail = matchDetail!!,
            videoInfo = matchVideo,
            repository = vm.repository,
            initialOpenVideo = openVideoTabDirectly,
            hasReminder = reminders.any { it.matchId == matchDetail!!.match.id },
            onToggleReminder = { vm.toggleMatchReminder(matchDetail!!.match) },
            onOpenTeam = { tid -> vm.openTeam(tid) },
            onBack = {
                openVideoTabDirectly = false
                vm.closeMatch()
            },
            onVideoPlayingChanged = { playing -> vm.setSportsVideoPlaying(playing) },
        )
        return
    }

    if (showNotifDialog) {
        SportsNotificationSettingsDialog(
            prefs = notifPrefs,
            reminders = reminders,
            onSave = {
                vm.updateNotificationPrefs(it)
                showNotifDialog = false
            },
            onDismiss = { showNotifDialog = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpBg)
    ) {
        // Spotify-style Sports Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(SpGreen),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.SportsSoccer, contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Prophecy Sports",
                    color = SpTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = if (home.live.isNotEmpty()) "${home.live.size} Live • ${home.upcoming.size} Upcoming" else "${home.upcoming.size} Upcoming • ${home.results.size} Results",
                    color = SpTextMuted,
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = { vm.selectSportsTab(SportsSubTab.FAVORITES) }) {
                Icon(Icons.Default.Search, contentDescription = "Search Teams", tint = SpTextPrimary)
            }
            IconButton(onClick = { vm.loadSportsHome() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = SpTextPrimary)
            }
        }

        // Visible Notify & Ad Cooldown Status Strip
        val recentAds = remember(tab, home) { vm.adController.recentImpressionCount() }
        val maxAds = config.ads.maxImpressionsPerHour.coerceIn(0, 3)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = SpElevated,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(0.5.dp, if (notifPrefs.enabled) SpGreen.copy(alpha = 0.6f) else SpBorder),
                modifier = Modifier
                    .weight(1f)
                    .clickable { showNotifDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (notifPrefs.enabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                        contentDescription = "Notify",
                        tint = if (notifPrefs.enabled) SpGreen else SpTextMuted,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (notifPrefs.enabled) "Notify ON (${reminders.size} Reminders)" else "Notify OFF",
                        color = SpTextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                color = SpElevated,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(0.5.dp, SpBorder),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Timer,
                        contentDescription = "Cooldown",
                        tint = Color(0xFFFFD166),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Cooldown: ${config.ads.minimumIntervalMinutes}m ($recentAds/$maxAds)",
                        color = SpTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Spotify Pill Navigation: Home | Live | Upcoming | Results | Following
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                listOf(
                    SportsSubTab.HOME to "Home",
                    SportsSubTab.LIVE to "Live (${home.live.size})",
                    SportsSubTab.UPCOMING to "Upcoming (${home.upcoming.size})",
                    SportsSubTab.RESULTS to "Results",
                    SportsSubTab.FAVORITES to "Following",
                )
            ) { (id, label) ->
                val active = tab == id
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (active) SpGreen else SpElevated,
                    modifier = Modifier.clickable { vm.selectSportsTab(id) }
                ) {
                    Text(
                        text = label,
                        color = if (active) Color.Black else SpTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        if (offline) {
            Surface(
                color = Color(0xFF3A2A10),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "Offline mode — showing last cached scores",
                    color = Color(0xFFFFD166),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        if (tab != SportsSubTab.FAVORITES) {
            val sportChips = listOf("All") + home.supportedSports + listOf("More")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(sportChips.distinct()) { sp ->
                    val isSel = selectedSport.equals(sp, ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSel) Color.White else SpCard,
                        border = BorderStroke(0.5.dp, if (isSel) Color.White else SpBorder),
                        modifier = Modifier.clickable { vm.selectSport(if (sp == "More") "All" else sp) }
                    ) {
                        Text(
                            text = sp,
                            color = if (isSel) Color.Black else SpTextMuted,
                            fontSize = 11.5.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        when (tab) {
            SportsSubTab.HOME -> {
                SportsHomeFeed(
                    home = home,
                    loading = loading,
                    error = error,
                    favTeams = favTeams,
                    reminders = reminders,
                    showBannerAd = showBannerAd,
                    bannerPlacementId = config.ads.bannerPlacementId,
                    onRetry = { vm.loadSportsHome() },
                    onOpenMatch = { m, openVideo ->
                        openVideoTabDirectly = openVideo
                        vm.openMatch(m)
                    },
                    onToggleReminder = { vm.toggleMatchReminder(it) },
                    onViewAllLive = { vm.selectSportsTab(SportsSubTab.LIVE) },
                    onViewAllUpcoming = { vm.selectSportsTab(SportsSubTab.UPCOMING) },
                    onViewAllResults = { vm.selectSportsTab(SportsSubTab.RESULTS) },
                    onOpenTeam = { tid -> vm.openTeam(tid) }
                )
            }

            SportsSubTab.LIVE -> {
                // Shows ALL live/running sports matches even if stream URL is unavailable
                SportsLiveVideoFeed(
                    matches = home.live,
                    loading = loading,
                    error = error,
                    onRefresh = { vm.loadSportsHome() },
                    onWatchMatch = { m ->
                        openVideoTabDirectly = m.hasLiveVideo
                        vm.openMatch(m)
                    }
                )
            }

            SportsSubTab.UPCOMING, SportsSubTab.RESULTS -> {
                val list = if (tab == SportsSubTab.UPCOMING) home.upcoming else home.results
                if (loading && list.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = SpGreen)
                    }
                } else if (error != null && list.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error ?: "Error", color = SpTextMuted, fontSize = 13.sp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { vm.loadSportsHome() },
                                colors = ButtonDefaults.buttonColors(containerColor = SpGreen, contentColor = Color.Black)
                            ) { Text("Retry") }
                        }
                    }
                } else if (list.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (tab == SportsSubTab.UPCOMING) "No upcoming fixtures found." else "No recent match results found.",
                                color = SpTextMuted,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(onClick = { vm.loadSportsHome() }) { Text("Refresh", color = SpTextPrimary) }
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
                                    color = SpGreen,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                            items(matches, key = { it.id }) { match ->
                                if (tab == SportsSubTab.UPCOMING) {
                                    UpcomingCountdownMatchCard(
                                        match = match,
                                        hasReminder = reminders.any { it.matchId == match.id },
                                        onToggleReminder = { vm.toggleMatchReminder(match) },
                                        onClick = {
                                            openVideoTabDirectly = false
                                            vm.openMatch(match)
                                        }
                                    )
                                } else {
                                    SportsMatchCard(match = match, onClick = {
                                        openVideoTabDirectly = false
                                        vm.openMatch(match)
                                    })
                                }
                            }
                            if (showBannerAd && groupIdx == 0) {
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
                        placeholder = { Text("Search teams to follow...", color = SpTextMuted) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SpTextMuted) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp)
                    )
                    LazyColumn(contentPadding = PaddingValues(bottom = 90.dp)) {
                        if (teamResults.isNotEmpty()) {
                            item {
                                Text(
                                    "Search Results",
                                    color = SpTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                            items(teamResults, key = { "ts_${it.id}" }) { t ->
                                val isFav = favTeams.any { it.id == t.id }
                                SportsTeamRow(t, isFav, onClick = { vm.openTeam(t.id) }) { vm.toggleFavoriteTeam(t) }
                            }
                        }
                        item {
                            Text(
                                "Following (${favTeams.size})",
                                color = SpTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                        items(favTeams, key = { "fav_${it.id}" }) { t ->
                            SportsTeamRow(t, true, onClick = { vm.openTeam(t.id) }) { vm.toggleFavoriteTeam(t) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SportsHomeFeed(
    home: SportsHomeData,
    loading: Boolean,
    error: String?,
    favTeams: List<SportsTeam>,
    reminders: List<SportsReminder>,
    showBannerAd: Boolean,
    bannerPlacementId: String,
    onRetry: () -> Unit,
    onOpenMatch: (SportsMatch, Boolean) -> Unit,
    onToggleReminder: (SportsMatch) -> Unit,
    onViewAllLive: () -> Unit,
    onViewAllUpcoming: () -> Unit,
    onViewAllResults: () -> Unit,
    onOpenTeam: (String) -> Unit,
) {
    if (loading && home.live.isEmpty() && home.upcoming.isEmpty() && home.results.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = SpGreen)
        }
        return
    }
    if (error != null && home.live.isEmpty() && home.upcoming.isEmpty() && home.results.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error, color = SpTextMuted, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = SpGreen, contentColor = Color.Black)
                ) { Text("Retry") }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 90.dp)
    ) {
        if (home.live.isNotEmpty()) {
            item(key = "sec_live_hdr") {
                SectionHeaderRow("Live Now (${home.live.size})", "See All", onViewAllLive)
            }
            items(home.live.take(5), key = { "hl_${it.id}" }) { match ->
                SpotifyLiveMatchCard(match = match, onWatchClick = { onOpenMatch(match, match.hasLiveVideo) })
            }
        }

        if (home.upcoming.isNotEmpty()) {
            item(key = "sec_up_hdr") {
                SectionHeaderRow("Upcoming Today (${home.upcoming.size})", "See All", onViewAllUpcoming)
            }
            items(home.upcoming.take(6), key = { "hu_${it.id}" }) { match ->
                UpcomingCountdownMatchCard(
                    match = match,
                    hasReminder = reminders.any { it.matchId == match.id },
                    onToggleReminder = { onToggleReminder(match) },
                    onClick = { onOpenMatch(match, false) }
                )
            }
        }

        if (showBannerAd) {
            item(key = "home_sports_banner") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    HeroUnityBannerView(unityPlacementId = bannerPlacementId)
                }
            }
        }

        if (favTeams.isNotEmpty()) {
            item(key = "sec_fav_hdr") {
                SectionHeaderRow("Your Teams (${favTeams.size})", "", {})
            }
            item(key = "sec_fav_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(favTeams, key = { "hft_${it.id}" }) { team ->
                        Surface(
                            color = SpCard,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.5.dp, SpBorder),
                            modifier = Modifier.clickable { onOpenTeam(team.id) }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(12.dp).width(88.dp)
                            ) {
                                AsyncImage(
                                    model = team.badgeUrl,
                                    contentDescription = team.name,
                                    modifier = Modifier.size(42.dp).clip(CircleShape)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(team.name, color = SpTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        if (home.results.isNotEmpty()) {
            item(key = "sec_res_hdr") {
                SectionHeaderRow("Recent Results", "See All", onViewAllResults)
            }
            items(home.results.take(6), key = { "hr_${it.id}" }) { match ->
                SportsMatchCard(match = match, onClick = { onOpenMatch(match, false) })
            }
        }
    }
}

@Composable
private fun SportsLiveVideoFeed(
    matches: List<SportsMatch>,
    loading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onWatchMatch: (SportsMatch) -> Unit,
) {
    if (loading && matches.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = SpGreen)
        }
        return
    }
    if (error != null && matches.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error, color = SpTextMuted, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onRefresh,
                    colors = ButtonDefaults.buttonColors(containerColor = SpGreen, contentColor = Color.Black)
                ) { Text("Retry") }
            }
        }
        return
    }
    if (matches.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Icon(Icons.Default.LiveTv, contentDescription = null, tint = SpTextMuted, modifier = Modifier.size(44.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("No live matches right now.", color = SpTextMuted, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = onRefresh) { Text("Refresh", color = SpTextPrimary) }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 90.dp)
    ) {
        items(matches, key = { "ytlive_${it.id}" }) { match ->
            SpotifyLiveMatchCard(match = match, onWatchClick = { onWatchMatch(match) })
        }
    }
}

@Composable
private fun SpotifyLiveMatchCard(match: SportsMatch, onWatchClick: () -> Unit) {
    Surface(
        color = SpCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.5.dp, SpBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .tvFocusableClickable(onClick = onWatchClick)
    ) {
        Column {
            // 16:9 Live Card Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF14281D), Color(0xFF181818))
                        )
                    )
            ) {
                if (match.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = match.thumbnailUrl,
                        contentDescription = match.competition,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.50f))
                )
                Row(
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (match.homeBadge.isNotBlank()) {
                        AsyncImage(model = match.homeBadge, contentDescription = match.homeTeam, modifier = Modifier.size(50.dp))
                    }
                    Text(
                        text = if (match.homeScore != null && match.awayScore != null) "${match.homeScore} - ${match.awayScore}" else "LIVE",
                        color = SpTextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (match.awayBadge.isNotBlank()) {
                        AsyncImage(model = match.awayBadge, contentDescription = match.awayTeam, modifier = Modifier.size(50.dp))
                    }
                }
                Surface(
                    color = if (match.hasLiveVideo) SpLiveRed else SpElevated,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                ) {
                    Text(
                        text = if (match.hasLiveVideo) "LIVE STREAM" else "LIVE SCORE • No Stream URL",
                        color = SpTextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
                ) {
                    Text(
                        text = match.status.ifBlank { "LIVE" },
                        color = SpGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${match.homeTeam} vs ${match.awayTeam}",
                        color = SpTextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = listOf(match.competition, match.sport, match.venue).filter { it.isNotBlank() }.joinToString(" • "),
                        color = SpTextMuted,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onWatchClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (match.hasLiveVideo) SpGreen else SpElevated,
                        contentColor = if (match.hasLiveVideo) Color.Black else SpTextPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = if (match.hasLiveVideo) Icons.Default.PlayArrow else Icons.Default.Assessment,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (match.hasLiveVideo) "Watch Live" else "Live Center",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun UpcomingCountdownMatchCard(
    match: SportsMatch,
    hasReminder: Boolean,
    onToggleReminder: () -> Unit,
    onClick: () -> Unit,
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(match.id) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val countdown = SportsCountdown.computeCountdown(match.startTimeUtc, nowMs)

    Surface(
        color = SpCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.5.dp, SpBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .tvFocusableClickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${match.competition.ifBlank { match.sport }} • ${match.sport}",
                    color = SpGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = SportsCountdown.formatLocalKickoff(match.startTimeUtc),
                    color = SpTextMuted,
                    fontSize = 10.5.sp
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            TeamScoreLine(match.homeTeam, match.homeBadge, match.homeScore)
            Spacer(modifier = Modifier.height(4.dp))
            TeamScoreLine(match.awayTeam, match.awayBadge, match.awayScore)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = SpElevated,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = countdown?.formatted() ?: "SCHEDULED",
                        color = Color(0xFFFFD166),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                OutlinedButton(
                    onClick = onToggleReminder,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(30.dp),
                    border = BorderStroke(0.8.dp, if (hasReminder) SpGreen else SpBorder)
                ) {
                    Icon(
                        imageVector = if (hasReminder) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                        contentDescription = null,
                        tint = if (hasReminder) SpGreen else SpTextPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (hasReminder) "Reminded" else "Remind Me",
                        color = if (hasReminder) SpGreen else SpTextPrimary,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(title: String, actionLabel: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = SpTextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel.isNotBlank()) {
            Text(
                text = actionLabel,
                color = SpGreen,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onAction)
            )
        }
    }
}

@Composable
private fun SportsMatchCard(match: SportsMatch, onClick: () -> Unit) {
    Surface(
        color = SpCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.5.dp, SpBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .tvFocusableClickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.width(68.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val isLive = match.matchState == MatchState.LIVE
                Text(
                    text = if (isLive) "LIVE" else match.status.ifBlank { SportsCountdown.formatLocalKickoff(match.startTimeUtc) },
                    color = if (isLive) SpLiveRed else SpTextMuted,
                    fontSize = 10.5.sp,
                    fontWeight = if (isLive) FontWeight.ExtraBold else FontWeight.Medium,
                    maxLines = 2
                )
                if (match.hasLiveVideo) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(color = SpGreen, shape = RoundedCornerShape(4.dp)) {
                        Text(
                            "VIDEO",
                            color = Color.Black,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TeamScoreLine(match.homeTeam, match.homeBadge, match.homeScore)
                TeamScoreLine(match.awayTeam, match.awayBadge, match.awayScore)
            }
        }
    }
}

@Composable
private fun TeamScoreLine(name: String, badgeUrl: String, score: Int?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (badgeUrl.isNotBlank()) {
            AsyncImage(
                model = badgeUrl,
                contentDescription = name,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = name,
            color = SpTextPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = score?.toString() ?: "-",
            color = SpTextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SportsTeamRow(team: SportsTeam, isFav: Boolean, onClick: () -> Unit, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusableClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = team.badgeUrl,
            contentDescription = team.name,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(SpCard)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(team.name, color = SpTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(listOf(team.sport, team.league).filter { it.isNotBlank() }.joinToString(" • "), color = SpTextMuted, fontSize = 11.sp)
        }
        IconButton(onClick = onToggle) {
            Icon(
                imageVector = if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = "Favorite",
                tint = if (isFav) SpGreen else SpTextMuted
            )
        }
    }
}

@Composable
private fun SportsTeamDetailScreen(
    detail: TeamDetailData,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onOpenMatch: (SportsMatch) -> Unit,
    onBack: () -> Unit,
) {
    val team = detail.team
    Column(modifier = Modifier.fillMaxSize().background(SpBg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SpTextPrimary)
            }
            AsyncImage(model = team.badgeUrl, contentDescription = team.name, modifier = Modifier.size(34.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(team.name, color = SpTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(listOf(team.country, team.league, detail.stadium).filter { it.isNotBlank() }.joinToString(" • "), color = SpTextMuted, fontSize = 11.sp, maxLines = 1)
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = "Favorite",
                    tint = if (isFavorite) SpGreen else SpTextPrimary
                )
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 90.dp)) {
            if (detail.upcomingFixtures.isNotEmpty()) {
                item {
                    Text("Upcoming Fixtures", color = SpGreen, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(14.dp))
                }
                items(detail.upcomingFixtures, key = { "tup_${it.id}" }) { m ->
                    SportsMatchCard(match = m, onClick = { onOpenMatch(m) })
                }
            }
            if (detail.recentResults.isNotEmpty()) {
                item {
                    Text("Recent Results", color = SpGreen, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(14.dp))
                }
                items(detail.recentResults, key = { "tres_${it.id}" }) { m ->
                    SportsMatchCard(match = m, onClick = { onOpenMatch(m) })
                }
            }
        }
    }
}

@Composable
private fun SportsMatchDetailScreen(
    detail: MatchDetailData,
    videoInfo: SportsVideoInfo?,
    repository: MusicSportsRepository,
    initialOpenVideo: Boolean,
    hasReminder: Boolean,
    onToggleReminder: () -> Unit,
    onOpenTeam: (String) -> Unit,
    onBack: () -> Unit,
    onVideoPlayingChanged: (Boolean) -> Unit,
) {
    val match = detail.match

    val tabs = buildList {
        add("Overview")
        if (detail.statistics.isNotEmpty()) add("Statistics")
        if (detail.lineups.isNotEmpty()) add("Lineups")
        add("Video")
    }
    var activeTabName by remember(initialOpenVideo) {
        mutableStateOf(if (initialOpenVideo) "Video" else "Overview")
    }
    val selectedIdx = tabs.indexOf(activeTabName).coerceAtLeast(0)

    DisposableEffect(Unit) {
        onDispose { onVideoPlayingChanged(false) }
    }

    if (activeTabName == "Video" && videoInfo?.available == true && videoInfo.streams.isNotEmpty()) {
        SportsPlayerScreen(
            match = match,
            streams = videoInfo.streams,
            repository = repository,
            onReturnToMatchCenter = {
                activeTabName = "Overview"
                onVideoPlayingChanged(false)
            },
            onVideoPlayingChanged = onVideoPlayingChanged,
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize().background(SpBg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SpTextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(match.competition.ifBlank { match.sport }, color = SpTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(listOf(detail.round, match.venue).filter { it.isNotBlank() }.joinToString(" • "), color = SpTextMuted, fontSize = 11.sp, maxLines = 1)
            }
            if (match.matchState == MatchState.UPCOMING) {
                IconButton(onClick = onToggleReminder) {
                    Icon(
                        imageVector = if (hasReminder) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                        contentDescription = "Reminder",
                        tint = if (hasReminder) SpGreen else SpTextPrimary
                    )
                }
            }
        }

        // Scoreboard Header
        Surface(
            color = SpCard,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.5.dp, SpBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = match.homeTeamId.isNotBlank()) { onOpenTeam(match.homeTeamId) }
                ) {
                    if (match.homeBadge.isNotBlank()) {
                        AsyncImage(model = match.homeBadge, contentDescription = match.homeTeam, modifier = Modifier.size(46.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    Text(match.homeTeam, color = SpTextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text(
                        text = if (match.homeScore != null && match.awayScore != null) "${match.homeScore} : ${match.awayScore}" else "vs",
                        color = SpTextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = match.status.ifBlank { SportsCountdown.formatLocalKickoff(match.startTimeUtc) },
                        color = SpGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = match.awayTeamId.isNotBlank()) { onOpenTeam(match.awayTeamId) }
                ) {
                    if (match.awayBadge.isNotBlank()) {
                        AsyncImage(model = match.awayBadge, contentDescription = match.awayTeam, modifier = Modifier.size(46.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    Text(match.awayTeam, color = SpTextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                }
            }
        }

        TabRow(selectedTabIndex = selectedIdx, containerColor = SpBg, contentColor = SpGreen) {
            tabs.forEach { tName ->
                Tab(
                    selected = activeTabName == tName,
                    onClick = {
                        activeTabName = tName
                        if (tName != "Video") onVideoPlayingChanged(false)
                    },
                    text = { Text(tName, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                )
            }
        }

        when (activeTabName) {
            "Overview" -> {
                var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(match.id) {
                    if (match.matchState == MatchState.UPCOMING) {
                        while (true) {
                            nowMs = System.currentTimeMillis()
                            delay(1000L)
                        }
                    }
                }
                val countdown = if (match.matchState == MatchState.UPCOMING) {
                    SportsCountdown.computeCountdown(match.startTimeUtc, nowMs)
                } else null

                LazyColumn(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Rich Match Info Card (always populated)
                    item {
                        Surface(
                            color = SpCard,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.5.dp, SpBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Match Information", color = SpGreen, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                InfoDetailRow("Competition", match.competition.ifBlank { match.sport })
                                InfoDetailRow("Sport", match.sport)
                                if (detail.season.isNotBlank()) InfoDetailRow("Season", detail.season)
                                if (detail.round.isNotBlank()) InfoDetailRow("Round", detail.round)
                                InfoDetailRow("Kickoff", SportsCountdown.formatLocalKickoff(match.startTimeUtc))
                                if (match.venue.isNotBlank()) InfoDetailRow("Venue", match.venue)
                                InfoDetailRow("Status", match.status.ifBlank { match.matchState.name })
                                InfoDetailRow(
                                    "Live Video",
                                    if (videoInfo?.available == true) "Authorized Stream Ready" else "Unavailable (Score Updates Active)"
                                )
                                if (countdown != null) {
                                    Surface(color = SpElevated, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "Kickoff in: ${countdown.formatted()}",
                                            color = Color(0xFFFFD166),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (detail.goals.isNotEmpty()) {
                        item {
                            Text("Key Match Events", color = SpTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        items(detail.goals) { g ->
                            Surface(
                                color = SpCard,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(g.minute.ifBlank { "-" }, color = SpGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.width(44.dp))
                                    Text(g.scorer.ifBlank { "Event" }, color = SpTextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                    Text(g.score, color = SpTextMuted, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                }
                            }
                        }
                    } else if (detail.description.isNotBlank()) {
                        item {
                            Surface(color = SpCard, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(detail.description, color = SpTextMuted, fontSize = 12.5.sp, modifier = Modifier.padding(12.dp))
                            }
                        }
                    }
                }
            }

            "Statistics" -> {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                    items(detail.statistics) { st ->
                        Surface(
                            color = SpCard,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(st.home, color = SpTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(st.label, color = SpTextMuted, fontSize = 12.sp)
                                Text(st.away, color = SpTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            "Lineups" -> {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                    detail.lineups.forEach { teamLineup ->
                        item {
                            Text(teamLineup.team, color = SpGreen, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
                        }
                        items(teamLineup.players) { p ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Text(p.jersey.ifBlank { "-" }, color = SpTextMuted, fontSize = 12.sp, modifier = Modifier.width(32.dp))
                                Text(p.name, color = SpTextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                Text(p.position, color = SpGreen, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            "Video" -> {
                onVideoPlayingChanged(false)
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Default.VideocamOff, contentDescription = null, tint = SpTextMuted, modifier = Modifier.size(44.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = videoInfo?.message ?: "Live video is currently unavailable.",
                            color = SpTextMuted,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoDetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = SpTextMuted, fontSize = 12.sp)
        Text(value, color = SpTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SportsNotificationSettingsDialog(
    prefs: SportsNotificationPrefs,
    reminders: List<SportsReminder>,
    onSave: (SportsNotificationPrefs) -> Unit,
    onDismiss: () -> Unit,
) {
    var enabled by remember { mutableStateOf(prefs.enabled) }
    var remindersEnabled by remember { mutableStateOf(prefs.remindersEnabled) }
    var goalAlerts by remember { mutableStateOf(prefs.goalAlertsEnabled) }
    var scoreUpdates by remember { mutableStateOf(prefs.scoreUpdatesEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SpCard,
        title = { Text("Sports Notifications & Reminders", color = SpTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Enable Sports Notifications", color = SpTextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Match Reminders (15m before)", color = SpTextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = remindersEnabled, enabled = enabled, onCheckedChange = { remindersEnabled = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Goal / Wicket Alerts", color = SpTextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = goalAlerts, enabled = enabled, onCheckedChange = { goalAlerts = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Score Updates", color = SpTextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = scoreUpdates, enabled = enabled, onCheckedChange = { scoreUpdates = it })
                }
                if (reminders.isNotEmpty()) {
                    HorizontalDivider(color = SpBorder)
                    Text("Scheduled Reminders (${reminders.size}):", color = SpGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    reminders.take(3).forEach { r ->
                        Text("• ${r.title}", color = SpTextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        prefs.copy(
                            enabled = enabled,
                            remindersEnabled = remindersEnabled,
                            goalAlertsEnabled = goalAlerts,
                            scoreUpdatesEnabled = scoreUpdates,
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = SpGreen, contentColor = Color.Black)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = SpTextMuted) }
        }
    )
}
