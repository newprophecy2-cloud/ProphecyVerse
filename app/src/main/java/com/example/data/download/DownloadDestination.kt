package com.example.data.download

enum class DownloadDestination {
    INTERNAL_APP_STORAGE,
    PUBLIC_MEDIA_STORAGE
}

object DownloadUiStatus {
    const val PUBLIC_MOVIES_RELATIVE_PATH = "Movies/ProphecyVerse/"
    const val PUBLIC_MOVIES_SUCCESS_MESSAGE = "Video saved to Movies/ProphecyVerse"
    const val PUBLIC_PICTURES_RELATIVE_PATH = "Pictures/ProphecyVerse/"

    fun labelFor(rawStatus: String?): String = when (rawStatus?.trim()?.uppercase()) {
        "QUEUED", "PENDING_RESOLUTION", "WAITING_FOR_SOURCE" -> "Queued"
        "RESUMING" -> "Download Resuming"
        "DOWNLOADING" -> "Downloading"
        "VERIFYING" -> "Verifying File"
        "PAUSED" -> "Download Paused"
        "CANCELLED" -> "Download Cancelled"
        "SAVING_TO_STORAGE" -> "Saving to Mobile Storage"
        "COMPLETED" -> "Download Completed"
        "FAILED" -> "Download Failed"
        else -> rawStatus?.ifBlank { "Queued" } ?: "Queued"
    }
}
