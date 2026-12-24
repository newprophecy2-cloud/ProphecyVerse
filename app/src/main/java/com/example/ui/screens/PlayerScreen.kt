package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.provider.Settings
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.example.ui.tv.tvFocusHighlight
import com.example.ui.tv.tvFocusableClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import coil.compose.AsyncImage
import com.example.data.local.AnimeEntry
import com.example.data.local.DownloadEntry
import com.example.data.local.EpisodeEntry
import com.example.data.remote.ProphecySourceDto
import com.example.data.remote.moviebox.MovieBoxDubTrack
import com.example.data.remote.moviebox.MovieBoxSubtitle
import com.example.player.PlayerManager
import com.example.player.PreResolveQueueManager
import com.example.ui.components.AnimeCard
import com.example.ui.components.MovieBoxDetailSkeleton
import com.example.ui.components.MovieBoxUnderlineTabBar
import com.example.ui.theme.AccentGold
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MovieBoxBrandBlue
import com.example.ui.theme.MovieBoxDivider
import com.example.ui.theme.MovieBoxEpisodeSelectedBg
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceHighlight
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.PlayerViewModel
import kotlinx.coroutines.delay
import org.videolan.libvlc.util.VLCVideoLayout
import kotlin.math.abs

private enum class SleepTimerOption(val label: String, val minutes: Int?) {
    OFF("Off", null),
    MIN_15("15 min", 15),
    MIN_30("30 min", 30),
    MIN_60("60 min", 60),
    END_OF_EPISODE("End of Episode", -1)
}

private enum class PlayerDrawerTab {
    NONE,
    SOURCES,
    AUDIO_SUBS,
    SPEED,
    EPISODES,
    SLEEP_TIMER
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    isInPipMode: Boolean = false,
    onEnterPip: () -> Unit = {},
    onPlayerStateChanged: (isActive: Boolean, isPlaying: Boolean) -> Unit = { _, _ -> },
    onBackClick: () -> Unit,
    onNavigateToDetail: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val window = activity?.window

    val anime by viewModel.animeEntry.collectAsStateWithLifecycle()
    val currentEpisode by viewModel.currentEpisode.collectAsStateWithLifecycle()
    val isMovie = anime?.mediaCategory?.equals("MOVIE", ignoreCase = true) == true ||
        anime?.format?.equals("MOVIE", ignoreCase = true) == true ||
        anime?.format?.equals("FILM", ignoreCase = true) == true

    val isResolving by viewModel.isResolving.collectAsStateWithLifecycle()
    val resolutionError by viewModel.resolutionError.collectAsStateWithLifecycle()
    val isPlaying by viewModel.playerManager.isPlaying.collectAsStateWithLifecycle()
    val isBuffering by viewModel.playerManager.isBuffering.collectAsStateWithLifecycle()
    val libVlcActive by viewModel.playerManager.libVlcActive.collectAsStateWithLifecycle()
    val currentPosition by viewModel.playerManager.currentPosition.collectAsStateWithLifecycle()
    val duration by viewModel.playerManager.duration.collectAsStateWithLifecycle()
    val playerError by viewModel.playerManager.errorMessage.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playerManager.playbackSpeed.collectAsStateWithLifecycle()
    val resizeMode by viewModel.playerManager.resizeMode.collectAsStateWithLifecycle()
    val subtitleFontScale by viewModel.playerManager.subtitleFontScale.collectAsStateWithLifecycle()
    val isPlaybackEnded by viewModel.playerManager.isPlaybackEnded.collectAsStateWithLifecycle()
    val playerInstance by viewModel.playerManager.exoPlayerInstance.collectAsStateWithLifecycle()
    val activeAudioDecoder by viewModel.playerManager.activeAudioDecoder.collectAsStateWithLifecycle()

    val availableSources by viewModel.availableSources.collectAsStateWithLifecycle()
    val activeSource by viewModel.activeSource.collectAsStateWithLifecycle()
    val audioTracks by viewModel.unifiedAudioTracks.collectAsStateWithLifecycle()
    val subTracks by viewModel.playerManager.availableSubtitles.collectAsStateWithLifecycle()
    val qualities by viewModel.playerManager.availableQualities.collectAsStateWithLifecycle()
    val audioDelayMs by viewModel.playerManager.audioDelayMs.collectAsStateWithLifecycle()
    val membershipRepo = remember { com.example.data.membership.MembershipRepository.getInstance(context) }
    val entitlement by membershipRepo.entitlement.collectAsStateWithLifecycle()
    val hdPlaybackAllowed = true
    LaunchedEffect(hdPlaybackAllowed) {
        viewModel.playerManager.setHdPlaybackAllowed(hdPlaybackAllowed)
    }
    DisposableEffect(viewModel.playerManager) {
        com.example.PipControlDispatcher.register(viewModel.playerManager)
        onDispose {
            com.example.PipControlDispatcher.unregister(viewModel.playerManager)
        }
    }

    val seasons by viewModel.seasons.collectAsStateWithLifecycle()
    val selectedSeason by viewModel.selectedSeason.collectAsStateWithLifecycle()
    val seasonEpisodes by viewModel.seasonEpisodes.collectAsStateWithLifecycle()
    val allEpisodes by viewModel.allEpisodes.collectAsStateWithLifecycle()
    val relatedTitles by viewModel.relatedTitles.collectAsStateWithLifecycle()
    val nextEpisode by viewModel.nextEpisode.collectAsStateWithLifecycle()
    val dubTracks by viewModel.dubTracks.collectAsStateWithLifecycle()
    val externalSubtitles by viewModel.externalSubtitles.collectAsStateWithLifecycle()
    val watchlistEntry by viewModel.watchlistEntry.collectAsStateWithLifecycle()
    val preResolveStatus by viewModel.preResolveQueueStatus.collectAsStateWithLifecycle()

    val currentDownload by viewModel.currentDownload.collectAsStateWithLifecycle()
    val availableDownloadQualities by viewModel.availableDownloadQualities.collectAsStateWithLifecycle()
    val availableDownloadLanguages by viewModel.availableDownloadLanguages.collectAsStateWithLifecycle()
    val animeDownloads by viewModel.animeDownloads.collectAsStateWithLifecycle()
    val liveProgressMap by viewModel.liveProgressMap.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()

    val authManager = remember { com.example.data.firebase.AuthManager.getInstance(context) }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val isTv = com.example.core.device.LocalIsTvDevice.current

    var isFullscreen by remember(isTv) { mutableStateOf(isTv) }
    val playerSurfaceFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    var areControlsVisible by remember { mutableStateOf(true) }
    var isControlsLocked by remember { mutableStateOf(false) }

    var activeDrawerTab by remember { mutableStateOf(PlayerDrawerTab.NONE) }
    var showPortraitTrackSheet by remember { mutableStateOf(false) }
    var portraitTrackTab by remember { mutableIntStateOf(0) } // 0: Quality/Source, 1: Audio/Sub, 2: Speed, 3: Sleep

    var showMoreDetailsSheet by remember { mutableStateOf(false) }
    var showTechInfoDialog by remember { mutableStateOf(false) }
    var showAccountAuthDialog by remember { mutableStateOf(false) }
    var showDownloadManagementSheet by remember { mutableStateOf(false) }
    var downloadSheetInitialTab by remember { mutableIntStateOf(0) }
    val canUsePremiumFeatures = entitlement.canUsePremiumBenefits()
    val isGuestViewer = authManager.currentUser == null
    var lockedFeatureInfo by remember { mutableStateOf<com.example.ui.components.FeatureLockInfo?>(null) }
    var lockedFeatureOnUnlock by remember { mutableStateOf<(() -> Unit)?>(null) }

    // Episode Grid vs List mode (MovieBox defaults to 5-col square Grid)
    var isEpisodeGridView by remember { mutableStateOf(true) }
    var activeBottomTab by remember { mutableIntStateOf(0) } // 0: For You | 1: Details

    // Gestures state
    var userIsSeeking by remember { mutableStateOf(false) }
    var seekSliderPos by remember { mutableFloatStateOf(0f) }

    var swipeSeekTargetMs by remember { mutableLongStateOf(0L) }
    var swipeSeekDeltaMs by remember { mutableLongStateOf(0L) }
    var isSwipeSeeking by remember { mutableStateOf(false) }

    var isSpeedBoostActive by remember { mutableStateOf(false) }
    var preBoostSpeed by remember { mutableFloatStateOf(1.0f) }

    var brightnessLevel by remember { mutableStateOf<Float?>(null) }
    var showBrightnessHud by remember { mutableStateOf(false) }
    var brightnessHudRevision by remember { mutableIntStateOf(0) }

    var volumeLevel by remember { mutableStateOf<Int?>(null) }
    val maxVolume = remember { (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1) }
    var showVolumeHud by remember { mutableStateOf(false) }
    var volumeHudRevision by remember { mutableIntStateOf(0) }

    var doubleTapFeedbackText by remember { mutableStateOf<String?>(null) }
    var doubleTapIsForward by remember { mutableStateOf(true) }
    var doubleTapRevision by remember { mutableIntStateOf(0) }

    // Sleep timer state
    var sleepTimerOption by remember { mutableStateOf(SleepTimerOption.OFF) }
    var sleepRemainingSec by remember { mutableStateOf<Int?>(null) }

    // Auto-next episode state
    var autoPlayCountdown by remember { mutableIntStateOf(-1) }

    // Notify host activity for PiP eligibility + monotonic active watch-time tracking
    val watchTracker = remember(context) { com.example.data.membership.WatchTimeTracker.getInstance(context) }
    LaunchedEffect(isPlaying) {
        onPlayerStateChanged(true, isPlaying)
        watchTracker.onPlayingChanged(isPlaying)
        while (isPlaying) {
            delay(15_000L)
            watchTracker.tickOrFlush(isCurrentlyPlaying = true, forceSync = false)
        }
    }

    // Immersive sticky fullscreen + screen orientation control
    LaunchedEffect(isFullscreen, isInPipMode) {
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
        val isTv = com.example.core.device.DeviceTypeClassifier.isTv(context)
        activity?.requestedOrientation = if (isTv || isFullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    DisposableEffect(Unit) {
        val isTv = com.example.core.device.DeviceTypeClassifier.isTv(context)
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            watchTracker.tickOrFlush(isCurrentlyPlaying = false, forceSync = true)
            viewModel.playerManager.stopActivePlaybackForSwitch()
            onPlayerStateChanged(false, false)
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null) {
                WindowInsetsControllerCompat(window, view).show(WindowInsetsCompat.Type.systemBars())
                val lp = window.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
            activity?.requestedOrientation = if (isTv) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    // Auto-hide controls after 3.8s while playing
    LaunchedEffect(areControlsVisible, isPlaying, userIsSeeking, isFullscreen, activeDrawerTab) {
        if (areControlsVisible && isPlaying && !userIsSeeking && activeDrawerTab == PlayerDrawerTab.NONE) {
            delay(3800L)
            areControlsVisible = false
        }
    }

    LaunchedEffect(areControlsVisible, activeDrawerTab, isTv) {
        if (!isTv) return@LaunchedEffect
        if (activeDrawerTab == PlayerDrawerTab.NONE) {
            if (areControlsVisible) {
                delay(60L)
                runCatching { playPauseFocusRequester.requestFocus() }
            } else {
                runCatching { playerSurfaceFocusRequester.requestFocus() }
            }
        }
    }

    LaunchedEffect(brightnessHudRevision) {
        if (brightnessHudRevision > 0) {
            delay(1300L)
            showBrightnessHud = false
        }
    }

    LaunchedEffect(volumeHudRevision) {
        if (volumeHudRevision > 0) {
            delay(1300L)
            showVolumeHud = false
        }
    }

    LaunchedEffect(doubleTapRevision) {
        if (doubleTapRevision > 0) {
            delay(750L)
            doubleTapFeedbackText = null
        }
    }

    // Sleep timer countdown
    LaunchedEffect(sleepTimerOption) {
        val mins = sleepTimerOption.minutes
        if (mins == null || mins <= 0) {
            sleepRemainingSec = null
            return@LaunchedEffect
        }
        var secs = mins * 60
        sleepRemainingSec = secs
        while (secs > 0) {
            delay(1000L)
            secs -= 1
            sleepRemainingSec = secs
        }
        if (viewModel.playerManager.isPlaying.value) {
            viewModel.playerManager.togglePlayPause()
        }
        sleepTimerOption = SleepTimerOption.OFF
        sleepRemainingSec = null
        Toast.makeText(context, "Sleep timer paused playback", Toast.LENGTH_SHORT).show()
    }

    // Playback end handling (Sleep Timer End-of-Episode OR Auto Next Episode countdown)
    LaunchedEffect(isPlaybackEnded, nextEpisode?.id) {
        if (isPlaybackEnded) {
            if (sleepTimerOption == SleepTimerOption.END_OF_EPISODE) {
                sleepTimerOption = SleepTimerOption.OFF
                sleepRemainingSec = null
                autoPlayCountdown = -1
                Toast.makeText(context, "Sleep timer stopped playback after episode", Toast.LENGTH_SHORT).show()
            } else if (nextEpisode != null && !isMovie) {
                for (sec in 5 downTo 1) {
                    autoPlayCountdown = sec
                    delay(1000L)
                }
                autoPlayCountdown = -1
                viewModel.playNextEpisode()
            }
        } else {
            autoPlayCountdown = -1
        }
    }

    // Back handling: close drawer -> hide TV controls (or exit mobile fullscreen) -> navigate back
    BackHandler {
        when {
            activeDrawerTab != PlayerDrawerTab.NONE -> activeDrawerTab = PlayerDrawerTab.NONE
            isTv && areControlsVisible -> areControlsVisible = false
            !isTv && isFullscreen -> isFullscreen = false
            else -> onBackClick()
        }
    }

    val effectiveDuration = duration.coerceAtLeast(0L)
    val effectivePosition = if (userIsSeeking) {
        (seekSliderPos * effectiveDuration).toLong()
    } else {
        currentPosition.coerceAtLeast(0L)
    }

    val applyBrightnessDelta: (Float) -> Unit = { deltaY ->
        if (window != null) {
            val current = brightnessLevel ?: run {
                val winBr = window.attributes.screenBrightness
                if (winBr >= 0f) winBr else {
                    try {
                        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
                    } catch (_: Exception) {
                        0.5f
                    }
                }
            }
            val next = (current + deltaY / 500f).coerceIn(0.02f, 1.0f)
            brightnessLevel = next
            val lp = window.attributes
            lp.screenBrightness = next
            window.attributes = lp
            showBrightnessHud = true
            brightnessHudRevision++
        }
    }

    val volumeDragAccumulator = remember { floatArrayOf(0f) }
    val applyVolumeDelta: (Float) -> Unit = { deltaY ->
        if (audioManager != null) {
            val current = volumeLevel ?: audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val pixelsPerStep = (260f / maxVolume.coerceAtLeast(1)).coerceIn(14f, 36f)
            volumeDragAccumulator[0] += deltaY
            val step = (volumeDragAccumulator[0] / pixelsPerStep).toInt()
            if (step != 0) {
                volumeDragAccumulator[0] -= step * pixelsPerStep
                val next = (current + step).coerceIn(0, maxVolume)
                if (next != current) {
                    volumeLevel = next
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                    volumeHudRevision++
                }
            }
            if (!showVolumeHud) {
                showVolumeHud = true
                volumeHudRevision++
            }
        }
    }

    val resizeLabel = when (resizeMode) {
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
        AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Fill"
        else -> "Fit"
    }

    val activeTitle = anime?.preferredTitle ?: currentEpisode?.title ?: "Now Playing"
    val episodeBadge = if (!isMovie && currentEpisode != null) {
        "S${currentEpisode?.seasonNumber ?: selectedSeason} E${currentEpisode?.episodeNumber ?: 1}"
    } else null

    val onShareClick = {
        val shareText = buildString {
            append(activeTitle)
            anime?.year?.let { append(" ($it)") }
            anime?.synopsis?.takeIf { it.isNotBlank() }?.let {
                append("\n\n").append(it.take(180))
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, activeTitle)
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        context.startActivity(Intent.createChooser(intent, "Share title"))
    }

    val tvKeyModifier = if (isTv) {
        Modifier
            .focusRequester(playerSurfaceFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
            if (keyEvent.nativeKeyEvent.action != android.view.KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
            when (keyEvent.nativeKeyEvent.keyCode) {
                android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                android.view.KeyEvent.KEYCODE_ENTER -> {
                    if (!areControlsVisible) {
                        areControlsVisible = true
                        true
                    } else {
                        false
                    }
                }
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY,
                android.view.KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    viewModel.playerManager.togglePlayPause()
                    areControlsVisible = true
                    true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    viewModel.playerManager.seekBy(10_000L)
                    areControlsVisible = true
                    true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    viewModel.playerManager.seekBy(-10_000L)
                    areControlsVisible = true
                    true
                }
                android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (!areControlsVisible) {
                        viewModel.playerManager.seekBy(-10_000L)
                        areControlsVisible = true
                        true
                    } else {
                        false
                    }
                }
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (!areControlsVisible) {
                        viewModel.playerManager.seekBy(10_000L)
                        areControlsVisible = true
                        true
                    } else {
                        false
                    }
                }
                android.view.KeyEvent.KEYCODE_DPAD_UP,
                android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (!areControlsVisible) {
                        areControlsVisible = true
                        true
                    } else {
                        false
                    }
                }
                android.view.KeyEvent.KEYCODE_BACK -> {
                    when {
                        activeDrawerTab != PlayerDrawerTab.NONE -> {
                            activeDrawerTab = PlayerDrawerTab.NONE
                            true
                        }
                        areControlsVisible -> {
                            areControlsVisible = false
                            true
                        }
                        else -> false
                    }
                }
                else -> false
            }
        }
    } else {
        Modifier
    }

    // Video frame composable shared between Portrait (16:9 top) and Landscape (full viewport)
    val videoBoxModifier = (if (isFullscreen || isInPipMode) {
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    } else {
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(Color.Black)
    }).then(tvKeyModifier)

    val videoSurfaceAndHud: @Composable () -> Unit = {
        Box(modifier = videoBoxModifier) {
            if (libVlcActive) {
                AndroidView(
                    factory = { ctx ->
                        VLCVideoLayout(ctx).also { layout ->
                            viewModel.playerManager.attachLibVlcVideoLayout(layout)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { _ ->
                        viewModel.playerManager.detachLibVlcVideoLayout()
                    }
                )
            } else {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            useController = false
                            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                            this.resizeMode = resizeMode
                            subtitleView?.apply {
                                setApplyEmbeddedStyles(false)
                                setApplyEmbeddedFontSizes(false)
                                setStyle(
                                    CaptionStyleCompat(
                                        AndroidColor.WHITE,
                                        AndroidColor.argb(145, 16, 17, 20),
                                        AndroidColor.TRANSPARENT,
                                        CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                                        AndroidColor.BLACK,
                                        null
                                    )
                                )
                                setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subtitleFontScale)
                            }
                            player = playerInstance
                        }
                    },
                    update = { pv ->
                        if (pv.player !== playerInstance) {
                            pv.player = playerInstance
                        }
                        pv.resizeMode = resizeMode
                        pv.subtitleView?.setFractionalTextSize(
                            SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subtitleFontScale
                        )
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Full MovieBox Gesture Layer
            if (!isInPipMode) {
                PlayerGestureLayer(
                    modifier = Modifier.fillMaxSize(),
                    isLocked = isControlsLocked,
                    durationMs = effectiveDuration,
                    currentPositionMs = effectivePosition,
                    onSingleTap = {
                        if (activeDrawerTab != PlayerDrawerTab.NONE) {
                            activeDrawerTab = PlayerDrawerTab.NONE
                        } else {
                            areControlsVisible = !areControlsVisible
                        }
                    },
                    onDoubleTapLeft = {
                        viewModel.playerManager.seekBy(-10_000L)
                        doubleTapFeedbackText = "-10s"
                        doubleTapIsForward = false
                        doubleTapRevision++
                    },
                    onDoubleTapRight = {
                        viewModel.playerManager.seekBy(10_000L)
                        doubleTapFeedbackText = "+10s"
                        doubleTapIsForward = true
                        doubleTapRevision++
                    },
                    onLongPressStart = {
                        if (!isSpeedBoostActive) {
                            preBoostSpeed = playbackSpeed
                            isSpeedBoostActive = true
                            viewModel.playerManager.setSpeed(2.0f)
                        }
                    },
                    onLongPressEnd = {
                        if (isSpeedBoostActive) {
                            isSpeedBoostActive = false
                            viewModel.playerManager.setSpeed(preBoostSpeed)
                        }
                    },
                    onHorizontalSeekStart = {
                        isSwipeSeeking = true
                        swipeSeekTargetMs = effectivePosition
                        swipeSeekDeltaMs = 0L
                    },
                    onHorizontalSeekUpdate = { targetMs, deltaMs ->
                        swipeSeekTargetMs = targetMs
                        swipeSeekDeltaMs = deltaMs
                    },
                    onHorizontalSeekEnd = { finalMs ->
                        if (isSwipeSeeking) {
                            isSwipeSeeking = false
                            viewModel.playerManager.seekTo(finalMs)
                        }
                    },
                    onBrightnessChange = applyBrightnessDelta,
                    onVolumeChange = applyVolumeDelta
                )
            }

            // Loading / Buffering Overlay (preserves all PlayerLoadingUiRobolectricTest assertions)
            LoadingAndBufferingOverlay(
                isResolving = isResolving,
                isBuffering = isBuffering,
                isInPipMode = isInPipMode,
                modifier = Modifier.align(Alignment.Center)
            )

            // Error Overlay (preserves all PlayerLoadingUiRobolectricTest assertions)
            ErrorOverlay(
                resolutionError = resolutionError,
                playerError = playerError,
                isResolving = isResolving,
                isInPipMode = isInPipMode,
                availableSources = availableSources,
                activeSource = activeSource,
                onRetry = { viewModel.retryInitialOrPlayback() },
                onSwitchSource = { sourceId -> viewModel.switchSource(sourceId) },
                modifier = Modifier.align(Alignment.Center)
            )

            // Speed 2x boost top pill
            AnimatedVisibility(
                visible = isSpeedBoostActive && !isInPipMode,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.brandBright.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FastForward,
                            contentDescription = null,
                            tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "2.0x Speed",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Horizontal Swipe Seek Preview Pill
            if (isSwipeSeeking && !isInPipMode && effectiveDuration > 0L) {
                val deltaSec = swipeSeekDeltaMs / 1000L
                val sign = if (deltaSec >= 0) "+" else ""
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Black.copy(alpha = 0.82f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Column(
                        modifier = Modifier
                            .width(190.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "${formatMillis(swipeSeekTargetMs)} / ${formatMillis(effectiveDuration)}",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "$sign${deltaSec}s",
                            color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = {
                                (swipeSeekTargetMs.toFloat() / effectiveDuration.toFloat()).coerceIn(0f, 1f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                            trackColor = Color.White.copy(alpha = 0.25f)
                        )
                    }
                }
            }

            // Double Tap ±10s HUD
            doubleTapFeedbackText?.let { msg ->
                SeekFeedbackHUD(
                    text = msg,
                    isForward = doubleTapIsForward,
                    modifier = Modifier
                        .align(if (doubleTapIsForward) Alignment.CenterEnd else Alignment.CenterStart)
                        .padding(horizontal = 36.dp)
                )
            }

            // Brightness & Volume Pill HUDs (MovieBox top-center style)
            if (showBrightnessHud && brightnessLevel != null && !isInPipMode) {
                BrightnessHudIndicator(
                    percentage = ((brightnessLevel ?: 0.5f) * 100).toInt().coerceIn(1, 100),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 18.dp)
                )
            }
            if (showVolumeHud && volumeLevel != null && !isInPipMode) {
                VolumeHudIndicator(
                    percentage = (((volumeLevel ?: 0).toFloat() / maxVolume.toFloat()) * 100f).toInt().coerceIn(0, 100),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 18.dp)
                )
            }

            // Auto-next episode countdown banner
            if (autoPlayCountdown > 0 && nextEpisode != null && !isInPipMode) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceDark.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.brand.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .testTag("manual_next_episode_card")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column {
                            Text(
                                text = "Next Episode in ${autoPlayCountdown}s",
                                color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Ep ${nextEpisode?.episodeNumber ?: ""}",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = com.example.ui.theme.LocalAppThemePalette.current.brand,
                            modifier = Modifier
                                .clickable {
                                    autoPlayCountdown = -1
                                    viewModel.playNextEpisode()
                                }
                                .testTag("playback_ended_play_next_button")
                        ) {
                            Text(
                                text = "Play Now",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // MovieBox Portrait / Landscape Controls Overlay
            if (!isInPipMode && resolutionError == null && playerError == null) {
                MovieBoxPlayerControlsOverlay(
                    visible = areControlsVisible,
                    isFullscreen = isFullscreen,
                    isLocked = isControlsLocked,
                    isPlaying = isPlaying,
                    isLoading = isResolving || isBuffering,
                    isSeeking = userIsSeeking,
                    isMovie = isMovie,
                    title = activeTitle,
                    episodeBadge = episodeBadge,
                    currentPosition = effectivePosition,
                    duration = effectiveDuration,
                    playbackSpeed = playbackSpeed,
                    resizeLabel = resizeLabel,
                    qualityLabel = activeSource?.quality ?: qualities.firstOrNull { it.isSelected }?.label ?: "Auto",
                    hasNextEpisode = nextEpisode != null && !isMovie,
                    sleepRemainingSec = sleepRemainingSec,
                    playPauseFocusRequester = playPauseFocusRequester,
                    onBackClick = {
                        if (!isTv && isFullscreen) isFullscreen = false else onBackClick()
                    },
                    onToggleLock = {
                        isControlsLocked = !isControlsLocked
                        areControlsVisible = true
                    },
                    onTogglePlayPause = { viewModel.playerManager.togglePlayPause() },
                    onSeekBackward = { viewModel.playerManager.seekBy(-10_000L) },
                    onSeekForward = { viewModel.playerManager.seekBy(10_000L) },
                    onSkipIntro = { viewModel.playerManager.seekBy(85_000L) },
                    onSeekFractionStart = { frac ->
                        userIsSeeking = true
                        seekSliderPos = frac
                    },
                    onSeekFractionChange = { frac ->
                        seekSliderPos = frac
                    },
                    onSeekFractionEnd = {
                        userIsSeeking = false
                        viewModel.playerManager.seekTo((seekSliderPos * effectiveDuration).toLong())
                    },
                    onNextEpisode = { viewModel.playNextEpisode() },
                    onCycleScale = {
                        val modeName = viewModel.playerManager.cycleResizeMode()
                        Toast.makeText(context, "Aspect: $modeName", Toast.LENGTH_SHORT).show()
                    },
                    onToggleFullscreen = { isFullscreen = !isFullscreen },
                    onEnterPip = onEnterPip,
                    onOpenTechInfo = { showTechInfoDialog = true },
                    onOpenDownloads = {
                        downloadSheetInitialTab = 0
                        showDownloadManagementSheet = true
                    },
                    onOpenSourcesOrQuality = {
                        if (isFullscreen) {
                            activeDrawerTab = PlayerDrawerTab.SOURCES
                        } else {
                            portraitTrackTab = 0
                            showPortraitTrackSheet = true
                        }
                    },
                    onOpenAudioSubs = {
                        if (isFullscreen) {
                            activeDrawerTab = PlayerDrawerTab.AUDIO_SUBS
                        } else {
                            portraitTrackTab = 1
                            showPortraitTrackSheet = true
                        }
                    },
                    onOpenSpeed = {
                        if (isFullscreen) {
                            activeDrawerTab = PlayerDrawerTab.SPEED
                        } else {
                            portraitTrackTab = 2
                            showPortraitTrackSheet = true
                        }
                    },
                    onOpenEpisodesDrawer = {
                        activeDrawerTab = PlayerDrawerTab.EPISODES
                    },
                    onOpenSleepTimer = {
                        if (isFullscreen) {
                            activeDrawerTab = PlayerDrawerTab.SLEEP_TIMER
                        } else {
                            portraitTrackTab = 3
                            showPortraitTrackSheet = true
                        }
                    }
                )
            }

            // Landscape Slide-in Right Side Drawer (#E61C1E21)
            AnimatedVisibility(
                visible = isFullscreen && activeDrawerTab != PlayerDrawerTab.NONE && !isInPipMode,
                enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                LandscapeSideDrawerPanel(
                    activeTab = activeDrawerTab,
                    isMovie = isMovie,
                    availableSources = availableSources,
                    activeSource = activeSource,
                    audioTracks = audioTracks,
                    subTracks = subTracks,
                    externalSubtitles = externalSubtitles,
                    qualities = qualities,
                    playbackSpeed = playbackSpeed,
                    subtitleFontScale = subtitleFontScale,
                    seasons = seasons.map { it.seasonNumber },
                    selectedSeason = selectedSeason,
                    seasonEpisodes = seasonEpisodes,
                    currentEpisode = currentEpisode,
                    sleepTimerOption = sleepTimerOption,
                    onTabSelect = { activeDrawerTab = it },
                    onSwitchSource = { viewModel.switchSource(it); activeDrawerTab = PlayerDrawerTab.NONE },
                    onSelectAudioTrack = { viewModel.selectAudioTrack(it); activeDrawerTab = PlayerDrawerTab.NONE },
                    onSelectSubTrack = { viewModel.playerManager.selectTrack(it); activeDrawerTab = PlayerDrawerTab.NONE },
                    onSelectSubtitleUrl = { name, url, lang -> viewModel.attachAndSelectSubtitle(name, url, lang) },
                    onSelectQualityTrack = { q ->
                        val isHdLocked = !canUsePremiumFeatures && (q.label.contains("720") || q.label.contains("1080") || q.label.contains("1440") || q.label.contains("4K"))
                        if (isHdLocked) {
                            activeDrawerTab = PlayerDrawerTab.NONE
                            lockedFeatureInfo = com.example.ui.components.FeatureLockInfo(
                                title = "HD Quality Locked (${q.label})",
                                requirementBadge = "Requires: Premium / NP-VIP",
                                message = if (isGuestViewer) {
                                    "720p & 1080p HD streaming is exclusive to Premium & NP-VIP members. Sign in and upgrade to unlock Full HD!"
                                } else {
                                    "720p & 1080p HD streaming is exclusive to Premium & NP-VIP members. Upgrade in Profile → Premium Center!"
                                },
                                primaryActionLabel = if (isGuestViewer) "Sign In / Register" else "OK",
                                isGoldAccent = true
                            )
                            lockedFeatureOnUnlock = if (isGuestViewer) ({ showAccountAuthDialog = true }) else null
                        } else {
                            viewModel.playerManager.selectTrack(q)
                            activeDrawerTab = PlayerDrawerTab.NONE
                        }
                    },
                    onSetSpeed = { viewModel.playerManager.setSpeed(it); activeDrawerTab = PlayerDrawerTab.NONE },
                    onSetSubtitleFontScale = { viewModel.playerManager.setSubtitleFontScale(it) },
                    onSelectSeason = { viewModel.selectSeason(it) },
                    onSelectEpisode = { ep ->
                        viewModel.startPlaybackForEpisode(ep)
                        activeDrawerTab = PlayerDrawerTab.NONE
                    },
                    onSelectSleepTimer = { opt ->
                        sleepTimerOption = opt
                        activeDrawerTab = PlayerDrawerTab.NONE
                    },
                    onDismiss = { activeDrawerTab = PlayerDrawerTab.NONE },
                    audioDelayMs = audioDelayMs,
                    onSetAudioDelayMs = { viewModel.playerManager.setAudioDelayMs(it) },
                    onResetAudioDelay = { viewModel.playerManager.resetAudioDelay() },
                    titleId = anime?.id.orEmpty(),
                    titleName = anime?.preferredTitle.orEmpty()
                )
            }
        }
    }

    if (isFullscreen || isInPipMode) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("player_screen_fullscreen")
        ) {
            videoSurfaceAndHud()
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SpaceDark)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("player_screen_portrait")
        ) {
            // Sticky 16:9 Top Video Surface
            videoSurfaceAndHud()

            // Unified Scrollable MovieBox Detail + Episodes + For You Below Player
            if (anime == null) {
                MovieBoxDetailSkeleton(modifier = Modifier.weight(1f))
            } else {
                val info = anime!!
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 28.dp)
                ) {
                    // 1. Compact Title + Very Tiny "Details >" Pill (no extra info below player)
                    item(key = "title_info_block") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = info.preferredTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                onClick = { showMoreDetailsSheet = true },
                                shape = RoundedCornerShape(4.dp),
                                color = SurfaceDark,
                                border = BorderStroke(0.5.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
                                modifier = Modifier.testTag("player_tiny_details_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Details",
                                        color = TextSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = "Details",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 2. MovieBox Single-Row Action Bar (Download | My List | Favorite | Sources | Share)
                    item(key = "moviebox_action_bar") {
                        val inList = watchlistEntry != null
                        val isFav = watchlistEntry?.isFavorite == true
                        val isDownloaded = currentDownload?.downloadStatus == "COMPLETED"
                        val isDownloading = currentDownload?.downloadStatus == "DOWNLOADING"

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            WatchActionButton(
                                icon = when {
                                    isDownloaded -> Icons.Default.DownloadDone
                                    else -> Icons.Default.Download
                                },
                                label = when {
                                    isDownloaded -> "Saved"
                                    isDownloading -> "${currentDownload?.progressPercent ?: 0}%"
                                    else -> "Download"
                                },
                                isActive = isDownloaded || isDownloading,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("compact_download_button"),
                                onClick = {
                                    if (!canUsePremiumFeatures) {
                                        lockedFeatureInfo = com.example.ui.components.FeatureLockInfo(
                                            title = "Downloads Locked",
                                            requirementBadge = "Requires: Premium / NP-VIP",
                                            message = if (isGuestViewer) {
                                                "Guest accounts cannot download offline. Sign in and upgrade to Premium or NP-VIP to unlock downloads!"
                                            } else {
                                                "Offline downloads (720p/1080p) are exclusive to Premium & NP-VIP members. Upgrade in Profile → Premium Center or redeem a code!"
                                            },
                                            primaryActionLabel = if (isGuestViewer) "Sign In / Register" else "OK",
                                            isGoldAccent = true
                                        )
                                        lockedFeatureOnUnlock = if (isGuestViewer) ({ showAccountAuthDialog = true }) else null
                                    } else {
                                        downloadSheetInitialTab = 0
                                        showDownloadManagementSheet = true
                                    }
                                }
                            )

                            WatchActionButton(
                                icon = if (inList) Icons.AutoMirrored.Filled.PlaylistAddCheck else Icons.AutoMirrored.Filled.PlaylistAdd,
                                label = if (inList) "In List" else "My List",
                                isActive = inList,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    viewModel.toggleWatchlist()
                                    Toast.makeText(
                                        context,
                                        if (inList) "Removed from My List" else "Added to My List",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )

                            WatchActionButton(
                                icon = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                label = if (isFav) "Liked" else "Like",
                                isActive = isFav,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.toggleFavorite() }
                            )

                            WatchActionButton(
                                icon = Icons.Default.HighQuality,
                                label = activeSource?.quality ?: "Sources",
                                isActive = false,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    portraitTrackTab = 0
                                    showPortraitTrackSheet = true
                                }
                            )

                            WatchActionButton(
                                icon = Icons.Default.Share,
                                label = "Share",
                                isActive = false,
                                modifier = Modifier.weight(1f),
                                onClick = onShareClick
                            )
                        }
                    }

                    // Active download / batch download strip for series
                    item(key = "download_compact_row") {
                        if (currentDownload != null || (!isMovie && seasonEpisodes.size > 1)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                val activeCount = animeDownloads.count {
                                    it.downloadStatus == "DOWNLOADING" ||
                                        it.downloadStatus == "PENDING_RESOLUTION" ||
                                        it.downloadStatus == "WAITING_FOR_SOURCE"
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(SurfaceDark)
                                        .border(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = when {
                                                currentDownload?.downloadStatus == "COMPLETED" ->
                                                    "Offline Copy Ready (${currentDownload?.quality ?: "HD"})"
                                                currentDownload?.downloadStatus == "DOWNLOADING" ->
                                                    "Downloading Ep ${currentDownload?.episodeNumber} (${currentDownload?.progressPercent ?: 0}%)"
                                                else -> "Save Season Episodes Offline"
                                            },
                                            color = TextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (activeCount > 0) {
                                            Text(
                                                text = "$activeCount active in queue",
                                                color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                    if (!isMovie && seasonEpisodes.size > 1) {
                                        Surface(
                                            onClick = {
                                                downloadSheetInitialTab = 1
                                                showDownloadManagementSheet = true
                                            },
                                            shape = RoundedCornerShape(6.dp),
                                            color = com.example.ui.theme.LocalAppThemePalette.current.brandDarkBg,
                                            border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.brand.copy(alpha = 0.55f)),
                                            modifier = Modifier.testTag("compact_batch_download_button")
                                        ) {
                                            Text(
                                                text = "Batch (${seasonEpisodes.size})",
                                                color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. MovieBox Season + Language Dropdown + Episode Grid / List Section
                    if (!isMovie && (seasons.isNotEmpty() || seasonEpisodes.isNotEmpty())) {
                        item(key = "episodes_header_bar") {
                            EpisodeSectionHeaderBar(
                                seasons = seasons.map { it.seasonNumber }.ifEmpty { listOf(selectedSeason) },
                                selectedSeason = selectedSeason,
                                dubTracks = dubTracks,
                                audioTracks = audioTracks,
                                isGridView = isEpisodeGridView,
                                onSelectSeason = { viewModel.selectSeason(it) },
                                onSelectDub = { dub -> onNavigateToDetail(dub.subjectId) },
                                onOpenAudioDrawer = {
                                    portraitTrackTab = 1
                                    showPortraitTrackSheet = true
                                },
                                onToggleViewMode = { isEpisodeGridView = !isEpisodeGridView }
                            )
                        }

                        if (isEpisodeGridView) {
                            // MovieBox-style single horizontal scrollable episode strip: 1 > 2 > 3 > 4 > 5 > 6 ...
                            item(key = "episodes_horizontal_strip_${selectedSeason}") {
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(seasonEpisodes, key = { "strip_${it.id}" }) { ep ->
                                        val isCurrent = ep.id == currentEpisode?.id
                                        val epDownload = animeDownloads.firstOrNull { it.id == ep.id }
                                        val qStatus = preResolveStatus[ep.id]
                                        MovieBoxEpisodeSquareCell(
                                            episode = ep,
                                            isCurrent = isCurrent,
                                            isDownloaded = epDownload?.downloadStatus == "COMPLETED",
                                            isReady = qStatus == PreResolveQueueManager.ResolutionStatus.VERIFIED_PLAYABLE,
                                            modifier = Modifier.width(46.dp),
                                            onClick = { viewModel.startPlaybackForEpisode(ep) }
                                        )
                                    }
                                }
                            }
                        } else {
                            items(seasonEpisodes, key = { "list_${it.id}" }) { ep ->
                                val isCurrent = ep.id == currentEpisode?.id
                                val epDownload = animeDownloads.firstOrNull { it.id == ep.id }
                                MovieBoxEpisodeListRow(
                                    episode = ep,
                                    isCurrent = isCurrent,
                                    isDownloaded = epDownload?.downloadStatus == "COMPLETED",
                                    onClick = { viewModel.startPlaybackForEpisode(ep) }
                                )
                            }
                        }
                    } else if (dubTracks.isNotEmpty()) {
                        // Even for movies, show Language/Dub switcher when alternate dub versions exist!
                        item(key = "movie_dub_bar") {
                            DubTrackStrip(
                                dubTracks = dubTracks,
                                onSelectDub = { dub -> onNavigateToDetail(dub.subjectId) }
                            )
                        }
                    }

                    item(key = "player_optional_banner") {
                        com.example.ads.AdPlacementSlot(com.example.ads.AdPlacementRegistry.VIDEO_PLAYER)
                    }

                    // 4. MovieBox Underline Tab Bar ("For You" | "Details" | "Comments")
                    item(key = "bottom_tabs_bar") {
                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = MovieBoxDivider)
                        MovieBoxUnderlineTabBar(
                            tabs = listOf("For You", "Details", "Comments"),
                            selectedIndex = activeBottomTab,
                            onTabSelected = { activeBottomTab = it },
                            scrollable = false
                        )
                    }

                    if (activeBottomTab == 0) {
                        if (relatedTitles.isEmpty()) {
                            item(key = "for_you_empty") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 28.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Loading recommendations...",
                                        color = TextMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        } else {
                            val rows = relatedTitles.chunked(3)
                            items(rows, key = { row -> "rec_${row.first().id}" }) { row ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    row.forEach { item ->
                                        AnimeCard(
                                            anime = item,
                                            modifier = Modifier.weight(1f),
                                            onClick = { onNavigateToDetail(item.id) }
                                        )
                                    }
                                    repeat(3 - row.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    } else if (activeBottomTab == 1) {
                        item(key = "details_tab_content") {
                            MovieBoxDetailsTabContent(
                                anime = info,
                                currentEpisode = currentEpisode,
                                activeSource = activeSource,
                                onOpenTechInfo = { showTechInfoDialog = true }
                            )
                        }
                    } else {
                    item(key = "comments_tab_content") {
                        com.example.ads.AdPlacementSlot(com.example.ads.AdPlacementRegistry.COMMENTS)
                        val rawMediaKey = info?.id ?: currentEpisode?.id ?: "unknown"
                        val mediaKey = com.example.data.comments.CommentsRepository.canonicalMediaKey(rawMediaKey)
                        val mediaTitle = info?.preferredTitle ?: "Prophecy Verse"
                        MovieBoxCommentsSection(
                            mediaKey = mediaKey,
                            mediaTitle = mediaTitle,
                            entitlement = entitlement
                        )
                    }
                    }
                }
            }
        }
    }

    // Portrait Track / Audio / Sub / Speed / Sleep Bottom Sheet
    if (showPortraitTrackSheet && !isFullscreen) {
        PortraitPlayerSettingsSheet(
            activeTab = portraitTrackTab,
            availableSources = availableSources,
            activeSource = activeSource,
            audioTracks = audioTracks,
            subTracks = subTracks,
            externalSubtitles = externalSubtitles,
            qualities = qualities,
            playbackSpeed = playbackSpeed,
            subtitleFontScale = subtitleFontScale,
            sleepTimerOption = sleepTimerOption,
            onTabChange = { portraitTrackTab = it },
            onSwitchSource = { viewModel.switchSource(it); showPortraitTrackSheet = false },
            onSelectAudioTrack = { viewModel.selectAudioTrack(it); showPortraitTrackSheet = false },
            onSelectSubTrack = { viewModel.playerManager.selectTrack(it); showPortraitTrackSheet = false },
            onSelectSubtitleUrl = { name, url, lang -> viewModel.attachAndSelectSubtitle(name, url, lang) },
            onSelectQualityTrack = { q ->
                val isHdLocked = !canUsePremiumFeatures && (q.label.contains("720") || q.label.contains("1080") || q.label.contains("1440") || q.label.contains("4K"))
                if (isHdLocked) {
                    showPortraitTrackSheet = false
                    lockedFeatureInfo = com.example.ui.components.FeatureLockInfo(
                        title = "HD Quality Locked (${q.label})",
                        requirementBadge = "Requires: Premium / NP-VIP",
                        message = if (isGuestViewer) {
                            "720p & 1080p HD streaming is exclusive to Premium & NP-VIP members. Sign in and upgrade to unlock Full HD!"
                        } else {
                            "720p & 1080p HD streaming is exclusive to Premium & NP-VIP members. Upgrade in Profile → Premium Center!"
                        },
                        primaryActionLabel = if (isGuestViewer) "Sign In / Register" else "OK",
                        isGoldAccent = true
                    )
                    lockedFeatureOnUnlock = if (isGuestViewer) ({ showAccountAuthDialog = true }) else null
                } else {
                    viewModel.playerManager.selectTrack(q)
                    showPortraitTrackSheet = false
                }
            },
            onSetSpeed = { viewModel.playerManager.setSpeed(it); showPortraitTrackSheet = false },
            onSetSubtitleFontScale = { viewModel.playerManager.setSubtitleFontScale(it) },
            onSelectSleepTimer = { opt ->
                sleepTimerOption = opt
                showPortraitTrackSheet = false
            },
            onDismiss = { showPortraitTrackSheet = false },
            audioDelayMs = audioDelayMs,
            onSetAudioDelayMs = { viewModel.playerManager.setAudioDelayMs(it) },
            onResetAudioDelay = { viewModel.playerManager.resetAudioDelay() },
            titleId = anime?.id.orEmpty(),
            titleName = anime?.preferredTitle.orEmpty()
        )
    }

    // More Details Sheet (replaces removed DetailScreen for full info)
    if (showMoreDetailsSheet && anime != null) {
        MoreDetailsModalSheet(
            anime = anime!!,
            onShareClick = onShareClick,
            onDismiss = { showMoreDetailsSheet = false }
        )
    }

    // Technical HUD Dialog
    if (showTechInfoDialog) {
        TechInfoDialog(
            anime = anime,
            currentEpisode = currentEpisode,
            player = playerInstance,
            activeSource = activeSource,
            activeAudioDecoder = activeAudioDecoder,
            onDismiss = { showTechInfoDialog = false }
        )
    }

    // Download Management Bottom Sheet
    if (showDownloadManagementSheet) {
        DownloadManagementBottomSheet(
            animeTitle = activeTitle,
            selectedSeason = selectedSeason,
            seasons = seasons.map { it.seasonNumber },
            currentEpisode = currentEpisode,
            allEpisodes = allEpisodes,
            currentDownload = currentDownload,
            animeDownloads = animeDownloads,
            liveProgressMap = liveProgressMap,
            availableQualities = availableDownloadQualities,
            availableLanguages = availableDownloadLanguages,
            storageStats = storageStats,
            initialTab = downloadSheetInitialTab,
            isMovie = isMovie,
            onDismiss = { showDownloadManagementSheet = false },
            onStartSingleDownload = { q, l ->
                when (val eligibility = authManager.checkDownloadEligibility()) {
                    is com.example.data.firebase.DownloadEligibility.Eligible -> viewModel.startDownload(q, l)
                    is com.example.data.firebase.DownloadEligibility.RequiresLogin -> {
                        currentEpisode?.let { ep ->
                            authManager.setPendingDownload(
                                com.example.data.firebase.PendingDownload(
                                    animeId = anime?.id ?: ep.animeId,
                                    episodeId = ep.id,
                                    seasonNumber = ep.seasonNumber,
                                    episodeNumber = ep.episodeNumber,
                                    episodeTitle = ep.title,
                                    animeTitle = activeTitle,
                                    posterUrl = anime?.posterUrl,
                                    mediaType = anime?.mediaCategory?.lowercase() ?: "anime",
                                    preferredQuality = q,
                                    preferredLanguage = l,
                                    preferredSourceId = activeSource?.id
                                )
                            )
                        }
                        showDownloadManagementSheet = false
                        showAccountAuthDialog = true
                    }
                    is com.example.data.firebase.DownloadEligibility.Suspended -> {
                        Toast.makeText(context, eligibility.reason, Toast.LENGTH_LONG).show()
                    }
                }
            },
            onStartBatchDownload = { eps, q, l ->
                when (val eligibility = authManager.checkDownloadEligibility()) {
                    is com.example.data.firebase.DownloadEligibility.Eligible -> viewModel.startBatchDownload(eps, q, l)
                    is com.example.data.firebase.DownloadEligibility.RequiresLogin -> {
                        showDownloadManagementSheet = false
                        showAccountAuthDialog = true
                    }
                    is com.example.data.firebase.DownloadEligibility.Suspended -> {
                        Toast.makeText(context, eligibility.reason, Toast.LENGTH_LONG).show()
                    }
                }
            },
            onPauseDownload = { viewModel.pauseDownloadForEpisode(it) },
            onResumeDownload = { epId, q, l -> viewModel.resumeDownloadForEpisode(epId, q, l) },
            onCancelDownload = { viewModel.cancelDownloadForEpisode(it) },
            onDeleteDownload = { viewModel.deleteDownloadForEpisode(it) },
            onPauseAll = { viewModel.pauseAllDownloads() },
            onResumeAll = { viewModel.resumeAllDownloads() }
        )
    }

    if (showAccountAuthDialog) {
        AccountDialog(
            initialLoginMode = false,
            onDismissRequest = { showAccountAuthDialog = false }
        )
    }

    com.example.ui.components.FeatureLockDialog(
        lockInfo = lockedFeatureInfo,
        onDismiss = { lockedFeatureInfo = null },
        onPrimaryAction = { lockedFeatureOnUnlock?.invoke() }
    )
}

@Composable
private fun MovieBoxSeekBar(
    fraction: Float,
    isSeeking: Boolean,
    onSeekStart: (Float) -> Unit,
    onSeekChange: (Float) -> Unit,
    onSeekEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val clamped = fraction.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(26.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                    onSeekStart(frac)
                    onSeekEnd()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        onSeekStart((offset.x / widthPx).coerceIn(0f, 1f))
                    },
                    onDragEnd = { onSeekEnd() },
                    onDragCancel = { onSeekEnd() },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        onSeekChange((change.position.x / widthPx).coerceIn(0f, 1f))
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val seekBrandBright = com.example.ui.theme.LocalAppThemePalette.current.brandBright
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
        ) {
            val trackHeight = if (isSeeking) 5.dp.toPx() else 3.dp.toPx()
            val yCenter = size.height / 2f
            val topY = yCenter - trackHeight / 2f
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(0f, topY),
                size = Size(size.width, trackHeight),
                cornerRadius = corner
            )

            val activeWidth = (size.width * clamped).coerceAtLeast(0f)
            if (activeWidth > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(MovieBoxBrandBlue, seekBrandBright)
                    ),
                    topLeft = Offset(0f, topY),
                    size = Size(activeWidth, trackHeight),
                    cornerRadius = corner
                )
            }

            val thumbRadius = if (isSeeking) 7.dp.toPx() else 5.5.dp.toPx()
            drawCircle(
                color = seekBrandBright.copy(alpha = 0.35f),
                radius = thumbRadius + 3.dp.toPx(),
                center = Offset(activeWidth, yCenter)
            )
            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = Offset(activeWidth, yCenter)
            )
        }
    }
}

@Composable
private fun MovieBoxPlayerControlsOverlay(
    visible: Boolean,
    isFullscreen: Boolean,
    isLocked: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    isSeeking: Boolean,
    isMovie: Boolean,
    title: String,
    episodeBadge: String?,
    currentPosition: Long,
    duration: Long,
    playbackSpeed: Float,
    resizeLabel: String,
    qualityLabel: String,
    hasNextEpisode: Boolean,
    sleepRemainingSec: Int?,
    onBackClick: () -> Unit,
    onToggleLock: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBackward: () -> Unit,
    onSeekForward: () -> Unit,
    onSkipIntro: () -> Unit,
    onSeekFractionStart: (Float) -> Unit,
    onSeekFractionChange: (Float) -> Unit,
    onSeekFractionEnd: () -> Unit,
    onNextEpisode: () -> Unit,
    onCycleScale: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenTechInfo: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSourcesOrQuality: () -> Unit,
    onOpenAudioSubs: () -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenEpisodesDrawer: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    playPauseFocusRequester: FocusRequester? = null
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.65f),
                            Color.Transparent,
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.78f)
                        )
                    )
                )
        ) {
            if (isLocked) {
                IconButton(
                    onClick = onToggleLock,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 16.dp)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.7f))
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Unlock Controls",
                        tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright
                    )
                }
                return@Box
            }

            // Top Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = if (isFullscreen) 14.dp else 6.dp, vertical = if (isFullscreen) 10.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBackClick, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (episodeBadge != null) "$episodeBadge • $title" else title,
                        color = Color.White,
                        fontSize = if (isFullscreen) 14.sp else 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (sleepRemainingSec != null && sleepRemainingSec > 0) {
                        val m = sleepRemainingSec / 60
                        val s = sleepRemainingSec % 60
                        Text(
                            text = String.format("Sleep in %d:%02d", m, s),
                            color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                IconButton(
                    onClick = onOpenTechInfo,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("player_tech_info_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Technical Info",
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (!isFullscreen) {
                    IconButton(
                        onClick = onOpenAudioSubs,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("player_audio_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Audiotrack,
                            contentDescription = "Audio & Subtitles",
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = onOpenSourcesOrQuality,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("player_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Stream Options",
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = onOpenDownloads,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("player_download_controls_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Download",
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    IconButton(onClick = onOpenSleepTimer, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = "Sleep Timer",
                            tint = if (sleepRemainingSec != null) com.example.ui.theme.LocalAppThemePalette.current.brandBright else Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onOpenDownloads,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("player_download_controls_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Download",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onEnterPip,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("player_pip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureInPictureAlt,
                            contentDescription = "PiP",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Landscape left-side Lock Pill
            if (isFullscreen) {
                IconButton(
                    onClick = onToggleLock,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 14.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(
                        imageVector = Icons.Default.LockOpen,
                        contentDescription = "Lock Controls",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Center Play/Pause + ±10s cluster (hidden while Loading spinner is visible)
            if (!isLoading) {
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 38.dp else 24.dp)
                ) {
                    IconButton(
                        onClick = onSeekBackward,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                            .tvFocusHighlight(shape = CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay10,
                            contentDescription = "Rewind 10s",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .size(if (isFullscreen) 58.dp else 50.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f))
                            .then(if (playPauseFocusRequester != null) Modifier.focusRequester(playPauseFocusRequester) else Modifier)
                            .tvFocusHighlight(shape = CircleShape)
                            .testTag("player_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(if (isFullscreen) 32.dp else 28.dp)
                        )
                    }

                    IconButton(
                        onClick = onSeekForward,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                            .tvFocusHighlight(shape = CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Forward10,
                            contentDescription = "Forward 10s",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            // Skip Intro (+85s) pill for first 3 min of Series/Anime
            if (!isMovie && currentPosition in 3_000L..180_000L) {
                Surface(
                    onClick = onSkipIntro,
                    shape = RoundedCornerShape(18.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.brandBright.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = if (isFullscreen) 84.dp else 46.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Skip Intro +85s",
                            color = TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = null,
                            tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            // Bottom Controls
            val progressFrac = if (duration > 0L) (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

            if (!isFullscreen) {
                // Portrait single clean row: time | gradient bar | duration | PiP | Fullscreen
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = formatMillis(currentPosition),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    MovieBoxSeekBar(
                        fraction = progressFrac,
                        isSeeking = isSeeking,
                        onSeekStart = onSeekFractionStart,
                        onSeekChange = onSeekFractionChange,
                        onSeekEnd = onSeekFractionEnd,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatMillis(duration),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp
                    )
                    IconButton(
                        onClick = onEnterPip,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("player_pip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureInPictureAlt,
                            contentDescription = "Picture in Picture",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("player_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fullscreen,
                            contentDescription = "Fullscreen",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            } else {
                // Landscape two-row MovieBox bottom layout
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = formatMillis(currentPosition),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        MovieBoxSeekBar(
                            fraction = progressFrac,
                            isSeeking = isSeeking,
                            onSeekStart = onSeekFractionStart,
                            onSeekChange = onSeekFractionChange,
                            onSeekEnd = onSeekFractionEnd,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = formatMillis(duration),
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp
                        )
                        if (hasNextEpisode) {
                            IconButton(onClick = onNextEpisode, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = Icons.Default.SkipNext,
                                    contentDescription = "Next Episode",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            LandscapeBottomActionPill(
                                icon = Icons.Default.AspectRatio,
                                label = resizeLabel,
                                onClick = onCycleScale
                            )
                            if (!isMovie) {
                                LandscapeBottomActionPill(
                                    icon = Icons.AutoMirrored.Filled.ViewList,
                                    label = "Episodes",
                                    onClick = onOpenEpisodesDrawer
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            LandscapeBottomActionPill(
                                icon = Icons.Default.ClosedCaption,
                                label = "Audio/Sub",
                                onClick = onOpenAudioSubs,
                                tag = "player_audio_button"
                            )
                            LandscapeBottomActionPill(
                                icon = Icons.Default.Speed,
                                label = if (playbackSpeed == 1.0f) "1.0x" else "${playbackSpeed}x",
                                onClick = onOpenSpeed
                            )
                            LandscapeBottomActionPill(
                                icon = Icons.Default.HighQuality,
                                label = qualityLabel,
                                onClick = onOpenSourcesOrQuality,
                                tag = "player_settings_button"
                            )
                            IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = Icons.Default.FullscreenExit,
                                    contentDescription = "Exit Fullscreen",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LandscapeBottomActionPill(
    icon: ImageVector,
    label: String,
    tag: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = (if (tag != null) Modifier.testTag(tag) else Modifier)
            .clip(RoundedCornerShape(6.dp))
            .tvFocusableClickable(shape = RoundedCornerShape(6.dp), onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(16.dp))
        Text(text = label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun WatchActionButton(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .tvFocusableClickable(shape = RoundedCornerShape(8.dp), onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isActive) com.example.ui.theme.LocalAppThemePalette.current.brandBright else TextPrimary,
            modifier = Modifier.size(21.dp)
        )
        Text(
            text = label,
            color = if (isActive) com.example.ui.theme.LocalAppThemePalette.current.brandBright else TextSecondary,
            fontSize = 11.sp,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EpisodeSectionHeaderBar(
    seasons: List<Int>,
    selectedSeason: Int,
    dubTracks: List<MovieBoxDubTrack>,
    audioTracks: List<PlayerManager.TrackOption> = emptyList(),
    isGridView: Boolean,
    onSelectSeason: (Int) -> Unit,
    onSelectDub: (MovieBoxDubTrack) -> Unit,
    onOpenAudioDrawer: () -> Unit = {},
    onToggleViewMode: () -> Unit
) {
    var showSeasonMenu by remember { mutableStateOf(false) }
    var showDubMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Episodes",
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )

            if (seasons.isNotEmpty()) {
                Box {
                    Surface(
                        onClick = { showSeasonMenu = true },
                        shape = RoundedCornerShape(6.dp),
                        color = SurfaceDark,
                        border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
                        modifier = Modifier.testTag("season_chip_$selectedSeason")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Season $selectedSeason",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Select Season",
                                tint = TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showSeasonMenu,
                        onDismissRequest = { showSeasonMenu = false },
                        containerColor = SurfaceDark
                    ) {
                        seasons.forEach { sNum ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Season $sNum",
                                        color = if (sNum == selectedSeason) com.example.ui.theme.LocalAppThemePalette.current.brandBright else TextPrimary,
                                        fontWeight = if (sNum == selectedSeason) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 13.sp
                                    )
                                },
                                modifier = Modifier.testTag("season_chip_$sNum"),
                                onClick = {
                                    showSeasonMenu = false
                                    onSelectSeason(sNum)
                                }
                            )
                        }
                    }
                }
            }

            val hasSelectableAudio = dubTracks.isNotEmpty() || audioTracks.size > 1 || audioTracks.any { it.id != "auto_audio" }
            if (hasSelectableAudio) {
                Box {
                    Surface(
                        onClick = {
                            if (dubTracks.isNotEmpty()) showDubMenu = true else onOpenAudioDrawer()
                        },
                        shape = RoundedCornerShape(6.dp),
                        color = com.example.ui.theme.LocalAppThemePalette.current.brandDarkBg,
                        border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.brand.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = "Language",
                                tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                modifier = Modifier.size(13.dp)
                            )
                            val langCount = if (dubTracks.isNotEmpty()) dubTracks.size else audioTracks.count { it.id != "auto_audio" }.coerceAtLeast(1)
                            Text(
                                text = "Language ($langCount)",
                                color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showDubMenu,
                        onDismissRequest = { showDubMenu = false },
                        containerColor = SurfaceDark
                    ) {
                        dubTracks.forEach { dub ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = dub.label.ifBlank { dub.language },
                                        color = TextPrimary,
                                        fontSize = 13.sp
                                    )
                                },
                                onClick = {
                                    showDubMenu = false
                                    onSelectDub(dub)
                                }
                            )
                        }
                    }
                }
            }
        }

        IconButton(onClick = onToggleViewMode, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                contentDescription = if (isGridView) "List View" else "Grid View",
                tint = TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun DubTrackStrip(
    dubTracks: List<MovieBoxDubTrack>,
    onSelectDub: (MovieBoxDubTrack) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = "Available Audio Versions",
            color = TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(dubTracks, key = { it.subjectId }) { dub ->
                Surface(
                    onClick = { onSelectDub(dub) },
                    shape = RoundedCornerShape(6.dp),
                    color = SurfaceDark,
                    border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border)
                ) {
                    Text(
                        text = dub.label.ifBlank { dub.language },
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MovieBoxEpisodeSquareCell(
    episode: EpisodeEntry,
    isCurrent: Boolean,
    isDownloaded: Boolean,
    isReady: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (isCurrent) MovieBoxEpisodeSelectedBg else SurfaceDark,
        border = BorderStroke(
            width = if (isCurrent) 1.dp else 0.5.dp,
            color = if (isCurrent) com.example.ui.theme.LocalAppThemePalette.current.brand else com.example.ui.theme.LocalAppThemePalette.current.border
        ),
        modifier = modifier
            .height(44.dp)
            .testTag("player_ep_card_${episode.episodeNumber}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Text(
                text = episode.episodeNumber.toString(),
                color = if (isCurrent) com.example.ui.theme.LocalAppThemePalette.current.brandBright else TextPrimary,
                fontSize = 14.sp,
                fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.Center)
            )
            if (isCurrent) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Playing",
                    tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .size(11.dp)
                )
            } else if (isDownloaded) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(com.example.ui.theme.LocalAppThemePalette.current.brandBright)
                )
            } else if (isReady) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(com.example.ui.theme.LocalAppThemePalette.current.brand.copy(alpha = 0.65f))
                )
            }
        }
    }
}

@Composable
private fun MovieBoxEpisodeListRow(
    episode: EpisodeEntry,
    isCurrent: Boolean,
    isDownloaded: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (isCurrent) MovieBoxEpisodeSelectedBg else SurfaceDark,
        border = BorderStroke(1.dp, if (isCurrent) com.example.ui.theme.LocalAppThemePalette.current.brand else com.example.ui.theme.LocalAppThemePalette.current.border),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("player_ep_card_${episode.episodeNumber}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = String.format("%02d", episode.episodeNumber),
                    color = if (isCurrent) com.example.ui.theme.LocalAppThemePalette.current.brandBright else TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = episode.title?.takeIf { it.isNotBlank() } ?: "Episode ${episode.episodeNumber}",
                    color = if (isCurrent) com.example.ui.theme.LocalAppThemePalette.current.brandBright else TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isCurrent) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Now Playing",
                    tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    modifier = Modifier.size(18.dp)
                )
            } else if (isDownloaded) {
                Icon(
                    imageVector = Icons.Default.DownloadDone,
                    contentDescription = "Downloaded",
                    tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun HorizontalEpisodeCard(
    episode: EpisodeEntry,
    isCurrent: Boolean,
    qStatus: PreResolveQueueManager.ResolutionStatus?,
    onClick: () -> Unit
) {
    MovieBoxEpisodeListRow(
        episode = episode,
        isCurrent = isCurrent,
        isDownloaded = qStatus == PreResolveQueueManager.ResolutionStatus.VERIFIED_PLAYABLE,
        onClick = onClick
    )
}

@Composable
private fun MovieBoxDetailsTabContent(
    anime: AnimeEntry,
    currentEpisode: EpisodeEntry?,
    activeSource: ProphecySourceDto?,
    onOpenTechInfo: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = SurfaceDark,
            border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TechInfoRow("Title", anime.preferredTitle)
                anime.year?.takeIf { it.isNotBlank() }?.let { TechInfoRow("Year", it) }
                anime.format?.takeIf { it.isNotBlank() }?.let { TechInfoRow("Format", it) }
                if (anime.genres.isNotBlank()) TechInfoRow("Genres", anime.genres)
                if (anime.score != null && anime.score > 0) {
                    TechInfoRow("Score", "${String.format("%.1f", anime.score)} / 10")
                }
                currentEpisode?.let {
                    TechInfoRow("Active", "Season ${it.seasonNumber} • Episode ${it.episodeNumber}")
                }
                activeSource?.let {
                    TechInfoRow("Stream", "${it.label ?: "Direct HD"}${it.quality?.let { q -> " ($q)" } ?: ""}")
                }
            }
        }

        if (!anime.synopsis.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SurfaceDark,
                border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Synopsis",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = anime.synopsis,
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onOpenTechInfo,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Info, contentDescription = null, tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Stream Technical Diagnostics", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreDetailsModalSheet(
    anime: AnimeEntry,
    onShareClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                AsyncImage(
                    model = anime.posterUrl ?: anime.bannerUrl,
                    contentDescription = anime.preferredTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(88.dp)
                        .height(126.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceVariantDark)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = anime.preferredTitle,
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val subMeta = listOfNotNull(
                        anime.year?.takeIf { it.isNotBlank() },
                        anime.format?.takeIf { it.isNotBlank() },
                        anime.duration?.takeIf { it > 0 }?.let { "${it}m" },
                        anime.score?.takeIf { it > 0.0 }?.let { "★ ${String.format("%.1f", it)}" }
                    ).joinToString("  •  ")
                    if (subMeta.isNotBlank()) {
                        Text(text = subMeta, color = AccentGold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (anime.genres.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = anime.genres,
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
                IconButton(onClick = onShareClick, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Share, contentDescription = "Share", tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
            }

            if (!anime.synopsis.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Overview",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = anime.synopsis,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
            }
        }
    }
}

@Composable
private fun MovieBoxCommentsSection(
    mediaKey: String,
    mediaTitle: String,
    entitlement: com.example.data.membership.MembershipEntitlement
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var comments by remember { mutableStateOf<List<com.example.data.comments.MovieComment>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var draft by remember { mutableStateOf("") }
    var posting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var replyingTo by remember { mutableStateOf<com.example.data.comments.MovieComment?>(null) }
    var selectedImageBytes by remember { mutableStateOf<ByteArray?>(null) }
    var selectedImageMime by remember { mutableStateOf("image/jpeg") }
    var selectedPreviewBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var uploadingPhoto by remember { mutableStateOf(false) }
    var photoUploadFailed by remember { mutableStateOf(false) }
    var viewerPhotoIndex by remember { mutableStateOf<Int?>(null) }
    var previewFullScreen by remember { mutableStateOf(false) }

    val photoPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val compressed = compressCommentImage(context, uri)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    if (compressed == null) {
                        errorMsg = "Could not process selected image."
                    } else {
                        selectedImageBytes = compressed.first
                        selectedImageMime = compressed.second
                        selectedPreviewBitmap = runCatching {
                            android.graphics.BitmapFactory.decodeByteArray(compressed.first, 0, compressed.first.size)
                                ?.asImageBitmap()
                        }.getOrNull()
                        photoUploadFailed = false
                        errorMsg = null
                    }
                }
            }
        }
    }

    fun submitComment() {
        if (posting || uploadingPhoto) return
        posting = true
        photoUploadFailed = false
        scope.launch {
            var uploadedUrl: String? = null
            val imgBytes = selectedImageBytes
            if (imgBytes != null) {
                uploadingPhoto = true
                val up = com.example.data.comments.CommentsRepository.uploadCommentPhoto(
                    context = context,
                    bytes = imgBytes,
                    contentType = selectedImageMime
                )
                uploadingPhoto = false
                if (up.isFailure) {
                    photoUploadFailed = true
                    errorMsg = up.exceptionOrNull()?.message ?: "Photo upload failed. Tap Retry."
                    posting = false
                    return@launch
                }
                uploadedUrl = up.getOrNull()
            }

            val parent = replyingTo?.id
            when (val res = com.example.data.comments.CommentsRepository.postComment(
                context = context,
                mediaKey = mediaKey,
                mediaTitle = mediaTitle,
                rawText = draft,
                imageUrl = uploadedUrl,
                parentId = parent
            )) {
                is com.example.data.comments.CommentsRepository.PostResult.Success -> {
                    val updated = if (parent != null) {
                        comments.map { if (it.id == parent) it.copy(repliesCount = it.repliesCount + 1) else it }
                    } else comments
                    comments = listOf(res.comment) + updated
                    draft = ""
                    selectedImageBytes = null
                    selectedPreviewBitmap = null
                    photoUploadFailed = false
                    replyingTo = null
                    errorMsg = null
                }
                is com.example.data.comments.CommentsRepository.PostResult.Rejected -> {
                    errorMsg = res.reason
                }
            }
            posting = false
        }
    }

    LaunchedEffect(mediaKey) {
        loading = true
        comments = com.example.data.comments.CommentsRepository.loadComments(context, mediaKey)
        loading = false
    }

    val topLevelComments = remember(comments) { comments.filter { it.parentId == null } }
    val repliesByParent = remember(comments) { comments.filter { it.parentId != null }.groupBy { it.parentId!! } }
    val photoComments = remember(comments) { comments.filter { !it.imageUrl.isNullOrBlank() } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Comments (${comments.size})",
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            if (photoComments.isNotEmpty()) {
                Text(
                    text = "${photoComments.size} photo${if (photoComments.size == 1) "" else "s"}",
                    color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable { viewerPhotoIndex = 0 }
                )
            }
        }
        replyingTo?.let { target ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceDark)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Replying to @${target.authorName}", color = com.example.ui.theme.LocalAppThemePalette.current.brandBright, fontSize = 11.sp)
                Text(
                    "Cancel",
                    color = ErrorRed,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { replyingTo = null }
                )
            }
        }
        selectedImageBytes?.let { bytes ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceDark)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedPreviewBitmap != null) {
                        androidx.compose.foundation.Image(
                            bitmap = selectedPreviewBitmap!!,
                            contentDescription = "Selected photo preview",
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { previewFullScreen = true }
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (uploadingPhoto) "Uploading photo..." else "Ready to upload (${(bytes.size / 1024).coerceAtLeast(1)} KB)",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Tap preview to zoom",
                            color = TextMuted,
                            fontSize = 10.sp
                        )
                    }
                    if (photoUploadFailed) {
                        Text(
                            text = "Retry",
                            color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable { submitComment() }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "Remove",
                        color = ErrorRed,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable(enabled = !uploadingPhoto) {
                                selectedImageBytes = null
                                selectedPreviewBitmap = null
                                photoUploadFailed = false
                            }
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
                if (uploadingPhoto) {
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = com.example.ui.theme.LocalAppThemePalette.current.brandBright
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = { photoPicker.launch("image/*") },
                enabled = !posting && !uploadingPhoto,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AddPhotoAlternate,
                    contentDescription = "Attach Photo",
                    tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    modifier = Modifier.size(20.dp)
                )
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { next ->
                    draft = next
                    errorMsg = if (com.example.data.comments.CommentsRepository.containsUrl(next)) {
                        "Links / URLs are not allowed in comments."
                    } else null
                },
                placeholder = {
                    Text(
                        if (replyingTo != null) "Write a reply..." else "Write a comment (no links)...",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                },
                singleLine = true,
                isError = errorMsg != null,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = SurfaceHighlight,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.weight(1f)
            )
            Button(
                enabled = !posting && !uploadingPhoto && (draft.trim().length >= 2 || selectedImageBytes != null) && errorMsg == null,
                onClick = { submitComment() },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(if (uploadingPhoto) "Img..." else if (posting) "..." else "Post", fontSize = 12.sp, color = Color.White)
            }
        }
        if (errorMsg != null) {
            Text(errorMsg!!, color = ErrorRed, fontSize = 11.sp)
        }
        if (loading) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Loading comments...", color = TextMuted, fontSize = 12.sp)
            }
        } else if (comments.isEmpty()) {
            Text("No comments yet. Be the first to comment!", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 10.dp))
        } else {
            topLevelComments.forEach { c ->
                val childReplies = repliesByParent[c.id].orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CommentRowItem(
                        c = c,
                        isReply = false,
                        onReplyClick = { replyingTo = c },
                        onPhotoClick = {
                            val idx = photoComments.indexOfFirst { it.id == c.id }
                            if (idx >= 0) viewerPhotoIndex = idx
                        },
                        onLikeClick = {
                            val optimisticLiked = !c.likedByMe
                            val optimisticCount = (c.likesCount + if (optimisticLiked) 1 else -1).coerceAtLeast(0)
                            comments = comments.map {
                                if (it.id == c.id) it.copy(likedByMe = optimisticLiked, likesCount = optimisticCount) else it
                            }
                            scope.launch {
                                val server = com.example.data.comments.CommentsRepository.toggleLike(context, c.id)
                                if (server != null) {
                                    comments = comments.map {
                                        if (it.id == c.id) it.copy(likedByMe = server.first, likesCount = server.second) else it
                                    }
                                }
                            }
                        }
                    )
                    childReplies.forEach { r ->
                        CommentRowItem(
                            c = r,
                            isReply = true,
                            onReplyClick = { replyingTo = c },
                            onPhotoClick = {
                                val idx = photoComments.indexOfFirst { it.id == r.id }
                                if (idx >= 0) viewerPhotoIndex = idx
                            },
                            onLikeClick = {
                                val optimisticLiked = !r.likedByMe
                                val optimisticCount = (r.likesCount + if (optimisticLiked) 1 else -1).coerceAtLeast(0)
                                comments = comments.map {
                                    if (it.id == r.id) it.copy(likedByMe = optimisticLiked, likesCount = optimisticCount) else it
                                }
                                scope.launch {
                                    val server = com.example.data.comments.CommentsRepository.toggleLike(context, r.id)
                                    if (server != null) {
                                        comments = comments.map {
                                            if (it.id == r.id) it.copy(likedByMe = server.first, likesCount = server.second) else it
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    val activeIdx = viewerPhotoIndex
    if (activeIdx != null && photoComments.isNotEmpty()) {
        CommentPhotoViewerDialog(
            photos = photoComments,
            initialIndex = activeIdx.coerceIn(0, photoComments.lastIndex),
            onDismiss = { viewerPhotoIndex = null }
        )
    }

    if (previewFullScreen && selectedPreviewBitmap != null) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { previewFullScreen = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.96f))
                    .clickable { previewFullScreen = false },
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.Image(
                    bitmap = selectedPreviewBitmap!!,
                    contentDescription = "Full-size photo preview",
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(16.dp)
                )
                IconButton(
                    onClick = { previewFullScreen = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun CommentRowItem(
    c: com.example.data.comments.MovieComment,
    isReply: Boolean,
    onReplyClick: () -> Unit,
    onPhotoClick: () -> Unit,
    onLikeClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (isReply) 28.dp else 0.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceDark)
            .padding(11.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (isReply) 28.dp else 34.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            if (!c.authorPhotoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = c.authorPhotoUrl,
                    contentDescription = c.authorName,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            } else {
                Text(
                    text = c.authorName.take(1).uppercase(),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(c.authorName, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                if (c.authorTier != "NORMAL") {
                    Text(
                        text = c.authorTier,
                        color = Color(0xFFFACC15),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0x33EAB308))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
                Text(
                    text = "• ${formatRelativeCommentTime(c.createdAtMs)}",
                    color = TextMuted,
                    fontSize = 10.sp
                )
            }
            if (c.text.isNotBlank()) {
                Text(c.text, color = TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
            }
            if (!c.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = c.imageUrl,
                    contentDescription = "Comment photo",
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 90.dp, max = 260.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.25f))
                        .clickable { onPhotoClick() }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (c.likedByMe) "❤️ ${c.likesCount}" else "👍 ${c.likesCount}",
                    color = if (c.likedByMe) Color(0xFFFACC15) else TextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clickable { onLikeClick() }
                        .padding(vertical = 2.dp)
                )
                Text(
                    text = if (!isReply && c.repliesCount > 0) "Reply (${c.repliesCount})" else "Reply",
                    color = TextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clickable { onReplyClick() }
                        .padding(vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun CommentPhotoViewerDialog(
    photos: List<com.example.data.comments.MovieComment>,
    initialIndex: Int,
    onDismiss: () -> Unit
) {
    var currentIndex by remember { mutableStateOf(initialIndex) }
    var scale by remember(currentIndex) { mutableStateOf(1f) }
    var offsetX by remember(currentIndex) { mutableStateOf(0f) }
    var offsetY by remember(currentIndex) { mutableStateOf(0f) }
    val current = photos[currentIndex.coerceIn(0, photos.lastIndex)]

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(currentIndex) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            if (newScale > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                    .pointerInput(currentIndex) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = current.imageUrl,
                    contentDescription = "Full-screen comment photo",
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offsetX
                            translationY = offsetY
                        }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(current.authorName, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${currentIndex + 1} / ${photos.size} • ${formatRelativeCommentTime(current.createdAtMs)}",
                        color = Color.LightGray,
                        fontSize = 11.sp
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            if (photos.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.Center)
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (currentIndex > 0) {
                        IconButton(
                            onClick = { currentIndex -= 1 },
                            modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous photo", tint = Color.White)
                        }
                    } else {
                        Spacer(modifier = Modifier.size(48.dp))
                    }
                    if (currentIndex < photos.lastIndex) {
                        IconButton(
                            onClick = { currentIndex += 1 },
                            modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        ) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "Next photo", tint = Color.White)
                        }
                    }
                }
            }

            if (current.text.isNotBlank()) {
                Text(
                    text = current.text,
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(16.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

private fun formatRelativeCommentTime(createdAtMs: Long): String {
    val diffSec = ((System.currentTimeMillis() - createdAtMs).coerceAtLeast(0L)) / 1000L
    return when {
        diffSec < 60L -> "Just now"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        diffSec < 86_400L -> "${diffSec / 3600L}h ago"
        diffSec < 2_592_000L -> "${diffSec / 86_400L}d ago"
        else -> "${diffSec / 2_592_000L}mo ago"
    }
}

private fun compressCommentImage(context: Context, uri: android.net.Uri): Pair<ByteArray, String>? {
    return runCatching {
        val boundsOpts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val maxDim = 1600
        var inSample = 1
        while (boundsOpts.outWidth / inSample > maxDim * 2 || boundsOpts.outHeight / inSample > maxDim * 2) {
            inSample *= 2
        }
        val decodeOpts = android.graphics.BitmapFactory.Options().apply { inSampleSize = inSample }
        val rawBitmap = context.contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return@runCatching null

        val w = rawBitmap.width
        val h = rawBitmap.height
        val scale = if (w > maxDim || h > maxDim) {
            maxDim.toFloat() / maxOf(w, h).toFloat()
        } else 1f
        val finalBitmap = if (scale < 1f) {
            android.graphics.Bitmap.createScaledBitmap(
                rawBitmap,
                (w * scale).toInt().coerceAtLeast(1),
                (h * scale).toInt().coerceAtLeast(1),
                true
            ).also { rawBitmap.recycle() }
        } else {
            rawBitmap
        }
        val out = java.io.ByteArrayOutputStream()
        var quality = 88
        finalBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, out)
        while (out.size() > 2_800_000 && quality > 50) {
            out.reset()
            quality -= 10
            finalBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, out)
        }
        finalBitmap.recycle()
        out.toByteArray() to "image/jpeg"
    }.getOrNull()
}

@Composable
private fun LandscapeSideDrawerPanel(
    activeTab: PlayerDrawerTab,
    isMovie: Boolean,
    availableSources: List<ProphecySourceDto>,
    activeSource: ProphecySourceDto?,
    audioTracks: List<PlayerManager.TrackOption>,
    subTracks: List<PlayerManager.TrackOption>,
    externalSubtitles: List<MovieBoxSubtitle>,
    qualities: List<PlayerManager.TrackOption>,
    playbackSpeed: Float,
    subtitleFontScale: Float,
    seasons: List<Int>,
    selectedSeason: Int,
    seasonEpisodes: List<EpisodeEntry>,
    currentEpisode: EpisodeEntry?,
    sleepTimerOption: SleepTimerOption,
    onTabSelect: (PlayerDrawerTab) -> Unit,
    onSwitchSource: (String) -> Unit,
    onSelectAudioTrack: (PlayerManager.TrackOption) -> Unit,
    onSelectSubTrack: (PlayerManager.TrackOption) -> Unit,
    onSelectQualityTrack: (PlayerManager.TrackOption) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetSubtitleFontScale: (Float) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onSelectEpisode: (EpisodeEntry) -> Unit,
    onSelectSleepTimer: (SleepTimerOption) -> Unit,
    onDismiss: () -> Unit,
    audioDelayMs: Long = 0L,
    onSetAudioDelayMs: (Long) -> Unit = {},
    onResetAudioDelay: () -> Unit = {},
    titleId: String = "",
    titleName: String = "",
    onSelectSubtitleUrl: (name: String, url: String, lang: String) -> Unit = { _, _, _ -> }
) {
    Surface(
        color = Color(0xE61C1E21),
        border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
        modifier = Modifier
            .fillMaxHeight()
            .width(320.dp)
            .testTag("track_settings_dialog")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (activeTab) {
                        PlayerDrawerTab.SOURCES -> "Quality & Sources"
                        PlayerDrawerTab.AUDIO_SUBS -> "Audio & Subtitles"
                        PlayerDrawerTab.SPEED -> "Playback Speed"
                        PlayerDrawerTab.EPISODES -> "Episodes"
                        PlayerDrawerTab.SLEEP_TIMER -> "Sleep Timer"
                        PlayerDrawerTab.NONE -> ""
                    },
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(modifier = Modifier.weight(1f)) {
                PlayerSettingsContentBody(
                    mode = activeTab,
                    isMovie = isMovie,
                    availableSources = availableSources,
                    activeSource = activeSource,
                    audioTracks = audioTracks,
                    subTracks = subTracks,
                    externalSubtitles = externalSubtitles,
                    qualities = qualities,
                    playbackSpeed = playbackSpeed,
                    subtitleFontScale = subtitleFontScale,
                    seasons = seasons,
                    selectedSeason = selectedSeason,
                    seasonEpisodes = seasonEpisodes,
                    currentEpisode = currentEpisode,
                    sleepTimerOption = sleepTimerOption,
                    onSwitchSource = onSwitchSource,
                    onSelectAudioTrack = onSelectAudioTrack,
                    onSelectSubTrack = onSelectSubTrack,
                    onSelectSubtitleUrl = onSelectSubtitleUrl,
                    onSelectQualityTrack = onSelectQualityTrack,
                    onSetSpeed = onSetSpeed,
                    onSetSubtitleFontScale = onSetSubtitleFontScale,
                    onSelectSeason = onSelectSeason,
                    onSelectEpisode = onSelectEpisode,
                    onSelectSleepTimer = onSelectSleepTimer,
                    audioDelayMs = audioDelayMs,
                    onSetAudioDelayMs = onSetAudioDelayMs,
                    onResetAudioDelay = onResetAudioDelay,
                    titleId = titleId,
                    titleName = titleName
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PortraitPlayerSettingsSheet(
    activeTab: Int,
    availableSources: List<ProphecySourceDto>,
    activeSource: ProphecySourceDto?,
    audioTracks: List<PlayerManager.TrackOption>,
    subTracks: List<PlayerManager.TrackOption>,
    externalSubtitles: List<MovieBoxSubtitle>,
    qualities: List<PlayerManager.TrackOption>,
    playbackSpeed: Float,
    subtitleFontScale: Float,
    sleepTimerOption: SleepTimerOption,
    onTabChange: (Int) -> Unit,
    onSwitchSource: (String) -> Unit,
    onSelectAudioTrack: (PlayerManager.TrackOption) -> Unit,
    onSelectSubTrack: (PlayerManager.TrackOption) -> Unit,
    onSelectQualityTrack: (PlayerManager.TrackOption) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetSubtitleFontScale: (Float) -> Unit,
    onSelectSleepTimer: (SleepTimerOption) -> Unit,
    onDismiss: () -> Unit,
    audioDelayMs: Long = 0L,
    onSetAudioDelayMs: (Long) -> Unit = {},
    onResetAudioDelay: () -> Unit = {},
    titleId: String = "",
    titleName: String = "",
    onSelectSubtitleUrl: (name: String, url: String, lang: String) -> Unit = { _, _, _ -> }
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceDark,
        modifier = Modifier.testTag("track_settings_dialog")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .padding(bottom = 26.dp)
        ) {
            MovieBoxUnderlineTabBar(
                tabs = listOf("Sources & Quality", "Audio & Sub", "Speed", "Sleep"),
                selectedIndex = activeTab,
                onTabSelected = onTabChange,
                scrollable = true
            )
            Spacer(modifier = Modifier.height(10.dp))
            val mode = when (activeTab) {
                0 -> PlayerDrawerTab.SOURCES
                1 -> PlayerDrawerTab.AUDIO_SUBS
                2 -> PlayerDrawerTab.SPEED
                else -> PlayerDrawerTab.SLEEP_TIMER
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 320.dp)
            ) {
                PlayerSettingsContentBody(
                    mode = mode,
                    isMovie = true,
                    availableSources = availableSources,
                    activeSource = activeSource,
                    audioTracks = audioTracks,
                    subTracks = subTracks,
                    externalSubtitles = externalSubtitles,
                    qualities = qualities,
                    playbackSpeed = playbackSpeed,
                    subtitleFontScale = subtitleFontScale,
                    seasons = emptyList(),
                    selectedSeason = 1,
                    seasonEpisodes = emptyList(),
                    currentEpisode = null,
                    sleepTimerOption = sleepTimerOption,
                    onSwitchSource = onSwitchSource,
                    onSelectAudioTrack = onSelectAudioTrack,
                    onSelectSubTrack = onSelectSubTrack,
                    onSelectSubtitleUrl = onSelectSubtitleUrl,
                    onSelectQualityTrack = onSelectQualityTrack,
                    onSetSpeed = onSetSpeed,
                    onSetSubtitleFontScale = onSetSubtitleFontScale,
                    onSelectSeason = {},
                    onSelectEpisode = {},
                    onSelectSleepTimer = onSelectSleepTimer,
                    audioDelayMs = audioDelayMs,
                    onSetAudioDelayMs = onSetAudioDelayMs,
                    onResetAudioDelay = onResetAudioDelay,
                    titleId = titleId,
                    titleName = titleName
                )
            }
        }
    }
}

@Composable
private fun PlayerSettingsContentBody(
    mode: PlayerDrawerTab,
    isMovie: Boolean,
    availableSources: List<ProphecySourceDto>,
    activeSource: ProphecySourceDto?,
    audioTracks: List<PlayerManager.TrackOption>,
    subTracks: List<PlayerManager.TrackOption>,
    externalSubtitles: List<MovieBoxSubtitle>,
    qualities: List<PlayerManager.TrackOption>,
    playbackSpeed: Float,
    subtitleFontScale: Float,
    seasons: List<Int>,
    selectedSeason: Int,
    seasonEpisodes: List<EpisodeEntry>,
    currentEpisode: EpisodeEntry?,
    sleepTimerOption: SleepTimerOption,
    onSwitchSource: (String) -> Unit,
    onSelectAudioTrack: (PlayerManager.TrackOption) -> Unit,
    onSelectSubTrack: (PlayerManager.TrackOption) -> Unit,
    onSelectQualityTrack: (PlayerManager.TrackOption) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetSubtitleFontScale: (Float) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onSelectEpisode: (EpisodeEntry) -> Unit,
    onSelectSleepTimer: (SleepTimerOption) -> Unit,
    audioDelayMs: Long = 0L,
    onSetAudioDelayMs: (Long) -> Unit = {},
    onResetAudioDelay: () -> Unit = {},
    titleId: String = "",
    titleName: String = "",
    onSelectSubtitleUrl: (name: String, url: String, lang: String) -> Unit = { _, _, _ -> }
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        when (mode) {
            PlayerDrawerTab.SOURCES -> {
                if (qualities.isNotEmpty()) {
                    item {
                        Text("Video Quality", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    items(qualities, key = { "q_${it.id}" }) { q ->
                        TrackSelectionRow(
                            label = q.label,
                            isSelected = q.isSelected,
                            onClick = { onSelectQualityTrack(q) }
                        )
                    }
                }
                if (availableSources.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Available Streams", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    items(availableSources, key = { "s_${it.id}" }) { src ->
                        val isSelected = src.id == activeSource?.id
                        val label = buildString {
                            append(src.quality?.takeIf { it.isNotBlank() } ?: src.label ?: "Direct HD")
                            if (!src.label.isNullOrBlank() && src.label != src.quality) {
                                append(" • ").append(src.label)
                            }
                            if (!src.codec.isNullOrBlank()) append(" • ").append(src.codec)
                        }
                        TrackSelectionRow(
                            label = label,
                            isSelected = isSelected,
                            onClick = { onSwitchSource(src.id) }
                        )
                    }
                } else {
                    item {
                        Text("Auto Best Quality Active", color = TextMuted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            PlayerDrawerTab.AUDIO_SUBS -> {
                item {
                    Text("Audio Track", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                if (audioTracks.isEmpty()) {
                    item {
                        Text("Default Audio Active", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                } else {
                    items(audioTracks, key = { "aud_${it.id}" }) { audio ->
                        TrackSelectionRow(
                            label = audio.label,
                            isSelected = audio.isSelected,
                            onClick = { onSelectAudioTrack(audio) }
                        )
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Subtitles", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        if (externalSubtitles.isNotEmpty()) {
                            Text(
                                text = "${externalSubtitles.size} loaded",
                                color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (subTracks.isEmpty()) {
                    item {
                        Text("No subtitles available for this stream", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                } else {
                    items(subTracks, key = { "sub_${it.id}" }) { sub ->
                        TrackSelectionRow(
                            label = sub.label,
                            isSelected = sub.isSelected,
                            onClick = { onSelectSubTrack(sub) }
                        )
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Subtitle Size", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    val sizePresets = listOf(0.8f to "Small", 1.0f to "Normal", 1.25f to "Large", 1.5f to "XL")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        sizePresets.forEach { (scale, name) ->
                            val selected = abs(subtitleFontScale - scale) < 0.08f
                            Surface(
                                onClick = { onSetSubtitleFontScale(scale) },
                                shape = RoundedCornerShape(6.dp),
                                color = if (selected) MovieBoxEpisodeSelectedBg else SurfaceVariantDark,
                                border = BorderStroke(1.dp, if (selected) com.example.ui.theme.LocalAppThemePalette.current.brand else com.example.ui.theme.LocalAppThemePalette.current.border),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = name,
                                    color = if (selected) com.example.ui.theme.LocalAppThemePalette.current.brandBright else TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
                item {
                    PlayerSubtitleSearchAndAiSection(
                        titleId = titleId.ifBlank { currentEpisode?.animeId.orEmpty() },
                        titleName = titleName,
                        episodeId = currentEpisode?.id.orEmpty(),
                        seasonNumber = selectedSeason,
                        episodeNumber = currentEpisode?.episodeNumber ?: 0,
                        mediaUrl = activeSource?.id.orEmpty(),
                        onSelectSubtitleUrl = onSelectSubtitleUrl
                    )
                }
            }

            PlayerDrawerTab.SPEED -> {
                val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                items(speeds, key = { it.toString() }) { speed ->
                    TrackSelectionRow(
                        label = if (speed == 1.0f) "1.0x (Normal)" else "${speed}x",
                        isSelected = abs(playbackSpeed - speed) < 0.02f,
                        onClick = { onSetSpeed(speed) }
                    )
                }
                item {
                    PlayerAudioDelaySection(
                        audioDelayMs = audioDelayMs,
                        onSetAudioDelayMs = onSetAudioDelayMs,
                        onResetAudioDelay = onResetAudioDelay
                    )
                }
            }

            PlayerDrawerTab.EPISODES -> {
                if (!isMovie && seasons.size > 1) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(seasons) { s ->
                                Surface(
                                    onClick = { onSelectSeason(s) },
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (s == selectedSeason) MovieBoxEpisodeSelectedBg else SurfaceVariantDark,
                                    border = BorderStroke(1.dp, if (s == selectedSeason) com.example.ui.theme.LocalAppThemePalette.current.brand else com.example.ui.theme.LocalAppThemePalette.current.border)
                                ) {
                                    Text(
                                        text = "S$s",
                                        color = if (s == selectedSeason) com.example.ui.theme.LocalAppThemePalette.current.brandBright else TextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                val chunked = seasonEpisodes.chunked(4)
                items(chunked, key = { "drawer_ep_${it.first().id}" }) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        row.forEach { ep ->
                            val isCur = ep.id == currentEpisode?.id
                            Surface(
                                onClick = { onSelectEpisode(ep) },
                                shape = RoundedCornerShape(6.dp),
                                color = if (isCur) MovieBoxEpisodeSelectedBg else SurfaceVariantDark,
                                border = BorderStroke(1.dp, if (isCur) com.example.ui.theme.LocalAppThemePalette.current.brand else com.example.ui.theme.LocalAppThemePalette.current.border),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${ep.episodeNumber}",
                                        color = if (isCur) com.example.ui.theme.LocalAppThemePalette.current.brandBright else TextPrimary,
                                        fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                        repeat(4 - row.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            PlayerDrawerTab.SLEEP_TIMER -> {
                items(SleepTimerOption.entries, key = { it.name }) { opt ->
                    TrackSelectionRow(
                        label = opt.label,
                        isSelected = sleepTimerOption == opt,
                        onClick = { onSelectSleepTimer(opt) }
                    )
                }
            }

            PlayerDrawerTab.NONE -> Unit
        }
    }
}

@Composable
fun TrackSelectionRow(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) MovieBoxEpisodeSelectedBg else SurfaceVariantDark)
            .border(1.dp, if (isSelected) com.example.ui.theme.LocalAppThemePalette.current.brand.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (isSelected) com.example.ui.theme.LocalAppThemePalette.current.brandBright else TextPrimary,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
internal fun LoadingAndBufferingOverlay(
    isResolving: Boolean,
    isBuffering: Boolean,
    isInPipMode: Boolean,
    modifier: Modifier = Modifier
) {
    if (!isInPipMode && (isResolving || isBuffering)) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color.Black.copy(alpha = 0.72f),
            modifier = modifier.testTag("player_loading_overlay")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(20.dp)
                        .testTag("player_loading_spinner"),
                    color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    strokeWidth = 2.4.dp
                )
                Text(
                    text = "Loading",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("player_loading_text")
                )
            }
        }
    }
}

@Composable
internal fun ErrorOverlay(
    resolutionError: String?,
    playerError: String?,
    isResolving: Boolean,
    isInPipMode: Boolean,
    availableSources: List<ProphecySourceDto>,
    activeSource: ProphecySourceDto?,
    onRetry: () -> Unit,
    onSwitchSource: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val message = resolutionError ?: playerError
    if (!isInPipMode && !isResolving && !message.isNullOrBlank()) {
        val altSource = availableSources.firstOrNull { it.id != activeSource?.id }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.5f)),
            modifier = modifier
                .padding(horizontal = 20.dp)
                .testTag("player_error_overlay")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = ErrorRed,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = message,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.LocalAppThemePalette.current.brand)
                    ) {
                        Text(
                            text = "Retry Playback",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (altSource != null) {
                        OutlinedButton(
                            onClick = { onSwitchSource(altSource.id) },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border)
                        ) {
                            Text(
                                text = "Try Alternate Source (${altSource.quality ?: altSource.label ?: "Backup"})",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerGestureLayer(
    modifier: Modifier = Modifier,
    isLocked: Boolean,
    durationMs: Long,
    currentPositionMs: Long,
    onSingleTap: () -> Unit,
    onDoubleTapLeft: () -> Unit,
    onDoubleTapRight: () -> Unit,
    onLongPressStart: () -> Unit,
    onLongPressEnd: () -> Unit,
    onHorizontalSeekStart: () -> Unit,
    onHorizontalSeekUpdate: (targetMs: Long, deltaMs: Long) -> Unit,
    onHorizontalSeekEnd: (finalMs: Long) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit
) {
    var boxWidth by remember { mutableIntStateOf(1) }
    var isDraggingLeft by remember { mutableStateOf(false) }
    var seekStartPosMs by remember { mutableLongStateOf(0L) }
    var cumulativeDragX by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .onSizeChanged { boxWidth = it.width.coerceAtLeast(1) }
            .pointerInput(isLocked) {
                if (!isLocked) {
                    detectTapGestures(
                        onTap = { onSingleTap() },
                        onDoubleTap = { offset ->
                            if (offset.x < boxWidth / 2f) onDoubleTapLeft() else onDoubleTapRight()
                        },
                        onLongPress = { onLongPressStart() }
                    )
                } else {
                    detectTapGestures(onTap = { onSingleTap() })
                }
            }
            .pointerInput(isLocked) {
                if (!isLocked) {
                    // Release observer for long-press 2x speed boost
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                        } while (event.changes.any { it.pressed })
                        onLongPressEnd()
                    }
                }
            }
            .pointerInput(isLocked, durationMs) {
                if (!isLocked && durationMs > 0L) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            seekStartPosMs = currentPositionMs
                            cumulativeDragX = 0f
                            onHorizontalSeekStart()
                        },
                        onDragEnd = {
                            val deltaMs = ((cumulativeDragX / boxWidth.toFloat()) * 90_000f).toLong()
                            val target = (seekStartPosMs + deltaMs).coerceIn(0L, durationMs)
                            onHorizontalSeekEnd(target)
                        },
                        onDragCancel = {
                            val deltaMs = ((cumulativeDragX / boxWidth.toFloat()) * 90_000f).toLong()
                            val target = (seekStartPosMs + deltaMs).coerceIn(0L, durationMs)
                            onHorizontalSeekEnd(target)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            cumulativeDragX += dragAmount
                            val deltaMs = ((cumulativeDragX / boxWidth.toFloat()) * 90_000f).toLong()
                            val target = (seekStartPosMs + deltaMs).coerceIn(0L, durationMs)
                            onHorizontalSeekUpdate(target, target - seekStartPosMs)
                        }
                    )
                }
            }
            .pointerInput(isLocked) {
                if (!isLocked) {
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            isDraggingLeft = offset.x < boxWidth / 2f
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val delta = -dragAmount
                            if (isDraggingLeft) onBrightnessChange(delta) else onVolumeChange(delta)
                        }
                    )
                }
            }
    )
}

@Composable
private fun BrightnessHudIndicator(
    percentage: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Black.copy(alpha = 0.78f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.BrightnessMedium,
                contentDescription = null,
                tint = AccentGold,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "$percentage%",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun VolumeHudIndicator(
    percentage: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Black.copy(alpha = 0.78f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.VolumeUp,
                contentDescription = null,
                tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "$percentage%",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun SeekFeedbackHUD(
    text: String,
    isForward: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Black.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.brandBright.copy(alpha = 0.55f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (isForward) Icons.Default.FastForward else Icons.Default.FastRewind,
                contentDescription = null,
                tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = text,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
@Composable
private fun TechInfoDialog(
    anime: AnimeEntry?,
    currentEpisode: EpisodeEntry?,
    player: androidx.media3.exoplayer.ExoPlayer?,
    activeSource: ProphecySourceDto?,
    activeAudioDecoder: String?,
    onDismiss: () -> Unit
) {
    val videoFormat = player?.videoFormat
    val audioFormat = player?.audioFormat
    val bufferedSec = (player?.totalBufferedDuration ?: 0L) / 1000

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, contentDescription = null, tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Stream Diagnostics", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 16.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TechInfoRow("Title", anime?.preferredTitle ?: "Unknown")
                currentEpisode?.let { ep ->
                    val isMovieFormat = anime?.mediaCategory?.equals("MOVIE", ignoreCase = true) == true ||
                        anime?.format?.equals("MOVIE", ignoreCase = true) == true ||
                        ep.seasonNumber == 0
                    if (isMovieFormat) {
                        TechInfoRow("Format", "Feature Film")
                    } else {
                        TechInfoRow("Episode", "Season ${ep.seasonNumber} • Ep ${ep.episodeNumber}")
                    }
                }
                val resStr = if (videoFormat != null && videoFormat.width > 0 && videoFormat.height > 0) {
                    "${videoFormat.width}x${videoFormat.height} @ ${String.format("%.1f", videoFormat.frameRate.coerceAtLeast(0f))} fps"
                } else "Auto / Default"
                TechInfoRow("Resolution", resStr)

                val vCodec = videoFormat?.sampleMimeType ?: videoFormat?.codecs ?: "H.264 / AVC"
                TechInfoRow("Video Codec", vCodec)

                val aCodec = audioFormat?.sampleMimeType ?: audioFormat?.codecs ?: "AAC"
                TechInfoRow("Audio Codec", aCodec)

                val isFfmpegCodec = PlayerManager.isFfmpegPreferredAudioMimeType(aCodec)
                val decText = when {
                    activeAudioDecoder != null -> activeAudioDecoder
                    isFfmpegCodec -> "FFmpeg Audio Renderer"
                    else -> "MediaCodec Hardware Audio"
                }
                TechInfoRow("Audio Decoder", decText)
                TechInfoRow("Buffer Ahead", "${bufferedSec}s")
                TechInfoRow("Stream Engine", activeSource?.label ?: "Direct HD Engine")
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.LocalAppThemePalette.current.brand)
            ) {
                Text("Close", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        containerColor = SurfaceDark
    )
}

@Composable
private fun TechInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(
            text = value,
            color = TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatMillis(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun DownloadSectionCard(
    download: DownloadEntry?,
    availableQualities: List<String>,
    availableLanguages: List<String>,
    onStartDownload: (quality: String?, audioLang: String?) -> Unit,
    onPauseDownload: () -> Unit,
    onResumeDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onRetryDownload: () -> Unit,
    onDeleteDownload: () -> Unit
) {
    CompactDownloadActionRow(
        download = download,
        activeDownloadsCount = if (download?.downloadStatus == "DOWNLOADING") 1 else 0,
        onOpenDownloadSheet = { onStartDownload(null, null) },
        onOpenBatchSheet = {},
        onOpenQueueSheet = {}
    )
}
