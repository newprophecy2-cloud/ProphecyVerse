package com.example.feature.tv

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.example.ui.tv.tvFocusHighlight
import com.example.ui.tv.tvFocusableClickable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
import androidx.media3.ui.AspectRatioFrameLayout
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
            .tvFocusableClickable(shape = RoundedCornerShape(10.dp), onClick = onClick),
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
    isInPipMode: Boolean = false,
    onEnterPip: () -> Unit = {},
    onPlayerStateChanged: (isActive: Boolean, isPlaying: Boolean) -> Unit = { _, _ -> },
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    var activeChannelId by remember(channelId) { mutableStateOf(channelId) }
    var channel by remember { mutableStateOf<TvChannel?>(null) }
    var suggestedChannels by remember { mutableStateOf<List<TvChannel>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var activeSourceIndex by remember { mutableIntStateOf(0) }
    val isTv = com.example.core.device.LocalIsTvDevice.current
    var isFullscreen by remember(isTv) { mutableStateOf(isTv) }
    var controlsVisible by remember { mutableStateOf(true) }
    var resizeModeIndex by remember { mutableIntStateOf(0) }
    var showChannelSwitcher by remember { mutableStateOf(false) }

    val tvPlayerFocusRequester = remember { FocusRequester() }
    val tvPlayPauseFocusRequester = remember { FocusRequester() }
    val tvSwitcherFocusRequester = remember { FocusRequester() }

    val resizeModes = remember {
        listOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            AspectRatioFrameLayout.RESIZE_MODE_FILL
        )
    }
    val currentResizeMode = resizeModes[resizeModeIndex % resizeModes.size]

    BackHandler(enabled = showChannelSwitcher || (isTv && controlsVisible) || (!isTv && isFullscreen)) {
        when {
            showChannelSwitcher -> showChannelSwitcher = false
            isTv && controlsVisible -> controlsVisible = false
            !isTv && isFullscreen -> isFullscreen = false
        }
    }

    LaunchedEffect(controlsVisible, showChannelSwitcher, isTv) {
        if (!isTv) return@LaunchedEffect
        when {
            showChannelSwitcher -> {
                kotlinx.coroutines.delay(60L)
                runCatching { tvSwitcherFocusRequester.requestFocus() }
            }
            controlsVisible -> {
                kotlinx.coroutines.delay(60L)
                runCatching { tvPlayPauseFocusRequester.requestFocus() }
            }
            else -> runCatching { tvPlayerFocusRequester.requestFocus() }
        }
    }

    // Brightness & Volume Gesture HUD (matching normal PlayerScreen)
    val audioManager = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager }
    val maxVolume = remember { (audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1) }
    var showBrightnessHud by remember { mutableStateOf(false) }
    var brightnessLevel by remember { mutableFloatStateOf(0.5f) }
    var showVolumeHud by remember { mutableStateOf(false) }
    var volumeLevel by remember {
        mutableFloatStateOf(
            ((audioManager?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) ?: 7).toFloat() / maxVolume).coerceIn(0f, 1f)
        )
    }

    LaunchedEffect(activeChannelId) {
        isLoading = true
        errorMsg = null
        TvRepository.fetchChannelById(context, activeChannelId)
            .onSuccess { ch ->
                channel = ch
                activeSourceIndex = 0
                isLoading = false
                TvRepository.recordPlay(context, ch.id)
                TvRepository.fetchGroupedChannels(context).onSuccess { grouped ->
                    val pool = (grouped.categories.values.flatten() + grouped.trending + grouped.latest)
                        .distinctBy { it.id }
                        .filter { it.id != ch.id }
                    val sameCat = pool.filter { it.category.equals(ch.category, ignoreCase = true) }
                    val others = pool.filterNot { it.category.equals(ch.category, ignoreCase = true) }
                    suggestedChannels = (sameCat + others).take(20)
                }
            }
            .onFailure {
                errorMsg = it.message ?: "Unable to load TV channel."
                isLoading = false
            }
    }

    val view = LocalView.current
    LaunchedEffect(isFullscreen, isInPipMode) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowInsetsControllerCompat(window, view)
            if (isFullscreen && !isInPipMode) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        if (isFullscreen && !isInPipMode) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(showBrightnessHud) {
        if (showBrightnessHud) {
            kotlinx.coroutines.delay(1100)
            showBrightnessHud = false
        }
    }
    LaunchedEffect(showVolumeHud) {
        if (showVolumeHud) {
            kotlinx.coroutines.delay(1100)
            showVolumeHud = false
        }
    }
    LaunchedEffect(controlsVisible, isPlaying, isInPipMode) {
        if (controlsVisible && isPlaying && !isInPipMode) {
            kotlinx.coroutines.delay(3500)
            controlsVisible = false
        }
    }

    val activeSource = channel?.sources?.getOrNull(activeSourceIndex)
    val playUrl = activeSource?.streamUrl ?: channel?.streamUrl.orEmpty()

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
        }
    }

    LaunchedEffect(isPlaying) {
        onPlayerStateChanged(true, isPlaying)
    }

    DisposableEffect(exoPlayer) {
        onPlayerStateChanged(true, exoPlayer.isPlaying)
        onDispose {
            onPlayerStateChanged(false, false)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { w ->
                WindowInsetsControllerCompat(w, view).show(WindowInsetsCompat.Type.systemBars())
                val lp = w.attributes
                lp.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = lp
            }
            exoPlayer.release()
        }
    }

    // Native PiP Play/Pause broadcast receiver
    DisposableEffect(context, exoPlayer) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context?, intent: android.content.Intent?) {
                if (intent?.action == "com.example.PIP_TOGGLE_PLAY") {
                    exoPlayer.playWhenReady = !exoPlayer.playWhenReady
                }
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context,
            receiver,
            android.content.IntentFilter("com.example.PIP_TOGGLE_PLAY"),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    LaunchedEffect(playUrl, activeSourceIndex) {
        if (playUrl.isBlank()) return@LaunchedEffect
        errorMsg = null
        isBuffering = true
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
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                isPlaying = playbackState == Player.STATE_READY && exoPlayer.playWhenReady
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                onPlayerStateChanged(true, playing)
            }

            override fun onPlayerError(error: PlaybackException) {
                val src = channel?.sources?.getOrNull(activeSourceIndex)
                if (src != null) {
                    scope.launch { TvRepository.reportSourceHealth(context, src.id, false) }
                }
                val total = channel?.sources?.size ?: 0
                if (activeSourceIndex + 1 < total) {
                    activeSourceIndex += 1
                } else {
                    isBuffering = false
                    errorMsg = "Stream unavailable right now. Please try another source or channel."
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(
                if (!isFullscreen && !isInPipMode) {
                    Modifier.statusBarsPadding().navigationBarsPadding()
                } else {
                    Modifier
                }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    when {
                        isFullscreen || isInPipMode -> Modifier.fillMaxSize()
                        isLandscape -> Modifier.heightIn(max = (configuration.screenHeightDp * 0.52f).dp).fillMaxWidth()
                        else -> Modifier.aspectRatio(16f / 9f)
                    }
                )
                .background(Color.Black)
                .focusRequester(tvPlayerFocusRequester)
                .focusable()
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            if (!isInPipMode && !controlsVisible && !showChannelSwitcher) {
                                controlsVisible = true
                                true
                            } else {
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (!isInPipMode && !controlsVisible && !showChannelSwitcher) {
                                controlsVisible = true
                                true
                            } else {
                                false
                            }
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                        KeyEvent.KEYCODE_MEDIA_PLAY,
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                            exoPlayer.playWhenReady = !exoPlayer.playWhenReady
                            controlsVisible = true
                            true
                        }
                        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_GUIDE -> {
                            showChannelSwitcher = !showChannelSwitcher
                            true
                        }
                        KeyEvent.KEYCODE_BACK -> {
                            when {
                                showChannelSwitcher -> {
                                    showChannelSwitcher = false
                                    true
                                }
                                controlsVisible -> {
                                    controlsVisible = false
                                    true
                                }
                                else -> false
                            }
                        }
                        else -> false
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            if (!isInPipMode) {
                                if (showChannelSwitcher) showChannelSwitcher = false
                                else controlsVisible = !controlsVisible
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, dragAmount ->
                        if (isInPipMode) return@detectVerticalDragGestures
                        change.consume()
                        val isLeft = change.position.x < size.width / 2f
                        val delta = -dragAmount / size.height.coerceAtLeast(1)
                        if (isLeft) {
                            val win = activity?.window
                            if (win != null) {
                                val cur = if (win.attributes.screenBrightness < 0f) brightnessLevel else win.attributes.screenBrightness
                                val next = (cur + delta * 1.4f).coerceIn(0.05f, 1f)
                                val lp = win.attributes
                                lp.screenBrightness = next
                                win.attributes = lp
                                brightnessLevel = next
                                showBrightnessHud = true
                            }
                        } else if (audioManager != null) {
                            val next = (volumeLevel + delta * 1.4f).coerceIn(0f, 1f)
                            volumeLevel = next
                            val targetVol = (next * maxVolume).toInt().coerceIn(0, maxVolume)
                            audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, targetVol, 0)
                            showVolumeHud = true
                        }
                    }
                }
        ) {
            if (playUrl.isNotBlank() && errorMsg == null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = false
                            resizeMode = currentResizeMode
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { view ->
                        view.resizeMode = currentResizeMode
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if ((isLoading || isBuffering) && errorMsg == null) {
                CircularProgressIndicator(
                    color = TvAccent,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            if (errorMsg != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(errorMsg ?: "Stream unavailable.", color = Color.White, textAlign = TextAlign.Center, fontSize = 13.sp)
                    Button(
                        onClick = {
                            errorMsg = null
                            isBuffering = true
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TvAccent)
                    ) {
                        Text("Retry", color = Color.White)
                    }
                }
            }

            // Brightness / Volume HUD
            if (showBrightnessHud && !isInPipMode) {
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 24.dp)
                ) {
                    Text(
                        "Brightness ${(brightnessLevel * 100).toInt()}%",
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            if (showVolumeHud && !isInPipMode) {
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 24.dp)
                ) {
                    Text(
                        "Volume ${(volumeLevel * 100).toInt()}%",
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Normal APK-style player controls overlay (auto-hide & hidden in PiP)
            if (controlsVisible && !isInPipMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.72f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.75f)
                                )
                            )
                        )
                ) {
                    // Top Bar: Back + Channel Logo/Name + TV Channels + Aspect Ratio + PiP + Fullscreen
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = {
                                    if (!isTv && isFullscreen) isFullscreen = false else onBack()
                                },
                                modifier = Modifier.tvFocusHighlight(shape = CircleShape)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                            }
                            if (!channel?.logoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = channel?.logoUrl,
                                    contentDescription = channel?.name,
                                    modifier = Modifier.size(28.dp).clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = channel?.name ?: "Live TV",
                                    color = Color.White,
                                    fontSize = if (isTv) 16.sp else 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${channel?.category ?: "Live"} · ${channel?.country ?: ""}",
                                    color = Color(0xFFD1D5DB),
                                    fontSize = if (isTv) 13.sp else 11.sp,
                                    maxLines = 1
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (suggestedChannels.isNotEmpty() || (channel?.sources?.size ?: 0) > 1) {
                                IconButton(
                                    onClick = { showChannelSwitcher = !showChannelSwitcher },
                                    modifier = Modifier.tvFocusHighlight(shape = CircleShape)
                                ) {
                                    Icon(
                                        Icons.Default.LiveTv,
                                        contentDescription = "Channels & Sources",
                                        tint = if (showChannelSwitcher) TvAccent else Color.White
                                    )
                                }
                            }
                            IconButton(
                                onClick = { resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size },
                                modifier = Modifier.tvFocusHighlight(shape = CircleShape)
                            ) {
                                Icon(
                                    Icons.Default.AspectRatio,
                                    contentDescription = "Aspect Ratio",
                                    tint = Color.White
                                )
                            }
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                IconButton(
                                    onClick = onEnterPip,
                                    modifier = Modifier.tvFocusHighlight(shape = CircleShape)
                                ) {
                                    Icon(
                                        Icons.Default.PictureInPictureAlt,
                                        contentDescription = "Picture-in-Picture",
                                        tint = Color.White
                                    )
                                }
                            }
                            if (!isTv) {
                                IconButton(
                                    onClick = { isFullscreen = !isFullscreen },
                                    modifier = Modifier.tvFocusHighlight(shape = CircleShape)
                                ) {
                                    Icon(
                                        if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                        contentDescription = "Fullscreen",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }

                    // Center Play/Pause Button
                    if (!isLoading && !isBuffering && errorMsg == null) {
                        IconButton(
                            onClick = {
                                exoPlayer.playWhenReady = !exoPlayer.playWhenReady
                            },
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(if (isTv) 68.dp else 56.dp)
                                .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                                .focusRequester(tvPlayPauseFocusRequester)
                                .tvFocusHighlight(shape = CircleShape)
                        ) {
                            Icon(
                                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    // Bottom LIVE status bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(color = TvAccent, shape = RoundedCornerShape(4.dp)) {
                            Text(
                                "LIVE",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "Swipe left: Brightness · Swipe right: Volume",
                            color = Color(0xFFD1D5DB),
                            fontSize = 10.sp
                        )
                    }
                }
            }

            if (showChannelSwitcher && !isInPipMode) {
                Surface(
                    color = TvDarkBg.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp),
                    border = BorderStroke(1.dp, Color(0xFF262638)),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .widthIn(min = 240.dp, max = 320.dp)
                        .padding(vertical = 8.dp)
                        .focusRequester(tvSwitcherFocusRequester)
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("TV Channels", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            IconButton(
                                onClick = { showChannelSwitcher = false },
                                modifier = Modifier.size(28.dp).tvFocusHighlight(shape = CircleShape)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                            }
                        }
                        val curSources = channel?.sources.orEmpty()
                        if (curSources.size > 1) {
                            Text("Sources", color = Color(0xFF9CA3AF), fontSize = 11.sp)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                                items(curSources.size) { idx ->
                                    FilterChip(
                                        selected = idx == activeSourceIndex,
                                        onClick = { activeSourceIndex = idx },
                                        label = { Text("Src ${idx + 1}") },
                                        modifier = Modifier.tvFocusHighlight(shape = RoundedCornerShape(8.dp))
                                    )
                                }
                            }
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(suggestedChannels, key = { "ov_${it.id}" }) { sug ->
                                val isCurrentChannel = sug.id == activeChannelId
                                Surface(
                                    onClick = {
                                        activeChannelId = sug.id
                                        showChannelSwitcher = false
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isCurrentChannel) TvAccent.copy(alpha = 0.22f) else TvCardBg,
                                    border = if (isCurrentChannel) BorderStroke(1.dp, TvAccent) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvFocusHighlight(shape = RoundedCornerShape(8.dp))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (sug.logoUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = sug.logoUrl,
                                                contentDescription = sug.name,
                                                modifier = Modifier.size(28.dp).clip(CircleShape),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(sug.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(sug.category, color = Color(0xFF9CA3AF), fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!isFullscreen && !isInPipMode && channel != null) {
            val ch = channel!!
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(TvDarkBg),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (ch.logoUrl.isNotBlank()) {
                            AsyncImage(
                                model = ch.logoUrl,
                                contentDescription = ch.name,
                                modifier = Modifier.size(48.dp).clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ch.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("${ch.category} · ${ch.country} · ${ch.language}", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                        }
                    }
                }

                if (ch.sources.isNotEmpty()) {
                    item {
                        Text("Stream Sources", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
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

                if (suggestedChannels.isNotEmpty()) {
                    item {
                        Text("Suggested Channels", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Tap any channel to switch playback", color = Color(0xFF9CA3AF), fontSize = 11.sp)
                    }
                    items(suggestedChannels, key = { it.id }) { sug ->
                        Surface(
                            onClick = { activeChannelId = sug.id },
                            shape = RoundedCornerShape(12.dp),
                            color = TvCardBg,
                            border = BorderStroke(1.dp, Color(0xFF262638)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF1F1F2E)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (sug.logoUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = sug.logoUrl,
                                            contentDescription = sug.name,
                                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Text(sug.name.take(2).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        sug.name,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${sug.category} · ${sug.country}",
                                        color = Color(0xFF9CA3AF),
                                        fontSize = 11.sp
                                    )
                                }
                                Surface(color = TvAccent.copy(alpha = 0.2f), shape = RoundedCornerShape(6.dp)) {
                                    Text(
                                        "WATCH",
                                        color = TvAccent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
