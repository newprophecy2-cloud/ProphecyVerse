package com.example.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.extractor.DefaultExtractorsFactory
import com.example.data.d1.CloudflareD1DataSource
import com.example.data.metrics.PlaybackDiagnosticEventType
import com.example.data.metrics.PlaybackDiagnosticsLogger
import com.example.data.remote.DirectPlayData
import com.example.data.remote.NetworkModule
import com.example.data.streaming.MonotonicMetrics
import okhttp3.OkHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.ArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@OptIn(UnstableApi::class)
class PlayerManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val metricsTracker: com.example.data.metrics.DatabaseMetricsTracker =
        com.example.data.metrics.DatabaseMetricsTracker.getInstance()
) {
    private var exoPlayer: ExoPlayer? = null
    private var libVlcAdapter: com.example.playback.libvlc.LibVlcEngineAdapter? = null
    private var libVlcObserverJob: Job? = null
    private var activePlayerListener: Player.Listener? = null
    private var activeAnalyticsListener: AnalyticsListener? = null
    private var activeRebufferStartedAtMs: Long = 0L
    private var tickerJob: Job? = null
    private var playbackGeneration: Long = 0L
    private var activeSession: PlaybackSessionIdentity? = null
    private var activeLogicalSessionKey: String? = null
    private var networkTracker: PlaybackNetworkTracker? = null
    private var healthMonitor: PlaybackHealthMonitor? = null
    private val sessionRetryTracker = LogicalPlaybackSessionRetryTracker()

    private val _exoPlayerInstance = MutableStateFlow<ExoPlayer?>(null)
    val exoPlayerInstance: StateFlow<ExoPlayer?> = _exoPlayerInstance.asStateFlow()

    private val _libVlcActive = MutableStateFlow(false)
    val libVlcActive: StateFlow<Boolean> = _libVlcActive.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _audioDelayMs = MutableStateFlow(0L)
    val audioDelayMs: StateFlow<Long> = _audioDelayMs.asStateFlow()

    private val _resizeMode = MutableStateFlow(AspectRatioFrameLayout.RESIZE_MODE_FIT)
    val resizeMode: StateFlow<Int> = _resizeMode.asStateFlow()

    private val _subtitleFontScale = MutableStateFlow(1.0f)
    val subtitleFontScale: StateFlow<Float> = _subtitleFontScale.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _availableAudioTracks = MutableStateFlow<List<TrackOption>>(emptyList())
    val availableAudioTracks: StateFlow<List<TrackOption>> = _availableAudioTracks.asStateFlow()

    private val _availableSubtitles = MutableStateFlow<List<TrackOption>>(emptyList())
    val availableSubtitles: StateFlow<List<TrackOption>> = _availableSubtitles.asStateFlow()

    private val _availableQualities = MutableStateFlow<List<TrackOption>>(emptyList())
    val availableQualities: StateFlow<List<TrackOption>> = _availableQualities.asStateFlow()

    private val _activeAudioDecoder = MutableStateFlow<String?>(null)
    val activeAudioDecoder: StateFlow<String?> = _activeAudioDecoder.asStateFlow()

    private val _playbackDiagnostics = MutableStateFlow(PlaybackDiagnostics())
    val playbackDiagnostics: StateFlow<PlaybackDiagnostics> = _playbackDiagnostics.asStateFlow()

    fun clearTrackSelections() {
        _availableAudioTracks.value = emptyList()
        _availableSubtitles.value = emptyList()
        _availableQualities.value = emptyList()
        _activeAudioDecoder.value = null
        _videoResolution.value = null
        _playbackDiagnostics.value = _playbackDiagnostics.value.copy(
            videoResolution = null,
            activeAudioDecoder = null
        )
    }

    fun clearErrorState() {
        _errorMessage.value = null
        _isBuffering.value = false
        _isPlaybackEnded.value = false
    }

    private val _videoResolution = MutableStateFlow<String?>(null)
    val videoResolution: StateFlow<String?> = _videoResolution.asStateFlow()

    private val _isPlaybackEnded = MutableStateFlow(false)
    val isPlaybackEnded: StateFlow<Boolean> = _isPlaybackEnded.asStateFlow()

    private var hasUnsupportedTrackError = false
    private var onRetryRequested: (() -> Unit)? = null
    private var onPlaybackFailedCallback: (() -> Unit)? = null
    private var onFailureSignalCallback: ((PlaybackFailureReason) -> Unit)? = null
    private var lastWorkingTrackSelectionParams: androidx.media3.common.TrackSelectionParameters? = null
    private var currentMediaSourceFactory: DefaultMediaSourceFactory? = null
    private var currentPlaybackUrl: String? = null
    private var currentInferredMimeType: String? = null
    private val currentExternalSubtitles = mutableListOf<ExternalSubtitleTrack>()
    private var pendingAutoSelectSubtitle: String? = null
    var onPlaybackEndedCallback: (() -> Unit)? = null

    private val _healthState = MutableStateFlow(PlaybackHealthState.IDLE)
    val healthState: StateFlow<PlaybackHealthState> = _healthState.asStateFlow()

    internal fun retryTracker(): LogicalPlaybackSessionRetryTracker = sessionRetryTracker

    data class ExternalSubtitleTrack(
        val name: String,
        val url: String,
        val language: String? = null
    )

    data class PlaybackSessionIdentity(
        val animeId: String,
        val seasonNumber: Int,
        val episodeId: String,
        val generation: Long
    )

    var onPositionUpdate: ((session: PlaybackSessionIdentity, positionMs: Long, durationMs: Long) -> Unit)? = null

    data class TrackOption(
        val id: String,
        val label: String,
        val isSelected: Boolean,
        val trackGroup: TrackGroup? = null,
        val trackIndex: Int = 0,
        val sampleMimeType: String? = null,
        val isEac3: Boolean = false,
        val decoderType: String? = null,
        val isSupported: Boolean = true
    )

    enum class PlaybackFailureCategory {
        HTTP, NETWORK_TIMEOUT, NETWORK, CONTENT_TYPE, CONTAINER, AUDIO_DECODER, DECODER, MANIFEST, OTHER
    }

    data class PlaybackDiagnostics(
        val providerName: String? = null,
        val sourceQuality: String? = null,
        val urlType: String? = null,
        val contentType: String? = null,
        val resolveDurationMs: Long = 0L,
        val videoResolution: String? = null,
        val videoCodec: String? = null,
        val activeVideoDecoder: String? = null,
        val frameRate: Float? = null,
        val droppedFrames: Long = 0L,
        val activeAudioDecoder: String? = null,
        val audioCodec: String? = null,
        val failureCategory: PlaybackFailureCategory? = null,
        val lastErrorMessage: String? = null,
        val ttfbMs: Long? = null,
        val bytesTransferred: Long = 0L,
        val throughputKbps: Long? = null,
        val lastHttpStatusCode: Int? = null,
        val supportsByteRanges: Boolean? = null,
        val retryCount: Int = 0,
        val healthState: PlaybackHealthState = PlaybackHealthState.IDLE,
        val cacheTier: String? = null,
        val configuredHeaderNames: List<String> = emptyList(),
        val startupToReadyMs: Long? = null,
        val rebufferCount: Int = 0,
        val totalRebufferMs: Long = 0L,
        val responseContentType: String? = null
    )

    /**
     * Stops any previously active episode playback immediately before resolving a new episode/source
     * while keeping the underlying ExoPlayer instance warm for instant episode switching.
     */
    fun stopActivePlaybackForSwitch() {
        resetPlaybackStateForSwitch(resetRetryBudget = true)
    }

    private fun resetPlaybackStateForSwitch(resetRetryBudget: Boolean) {
        playbackGeneration++
        tickerJob?.cancel()
        tickerJob = null
        if (activeRebufferStartedAtMs > 0L) {
            val dur = (MonotonicMetrics.nowMs() - activeRebufferStartedAtMs).coerceAtLeast(0L)
            metricsTracker.recordBufferingEvent(dur)
            activeRebufferStartedAtMs = 0L
        }
        networkTracker = null
        healthMonitor = null
        onRetryRequested = null
        onPlaybackFailedCallback = null
        onFailureSignalCallback = null
        lastWorkingTrackSelectionParams = null
        currentMediaSourceFactory = null
        currentPlaybackUrl = null
        currentInferredMimeType = null
        currentExternalSubtitles.clear()
        pendingAutoSelectSubtitle = null
        hasUnsupportedTrackError = false
        if (resetRetryBudget) {
            activeLogicalSessionKey = null
        }
        libVlcObserverJob?.cancel()
        libVlcObserverJob = null
        runCatching { libVlcAdapter?.stop() }
        _libVlcActive.value = false
        exoPlayer?.let { player ->
            activeSession?.let { onPositionUpdate?.invoke(it, player.currentPosition, player.duration) }
            activePlayerListener?.let { runCatching { player.removeListener(it) }; activePlayerListener = null }
            activeAnalyticsListener?.let { runCatching { player.removeAnalyticsListener(it) }; activeAnalyticsListener = null }
            runCatching {
                player.stop()
                player.clearMediaItems()
            }
        }
        activeSession = null
        _isPlaying.value = false
        _isBuffering.value = false
        _isPlaybackEnded.value = false
        _healthState.value = PlaybackHealthState.IDLE
        _currentPosition.value = 0L
        _duration.value = 0L
        _videoResolution.value = null
        _activeAudioDecoder.value = null
        _availableAudioTracks.value = emptyList()
        _availableSubtitles.value = emptyList()
        _availableQualities.value = emptyList()
        _errorMessage.value = null
    }

    private fun getOrCreateExoPlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }

            override fun buildAudioRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                audioSink: AudioSink,
                eventHandler: Handler,
                eventListener: AudioRendererEventListener,
                out: ArrayList<Renderer>
            ) {
                val ffmpegAvailable = isFfmpegLibraryAvailable()
                val selectiveSelector = createSelectiveMediaCodecSelector(
                    delegate = mediaCodecSelector,
                    preferFfmpegForExtendedCodecs = ffmpegAvailable
                )

                out.add(
                    MediaCodecAudioRenderer(
                        context,
                        selectiveSelector,
                        enableDecoderFallback,
                        eventHandler,
                        eventListener,
                        audioSink
                    )
                )

                if (ffmpegAvailable) {
                    try {
                        out.add(
                            FfmpegAudioRenderer(
                                eventHandler,
                                eventListener,
                                audioSink
                            )
                        )
                        Log.i(TAG, "FFmpeg software audio decoder registered in renderers pipeline.")
                    } catch (t: Throwable) {
                        Log.w(TAG, "FFmpeg audio decoder registration failed: ${t.message}")
                    }
                } else {
                    Log.w(TAG, "FFmpeg native library unavailable; falling back to platform audio decoders.")
                }
            }
        }.apply {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            setEnableDecoderFallback(true)
        }

        val loadControl = buildDefaultLoadControl()
        val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val created = ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        if (!hdPlaybackAllowed) {
            created.trackSelectionParameters = created.trackSelectionParameters
                .buildUpon()
                .setMaxVideoSize(854, 480)
                .build()
        }
        exoPlayer = created
        _exoPlayerInstance.value = created
        return created
    }

    @Volatile
    private var hdPlaybackAllowed: Boolean = false

    fun isHdQualityLabel(label: String): Boolean {
        val lower = label.lowercase()
        return lower.contains("720") || lower.contains("1080") || lower.contains("1440") ||
            lower.contains("2160") || lower.contains("4k") || lower.contains("fhd")
    }

    fun setHdPlaybackAllowed(allowed: Boolean) {
        hdPlaybackAllowed = allowed
        val player = exoPlayer ?: return
        val builder = player.trackSelectionParameters.buildUpon()
        if (allowed) {
            builder.clearVideoSizeConstraints()
        } else {
            builder.setMaxVideoSize(854, 480)
        }
        player.trackSelectionParameters = builder.build()
    }

    fun prewarm() {
        runCatching { getOrCreateExoPlayer() }
    }

    fun initializePlayer(
        directData: DirectPlayData,
        startPositionMs: Long = 0L,
        onPlaybackFailed: (() -> Unit)? = null,
        onRetryNeeded: () -> Unit,
        providerName: String? = null,
        sessionIdentity: PlaybackSessionIdentity? = null,
        sourceQuality: String? = null,
        resolveDurationMs: Long = 0L,
        isRecoveryAttempt: Boolean = false,
        onFailureSignal: ((PlaybackFailureReason) -> Unit)? = null,
        cacheTier: String? = null,
        externalSubtitles: List<ExternalSubtitleTrack> = emptyList()
    ): ExoPlayer {
        runCatching { com.example.feature.musicsports.playback.MusicPlaybackController.getInstance(context).pause() }
        resetPlaybackStateForSwitch(resetRetryBudget = !isRecoveryAttempt)
        val cleanPlaybackUrl = directData.playbackUrl.trim()
        val generation = playbackGeneration
        activeSession = sessionIdentity
        val logicalKey = buildLogicalSessionKey(sessionIdentity, directData.sourceId)
        val currentRetryCount = if (!isRecoveryAttempt || activeLogicalSessionKey != logicalKey) {
            activeLogicalSessionKey = logicalKey
            sessionRetryTracker.beginNewSession(logicalKey)
        } else {
            sessionRetryTracker.currentRetryCount(logicalKey)
        }
        onRetryRequested = onRetryNeeded
        onPlaybackFailedCallback = onPlaybackFailed
        onFailureSignalCallback = onFailureSignal
        hasUnsupportedTrackError = false
        _errorMessage.value = null
        _activeAudioDecoder.value = null
        _isPlaybackEnded.value = false
        _isBuffering.value = true
        _healthState.value = PlaybackHealthState.INITIAL_BUFFERING
        _duration.value = 0L
        _currentPosition.value = startPositionMs
        val providerDiagnostic = providerName?.replace(Regex("[\\r\\n\\t]"), " ")?.take(64) ?: "unknown"
        val scopeLabel = sessionIdentity?.let { "${it.animeId}:s${it.seasonNumber}:e${it.episodeId}" } ?: "player"
        val configuredHeaderNames = extractConfiguredHeaderNames(directData.headers)
        healthMonitor = PlaybackHealthMonitor(
            scopeKey = scopeLabel,
            sourceId = directData.sourceId,
            noProgressStallThresholdSec = STALL_NO_DATA_SECONDS,
            recentTransferWindowMs = RECENT_TRANSFER_WINDOW_MS
        )
        _playbackDiagnostics.value = PlaybackDiagnostics(
            providerName = providerDiagnostic,
            sourceQuality = sourceQuality,
            urlType = directData.urlType,
            contentType = directData.contentType,
            resolveDurationMs = resolveDurationMs.coerceAtLeast(0L),
            retryCount = currentRetryCount,
            healthState = PlaybackHealthState.INITIAL_BUFFERING,
            cacheTier = cacheTier,
            configuredHeaderNames = configuredHeaderNames
        )
        val tracker = PlaybackNetworkTracker { snap ->
            if (generation == playbackGeneration) {
                _playbackDiagnostics.value = _playbackDiagnostics.value.copy(
                    ttfbMs = snap.ttfbMs,
                    bytesTransferred = snap.bytesTransferred,
                    throughputKbps = snap.throughputKbps,
                    lastHttpStatusCode = snap.lastHttpStatusCode,
                    supportsByteRanges = snap.supportsByteRanges,
                    responseContentType = snap.responseContentType
                )
            }
        }
        networkTracker = tracker
        val prepareStartedAtMs = MonotonicMetrics.nowMs()
        val headerNamesSummary = configuredHeaderNames.joinToString(",").ifEmpty { "default_ua_only" }
        Log.i(
            TAG,
            "playback_start provider=$providerDiagnostic tier=${cacheTier ?: "unknown"} " +
                "backend_content_type=${directData.contentType ?: "unknown"} url_type=${directData.urlType} " +
                "headers=[$headerNamesSummary] session_retry=$currentRetryCount"
        )

        // Build pooled OkHttp DataSource with response-authorized safe headers and bounded timeouts
        val httpDataSourceFactory = buildStreamingHttpDataSourceFactory(
            headers = directData.headers,
            tracker = tracker,
            okHttpClient = NetworkModule.streamingOkHttpClient
        )

        // Configure universal DataSource (supporting redirects, files, content, http/https)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)

        // Configure Extractors for direct MKV/MP4/TS/WebM streams
        val extractorsFactory = DefaultExtractorsFactory().apply {
            setConstantBitrateSeekingEnabled(true)
        }

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        // Resolve container MIME type and build a per-stream MediaSource so headers never bleed across switches.
        val normalizedDirectData = if (cleanPlaybackUrl == directData.playbackUrl) {
            directData
        } else {
            directData.copy(playbackUrl = cleanPlaybackUrl)
        }
        val inferredMimeType = detectMimeType(normalizedDirectData)

        currentMediaSourceFactory = mediaSourceFactory
        currentPlaybackUrl = cleanPlaybackUrl
        currentInferredMimeType = inferredMimeType
        currentExternalSubtitles.clear()
        currentExternalSubtitles.addAll(externalSubtitles)

        val mediaItem = buildMediaItemWithSubtitles(cleanPlaybackUrl, inferredMimeType, currentExternalSubtitles)
        val mediaSource = mediaSourceFactory.createMediaSource(mediaItem)

        val player = getOrCreateExoPlayer()

        val analyticsListener = object : AnalyticsListener {
            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                if (generation != playbackGeneration || player !== exoPlayer) return
                Log.i(TAG, "Audio decoder initialized: $decoderName init_ms=${initializationDurationMs} provider=$providerDiagnostic")
                _activeAudioDecoder.value = decoderName
                _playbackDiagnostics.value = _playbackDiagnostics.value.copy(activeAudioDecoder = decoderName)
            }

            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                if (generation != playbackGeneration || player !== exoPlayer) return
                _playbackDiagnostics.value = _playbackDiagnostics.value.copy(activeVideoDecoder = decoderName)
            }

            override fun onVideoInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: androidx.media3.common.Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
            ) {
                if (generation != playbackGeneration || player !== exoPlayer) return
                _playbackDiagnostics.value = _playbackDiagnostics.value.copy(
                    videoCodec = format.sampleMimeType ?: format.codecs,
                    frameRate = format.frameRate.takeIf { it > 0f }
                )
            }

            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: androidx.media3.common.Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
            ) {
                if (generation != playbackGeneration || player !== exoPlayer) return
                _playbackDiagnostics.value = _playbackDiagnostics.value.copy(
                    audioCodec = format.sampleMimeType ?: format.codecs
                )
            }

            override fun onDroppedVideoFrames(
                eventTime: AnalyticsListener.EventTime,
                droppedFrames: Int,
                elapsedMs: Long
            ) {
                if (generation != playbackGeneration || player !== exoPlayer) return
                _playbackDiagnostics.value = _playbackDiagnostics.value.copy(
                    droppedFrames = _playbackDiagnostics.value.droppedFrames + droppedFrames.coerceAtLeast(0)
                )
            }
        }
        activeAnalyticsListener = analyticsListener
        player.addAnalyticsListener(analyticsListener)

        val playerListener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (generation != playbackGeneration || player !== exoPlayer) return
                val dur = player.duration
                if (dur > 0 && dur != C.TIME_UNSET) {
                    _duration.value = dur
                }
                val pos = player.currentPosition
                if (pos >= 0) {
                    _currentPosition.value = pos
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (generation != playbackGeneration || player !== exoPlayer) return
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        _isBuffering.value = true
                        val mon = healthMonitor
                        if (mon?.hasBecomeReady == true && activeRebufferStartedAtMs == 0L) {
                            activeRebufferStartedAtMs = MonotonicMetrics.nowMs()
                        }
                        mon?.onPlayerBufferingState()
                        mon?.let {
                            _playbackDiagnostics.value = _playbackDiagnostics.value.copy(
                                rebufferCount = it.rebufferCount,
                                totalRebufferMs = it.currentTotalRebufferDurationMs()
                            )
                        }
                    }
                    Player.STATE_READY -> {
                        _isBuffering.value = false
                        val mon = healthMonitor
                        val firstReadyTransition = mon != null && !mon.hasBecomeReady
                        if (activeRebufferStartedAtMs > 0L) {
                            val rebufMs = (MonotonicMetrics.nowMs() - activeRebufferStartedAtMs).coerceAtLeast(0L)
                            metricsTracker.recordBufferingEvent(rebufMs)
                            activeRebufferStartedAtMs = 0L
                        }
                        mon?.markReady()
                        _healthState.value = PlaybackHealthState.IDLE
                        sessionRetryTracker.onReadyStateReached()
                        if (!hasUnsupportedTrackError) {
                            _errorMessage.value = null
                        }
                        val dur = player.duration
                        if (dur > 0 && dur != C.TIME_UNSET) {
                            _duration.value = dur
                        }
                        val startupMs = if (firstReadyTransition) {
                            (MonotonicMetrics.nowMs() - prepareStartedAtMs).coerceAtLeast(0L)
                        } else {
                            _playbackDiagnostics.value.startupToReadyMs
                        }
                        if (firstReadyTransition && startupMs != null) {
                            metricsTracker.recordPlaybackStartLatency(startupMs)
                        }
                        // Retry budget belongs to the logical playback session; NEVER reset on STATE_READY.
                        val currentDiag = _playbackDiagnostics.value.copy(
                            healthState = PlaybackHealthState.IDLE,
                            retryCount = sessionRetryTracker.currentRetryCount(activeLogicalSessionKey),
                            startupToReadyMs = startupMs,
                            rebufferCount = mon?.rebufferCount ?: _playbackDiagnostics.value.rebufferCount,
                            totalRebufferMs = mon?.currentTotalRebufferDurationMs() ?: _playbackDiagnostics.value.totalRebufferMs
                        )
                        _playbackDiagnostics.value = currentDiag
                        if (firstReadyTransition) {
                            PlaybackDiagnosticsLogger.log(
                                type = PlaybackDiagnosticEventType.PLAYBACK_RESOLUTION_SUCCEEDED,
                                scopeKey = scopeLabel,
                                sourceId = directData.sourceId,
                                providerLabel = providerDiagnostic,
                                detail = "ready_ms=${startupMs ?: -1} tier=${cacheTier ?: "unknown"} ttfb_ms=${currentDiag.ttfbMs ?: -1} http=${currentDiag.lastHttpStatusCode ?: -1} range=${currentDiag.supportsByteRanges} content_type=${currentDiag.responseContentType ?: currentDiag.contentType ?: "unknown"}"
                            )
                        }
                        if (!player.isPlaying && player.playWhenReady) {
                            player.play()
                        }
                        extractTracks(player.currentTracks, providerDiagnostic)
                    }
                    Player.STATE_ENDED -> {
                        _isBuffering.value = false
                        _isPlaying.value = false
                        _isPlaybackEnded.value = true
                        _healthState.value = PlaybackHealthState.IDLE
                        onPlaybackEndedCallback?.invoke()
                    }
                    Player.STATE_IDLE -> {
                        _isBuffering.value = false
                    }
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (generation != playbackGeneration || player !== exoPlayer) return
                val dur = player.duration
                if (dur > 0 && dur != C.TIME_UNSET) {
                    _duration.value = dur
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (generation != playbackGeneration || player !== exoPlayer) return
                _isPlaying.value = isPlaying
                val dur = player.duration
                if (dur > 0 && dur != C.TIME_UNSET) {
                    _duration.value = dur
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (generation != playbackGeneration || player !== exoPlayer) return
                extractTracks(tracks, providerDiagnostic)
                val dur = player.duration
                if (dur > 0 && dur != C.TIME_UNSET) {
                    _duration.value = dur
                }
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                if (generation != playbackGeneration || player !== exoPlayer) return
                if (videoSize.height > 0) {
                    val resolution = "${videoSize.height}p"
                    _videoResolution.value = resolution
                    _playbackDiagnostics.value = _playbackDiagnostics.value.copy(videoResolution = resolution)
                    Log.i(TAG, "media3_video_resolution=${videoSize.height}p provider=$providerDiagnostic content_type=${directData.contentType ?: "unknown"}")
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (generation != playbackGeneration || player !== exoPlayer) return
                _isBuffering.value = false
                val failureCategory = classifyPlaybackError(error)
                val httpFailure = generateSequence(error as Throwable?) { it.cause }
                    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                    .firstOrNull()
                val requestId = httpFailure?.headerFields?.entries
                    ?.firstOrNull { it.key.equals("X-Request-ID", true) || it.key.equals("X-Correlation-ID", true) }
                    ?.value?.firstOrNull()
                val monitor = healthMonitor ?: PlaybackHealthMonitor()
                val (classifiedHealth, failureReason) = monitor.classifyError(
                    failureCategory = failureCategory,
                    httpStatusCode = httpFailure?.responseCode
                )
                _healthState.value = classifiedHealth
                _playbackDiagnostics.value = _playbackDiagnostics.value.copy(
                    failureCategory = failureCategory,
                    lastErrorMessage = error.localizedMessage ?: error.errorCodeName,
                    lastHttpStatusCode = httpFailure?.responseCode ?: _playbackDiagnostics.value.lastHttpStatusCode,
                    healthState = classifiedHealth
                )
                Log.e(
                    TAG,
                    "ExoPlayer failure category=$failureCategory health=$classifiedHealth reason=$failureReason " +
                        "code=${error.errorCode} http_status=${httpFailure?.responseCode ?: "none"} " +
                        "request_id=${requestId ?: "none"} provider=$providerDiagnostic " +
                        "content_type=${directData.contentType ?: "unknown"} url_type=${directData.urlType}"
                )

                // If track switching failed due to unsupported decoder on selected track, recover smoothly
                if (error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
                ) {
                    val prev = lastWorkingTrackSelectionParams
                    if (prev != null) {
                        Log.w(TAG, "Selected track decoder initialization failed. Reverting to previous working track.")
                        lastWorkingTrackSelectionParams = null
                        val currentPos = player.currentPosition
                        player.trackSelectionParameters = prev
                        _errorMessage.value = "Selected audio track format or codec is not supported on this device. Reverted to previous track."
                        if (currentPos > 0) {
                            player.seekTo(currentPos)
                        }
                        player.prepare()
                        player.play()
                        return
                    }
                }

                val formatOrCodecMsg = when (failureCategory) {
                    PlaybackFailureCategory.CONTENT_TYPE -> "Unsupported stream content type."
                    PlaybackFailureCategory.CONTAINER -> "Media container format is not supported on this device."
                    PlaybackFailureCategory.AUDIO_DECODER -> "Audio format or codec is not supported on this device."
                    PlaybackFailureCategory.DECODER -> "Video or audio codec is not supported on this device."
                    else -> null
                }

                val isRecoverableLinkFailure = failureReason == PlaybackFailureReason.HTTP_EXPIRED_OR_UNAUTHORIZED ||
                    failureReason == PlaybackFailureReason.TRANSIENT_NETWORK_ERROR

                if (onFailureSignalCallback != null) {
                    val nextAttempt = if (isRecoverableLinkFailure) {
                        sessionRetryTracker.consumeRetry(activeLogicalSessionKey)
                    } else {
                        null
                    }
                    if (nextAttempt != null) {
                        _playbackDiagnostics.value = _playbackDiagnostics.value.copy(retryCount = nextAttempt)
                    }
                    // Suppress brief error UI flash while automatic source fallback/recovery is running.
                    _errorMessage.value = null
                    _isBuffering.value = true
                    onFailureSignalCallback?.invoke(failureReason)
                } else {
                    val nextRetry = if (isRecoverableLinkFailure) {
                        sessionRetryTracker.consumeRetry(activeLogicalSessionKey)
                    } else {
                        null
                    }
                    if (nextRetry != null) {
                        _playbackDiagnostics.value = _playbackDiagnostics.value.copy(retryCount = nextRetry)
                        _errorMessage.value = null
                        _isBuffering.value = true
                        onRetryRequested?.invoke()
                    } else if (onPlaybackFailedCallback != null) {
                        _errorMessage.value = null
                        _isBuffering.value = true
                        onPlaybackFailedCallback?.invoke()
                    } else {
                        val msg = formatOrCodecMsg ?: when (failureCategory) {
                            PlaybackFailureCategory.HTTP -> "The stream request was rejected by the server (HTTP error)."
                            PlaybackFailureCategory.NETWORK_TIMEOUT -> "The stream request timed out. Check the connection and retry."
                            PlaybackFailureCategory.NETWORK -> "The stream could not be reached. Check the connection and retry."
                            PlaybackFailureCategory.MANIFEST -> "The HLS/DASH manifest could not be parsed."
                            PlaybackFailureCategory.OTHER -> "Playback failed. Please select another source."
                            else -> "Playback failed. Please select another source."
                        }
                        com.example.data.metrics.PlaybackDiagnosticsLogger.log(
                            event = com.example.data.metrics.PlaybackDiagnosticEvent.PLAYBACK_SESSION_FAILED,
                            animeId = activeSession?.animeId,
                            episodeId = activeSession?.episodeId,
                            reason = failureReason.name,
                            detail = msg
                        )
                        _errorMessage.value = msg
                    }
                }
            }
        }
        activePlayerListener = playerListener
        player.addListener(playerListener)

        // Configure playback parameters and media source after listeners are registered
        player.playWhenReady = true
        player.volume = 1.0f
        val preferredLangs = com.example.data.preferences.AudioPreferences.getInstance(context).getPreferredAudioLanguageCodes()
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .setPreferredAudioLanguages(*preferredLangs.toTypedArray())
            .build()
        player.setMediaSource(mediaSource, startPositionMs)
        player.prepare()
        player.play()

        startPositionTicker()
        return player
    }

    private fun buildMediaItemWithSubtitles(
        playbackUrl: String,
        inferredMimeType: String?,
        subtitles: List<ExternalSubtitleTrack>
    ): MediaItem {
        val builder = MediaItem.Builder().setUri(playbackUrl)
        if (subtitles.isNotEmpty()) {
            val subConfigs = subtitles.mapNotNull { sub ->
                val cleanUrl = sub.url.trim()
                val uri = when {
                    cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://") || cleanUrl.startsWith("file://") ->
                        Uri.parse(cleanUrl)
                    cleanUrl.startsWith("/") ->
                        Uri.fromFile(java.io.File(cleanUrl))
                    else -> return@mapNotNull null
                }
                val lowerUrl = cleanUrl.lowercase()
                val mime = when {
                    lowerUrl.contains(".vtt") -> MimeTypes.TEXT_VTT
                    lowerUrl.contains(".ass") || lowerUrl.contains(".ssa") -> MimeTypes.TEXT_SSA
                    else -> MimeTypes.APPLICATION_SUBRIP
                }
                MediaItem.SubtitleConfiguration.Builder(uri)
                    .setMimeType(mime)
                    .setLanguage(sub.language ?: sub.name)
                    .setLabel(sub.name)
                    .setSelectionFlags(0)
                    .build()
            }
            if (subConfigs.isNotEmpty()) {
                builder.setSubtitleConfigurations(subConfigs)
            }
        }
        if (inferredMimeType != null) {
            builder.setMimeType(inferredMimeType)
        }
        return builder.build()
    }

    fun attachExternalSubtitles(
        tracks: List<ExternalSubtitleTrack>,
        autoSelectHint: String? = null,
        forceSelect: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        val player = exoPlayer ?: return
        val factory = currentMediaSourceFactory ?: return
        val url = currentPlaybackUrl ?: return

        var changed = false
        for (t in tracks) {
            val clean = t.url.trim()
            if (clean.isBlank()) continue
            val existingIdx = currentExternalSubtitles.indexOfFirst { it.url.trim() == clean }
            if (existingIdx < 0) {
                currentExternalSubtitles.add(t)
                changed = true
            }
        }

        if (!autoSelectHint.isNullOrBlank()) {
            pendingAutoSelectSubtitle = autoSelectHint.trim()
        }

        if (!changed) {
            if (forceSelect && !autoSelectHint.isNullOrBlank()) {
                val match = findMatchingSubtitleOption(_availableSubtitles.value, autoSelectHint)
                if (match != null) {
                    pendingAutoSelectSubtitle = null
                    selectTrack(match)
                }
            }
            return
        }

        val savedPos = player.currentPosition.coerceAtLeast(0L)
        val shouldPlay = player.playWhenReady
        val mediaItem = buildMediaItemWithSubtitles(url, currentInferredMimeType, currentExternalSubtitles)
        val newSource = factory.createMediaSource(mediaItem)
        player.setMediaSource(newSource, savedPos)
        player.prepare()
        player.playWhenReady = shouldPlay
    }

    private fun findMatchingSubtitleOption(options: List<TrackOption>, hint: String): TrackOption? {
        val norm = hint.trim().lowercase()
        if (norm.isBlank()) return null
        return options.firstOrNull { opt ->
            opt.id.startsWith("sub_") && (
                opt.label.lowercase().contains(norm) ||
                    opt.label.equals(norm, ignoreCase = true)
                )
        } ?: options.firstOrNull { opt ->
            opt.id.startsWith("sub_") && norm.length >= 2 && opt.label.lowercase().startsWith(norm.take(2))
        }
    }

    private fun extractTracks(tracks: Tracks, providerDiagnostic: String) {
        val extracted = extractTracksFromMedia3(tracks, providerDiagnostic)

        extracted.selectedAudioDecoderLabel?.let { decoderLabel ->
            _activeAudioDecoder.value = decoderLabel
            _playbackDiagnostics.value = _playbackDiagnostics.value.copy(activeAudioDecoder = decoderLabel)
        }

        if (extracted.hasUnsupportedAudioOnly) {
            hasUnsupportedTrackError = true
            _errorMessage.value = "Audio format or codec is not supported on this device."
        } else if (hasUnsupportedTrackError && extracted.hasSupportedAudio) {
            hasUnsupportedTrackError = false
            _errorMessage.value = null
        }

        _availableAudioTracks.value = extracted.audioTracks
        _availableSubtitles.value = extracted.subtitleTracks
        _availableQualities.value = extracted.videoQualities

        val hint = pendingAutoSelectSubtitle
        if (!hint.isNullOrBlank()) {
            val match = findMatchingSubtitleOption(extracted.subtitleTracks, hint)
            if (match != null) {
                pendingAutoSelectSubtitle = null
                selectTrack(match)
            }
        }
    }

    fun selectTrack(option: TrackOption) {
        val player = exoPlayer ?: return
        when (option.id) {
            "auto_audio" -> {
                val preferredLangs = com.example.data.preferences.AudioPreferences.getInstance(context).getPreferredAudioLanguageCodes()
                lastWorkingTrackSelectionParams = player.trackSelectionParameters
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                    .setPreferredAudioLanguages(*preferredLangs.toTypedArray())
                    .build()
                hasUnsupportedTrackError = false
                _errorMessage.value = null
                _availableAudioTracks.value = _availableAudioTracks.value.map {
                    it.copy(isSelected = it.id == "auto_audio")
                }
            }
            "off_sub" -> {
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .build()
                _availableSubtitles.value = _availableSubtitles.value.map {
                    it.copy(isSelected = it.id == "off_sub")
                }
            }
            "auto_video" -> {
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    .build()
                _availableQualities.value = _availableQualities.value.map {
                    it.copy(isSelected = it.id == "auto_video")
                }
            }
            else -> {
                if (option.trackGroup != null) {
                    if (option.id.startsWith("audio_") && !option.isSupported) {
                        _errorMessage.value = "Audio format '${option.label}' is not supported on this device."
                        return
                    }
                    if (option.id.startsWith("video_") && !hdPlaybackAllowed && isHdQualityLabel(option.label)) {
                        android.widget.Toast.makeText(
                            context,
                            "720p & 1080p HD requires Premium or NP-VIP membership.",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        return
                    }
                    val override = TrackSelectionOverride(option.trackGroup, listOf(option.trackIndex))
                    val previousParams = player.trackSelectionParameters
                    if (option.id.startsWith("audio_")) {
                        lastWorkingTrackSelectionParams = previousParams
                    }
                    val builder = player.trackSelectionParameters.buildUpon()
                    if (option.id.startsWith("audio_")) {
                        builder.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    } else if (option.id.startsWith("sub_")) {
                        builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    }
                    builder.setOverrideForType(override)
                    try {
                        player.trackSelectionParameters = builder.build()
                        if (option.id.startsWith("audio_")) {
                            hasUnsupportedTrackError = false
                            _errorMessage.value = null
                            val decLabel = if (option.isEac3 || option.decoderType == "FFmpeg") {
                                "FFmpeg Audio Renderer (Software)"
                            } else {
                                "MediaCodec Hardware Audio Renderer"
                            }
                            _activeAudioDecoder.value = decLabel
                            _playbackDiagnostics.value = _playbackDiagnostics.value.copy(activeAudioDecoder = decLabel)
                            _availableAudioTracks.value = _availableAudioTracks.value.map {
                                it.copy(isSelected = it.id == option.id)
                            }
                        } else if (option.id.startsWith("sub_")) {
                            _availableSubtitles.value = _availableSubtitles.value.map {
                                it.copy(isSelected = it.id == option.id)
                            }
                        } else if (option.id.startsWith("video_")) {
                            _availableQualities.value = _availableQualities.value.map {
                                it.copy(isSelected = it.id == option.id)
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to apply track override: ${e.message}", e)
                        player.trackSelectionParameters = previousParams
                        _errorMessage.value = "Failed to switch track: ${e.message}"
                    }
                }
            }
        }
    }

    fun togglePlayPause() {
        if (_libVlcActive.value) {
            if (_isPlaying.value) libVlcAdapter?.pause() else libVlcAdapter?.play()
            return
        }
        val player = exoPlayer ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
    }

    fun seekTo(positionMs: Long) {
        if (_libVlcActive.value) {
            libVlcAdapter?.seekTo(positionMs)
            _currentPosition.value = positionMs.coerceAtLeast(0L)
            return
        }
        exoPlayer?.seekTo(positionMs.coerceAtLeast(0L))
        _currentPosition.value = positionMs
    }

    fun seekBy(offsetMs: Long) {
        if (_libVlcActive.value) {
            val dur = _duration.value.coerceAtLeast(0L)
            val newPos = (_currentPosition.value + offsetMs).let { if (dur > 0) it.coerceIn(0L, dur) else it.coerceAtLeast(0L) }
            libVlcAdapter?.seekTo(newPos)
            _currentPosition.value = newPos
            return
        }
        val player = exoPlayer ?: return
        val newPos = (player.currentPosition + offsetMs).coerceIn(0L, player.duration.coerceAtLeast(0L))
        player.seekTo(newPos)
        _currentPosition.value = newPos
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 3.0f)
        if (_libVlcActive.value) {
            libVlcAdapter?.setSpeed(clamped)
            _playbackSpeed.value = clamped
            return
        }
        exoPlayer?.playbackParameters = androidx.media3.common.PlaybackParameters(clamped, 1.0f)
        _playbackSpeed.value = clamped
    }

    fun resetSpeed() = setSpeed(1.0f)

    fun setAudioDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-5000L, 5000L)
        _audioDelayMs.value = clamped
        if (_libVlcActive.value) {
            libVlcAdapter?.setAudioDelayMs(clamped)
        }
    }

    fun resetAudioDelay() = setAudioDelayMs(0L)

    fun cycleResizeMode(): String {
        val next = when (_resizeMode.value) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        _resizeMode.value = next
        return when (next) {
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Fill"
            else -> "Fit"
        }
    }

    fun setResizeMode(mode: Int) {
        _resizeMode.value = mode
    }

    fun setSubtitleFontScale(scale: Float) {
        _subtitleFontScale.value = scale.coerceIn(0.75f, 1.5f)
    }

    private fun startPositionTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                exoPlayer?.let { player ->
                    val dur = player.duration
                    if (dur > 0 && dur != C.TIME_UNSET) {
                        _duration.value = dur
                    }
                    val pos = player.currentPosition
                    if (pos >= 0) {
                        _currentPosition.value = pos
                    }

                    val monitor = healthMonitor
                    if (monitor != null) {
                        val eval = monitor.evaluateTick(
                            isPlaying = player.isPlaying,
                            isBuffering = player.playbackState == Player.STATE_BUFFERING,
                            bytesTransferred = networkTracker?.totalBytesTransferred() ?: 0L,
                            bufferedPositionMs = player.bufferedPosition,
                            lastTransferAtMs = networkTracker?.lastTransferAtMs() ?: 0L
                        )
                        val totalRebufMs = monitor.currentTotalRebufferDurationMs()
                        if (_healthState.value != eval.state ||
                            _playbackDiagnostics.value.rebufferCount != monitor.rebufferCount ||
                            _playbackDiagnostics.value.totalRebufferMs != totalRebufMs
                        ) {
                            _healthState.value = eval.state
                            _playbackDiagnostics.value = _playbackDiagnostics.value.copy(
                                healthState = eval.state,
                                rebufferCount = monitor.rebufferCount,
                                totalRebufferMs = totalRebufMs
                            )
                        }
                        if (player.isPlaying) {
                            activeSession?.let { onPositionUpdate?.invoke(it, pos, _duration.value) }
                        } else if (eval.shouldTriggerStallRecovery) {
                            Log.w(
                                TAG,
                                "Playback stalled with zero byte/buffer progress for ${eval.noProgressSeconds}s. " +
                                    "Triggering bounded recovery."
                            )
                            val failureSignal = onFailureSignalCallback
                            if (failureSignal != null) {
                                _errorMessage.value = "Playback stalled without network progress. Recovering..."
                                failureSignal.invoke(PlaybackFailureReason.STALL_NO_PROGRESS)
                            } else if (onPlaybackFailedCallback != null) {
                                _errorMessage.value = "Playback stalled without network progress. Recovering..."
                                onPlaybackFailedCallback?.invoke()
                            } else {
                                _errorMessage.value = "Stream buffering stalled. Please try another source."
                            }
                        }
                    } else if (player.isPlaying) {
                        activeSession?.let { onPositionUpdate?.invoke(it, pos, _duration.value) }
                    }
                }
                delay(1000)
            }
        }
    }

    fun play() {
        exoPlayer?.play()
    }

    fun pause() {
        if (_libVlcActive.value) {
            libVlcAdapter?.pause()
            return
        }
        exoPlayer?.pause()
    }

    fun attachLibVlcVideoLayout(layout: org.videolan.libvlc.util.VLCVideoLayout) {
        val adapter = libVlcAdapter ?: com.example.playback.libvlc.LibVlcEngineAdapter(context).also {
            libVlcAdapter = it
        }
        adapter.attachVideoLayout(layout)
    }

    fun detachLibVlcVideoLayout() {
        libVlcAdapter?.detachVideoLayout()
    }

    fun startLibVlcPlayback(directData: DirectPlayData, startPositionMs: Long = 0L) {
        runCatching { exoPlayer?.stop() }
        val adapter = libVlcAdapter ?: com.example.playback.libvlc.LibVlcEngineAdapter(context).also {
            libVlcAdapter = it
        }
        _libVlcActive.value = true
        libVlcObserverJob?.cancel()
        libVlcObserverJob = CoroutineScope(Dispatchers.Main.immediate).launch {
            launch {
                adapter.state.collect { st ->
                    _isPlaying.value = st == com.example.playback.core.PlaybackEngineState.PLAYING
                    _isBuffering.value = st == com.example.playback.core.PlaybackEngineState.BUFFERING ||
                        st == com.example.playback.core.PlaybackEngineState.OPENING_MEDIA
                    _isPlaybackEnded.value = st == com.example.playback.core.PlaybackEngineState.ENDED
                }
            }
            launch { adapter.positionMs.collect { _currentPosition.value = it } }
            launch { adapter.durationMs.collect { _duration.value = it } }
            launch { adapter.error.collect { err -> _errorMessage.value = err?.message } }
        }
        val headerMap = directData.headers
            .filter { it.size >= 2 && it[0].isNotBlank() }
            .associate { it[0] to it[1] }
        adapter.prepare(
            com.example.playback.core.PlaybackRequest(
                mediaUri = directData.playbackUrl,
                requestHeaders = headerMap,
                startPositionMs = startPositionMs
            )
        )
    }

    fun release(resetRetryBudget: Boolean = true) {
        resetPlaybackStateForSwitch(resetRetryBudget = resetRetryBudget)
        libVlcObserverJob?.cancel()
        libVlcObserverJob = null
        libVlcAdapter?.release()
        libVlcAdapter = null
        _libVlcActive.value = false
        exoPlayer?.let { player ->
            runCatching { player.release() }
        }
        exoPlayer = null
        _exoPlayerInstance.value = null
    }

    private fun buildLogicalSessionKey(session: PlaybackSessionIdentity?, sourceId: String): String {
        val normSrc = sourceId.trim()
        return if (session != null) {
            "${session.animeId}|${session.seasonNumber}|${session.episodeId}|${session.generation}|$normSrc"
        } else {
            "direct|$normSrc"
        }
    }

    internal data class NetworkMetricsSnapshot(
        val ttfbMs: Long?,
        val bytesTransferred: Long,
        val throughputKbps: Long?,
        val lastHttpStatusCode: Int?,
        val supportsByteRanges: Boolean?,
        val responseContentType: String? = null
    )

    internal class PlaybackNetworkTracker(
        private val onUpdate: (NetworkMetricsSnapshot) -> Unit = {}
    ) {
        private val bytesTransferred = AtomicLong(0L)
        private val firstOpenNanos = AtomicLong(0L)
        private val firstByteNanos = AtomicLong(0L)
        private val lastTransferAt = AtomicLong(0L)
        private val ttfbMs = AtomicLong(-1L)
        private val lastStatus = AtomicInteger(-1)
        private val byteRangeSupport = AtomicInteger(-1) // -1 unknown, 0 false, 1 true
        private val hasBytes = AtomicBoolean(false)
        @Volatile
        private var responseContentType: String? = null

        fun onRequestStart() {
            firstOpenNanos.compareAndSet(0L, System.nanoTime())
        }

        fun onResponseHeaders(statusCode: Int, headers: Map<String, List<String>>) {
            if (statusCode > 0) {
                lastStatus.set(statusCode)
            }
            val acceptRanges = headers.entries.firstOrNull { it.key.equals("Accept-Ranges", ignoreCase = true) }
                ?.value?.joinToString(",")?.trim()?.lowercase()
            val hasContentRange = headers.keys.any { it.equals("Content-Range", ignoreCase = true) }
            val ct = headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                ?.value?.firstOrNull()?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() }
            if (ct != null) {
                responseContentType = ct
            }
            when {
                statusCode == 206 || hasContentRange || acceptRanges == "bytes" -> byteRangeSupport.set(1)
                acceptRanges == "none" -> byteRangeSupport.compareAndSet(-1, 0)
            }
            emitSnapshot()
        }

        fun onBytesRead(count: Int) {
            if (count <= 0) return
            val nowNanos = System.nanoTime()
            if (hasBytes.compareAndSet(false, true)) {
                firstByteNanos.set(nowNanos)
                val started = firstOpenNanos.get()
                if (started > 0L) {
                    ttfbMs.set(((nowNanos - started) / 1_000_000L).coerceAtLeast(0L))
                }
            }
            bytesTransferred.addAndGet(count.toLong())
            lastTransferAt.set(System.currentTimeMillis())
            emitSnapshot()
        }

        fun lastTransferAtMs(): Long = lastTransferAt.get()

        fun totalBytesTransferred(): Long = bytesTransferred.get()

        fun snapshot(): NetworkMetricsSnapshot {
            val total = bytesTransferred.get()
            val ttfb = ttfbMs.get().takeIf { it >= 0L }
            val startRead = firstByteNanos.get()
            val throughput = if (startRead > 0L && total > 0L) {
                val elapsedMs = ((System.nanoTime() - startRead) / 1_000_000L).coerceAtLeast(1L)
                (total * 8L) / elapsedMs // bits per ms == kbps
            } else null
            val status = lastStatus.get().takeIf { it > 0 }
            val rangeSupport = when (byteRangeSupport.get()) {
                1 -> true
                0 -> false
                else -> null
            }
            return NetworkMetricsSnapshot(
                ttfbMs = ttfb,
                bytesTransferred = total,
                throughputKbps = throughput,
                lastHttpStatusCode = status,
                supportsByteRanges = rangeSupport,
                responseContentType = responseContentType
            )
        }

        private fun emitSnapshot() {
            onUpdate(snapshot())
        }
    }

    internal class DiagnosticHttpDataSource(
        private val delegate: HttpDataSource,
        private val tracker: PlaybackNetworkTracker,
        private val signedCdnCookie: String? = null
    ) : HttpDataSource by delegate {
        override fun open(dataSpec: DataSpec): Long {
            if (!signedCdnCookie.isNullOrBlank() &&
                dataSpec.uri.scheme.equals("https", ignoreCase = true)
            ) {
                delegate.setRequestProperty("Cookie", signedCdnCookie)
            }
            tracker.onRequestStart()
            val length = delegate.open(dataSpec)
            tracker.onResponseHeaders(delegate.responseCode, delegate.responseHeaders)
            return length
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val read = delegate.read(buffer, offset, length)
            if (read > 0) {
                tracker.onBytesRead(read)
            }
            return read
        }
    }

    internal class DiagnosticHttpDataSourceFactory(
        private val delegateFactory: HttpDataSource.Factory,
        private val tracker: PlaybackNetworkTracker,
        private val signedCdnCookie: String? = null
    ) : HttpDataSource.Factory {
        override fun createDataSource(): HttpDataSource =
            DiagnosticHttpDataSource(delegateFactory.createDataSource(), tracker, signedCdnCookie)

        override fun setDefaultRequestProperties(defaultRequestProperties: Map<String, String>): HttpDataSource.Factory {
            delegateFactory.setDefaultRequestProperties(defaultRequestProperties)
            return this
        }
    }

    companion object {
        const val TAG = "PlayerManager"
        const val HTTP_CONNECT_TIMEOUT_MS = 8_000
        const val HTTP_READ_TIMEOUT_MS = 15_000
        const val MIN_BUFFER_MS = 12_000
        const val MAX_BUFFER_MS = 45_000
        const val BUFFER_FOR_PLAYBACK_MS = 350
        const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 750
        const val BACK_BUFFER_MS = 10_000
        const val STALL_NO_DATA_SECONDS = PlaybackHealthMonitor.DEFAULT_STALL_NO_PROGRESS_SECONDS
        const val RECENT_TRANSFER_WINDOW_MS = PlaybackHealthMonitor.DEFAULT_RECENT_TRANSFER_WINDOW_MS
        private const val DEFAULT_STREAM_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        fun buildDefaultLoadControl(): DefaultLoadControl =
            DefaultLoadControl.Builder()
                .setAllocator(DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE))
                .setBufferDurationsMs(
                    MIN_BUFFER_MS,
                    MAX_BUFFER_MS,
                    BUFFER_FOR_PLAYBACK_MS,
                    BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .setBackBuffer(BACK_BUFFER_MS, true)
                .build()

        internal fun extractConfiguredHeaderNames(headers: List<List<String>>): List<String> {
            val names = LinkedHashSet<String>()
            var hasUserAgent = false
            for (pair in headers) {
                if (pair.size < 2) continue
                val key = pair[0].trim()
                val value = pair[1]
                if (key.isEmpty() || value.contains('\r') || value.contains('\n') || isRedirectSensitiveHeader(key)) continue
                names.add(key)
                if (key.equals("User-Agent", ignoreCase = true)) hasUserAgent = true
                if (key.equals("Referer", ignoreCase = true)) names.add("Origin")
            }
            if (!hasUserAgent) names.add("User-Agent")
            return names.toList()
        }

        internal fun buildStreamingHttpDataSourceFactory(
            headers: List<List<String>>,
            tracker: PlaybackNetworkTracker,
            okHttpClient: OkHttpClient = NetworkModule.streamingOkHttpClient
        ): HttpDataSource.Factory {
            val rawHttpFactory = OkHttpDataSource.Factory(okHttpClient)
            val headerMap = LinkedHashMap<String, String>()
            var userAgentConfigured = false
            var signedCdnCookie: String? = null
            for (headerPair in headers) {
                if (headerPair.size >= 2) {
                    val key = headerPair[0].trim()
                    val value = headerPair[1].trim()
                    if (key.isEmpty() || value.isEmpty() || value.contains('\r') || value.contains('\n')) {
                        continue
                    }
                    if (key.equals("Cookie", ignoreCase = true) && isSignedCdnCookie(value)) {
                        signedCdnCookie = value
                        continue
                    }
                    if (isRedirectSensitiveHeader(key)) {
                        continue
                    }
                    if (key.equals("User-Agent", ignoreCase = true)) {
                        rawHttpFactory.setUserAgent(value)
                        userAgentConfigured = true
                    } else {
                        headerMap[key] = value
                        if (key.equals("Referer", ignoreCase = true) &&
                            headerMap.keys.none { it.equals("Origin", ignoreCase = true) }
                        ) {
                            runCatching {
                                val uri = Uri.parse(value)
                                if (uri.scheme != null && uri.host != null) {
                                    headerMap["Origin"] = "${uri.scheme}://${uri.host}"
                                }
                            }
                        }
                    }
                }
            }
            if (!userAgentConfigured) {
                rawHttpFactory.setUserAgent(DEFAULT_STREAM_USER_AGENT)
            }
            if (headerMap.isNotEmpty()) {
                rawHttpFactory.setDefaultRequestProperties(headerMap)
            }
            return DiagnosticHttpDataSourceFactory(rawHttpFactory, tracker, signedCdnCookie)
        }

        /**
         * Slow-but-progressing downloads NEVER trigger stall fallback or source rediscovery.
         * Only sustained zero-progress buffering reaches stall recovery.
         */
        internal fun shouldTriggerBufferingStallFallback(
            bufferingSeconds: Int,
            hasRecentTransfer: Boolean
        ): Boolean = !hasRecentTransfer && bufferingSeconds >= STALL_NO_DATA_SECONDS

        /** Recognizes signed CDN playback cookies (CloudFront / Google Cloud Edge-Cache-Cookie). */
        internal fun isSignedCdnCookie(value: String): Boolean =
            value.contains("CloudFront-", ignoreCase = true) ||
                value.contains("Edge-Cache-Cookie", ignoreCase = true) ||
                value.contains("urlprefix=", ignoreCase = true)

        /** Custom credential headers are not forwarded through uncontrolled CDN redirects. */
        fun isRedirectSensitiveHeader(headerName: String): Boolean {
            val name = headerName.trim().lowercase()
            val sensitiveTerms = listOf(
                "auth", "cookie", "token", "signature", "secret", "credential", "password", "key",
                "api-key", "api_key", "apikey", "access-key", "access_key", "private-key", "private_key"
            )
            return sensitiveTerms.any(name::contains)
        }

        fun classifyPlaybackError(error: PlaybackException): PlaybackFailureCategory {
            if (generateSequence(error as Throwable?) { it.cause }.any { it is java.net.SocketTimeoutException }) {
                return PlaybackFailureCategory.NETWORK_TIMEOUT
            }
            return when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> PlaybackFailureCategory.HTTP
                PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE -> PlaybackFailureCategory.CONTENT_TYPE
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> PlaybackFailureCategory.NETWORK
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED -> PlaybackFailureCategory.DECODER
                PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED -> PlaybackFailureCategory.AUDIO_DECODER
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> PlaybackFailureCategory.CONTAINER
                else -> {
                    val causes = generateSequence(error as Throwable?) { it.cause }
                    if (causes.any { it.javaClass.simpleName.contains("Manifest", ignoreCase = true) ||
                            it.javaClass.simpleName.contains("Parser", ignoreCase = true) }) {
                        PlaybackFailureCategory.MANIFEST
                    } else {
                        PlaybackFailureCategory.OTHER
                    }
                }
            }
        }

        /**
         * Infers MIME type from backend metadata (`contentType`, `urlType`), URI path, and
         * signed-storage `response-content-type` / `response-content-disposition` (`filename=...`) parameters.
         * Never guesses from generic arbitrary query params like `?file=...`.
         */
        fun detectMimeType(directData: DirectPlayData): String? {
            val urlType = directData.urlType.lowercase().trim()
            val contentType = directData.contentType?.lowercase() ?: ""
            val parsedUri = runCatching { Uri.parse(directData.playbackUrl) }.getOrNull()
            val path = parsedUri?.path.orEmpty().lowercase()

            return mimeTypeFromContentType(contentType)
                ?: when (urlType) {
                    "hls", "m3u8" -> MimeTypes.APPLICATION_M3U8
                    "dash", "mpd" -> MimeTypes.APPLICATION_MPD
                    "mkv", "matroska" -> MimeTypes.VIDEO_MATROSKA
                    "mp4" -> MimeTypes.VIDEO_MP4
                    "webm" -> MimeTypes.VIDEO_WEBM
                    else -> null
                }
                ?: mimeTypeFromFilename(path)
                ?: parsedUri?.getQueryParameter("response-content-type")?.lowercase()?.let(::mimeTypeFromContentType)
                ?: CloudflareD1DataSource.extractResponseDispositionFilename(directData.playbackUrl)
                    ?.lowercase()
                    ?.let(::mimeTypeFromFilename)
        }

        private fun mimeTypeFromContentType(contentType: String): String? = when {
            contentType.isBlank() -> null
            contentType.contains("mpegurl") || contentType.contains("m3u8") -> MimeTypes.APPLICATION_M3U8
            contentType.contains("dash") || contentType.contains("mpd") -> MimeTypes.APPLICATION_MPD
            contentType.contains("matroska") || contentType.contains("x-mkv") -> MimeTypes.VIDEO_MATROSKA
            contentType.contains("mp4") -> MimeTypes.VIDEO_MP4
            contentType.contains("webm") -> MimeTypes.VIDEO_WEBM
            else -> null
        }

        private fun mimeTypeFromFilename(name: String): String? = when {
            name.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
            name.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
            name.endsWith(".mkv") -> MimeTypes.VIDEO_MATROSKA
            name.endsWith(".mp4") -> MimeTypes.VIDEO_MP4
            name.endsWith(".webm") -> MimeTypes.VIDEO_WEBM
            else -> null
        }

        fun isFfmpegLibraryAvailable(): Boolean = runCatching {
            FfmpegLibrary.isAvailable()
        }.getOrDefault(false)

        /**
         * Identifies audio codecs that should be decoded via Media3 FFmpeg extension
         * (EAC3, EAC3-JOC, AC3, DTS, DTS-HD, TrueHD, ALAC, WMA, MP2), while leaving
         * AAC, MP3, Opus, FLAC, Vorbis, and PCM to Android's native MediaCodecAudioRenderer.
         */
        fun isFfmpegPreferredAudioMimeType(mimeType: String?): Boolean {
            if (mimeType.isNullOrBlank()) return false
            val norm = mimeType.trim().lowercase(java.util.Locale.ROOT)
            return isEac3MimeType(norm) ||
                norm == MimeTypes.AUDIO_AC3 ||
                norm == MimeTypes.AUDIO_DTS ||
                norm == MimeTypes.AUDIO_DTS_HD ||
                norm == MimeTypes.AUDIO_DTS_X ||
                norm == MimeTypes.AUDIO_TRUEHD ||
                norm == MimeTypes.AUDIO_MLAW ||
                norm == MimeTypes.AUDIO_ALAW ||
                norm == MimeTypes.AUDIO_MPEG_L2 ||
                norm == "audio/mp2" ||
                norm == MimeTypes.AUDIO_ALAC ||
                norm == "audio/ac3" ||
                norm == "audio/vnd.dts" ||
                norm == "audio/vnd.dts.hd" ||
                norm == "audio/true-hd" ||
                norm == "audio/x-ms-wma" ||
                norm == "audio/alac"
        }

        internal fun createSelectiveMediaCodecSelector(
            delegate: MediaCodecSelector = MediaCodecSelector.DEFAULT,
            preferFfmpegForExtendedCodecs: Boolean = isFfmpegLibraryAvailable()
        ): MediaCodecSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            if (preferFfmpegForExtendedCodecs && isFfmpegPreferredAudioMimeType(mimeType)) {
                emptyList()
            } else {
                delegate.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
            }
        }

        internal data class ExtractedTracksResult(
            val audioTracks: List<TrackOption>,
            val subtitleTracks: List<TrackOption>,
            val videoQualities: List<TrackOption>,
            val selectedAudioDecoderLabel: String?,
            val hasSupportedAudio: Boolean,
            val hasUnsupportedAudioOnly: Boolean
        )

        internal fun extractTracksFromMedia3(
            tracks: Tracks,
            providerDiagnostic: String = "stream"
        ): ExtractedTracksResult {
            val audioList = mutableListOf<TrackOption>()
            val subList = mutableListOf<TrackOption>()
            val qualityList = mutableListOf<TrackOption>()

            var anyAudioSelected = false
            var anySubSelected = false
            var anyVideoSelected = false
            var selectedDecoderLabel: String? = null

            for ((groupIndex, groupInfo) in tracks.groups.withIndex()) {
                val trackGroup = groupInfo.mediaTrackGroup
                val type = trackGroup.type

                for (i in 0 until trackGroup.length) {
                    val format = trackGroup.getFormat(i)
                    val isSelected = groupInfo.isTrackSelected(i)
                    val isSupported = groupInfo.isTrackSupported(i)
                    if (type == C.TRACK_TYPE_AUDIO || type == C.TRACK_TYPE_VIDEO) {
                        runCatching {
                            Log.i(
                                TAG,
                                "media3_track provider=${providerDiagnostic} type=${if (type == C.TRACK_TYPE_VIDEO) "video" else "audio"} " +
                                    "sample_mime=${format.sampleMimeType ?: "unknown"} codec=${format.codecs ?: "unknown"} supported=$isSupported"
                            )
                        }
                    }

                    when (type) {
                        C.TRACK_TYPE_AUDIO -> {
                            val lang = getDisplayLanguage(format.language, format.label)
                            val mime = format.sampleMimeType ?: ""
                            val isEac3 = isEac3MimeType(mime)
                            val isFfmpegCodec = isFfmpegPreferredAudioMimeType(mime)
                            val codec = codecDisplayName(mime)
                            val channelsStr = if (format.channelCount > 0) " (${format.channelCount}ch)" else ""
                            val decoderType = when {
                                !isSupported -> "Unsupported"
                                isFfmpegCodec -> "FFmpeg"
                                else -> "MediaCodec"
                            }
                            val decoderBadge = when {
                                !isSupported -> " [Unsupported]"
                                decoderType == "FFmpeg" -> " [FFmpeg]"
                                else -> ""
                            }
                            val label = (if (codec.isNotBlank()) "$lang ($codec$channelsStr)" else lang) + decoderBadge
                            val uniqueId = "audio_${groupIndex}_${i}"
                            if (isSelected && isSupported) {
                                anyAudioSelected = true
                                selectedDecoderLabel = if (decoderType == "FFmpeg") {
                                    "FFmpeg Audio Renderer (Software)"
                                } else {
                                    "MediaCodec Hardware Audio Renderer"
                                }
                            }
                            audioList.add(
                                TrackOption(
                                    id = uniqueId,
                                    label = label,
                                    isSelected = isSelected,
                                    trackGroup = trackGroup,
                                    trackIndex = i,
                                    sampleMimeType = mime,
                                    isEac3 = isEac3,
                                    decoderType = decoderType,
                                    isSupported = isSupported
                                )
                            )
                        }
                        C.TRACK_TYPE_TEXT -> {
                            val lang = getDisplayLanguage(format.language, format.label)
                            val uniqueId = "sub_${groupIndex}_${i}"
                            if (isSelected) anySubSelected = true
                            subList.add(TrackOption(uniqueId, lang, isSelected, trackGroup, i, isSupported = isSupported))
                        }
                        C.TRACK_TYPE_VIDEO -> {
                            if (format.height > 0) {
                                val label = "${format.height}p" + (if (format.frameRate > 0) " (${format.frameRate.toInt()}fps)" else "")
                                val uniqueId = "video_${groupIndex}_${i}"
                                if (isSelected) anyVideoSelected = true
                                qualityList.add(TrackOption(uniqueId, label, isSelected, trackGroup, i, isSupported = isSupported))
                            }
                        }
                    }
                }
            }

            val hasSupportedAudio = audioList.any { it.isSupported }
            val hasUnsupportedAudioOnly = audioList.isNotEmpty() && !hasSupportedAudio

            audioList.add(0, TrackOption("auto_audio", "Default Audio", isSelected = !anyAudioSelected, isSupported = hasSupportedAudio))
            subList.add(0, TrackOption("off_sub", "Subtitles Off", isSelected = !anySubSelected))
            qualityList.add(0, TrackOption("auto_video", "Auto Quality", isSelected = !anyVideoSelected))

            return ExtractedTracksResult(
                audioTracks = audioList,
                subtitleTracks = subList,
                videoQualities = qualityList,
                selectedAudioDecoderLabel = selectedDecoderLabel,
                hasSupportedAudio = hasSupportedAudio,
                hasUnsupportedAudioOnly = hasUnsupportedAudioOnly
            )
        }

        internal fun codecDisplayName(mime: String): String {
            val lower = mime.lowercase(java.util.Locale.ROOT)
            return when {
                isEac3MimeType(lower) -> "EAC3"
                lower.contains("ac3") -> "AC3"
                lower.contains("dts.hd") -> "DTS-HD"
                lower.contains("dts") -> "DTS"
                lower.contains("true-hd") || lower.contains("truehd") -> "TrueHD"
                lower.contains("mp4a") || lower.contains("aac") -> "AAC"
                lower.contains("opus") -> "OPUS"
                lower.contains("flac") -> "FLAC"
                lower.contains("vorbis") -> "VORBIS"
                lower == MimeTypes.AUDIO_MPEG || lower == "audio/mp3" -> "MP3"
                lower == MimeTypes.AUDIO_MPEG_L2 || lower == "audio/mp2" -> "MP2"
                lower.contains("alac") -> "ALAC"
                lower.contains("wma") -> "WMA"
                lower.contains("raw") -> "PCM"
                else -> lower.substringAfterLast('/').uppercase(java.util.Locale.ROOT)
            }
        }

        fun getDisplayLanguage(langCode: String?, formatLabel: String? = null): String {
            val raw = langCode?.trim()?.lowercase(java.util.Locale.ROOT)
            if (!raw.isNullOrEmpty() && raw != "und" && raw != "unknown") {
                val mapped = when (raw.substringBefore('-').substringBefore('_')) {
                    "jpn", "ja", "japanese" -> "Japanese"
                    "eng", "en", "english" -> "English"
                    "hin", "hi", "hindi" -> "Hindi"
                    "tam", "ta", "tamil" -> "Tamil"
                    "tel", "te", "telugu" -> "Telugu"
                    "spa", "es", "spanish" -> "Spanish"
                    "fre", "fra", "fr", "french" -> "French"
                    "ger", "deu", "de", "german" -> "German"
                    "kor", "ko", "korean" -> "Korean"
                    "chi", "zho", "zh", "chinese" -> "Chinese"
                    "por", "pt", "portuguese" -> "Portuguese"
                    "ita", "it", "italian" -> "Italian"
                    "rus", "ru", "russian" -> "Russian"
                    "ara", "ar", "arabic" -> "Arabic"
                    "ind", "id", "indonesian" -> "Indonesian"
                    "tha", "th", "thai" -> "Thai"
                    "vie", "vi", "vietnamese" -> "Vietnamese"
                    else -> null
                }
                if (mapped != null) return mapped
                val localeName = runCatching {
                    java.util.Locale.forLanguageTag(raw).getDisplayLanguage(java.util.Locale.ENGLISH)
                        .takeIf { it.isNotBlank() && !it.equals(raw, ignoreCase = true) }
                        ?.replaceFirstChar { c -> c.titlecase(java.util.Locale.ENGLISH) }
                }.getOrNull()
                if (!localeName.isNullOrBlank()) return localeName
                return langCode.trim().uppercase(java.util.Locale.ROOT)
            }
            val cleanLabel = formatLabel?.trim()?.takeIf { it.isNotEmpty() }
            return cleanLabel ?: "Audio"
        }

        /**
         * Checks whether a sample MIME type represents an EAC3 (Dolby Digital Plus) audio stream.
         * Supported MIME types include:
         * - "audio/eac3"
         * - "audio/eac3-joc"
         * - MimeTypes.AUDIO_E_AC3
         * - MimeTypes.AUDIO_E_AC3_JOC
         */
        fun isEac3MimeType(mimeType: String?): Boolean {
            if (mimeType == null) return false
            return mimeType.equals(MimeTypes.AUDIO_E_AC3, ignoreCase = true) ||
                   mimeType.equals(MimeTypes.AUDIO_E_AC3_JOC, ignoreCase = true) ||
                   mimeType.equals("audio/eac3", ignoreCase = true) ||
                   mimeType.equals("audio/eac3-joc", ignoreCase = true)
        }
    }
}
