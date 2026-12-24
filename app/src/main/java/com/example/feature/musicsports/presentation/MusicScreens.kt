package com.example.feature.musicsports.presentation

import com.example.ui.tv.tvFocusHighlight
import com.example.ui.tv.tvFocusableClickable
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ads.HeroUnityBannerView
import com.example.feature.musicsports.data.*
import com.example.feature.musicsports.playback.MusicPlayerUiState
import com.example.feature.musicsports.playback.MusicRepeatMode
import com.example.ui.theme.LocalAppThemePalette

@Composable
fun MusicSectionScreen(
    vm: MusicSportsViewModel,
    playerState: MusicPlayerUiState,
    config: MusicSportsConfig,
    showBannerAd: Boolean,
) {
    val palette = LocalAppThemePalette.current
    val tab by vm.musicTab.collectAsState()
    val home by vm.musicHome.collectAsState()
    val loading by vm.musicLoading.collectAsState()
    val offline by vm.musicOffline.collectAsState()
    val error by vm.musicError.collectAsState()
    val liked by vm.likedTracks.collectAsState()
    val recent by vm.recentlyPlayed.collectAsState()
    val localTracks by vm.localTracks.collectAsState()
    val downloadedTracks by vm.downloadedMusicTracks.collectAsState()
    val downloadStates by vm.musicDownloadStates.collectAsState()
    val artistDetail by vm.selectedArtistDetail.collectAsState()
    val albumDetail by vm.selectedAlbumDetail.collectAsState()
    val playlistDetail by vm.selectedPlaylistDetail.collectAsState()

    if (config.musicMaintenance || !config.musicEnabled) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Music is currently undergoing maintenance.",
                color = Color(0xFFB0B8C4),
                fontSize = 14.sp
            )
        }
        return
    }

    // Detail overlays (Artist / Album / Playlist)
    if (artistDetail != null) {
        val (artist, tracks) = artistDetail!!
        MusicCollectionDetailView(
            title = artist.name,
            subtitle = if (artist.fans > 0) "${artist.fans} fans" else "Artist",
            artworkUrl = artist.artworkUrl,
            tracks = tracks,
            likedIds = liked.map { it.id }.toSet(),
            onBack = { vm.closeMusicDetails() },
            onPlayTrack = { t -> vm.playTrackFromList(t, tracks) },
            onToggleLike = { t -> vm.toggleLike(t) },
            downloadStates = downloadStates,
            onDownload = { t -> if (vm.musicDownloadManager.isTrackDownloadable(t)) vm.downloadMusicTrack(t) },
            onPauseDownload = { t -> vm.pauseMusicDownload(t.id) },
            onResumeDownload = { t -> vm.resumeMusicDownload(t) },
            onDeleteDownload = { t -> vm.deleteDownloadedMusic(t.id) },
        )
        return
    }
    if (albumDetail != null) {
        val (album, tracks) = albumDetail!!
        MusicCollectionDetailView(
            title = album.title,
            subtitle = album.artistName,
            artworkUrl = album.artworkUrl,
            tracks = tracks,
            likedIds = liked.map { it.id }.toSet(),
            onBack = { vm.closeMusicDetails() },
            onPlayTrack = { t -> vm.playTrackFromList(t, tracks) },
            onToggleLike = { t -> vm.toggleLike(t) },
            downloadStates = downloadStates,
            onDownload = { t -> if (vm.musicDownloadManager.isTrackDownloadable(t)) vm.downloadMusicTrack(t) },
            onPauseDownload = { t -> vm.pauseMusicDownload(t.id) },
            onResumeDownload = { t -> vm.resumeMusicDownload(t) },
            onDeleteDownload = { t -> vm.deleteDownloadedMusic(t.id) },
        )
        return
    }
    if (playlistDetail != null) {
        val (pl, tracks) = playlistDetail!!
        MusicCollectionDetailView(
            title = pl.title,
            subtitle = "${tracks.size} tracks",
            artworkUrl = pl.artworkUrl,
            tracks = tracks,
            likedIds = liked.map { it.id }.toSet(),
            onBack = { vm.closeMusicDetails() },
            onPlayTrack = { t -> vm.playTrackFromList(t, tracks) },
            onToggleLike = { t -> vm.toggleLike(t) },
            downloadStates = downloadStates,
            onDownload = { t -> if (vm.musicDownloadManager.isTrackDownloadable(t)) vm.downloadMusicTrack(t) },
            onPauseDownload = { t -> vm.pauseMusicDownload(t.id) },
            onResumeDownload = { t -> vm.resumeMusicDownload(t) },
            onDeleteDownload = { t -> vm.deleteDownloadedMusic(t.id) },
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Music Sub-tabs: Home | Explore | Search | Library
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                MusicSubTab.HOME to "Home",
                MusicSubTab.EXPLORE to "Explore",
                MusicSubTab.SEARCH to "Search",
                MusicSubTab.DOWNLOADED to "Downloaded",
                MusicSubTab.LIBRARY to "Library",
            ).forEach { (id, label) ->
                val active = tab == id
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (active) palette.brand else palette.cardBg,
                    border = BorderStroke(0.5.dp, if (active) palette.brandBright else palette.border),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { vm.selectMusicTab(id) }
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) Color.White else Color(0xFFB0B8C4),
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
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
                    text = "Offline mode — showing cached metadata & local audio",
                    color = Color(0xFFFFD166),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        when (tab) {
            MusicSubTab.HOME -> {
                if (loading && home.trending.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = palette.brand)
                    }
                } else if (error != null && home.trending.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(text = error ?: "Error", color = Color(0xFFB0B8C4), fontSize = 13.sp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(onClick = { vm.loadMusicHome() }) { Text("Retry") }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 90.dp)
                    ) {
                        if (recent.isNotEmpty()) {
                            item {
                                MusicSectionHeader("Recently Played")
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(recent, key = { "rec_${it.id}" }) { track ->
                                        MusicSquareCard(
                                            track = track,
                                            onClick = { vm.playTrackFromList(track, recent) },
                                            downloadState = downloadStates[track.id],
                                            onDownload = if (vm.musicDownloadManager.isTrackDownloadable(track)) { { vm.downloadMusicTrack(track) } } else null,
                                            onPauseDownload = { vm.pauseMusicDownload(track.id) },
                                            onResumeDownload = { vm.resumeMusicDownload(track) },
                                            onDeleteDownload = { vm.deleteDownloadedMusic(track.id) },
                                        )
                                    }
                                }
                            }
                        }

                        if (home.trending.isNotEmpty()) {
                            item {
                                MusicSectionHeader("Trending Songs")
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(home.trending, key = { "tr_${it.id}" }) { track ->
                                        MusicSquareCard(
                                            track = track,
                                            onClick = { vm.playTrackFromList(track, home.trending) },
                                            downloadState = downloadStates[track.id],
                                            onDownload = if (vm.musicDownloadManager.isTrackDownloadable(track)) { { vm.downloadMusicTrack(track) } } else null,
                                            onPauseDownload = { vm.pauseMusicDownload(track.id) },
                                            onResumeDownload = { vm.resumeMusicDownload(track) },
                                            onDeleteDownload = { vm.deleteDownloadedMusic(track.id) },
                                        )
                                    }
                                }
                            }
                        }

                        if (showBannerAd && !playerState.isPlaying) {
                            item {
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

                        if (home.artists.isNotEmpty()) {
                            item {
                                MusicSectionHeader("Popular Artists")
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(home.artists, key = { it.id }) { artist ->
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .width(86.dp)
                                                .clickable { vm.openArtist(artist.id) }
                                        ) {
                                            AsyncImage(
                                                model = artist.artworkUrl,
                                                contentDescription = artist.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(76.dp)
                                                    .clip(CircleShape)
                                                    .background(palette.cardBg)
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = artist.name,
                                                color = Color.White,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (home.albums.isNotEmpty()) {
                            item {
                                MusicSectionHeader("Popular Albums")
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(home.albums, key = { it.id }) { album ->
                                        Column(
                                            modifier = Modifier
                                                .width(124.dp)
                                                .clickable { vm.openAlbum(album.id) }
                                        ) {
                                            AsyncImage(
                                                model = album.artworkUrl,
                                                contentDescription = album.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(124.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(palette.cardBg)
                                            )
                                            Spacer(modifier = Modifier.height(5.dp))
                                            Text(
                                                text = album.title,
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = album.artistName,
                                                color = Color(0xFFB0B8C4),
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (home.playlists.isNotEmpty()) {
                            item {
                                MusicSectionHeader("Featured Playlists")
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(home.playlists, key = { it.id }) { pl ->
                                        Column(
                                            modifier = Modifier
                                                .width(124.dp)
                                                .clickable { vm.openPlaylist(pl.id) }
                                        ) {
                                            AsyncImage(
                                                model = pl.artworkUrl,
                                                contentDescription = pl.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(124.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(palette.cardBg)
                                            )
                                            Spacer(modifier = Modifier.height(5.dp))
                                            Text(
                                                text = pl.title,
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        items(home.sections, key = { it.id }) { section ->
                            MusicSectionHeader(section.title)
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(section.tracks, key = { "${section.id}_${it.id}" }) { track ->
                                    MusicSquareCard(
                                        track = track,
                                        onClick = { vm.playTrackFromList(track, section.tracks) },
                                        downloadState = downloadStates[track.id],
                                        onDownload = if (vm.musicDownloadManager.isTrackDownloadable(track)) { { vm.downloadMusicTrack(track) } } else null,
                                        onPauseDownload = { vm.pauseMusicDownload(track.id) },
                                        onResumeDownload = { vm.resumeMusicDownload(track) },
                                        onDeleteDownload = { vm.deleteDownloadedMusic(track.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            MusicSubTab.EXPLORE -> {
                val categories = listOf(
                    "Trending" to "top hits",
                    "Anime OST" to "anime ost",
                    "J-Pop" to "j-pop",
                    "K-Pop" to "k-pop",
                    "Bollywood" to "bollywood",
                    "Bangla Music" to "bangla song",
                    "English Music" to "english pop",
                    "Instrumental" to "instrumental piano",
                    "Soundtracks" to "movie soundtrack",
                )
                var selectedCat by remember { mutableStateOf(categories.first().first) }
                val searchTracks by vm.searchTracks.collectAsState()
                val searchLoading by vm.searchLoading.collectAsState()

                LaunchedEffect(selectedCat) {
                    val query = categories.firstOrNull { it.first == selectedCat }?.second ?: selectedCat
                    vm.onMusicSearchChange(query)
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(categories) { (label, _) ->
                            val sel = label == selectedCat
                            FilterChip(
                                selected = sel,
                                onClick = { selectedCat = label },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                    if (searchLoading) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = palette.brand)
                        }
                    } else {
                        LazyColumn(contentPadding = PaddingValues(bottom = 90.dp)) {
                            items(searchTracks, key = { "exp_${it.id}" }) { t ->
                                MusicTrackRow(
                                    track = t,
                                    isLiked = liked.any { it.id == t.id },
                                    onPlay = { vm.playTrackFromList(t, searchTracks) },
                                    onLike = { vm.toggleLike(t) },
                                    downloadState = downloadStates[t.id],
                                    onDownload = if (vm.musicDownloadManager.isTrackDownloadable(t)) {
                                        { vm.downloadMusicTrack(t) }
                                    } else null,
                                    onPauseDownload = { vm.pauseMusicDownload(t.id) },
                                    onResumeDownload = { vm.resumeMusicDownload(t) },
                                    onDeleteDownload = { vm.deleteDownloadedMusic(t.id) },
                                )
                            }
                        }
                    }
                }
            }

            MusicSubTab.SEARCH -> {
                val q by vm.searchQuery.collectAsState()
                val tracks by vm.searchTracks.collectAsState()
                val artists by vm.searchArtists.collectAsState()
                val albums by vm.searchAlbums.collectAsState()
                val sLoading by vm.searchLoading.collectAsState()

                Column(modifier = Modifier.fillMaxSize()) {
                    OutlinedTextField(
                        value = q,
                        onValueChange = { vm.onMusicSearchChange(it) },
                        placeholder = { Text("Search songs, artists, albums, Anime OST...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp)
                    )
                    if (sLoading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.brand)
                    }
                    LazyColumn(contentPadding = PaddingValues(bottom = 90.dp)) {
                        if (artists.isNotEmpty()) {
                            item { MusicSectionHeader("Artists") }
                            item {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(artists, key = { it.id }) { a ->
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .width(80.dp)
                                                .clickable { vm.openArtist(a.id) }
                                        ) {
                                            AsyncImage(
                                                model = a.artworkUrl,
                                                contentDescription = a.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(64.dp)
                                                    .clip(CircleShape)
                                                    .background(palette.cardBg)
                                            )
                                            Text(a.name, color = Color.White, fontSize = 11.sp, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                        if (albums.isNotEmpty()) {
                            item { MusicSectionHeader("Albums") }
                            item {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(albums, key = { it.id }) { al ->
                                        Column(
                                            modifier = Modifier
                                                .width(105.dp)
                                                .clickable { vm.openAlbum(al.id) }
                                        ) {
                                            AsyncImage(
                                                model = al.artworkUrl,
                                                contentDescription = al.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(105.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(palette.cardBg)
                                            )
                                            Text(al.title, color = Color.White, fontSize = 11.sp, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                        items(tracks, key = { "sr_${it.id}" }) { t ->
                            MusicTrackRow(
                                track = t,
                                isLiked = liked.any { it.id == t.id },
                                onPlay = { vm.playTrackFromList(t, tracks) },
                                onLike = { vm.toggleLike(t) },
                                downloadState = downloadStates[t.id],
                                onDownload = if (vm.musicDownloadManager.isTrackDownloadable(t)) {
                                    { vm.downloadMusicTrack(t) }
                                } else null,
                                onPauseDownload = { vm.pauseMusicDownload(t.id) },
                                onResumeDownload = { vm.resumeMusicDownload(t) },
                                onDeleteDownload = { vm.deleteDownloadedMusic(t.id) },
                            )
                        }
                    }
                }
            }

            MusicSubTab.DOWNLOADED -> {
                val totalBytes = remember(downloadedTracks) {
                    downloadedTracks.sumOf { it.fileSizeBytes }
                }
                val totalLabel = remember(totalBytes) {
                    when {
                        totalBytes >= 1024L * 1024L -> String.format("%.1f MB", totalBytes / (1024.0 * 1024.0))
                        totalBytes >= 1024L -> "${totalBytes / 1024L} KB"
                        else -> "0 KB"
                    }
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 90.dp)) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Downloaded Music (${downloadedTracks.size})",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = "Offline storage: $totalLabel",
                                    color = Color(0xFFB0B8C4),
                                    fontSize = 11.5.sp
                                )
                            }
                            if (downloadedTracks.isNotEmpty()) {
                                OutlinedButton(onClick = { vm.clearAllDownloadedMusic() }) {
                                    Text("Clear All", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    if (downloadedTracks.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 36.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "No downloaded tracks yet",
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Tap the download icon on any supported track in Home, Explore, or Search to save it for offline playback.",
                                    color = Color(0xFFB0B8C4),
                                    fontSize = 12.sp
                                )
                            }
                        }
                    } else {
                        items(downloadedTracks, key = { "dl_${it.track.id}" }) { entry ->
                            val sizeMb = if (entry.fileSizeBytes >= 1024L * 1024L) {
                                String.format("%.1f MB", entry.fileSizeBytes / (1024.0 * 1024.0))
                            } else {
                                "${(entry.fileSizeBytes / 1024L).coerceAtLeast(1L)} KB"
                            }
                            MusicTrackRow(
                                track = entry.track.copy(
                                    artistName = "${entry.track.artistName} • $sizeMb"
                                ),
                                isLiked = liked.any { it.id == entry.track.id },
                                onPlay = { vm.playDownloadedTrack(entry, downloadedTracks) },
                                onLike = { vm.toggleLike(entry.track) },
                                downloadState = downloadStates[entry.track.id],
                                onDeleteDownload = { vm.deleteDownloadedMusic(entry.track.id) },
                            )
                        }
                    }
                }
            }

            MusicSubTab.LIBRARY -> {
                val permLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) vm.scanLocalMusic()
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 90.dp)) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Local Device Music (${localTracks.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            OutlinedButton(onClick = {
                                val perm = if (Build.VERSION.SDK_INT >= 33) {
                                    Manifest.permission.READ_MEDIA_AUDIO
                                } else {
                                    Manifest.permission.READ_EXTERNAL_STORAGE
                                }
                                permLauncher.launch(perm)
                            }) {
                                Text("Scan Device", fontSize = 12.sp)
                            }
                        }
                    }
                    items(localTracks, key = { it.id }) { t ->
                        MusicTrackRow(
                            track = t,
                            isLiked = liked.any { it.id == t.id },
                            onPlay = { vm.playTrackFromList(t, localTracks) },
                            onLike = { vm.toggleLike(t) },
                        )
                    }
                    item { MusicSectionHeader("Liked Songs (${liked.size})") }
                    if (liked.isEmpty()) {
                        item {
                            Text(
                                "No liked songs yet. Tap the heart on any track.",
                                color = Color(0xFFB0B8C4),
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    } else {
                        items(liked, key = { "lk_${it.id}" }) { t ->
                            MusicTrackRow(
                                track = t,
                                isLiked = true,
                                onPlay = { vm.playTrackFromList(t, liked) },
                                onLike = { vm.toggleLike(t) },
                                downloadState = downloadStates[t.id],
                                onDownload = if (vm.musicDownloadManager.isTrackDownloadable(t)) {
                                    { vm.downloadMusicTrack(t) }
                                } else null,
                                onPauseDownload = { vm.pauseMusicDownload(t.id) },
                                onResumeDownload = { vm.resumeMusicDownload(t) },
                                onDeleteDownload = { vm.deleteDownloadedMusic(t.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicSectionHeader(title: String) {
    val palette = LocalAppThemePalette.current
    Text(
        text = title,
        color = Color.White,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
    )
}

@Composable
private fun MusicSquareCard(
    track: MusicTrack,
    onClick: () -> Unit,
    downloadState: MusicDownloadState? = null,
    onDownload: (() -> Unit)? = null,
    onPauseDownload: (() -> Unit)? = null,
    onResumeDownload: (() -> Unit)? = null,
    onDeleteDownload: (() -> Unit)? = null,
) {
    val palette = LocalAppThemePalette.current
    Column(
        modifier = Modifier
            .width(126.dp)
            .tvFocusableClickable(onClick = onClick)
    ) {
        Box {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(126.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.cardBg)
            )
            val badge = when (track.playbackType) {
                PlaybackCapabilityType.FULL_LOCAL -> "LOCAL"
                PlaybackCapabilityType.PREVIEW_ONLY -> "30s"
                PlaybackCapabilityType.UNAVAILABLE -> "N/A"
                else -> null
            }
            when (downloadState?.status) {
                MusicDownloadStatus.DOWNLOADING -> IconButton(
                    onClick = { onPauseDownload?.invoke() },
                    modifier = Modifier.align(Alignment.BottomEnd)
                ) { Icon(Icons.Default.Pause, contentDescription = "Pause download", tint = Color.White) }
                MusicDownloadStatus.PAUSED -> IconButton(
                    onClick = { onResumeDownload?.invoke() },
                    modifier = Modifier.align(Alignment.BottomEnd)
                ) { Icon(Icons.Default.PlayArrow, contentDescription = "Resume download", tint = Color.White) }
                MusicDownloadStatus.FAILED -> IconButton(
                    onClick = { (onResumeDownload ?: onDownload)?.invoke() },
                    modifier = Modifier.align(Alignment.BottomEnd)
                ) { Icon(Icons.Default.Refresh, contentDescription = "Retry download", tint = Color.White) }
                MusicDownloadStatus.COMPLETED -> if (onDeleteDownload != null) IconButton(
                    onClick = onDeleteDownload,
                    modifier = Modifier.align(Alignment.BottomEnd)
                ) { Icon(Icons.Default.Delete, contentDescription = "Delete download", tint = Color.White) }
                else -> if (onDownload != null) IconButton(
                    onClick = onDownload,
                    modifier = Modifier.align(Alignment.BottomEnd)
                ) { Icon(Icons.Default.Download, contentDescription = "Download", tint = Color.White) }
            }
            if (badge != null) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        text = badge,
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = track.title,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artistName,
            color = Color(0xFFB0B8C4),
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MusicTrackRow(
    track: MusicTrack,
    isLiked: Boolean,
    onPlay: () -> Unit,
    onLike: () -> Unit,
    downloadState: MusicDownloadState? = null,
    onDownload: (() -> Unit)? = null,
    onPauseDownload: (() -> Unit)? = null,
    onResumeDownload: (() -> Unit)? = null,
    onDeleteDownload: (() -> Unit)? = null,
) {
    val palette = LocalAppThemePalette.current
    val isDownloaded = downloadState?.status == MusicDownloadStatus.COMPLETED
    val playable = isDownloaded || (
        track.playbackType != PlaybackCapabilityType.UNAVAILABLE &&
            track.playbackType != PlaybackCapabilityType.SUBSCRIPTION_REQUIRED &&
            track.playbackType != PlaybackCapabilityType.REGION_RESTRICTED
        )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusableClickable(enabled = playable, onClick = onPlay)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = track.artworkUrl,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.cardBg)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (playable) Color.White else Color(0xFFB0B8C4),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val statusSuffix = when (downloadState?.status) {
                MusicDownloadStatus.DOWNLOADING -> "Downloading ${downloadState.progressPercent}%"
                MusicDownloadStatus.PAUSED -> "Paused ${downloadState.progressPercent}%"
                MusicDownloadStatus.FAILED -> downloadState.errorMessage ?: "Download failed"
                MusicDownloadStatus.COMPLETED -> "Downloaded"
                else -> when (track.playbackType) {
                    PlaybackCapabilityType.FULL_LOCAL -> "Local"
                    PlaybackCapabilityType.PREVIEW_ONLY -> "30s Preview"
                    PlaybackCapabilityType.SUBSCRIPTION_REQUIRED -> "Subscription Required"
                    PlaybackCapabilityType.REGION_RESTRICTED -> "Region Restricted"
                    PlaybackCapabilityType.UNAVAILABLE -> "Unavailable"
                    else -> "Stream"
                }
            }
            Text(
                text = "${track.artistName} • $statusSuffix",
                color = if (downloadState?.status == MusicDownloadStatus.FAILED) Color(0xFFFF8A80) else Color(0xFFB0B8C4),
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        when (downloadState?.status) {
            MusicDownloadStatus.DOWNLOADING -> {
                IconButton(onClick = { onPauseDownload?.invoke() }) {
                    Icon(
                        imageVector = Icons.Default.Pause,
                        contentDescription = "Pause download",
                        tint = palette.brandBright
                    )
                }
            }
            MusicDownloadStatus.PAUSED -> {
                IconButton(onClick = { onResumeDownload?.invoke() }) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Resume download",
                        tint = palette.brandBright
                    )
                }
            }
            MusicDownloadStatus.FAILED -> {
                IconButton(onClick = { (onResumeDownload ?: onDownload)?.invoke() }) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Retry download",
                        tint = Color(0xFFFF8A80)
                    )
                }
            }
            MusicDownloadStatus.COMPLETED -> {
                if (onDeleteDownload != null) {
                    IconButton(onClick = onDeleteDownload) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete download",
                            tint = Color(0xFFB0B8C4)
                        )
                    }
                }
            }
            else -> {
                if (onDownload != null) {
                    IconButton(onClick = onDownload) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Download",
                            tint = Color(0xFFB0B8C4)
                        )
                    }
                }
            }
        }
        IconButton(onClick = onLike) {
            Icon(
                imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = "Like",
                tint = if (isLiked) palette.brand else Color(0xFFB0B8C4)
            )
        }
    }
}

@Composable
private fun MusicCollectionDetailView(
    title: String,
    subtitle: String,
    artworkUrl: String,
    tracks: List<MusicTrack>,
    likedIds: Set<String>,
    onBack: () -> Unit,
    onPlayTrack: (MusicTrack) -> Unit,
    onToggleLike: (MusicTrack) -> Unit,
    downloadStates: Map<String, MusicDownloadState> = emptyMap(),
    onDownload: ((MusicTrack) -> Unit)? = null,
    onPauseDownload: ((MusicTrack) -> Unit)? = null,
    onResumeDownload: ((MusicTrack) -> Unit)? = null,
    onDeleteDownload: ((MusicTrack) -> Unit)? = null,
) {
    val palette = LocalAppThemePalette.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 90.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.cardBg)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    Text(subtitle, color = Color(0xFFB0B8C4), fontSize = 12.sp)
                }
            }
        }
        items(tracks, key = { "col_${it.id}" }) { t ->
            MusicTrackRow(
                track = t,
                isLiked = likedIds.contains(t.id),
                onPlay = { onPlayTrack(t) },
                onLike = { onToggleLike(t) },
                downloadState = downloadStates[t.id],
                onDownload = onDownload?.let { callback -> { callback(t) } },
                onPauseDownload = onPauseDownload?.let { callback -> { callback(t) } },
                onResumeDownload = onResumeDownload?.let { callback -> { callback(t) } },
                onDeleteDownload = onDeleteDownload?.let { callback -> { callback(t) } },
            )
        }
    }
}

@Composable
fun MusicMiniPlayer(
    state: MusicPlayerUiState,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
) {
    val track = state.currentTrack ?: return
    val palette = LocalAppThemePalette.current
    Surface(
        color = palette.cardBg,
        tonalElevation = 4.dp,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.5.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clickable(onClick = onOpenNowPlaying)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artistName, color = Color(0xFFB0B8C4), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onTogglePlayPause) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = Color.White
                )
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White)
            }
        }
    }
}

@Composable
fun MusicNowPlayingScreen(
    vm: MusicSportsViewModel,
    state: MusicPlayerUiState,
    onClose: () -> Unit,
) {
    val palette = LocalAppThemePalette.current
    val track = state.currentTrack ?: return
    val lyrics by vm.currentLyrics.collectAsState()
    val downloadStates by vm.musicDownloadStates.collectAsState()
    val trackDownloadState = downloadStates[track.id]
    var showLyrics by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }

    LaunchedEffect(track.id) {
        vm.refreshLyricsForCurrentTrack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF1A2230), palette.background))
            )
            .padding(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Close", tint = Color.White)
                }
                Text(
                    text = if (track.isPreview) "NOW PLAYING (30s PREVIEW)" else "NOW PLAYING",
                    color = Color(0xFFB0B8C4),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Row {
                    when (trackDownloadState?.status) {
                        MusicDownloadStatus.DOWNLOADING -> {
                            IconButton(onClick = { vm.pauseMusicDownload(track.id) }) {
                                Icon(Icons.Default.Pause, contentDescription = "Pause download", tint = palette.brandBright)
                            }
                        }
                        MusicDownloadStatus.PAUSED -> {
                            IconButton(onClick = { vm.resumeMusicDownload(track) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Resume download", tint = palette.brandBright)
                            }
                        }
                        MusicDownloadStatus.FAILED -> {
                            IconButton(onClick = { vm.resumeMusicDownload(track) }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Retry download", tint = Color(0xFFFF8A80))
                            }
                        }
                        MusicDownloadStatus.COMPLETED -> {
                            IconButton(onClick = { vm.deleteDownloadedMusic(track.id) }) {
                                Icon(Icons.Default.DownloadDone, contentDescription = "Downloaded (tap to delete)", tint = palette.brandBright)
                            }
                        }
                        else -> {
                            if (vm.musicDownloadManager.isTrackDownloadable(track)) {
                                IconButton(onClick = { vm.downloadMusicTrack(track) }) {
                                    Icon(Icons.Default.Download, contentDescription = "Download track", tint = Color.White)
                                }
                            }
                        }
                    }
                    IconButton(onClick = { showLyrics = !showLyrics; showQueue = false }) {
                        Icon(Icons.Default.Lyrics, contentDescription = "Lyrics", tint = if (showLyrics) palette.brandBright else Color.White)
                    }
                    IconButton(onClick = { showQueue = !showQueue; showLyrics = false }) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Queue", tint = if (showQueue) palette.brandBright else Color.White)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    showLyrics -> {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            item {
                                Text(
                                    text = lyrics.plain ?: lyrics.synced ?: "Lyrics are not available for this track.",
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 14.sp,
                                    lineHeight = 22.sp
                                )
                            }
                        }
                    }
                    showQueue -> {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            itemsIndexed(state.queue) { idx, qTrack ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { vm.playbackController.playQueue(state.queue, idx) }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${qTrack.title} — ${qTrack.artistName}",
                                        color = if (idx == state.currentIndex) palette.brandBright else Color.White,
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (idx != state.currentIndex) {
                                        IconButton(onClick = { vm.playbackController.removeFromQueue(idx) }) {
                                            Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color(0xFFB0B8C4))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        AsyncImage(
                            model = track.artworkUrl,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(280.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.cardBg)
                        )
                    }
                }
            }

            Text(track.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = listOf(track.artistName, track.albumTitle).filter { it.isNotBlank() }.joinToString(" • "),
                color = Color(0xFFB0B8C4),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(12.dp))
            val maxDur = state.durationMs.coerceAtLeast(1L).toFloat()
            Slider(
                value = state.positionMs.coerceIn(0L, state.durationMs.coerceAtLeast(1L)).toFloat(),
                onValueChange = { vm.playbackController.seekTo(it.toLong()) },
                valueRange = 0f..maxDur,
                colors = SliderDefaults.colors(thumbColor = palette.brandBright, activeTrackColor = palette.brand)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTimeMs(state.positionMs), color = Color(0xFFB0B8C4), fontSize = 11.sp)
                Text(formatTimeMs(state.durationMs), color = Color(0xFFB0B8C4), fontSize = 11.sp)
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { vm.playbackController.toggleShuffle() }) {
                    Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = if (state.shuffleEnabled) palette.brandBright else Color(0xFFB0B8C4))
                }
                IconButton(onClick = { vm.playbackController.previous() }) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(34.dp))
                }
                FloatingActionButton(
                    onClick = { vm.playbackController.togglePlayPause() },
                    containerColor = palette.brand,
                    contentColor = Color.White
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        modifier = Modifier.size(32.dp)
                    )
                }
                IconButton(onClick = { vm.playbackController.next() }) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = { vm.playbackController.cycleRepeatMode() }) {
                    Icon(
                        imageVector = if (state.repeatMode == MusicRepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                        contentDescription = "Repeat",
                        tint = if (state.repeatMode != MusicRepeatMode.OFF) palette.brandBright else Color(0xFFB0B8C4)
                    )
                }
            }

            if (state.isBuffering) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = palette.brandBright)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Preparing audio stream...", color = Color(0xFFB0B8C4), fontSize = 11.5.sp)
                }
            }
            if (!state.error.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(state.error, color = Color(0xFFFF6B6B), fontSize = 11.5.sp, maxLines = 2)
            }

            // Volume Control Slider
            var volume by remember { mutableFloatStateOf(vm.playbackController.getVolume()) }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.VolumeDown, contentDescription = "Volume Down", tint = Color(0xFFB0B8C4), modifier = Modifier.size(20.dp))
                Slider(
                    value = volume,
                    onValueChange = {
                        volume = it
                        vm.playbackController.setVolume(it)
                    },
                    valueRange = 0f..1f,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = palette.brandBright)
                )
                Icon(Icons.Default.VolumeUp, contentDescription = "Volume Up", tint = Color(0xFFB0B8C4), modifier = Modifier.size(20.dp))
            }
        }
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return "%d:%02d".format(m, s)
}
