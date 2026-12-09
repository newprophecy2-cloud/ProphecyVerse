package com.example.feature.musicsports.player

import androidx.media3.common.PlaybackException

sealed class SportsPlayerState {
    data object Idle : SportsPlayerState()
    data object Loading : SportsPlayerState()
    data object Buffering : SportsPlayerState()
    data object Playing : SportsPlayerState()
    data object Paused : SportsPlayerState()
    data class RecoverableError(val message: String, val canRetry: Boolean = true) : SportsPlayerState()
    data class StreamExpired(val message: String = "Playback authorization expired. Refreshing...") : SportsPlayerState()
    data class StreamOffline(val message: String = "Broadcast stream is currently offline.") : SportsPlayerState()
    data class MatchFinished(val message: String = "This match has finished.") : SportsPlayerState()
}

object SportsPlayerErrorHandler {
    fun mapPlaybackException(error: PlaybackException): SportsPlayerState {
        val code = error.errorCode
        val msg = error.message?.lowercase().orEmpty()
        return when {
            msg.contains("403") || msg.contains("401") || msg.contains("410") || msg.contains("expired") ->
                SportsPlayerState.StreamExpired("Stream authorization expired. Tap Retry to refresh.")
            code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                SportsPlayerState.RecoverableError("Network connection interrupted. Check your internet and retry.")
            code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                code == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                SportsPlayerState.StreamOffline("This stream source is currently offline or unavailable.")
            else ->
                SportsPlayerState.RecoverableError("Playback error (${error.errorCodeName}). Tap Retry or switch source.")
        }
    }
}
