package com.example.feature.musicsports.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.feature.musicsports.data.SportsStream
import com.example.feature.musicsports.data.StreamFormat
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class SportsPlaybackManager(private val context: Context) {

    private var exoPlayer: ExoPlayer? = null
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getOrCreatePlayer(headers: Map<String, String> = emptyMap()): ExoPlayer {
        val existing = exoPlayer
        if (existing != null && headers.isEmpty()) return existing
        existing?.release()

        val dataSourceFactory = OkHttpDataSource.Factory(httpClient).apply {
            if (headers.isNotEmpty()) {
                setDefaultRequestProperties(headers)
            }
        }
        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .also { exoPlayer = it }
    }

    fun playStream(stream: SportsStream): ExoPlayer {
        val url = stream.streamUrl ?: throw IllegalArgumentException("Missing stream URL")
        val player = getOrCreatePlayer(stream.headers)
        val mimeType = when (stream.format) {
            StreamFormat.HLS -> MimeTypes.APPLICATION_M3U8
            StreamFormat.DASH -> MimeTypes.APPLICATION_MPD
            StreamFormat.MP4 -> MimeTypes.VIDEO_MP4
            StreamFormat.OTHER -> null
        }
        val itemBuilder = MediaItem.Builder().setUri(url)
        if (mimeType != null) {
            itemBuilder.setMimeType(mimeType)
        }
        player.setMediaItem(itemBuilder.build())
        player.prepare()
        player.playWhenReady = true
        return player
    }

    fun release() {
        exoPlayer?.release()
        exoPlayer = null
    }
}
