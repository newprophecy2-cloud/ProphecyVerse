package com.example.feature.musicsports.player

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.feature.musicsports.data.MusicSportsRepository
import com.example.feature.musicsports.data.SportsMatch
import com.example.feature.musicsports.data.SportsStream
import com.example.ui.theme.LocalAppThemePalette
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@Composable
fun SportsPlayerScreen(
    match: SportsMatch,
    streams: List<SportsStream>,
    repository: MusicSportsRepository,
    onReturnToMatchCenter: () -> Unit,
    onVideoPlayingChanged: (Boolean) -> Unit,
) {
    val palette = LocalAppThemePalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val resolver = remember(repository) { SportsStreamResolver(repository) }
    val playbackManager = remember(context) { SportsPlaybackManager(context) }

    var selectedStream by remember(streams) { mutableStateOf(streams.firstOrNull()) }
    var playerState by remember { mutableStateOf<SportsPlayerState>(SportsPlayerState.Idle) }
    var activePlayer by remember { mutableStateOf<ExoPlayer?>(null) }
    var isFullscreen by remember { mutableStateOf(false) }
    var failedIds by remember { mutableStateOf(setOf<String>()) }
    var retryCounter by remember { mutableIntStateOf(0) }

    LaunchedEffect(isFullscreen) {
        val activity = context as? Activity ?: return@LaunchedEffect
        activity.requestedOrientation = if (isFullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onVideoPlayingChanged(false)
            playbackManager.release()
            (context as? Activity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(selectedStream?.streamId, retryCounter) {
        val target = selectedStream ?: run {
            playerState = SportsPlayerState.StreamOffline("No authorized broadcast stream is available.")
            return@LaunchedEffect
        }
        playerState = SportsPlayerState.Loading
        val resolved = resolver.resolveStream(target)
        resolved.onSuccess { authorizedStream ->
            val player = playbackManager.playStream(authorizedStream)
            activePlayer = player
        }.onFailure { err ->
            playerState = SportsPlayerState.StreamOffline(err.message ?: "Stream unavailable.")
        }
    }

    DisposableEffect(activePlayer) {
        val player = activePlayer ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                playerState = when (playbackState) {
                    Player.STATE_BUFFERING -> SportsPlayerState.Buffering
                    Player.STATE_READY -> if (player.playWhenReady) SportsPlayerState.Playing else SportsPlayerState.Paused
                    Player.STATE_ENDED -> SportsPlayerState.MatchFinished()
                    else -> SportsPlayerState.Idle
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                onVideoPlayingChanged(isPlaying)
                if (isPlaying) {
                    playerState = SportsPlayerState.Playing
                } else if (player.playbackState == Player.STATE_READY) {
                    playerState = SportsPlayerState.Paused
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                onVideoPlayingChanged(false)
                val mapped = SportsPlayerErrorHandler.mapPlaybackException(error)
                playerState = mapped
                val curId = selectedStream?.streamId
                if (curId != null) {
                    failedIds = failedIds + curId
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(
                if (!isFullscreen) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier
            )
    ) {
        // Video Surface
        Box(
            modifier = if (isFullscreen) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black)
            }
        ) {
            if (activePlayer != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = activePlayer
                            useController = true
                            keepScreenOn = true
                        }
                    },
                    update = { view ->
                        if (view.player !== activePlayer) {
                            view.player = activePlayer
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Top Match Overlay
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    if (isFullscreen) isFullscreen = false else onReturnToMatchCenter()
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${match.homeTeam} vs ${match.awayTeam}",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = match.competition,
                        color = Color(0xFFD0D5DD),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = Color(0xFFE63946),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Text(
                        text = "LIVE",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                IconButton(onClick = { isFullscreen = !isFullscreen }) {
                    Icon(
                        imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = "Fullscreen",
                        tint = Color.White
                    )
                }
            }

            // Loading / Buffering / Error Overlay
            when (val st = playerState) {
                is SportsPlayerState.Loading, is SportsPlayerState.Buffering -> {
                    CircularProgressIndicator(
                        color = palette.brandBright,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                is SportsPlayerState.RecoverableError,
                is SportsPlayerState.StreamExpired,
                is SportsPlayerState.StreamOffline,
                is SportsPlayerState.MatchFinished -> {
                    val errMsg = when (st) {
                        is SportsPlayerState.RecoverableError -> st.message
                        is SportsPlayerState.StreamExpired -> st.message
                        is SportsPlayerState.StreamOffline -> st.message
                        is SportsPlayerState.MatchFinished -> st.message
                        else -> ""
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.82f),
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.5.dp, palette.border)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(32.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(errMsg, color = Color.White, fontSize = 12.5.sp)
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { retryCounter++ }) {
                                    Text("Retry")
                                }
                                val fallback = resolver.selectNextFallback(streams, failedIds)
                                if (fallback != null && fallback.streamId != selectedStream?.streamId) {
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            selectedStream = fallback
                                        }
                                    }) {
                                        Text("Switch Source")
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {}
            }
        }

        if (!isFullscreen) {
            // Stream Source / Quality / Language Selector
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.cardBg)
                    .padding(12.dp)
            ) {
                Text(
                    text = "Authorized Streams (${streams.size})",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(streams, key = { it.streamId }) { s ->
                        val active = s.streamId == selectedStream?.streamId
                        val label = listOfNotNull(
                            s.quality?.takeIf { it.isNotBlank() },
                            s.language?.takeIf { it.isNotBlank() },
                            s.format.name
                        ).joinToString(" • ")
                        Surface(
                            color = if (active) palette.brand else palette.cardBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.5.dp, if (active) palette.brandBright else palette.border),
                            modifier = Modifier.clickable { selectedStream = s }
                        ) {
                            Text(
                                text = label.ifBlank { s.providerId },
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onReturnToMatchCenter,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Return to Match Center")
                }
            }
        }
    }
}
