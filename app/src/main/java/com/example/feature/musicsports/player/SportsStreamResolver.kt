package com.example.feature.musicsports.player

import com.example.feature.musicsports.data.MusicSportsRepository
import com.example.feature.musicsports.data.SportsStream
import com.example.feature.musicsports.data.StreamAvailability

class SportsStreamResolver(private val repository: MusicSportsRepository) {

    suspend fun resolveStream(stream: SportsStream): Result<SportsStream> {
        if (stream.authorizationStatus != "verified") {
            return Result.failure(IllegalStateException("Stream source is not authorized."))
        }
        if (stream.availability == StreamAvailability.OFFLINE || stream.availability == StreamAvailability.EXPIRED) {
            return Result.failure(IllegalStateException("Stream is ${stream.availability.name.lowercase()}."))
        }
        val directUrl = stream.streamUrl
        if (!directUrl.isNullOrBlank() && directUrl.startsWith("https://")) {
            return Result.success(stream)
        }
        return repository.resolveStreamPlayback(stream.streamId)
    }

    fun selectNextFallback(
        streams: List<SportsStream>,
        failedStreamIds: Set<String>
    ): SportsStream? {
        return streams.firstOrNull {
            it.streamId !in failedStreamIds &&
                it.authorizationStatus == "verified" &&
                it.availability == StreamAvailability.AVAILABLE
        }
    }
}
