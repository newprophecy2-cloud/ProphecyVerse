package com.example.feature.tv

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

private val TvDarkBg = Color(0xFF0A0A0F)
private val TvCardBg = Color(0xFF141420)
private val TvAccent = Color(0xFFE50914)

@Composable
fun TvCircularAvatarItem(
    channel: TvChannel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(82.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(66.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(listOf(Color(0xFF232338), Color(0xFF12121B)))
                )
                .border(1.5.dp, TvAccent.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (channel.logoUrl.isNotBlank()) {
                AsyncImage(
                    model = channel.logoUrl,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            } else {
                Text(
                    text = channel.name.take(2).uppercase(),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .background(TvAccent, RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text("LIVE", color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = channel.name,
            color = Color.White,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = channel.category,
            color = Color(0xFF9CA3AF),
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun TvCircularCarouselSection(
    channels: List<TvChannel>,
    isLoading: Boolean,
    onChannelClick: (TvChannel) -> Unit,
    onSeeAllClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!isLoading && channels.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.LiveTv, contentDescription = null, tint = TvAccent, modifier = Modifier.size(18.dp))
                Text(
                    text = "TV Channels",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            TextButton(onClick = onSeeAllClick) {
                Text("See All", color = TvAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (isLoading) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(6) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(66.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1E1E2C))
                        )
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .width(54.dp)
                                .height(10.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF1E1E2C))
                        )
                    }
                }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(channels, key = { it.id }) { ch ->
                    TvCircularAvatarItem(channel = ch, onClick = { onChannelClick(ch) })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvChannelsScreen(
    onBack: () -> Unit,
    onChannelClick: (TvChannel) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var selectedCountry by remember { mutableStateOf("") }
    var countries by remember { mutableStateOf<List<TvCountryOption>>(emptyList()) }
    var groupedData by remember { mutableStateOf<TvGroupedData?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun load() {
        scope.launch {
            isLoading = true
            errorMsg = null
            TvRepository.fetchCountries(context).onSuccess { countries = it }
            TvRepository.fetchGroupedChannels(context, country = selectedCountry, query = searchQuery)
                .onSuccess {
                    groupedData = it
                    isLoading = false
                }
                .onFailure {
                    errorMsg = it.message ?: "Unable to load live TV channels."
                    isLoading = false
                }
        }
    }

    LaunchedEffect(selectedCountry) {
        load()
    }

    Scaffold(
        containerColor = TvDarkBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = TvDarkBg),
                title = { Text("Live TV Channels", color = Color.White, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                actions = {
                    IconButton(onClick = { load() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = {
                    searchQuery = it
                    load()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                placeholder = { Text("Search TV channel, category, country...", color = Color(0xFF9CA3AF)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF9CA3AF)) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = TvAccent,
                    unfocusedBorderColor = Color(0xFF2B2B3C)
                )
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedCountry.isEmpty(),
                        onClick = { selectedCountry = "" },
                        label = { Text("All Countries") }
                    )
                }
                items(countries) { c ->
                    FilterChip(
                        selected = selectedCountry.equals(c.country, ignoreCase = true),
                        onClick = { selectedCountry = if (selectedCountry == c.country) "" else c.country },
                        label = { Text("${c.country} (${c.count})") }
                    )
                }
            }

            when {
                isLoading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = TvAccent)
                    }
                }
                errorMsg != null -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(errorMsg ?: "Unable to load TV channels.", color = Color.White, textAlign = TextAlign.Center)
                            Button(
                                onClick = { load() },
                                colors = ButtonDefaults.buttonColors(containerColor = TvAccent)
                            ) {
                                Text("Retry", color = Color.White)
                            }
                        }
                    }
                }
                groupedData == null || (groupedData!!.trending.isEmpty() && groupedData!!.categories.isEmpty()) -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No TV channels match your filter.", color = Color(0xFF9CA3AF))
                    }
                }
                else -> {
                    val data = groupedData!!
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (data.trending.isNotEmpty()) {
                            item {
                                TvCategoryRow("Trending Channels", data.trending, onChannelClick)
                            }
                        }
                        if (data.latest.isNotEmpty()) {
                            item {
                                TvCategoryRow("Latest Updated", data.latest, onChannelClick)
                            }
                        }
                        data.categories.forEach { (catName, list) ->
                            item(key = catName) {
                                TvCategoryRow(catName, list, onChannelClick)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvCategoryRow(
    title: String,
    channels: List<TvChannel>,
    onChannelClick: (TvChannel) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(channels, key = { "${title}_${it.id}" }) { ch ->
                Surface(
                    onClick = { onChannelClick(ch) },
                    shape = RoundedCornerShape(14.dp),
                    color = TvCardBg,
                    border = BorderStroke(1.dp, Color(0xFF262638)),
                    modifier = Modifier.width(126.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1F1F2E)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (ch.logoUrl.isNotBlank()) {
                                AsyncImage(
                                    model = ch.logoUrl,
                                    contentDescription = ch.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                                )
                            } else {
                                Text(ch.name.take(2).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = ch.name,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "${ch.country} · ${ch.sources.size.coerceAtLeast(1)} src",
                            color = Color(0xFF9CA3AF),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun TvPlayerScreen(
    channelId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    var channel by remember { mutableStateOf<TvChannel?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var activeSourceIndex by remember { mutableIntStateOf(0) }
    var isFullscreen by remember { mutableStateOf(false) }

    LaunchedEffect(channelId) {
        isLoading = true
        errorMsg = null
        TvRepository.fetchChannelById(context, channelId)
            .onSuccess {
                channel = it
                activeSourceIndex = 0
                isLoading = false
                TvRepository.recordPlay(context, it.id)
            }
            .onFailure {
                errorMsg = it.message ?: "Unable to load TV channel."
                isLoading = false
            }
    }

    DisposableEffect(isFullscreen) {
        if (isFullscreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    val activeSource = channel?.sources?.getOrNull(activeSourceIndex)
    val playUrl = activeSource?.streamUrl ?: channel?.streamUrl.orEmpty()

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    LaunchedEffect(playUrl, activeSourceIndex) {
        if (playUrl.isBlank()) return@LaunchedEffect
        errorMsg = null
        val headers = buildMap {
            if (!activeSource?.referrer.isNullOrBlank()) put("Referer", activeSource!!.referrer)
        }
        val factory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
            .apply {
                if (!activeSource?.userAgent.isNullOrBlank()) setUserAgent(activeSource!!.userAgent)
                if (headers.isNotEmpty()) setDefaultRequestProperties(headers)
            }
        val mediaSource = DefaultMediaSourceFactory(factory).createMediaSource(MediaItem.fromUri(playUrl))
        exoPlayer.setMediaSource(mediaSource)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    DisposableEffect(exoPlayer, channel, activeSourceIndex) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val src = channel?.sources?.getOrNull(activeSourceIndex)
                if (src != null) {
                    scope.launch { TvRepository.reportSourceHealth(context, src.id, false) }
                }
                val total = channel?.sources?.size ?: 0
                if (activeSourceIndex + 1 < total) {
                    activeSourceIndex += 1
                } else {
                    errorMsg = "Stream unavailable right now. Please try another source or channel."
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isFullscreen) Modifier.fillMaxSize() else Modifier.aspectRatio(16f / 9f))
                .background(Color.Black)
        ) {
            if (playUrl.isNotBlank() && errorMsg == null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = true
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isLoading) {
                CircularProgressIndicator(
                    color = TvAccent,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(errorMsg ?: "Stream unavailable.", color = Color.White, textAlign = TextAlign.Center)
                    Button(
                        onClick = {
                            errorMsg = null
                            exoPlayer.prepare()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TvAccent)
                    ) {
                        Text("Retry", color = Color.White)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                IconButton(
                    onClick = { isFullscreen = !isFullscreen },
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape)
                ) {
                    Icon(
                        if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = "Fullscreen",
                        tint = Color.White
                    )
                }
            }
        }

        if (!isFullscreen && channel != null) {
            val ch = channel!!
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(TvDarkBg)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (ch.logoUrl.isNotBlank()) {
                        AsyncImage(
                            model = ch.logoUrl,
                            contentDescription = ch.name,
                            modifier = Modifier.size(48.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Column {
                        Text(ch.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("${ch.category} · ${ch.country} · ${ch.language}", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                    }
                }
                if (ch.sources.isNotEmpty()) {
                    Text("Available Sources", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ch.sources.size) { idx ->
                            val src = ch.sources[idx]
                            FilterChip(
                                selected = idx == activeSourceIndex,
                                onClick = { activeSourceIndex = idx },
                                label = { Text("Source ${idx + 1} (${src.quality})") }
                            )
                        }
                    }
                }
            }
        }
    }
}
