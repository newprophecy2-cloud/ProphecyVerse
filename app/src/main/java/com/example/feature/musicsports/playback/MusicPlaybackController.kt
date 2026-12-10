package com.example.feature.musicsports.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.feature.musicsports.data.MusicTrack
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MusicRepeatMode { OFF, ALL, ONE }

data class MusicPlayerUiState(
    val currentTrack: MusicTrack? = null,
    val queue: List<MusicTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: MusicRepeatMode = MusicRepeatMode.OFF,
    val error: String? = null,
)

class MusicPlaybackController private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controller: MediaController? = null
    private var connectingFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private val pendingCallbacks = mutableListOf<(MediaController) -> Unit>()
    private var listenerAttached = false
    private var consecutiveErrors = 0
    private var tickerJob: Job? = null

    private val _state = MutableStateFlow(MusicPlayerUiState())
    val state: StateFlow<MusicPlayerUiState> = _state.asStateFlow()

    private val queueList = mutableListOf<MusicTrack>()

    private fun ensureController(onReady: (MediaController) -> Unit) {
        val existing = controller
        if (existing != null && existing.isConnected) {
            onReady(existing)
            return
        }
        pendingCallbacks.add(onReady)
        if (connectingFuture != null) return
        val token = SessionToken(appContext, ComponentName(appContext, MusicPlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        connectingFuture = future
        future.addListener({
            connectingFuture = null
            val ctrl = runCatching { future.get() }.getOrNull()
            if (ctrl == null) {
                pendingCallbacks.clear()
                _state.value = _state.value.copy(isBuffering = false, error = "Unable to connect audio service.")
                return@addListener
            }
            controller = ctrl
            if (!listenerAttached) {
                attachListener(ctrl)
                listenerAttached = true
            }
            val callbacks = pendingCallbacks.toList()
            pendingCallbacks.clear()
            callbacks.forEach { it(ctrl) }
        }, MoreExecutors.directExecutor())
    }

    private fun attachListener(ctrl: MediaController) {
        ctrl.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) consecutiveErrors = 0
                _state.value = _state.value.copy(isPlaying = isPlaying)
                if (isPlaying) startTicker() else tickerJob?.cancel()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                val dur = ctrl.duration.takeIf { it > 0 } ?: _state.value.durationMs
                _state.value = _state.value.copy(isBuffering = buffering, durationMs = dur)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = ctrl.currentMediaItemIndex
                val track = queueList.getOrNull(idx)
                val dur = ctrl.duration.takeIf { it > 0 } ?: ((track?.durationSec ?: 0) * 1000L)
                _state.value = _state.value.copy(
                    currentTrack = track,
                    currentIndex = idx,
                    durationMs = dur,
                    positionMs = 0L,
                    error = null,
                )
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                consecutiveErrors++
                if (consecutiveErrors <= 2 && ctrl.hasNextMediaItem()) {
                    _state.value = _state.value.copy(
                        isBuffering = true,
                        error = "Stream unavailable (${error.errorCodeName}). Trying next track..."
                    )
                    ctrl.seekToNextMediaItem()
                    ctrl.prepare()
                    ctrl.play()
                } else {
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        isBuffering = false,
                        error = "Unable to play track (${error.errorCodeName}). Please try another track.",
                    )
                }
            }
        })
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (true) {
                val ctrl = controller
                if (ctrl != null && ctrl.isConnected) {
                    val dur = ctrl.duration.takeIf { it > 0 } ?: _state.value.durationMs
                    _state.value = _state.value.copy(
                        positionMs = ctrl.currentPosition.coerceAtLeast(0L),
                        durationMs = dur,
                    )
                }
                delay(500L)
            }
        }
    }

    private fun toMediaItem(track: MusicTrack): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artistName)
            .setAlbumTitle(track.albumTitle)
            .apply {
                if (track.artworkUrl.isNotBlank()) {
                    setArtworkUri(Uri.parse(track.artworkUrl))
                }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(track.streamUrl)
            .setMediaMetadata(meta)
            .build()
    }

    fun playQueue(tracks: List<MusicTrack>, startIndex: Int = 0) {
        val playable = tracks.filter { it.streamUrl.isNotBlank() }
        if (playable.isEmpty()) {
            _state.value = _state.value.copy(error = "No playable audio stream available.")
            return
        }
        val safeIdx = startIndex.coerceIn(0, playable.lastIndex)
        queueList.clear()
        queueList.addAll(playable)
        val target = playable[safeIdx]
        _state.value = _state.value.copy(
            currentTrack = target,
            queue = playable.toList(),
            currentIndex = safeIdx,
            durationMs = (target.durationSec * 1000L).coerceAtLeast(0L),
            positionMs = 0L,
            error = null,
        )
        ensureController { ctrl ->
            ctrl.setMediaItems(playable.map { toMediaItem(it) }, safeIdx, 0L)
            ctrl.prepare()
            ctrl.play()
        }
    }

    fun addToQueue(track: MusicTrack) {
        if (track.streamUrl.isBlank()) return
        if (queueList.isEmpty()) {
            playQueue(listOf(track), 0)
            return
        }
        queueList.add(track)
        _state.value = _state.value.copy(queue = queueList.toList())
        ensureController { ctrl -> ctrl.addMediaItem(toMediaItem(track)) }
    }

    fun playNext(track: MusicTrack) {
        if (track.streamUrl.isBlank()) return
        if (queueList.isEmpty()) {
            playQueue(listOf(track), 0)
            return
        }
        val insertIdx = (_state.value.currentIndex + 1).coerceIn(0, queueList.size)
        queueList.add(insertIdx, track)
        _state.value = _state.value.copy(queue = queueList.toList())
        ensureController { ctrl -> ctrl.addMediaItem(insertIdx, toMediaItem(track)) }
    }

    fun removeFromQueue(index: Int) {
        if (index !in queueList.indices || index == _state.value.currentIndex) return
        queueList.removeAt(index)
        val newCur = queueList.indexOf(_state.value.currentTrack)
        _state.value = _state.value.copy(queue = queueList.toList(), currentIndex = newCur)
        ensureController { ctrl -> ctrl.removeMediaItem(index) }
    }

    fun pause() {
        val existing = controller
        if (existing != null && existing.isConnected && existing.isPlaying) {
            existing.pause()
        }
    }

    fun stop() {
        tickerJob?.cancel()
        val existing = controller
        if (existing != null && existing.isConnected) {
            existing.stop()
            existing.clearMediaItems()
        }
        _state.value = _state.value.copy(isPlaying = false, isBuffering = false, currentTrack = null)
    }

    fun setVolume(volume: Float) {
        ensureController { ctrl ->
            ctrl.volume = volume.coerceIn(0f, 1f)
        }
    }

    fun getVolume(): Float = controller?.volume ?: 1f

    fun togglePlayPause() {
        ensureController { ctrl ->
            if (ctrl.isPlaying) ctrl.pause() else ctrl.play()
        }
    }

    fun next() {
        ensureController { ctrl ->
            if (ctrl.hasNextMediaItem()) ctrl.seekToNextMediaItem()
        }
    }

    fun previous() {
        ensureController { ctrl ->
            if (ctrl.currentPosition > 3000L) ctrl.seekTo(0L)
            else if (ctrl.hasPreviousMediaItem()) ctrl.seekToPreviousMediaItem()
        }
    }

    fun seekTo(positionMs: Long) {
        ensureController { ctrl ->
            ctrl.seekTo(positionMs.coerceAtLeast(0L))
            _state.value = _state.value.copy(positionMs = positionMs.coerceAtLeast(0L))
        }
    }

    fun toggleShuffle() {
        val next = !_state.value.shuffleEnabled
        _state.value = _state.value.copy(shuffleEnabled = next)
        ensureController { ctrl -> ctrl.shuffleModeEnabled = next }
    }

    fun cycleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            MusicRepeatMode.OFF -> MusicRepeatMode.ALL
            MusicRepeatMode.ALL -> MusicRepeatMode.ONE
            MusicRepeatMode.ONE -> MusicRepeatMode.OFF
        }
        _state.value = _state.value.copy(repeatMode = next)
        ensureController { ctrl ->
            ctrl.repeatMode = when (next) {
                MusicRepeatMode.OFF -> Player.REPEAT_MODE_OFF
                MusicRepeatMode.ALL -> Player.REPEAT_MODE_ALL
                MusicRepeatMode.ONE -> Player.REPEAT_MODE_ONE
            }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: MusicPlaybackController? = null

        fun getInstance(context: Context): MusicPlaybackController {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: MusicPlaybackController(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
