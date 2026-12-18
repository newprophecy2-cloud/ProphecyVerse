package com.example.feature.musicsports.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicDownloadManagerTest {

    @Test
    fun `validateDownloadableAudioUrl accepts direct https audio url`() {
        assertNull(MusicDownloadManager.validateDownloadableAudioUrl("https://cdn.example.com/audio/track123.mp3"))
        assertNull(MusicDownloadManager.validateDownloadableAudioUrl("https://cdn.example.com/audio/track123.m4a?token=abc"))
    }

    @Test
    fun `validateDownloadableAudioUrl rejects empty, non-https, and playlist stream urls`() {
        assertNotNull(MusicDownloadManager.validateDownloadableAudioUrl(""))
        assertNotNull(MusicDownloadManager.validateDownloadableAudioUrl("http://cdn.example.com/track.mp3"))
        assertNotNull(MusicDownloadManager.validateDownloadableAudioUrl("https://cdn.example.com/live/master.m3u8?token=1"))
        assertNotNull(MusicDownloadManager.validateDownloadableAudioUrl("https://cdn.example.com/live/manifest.mpd"))
    }

    @Test
    fun `isUnsupportedStreamContentType rejects html and streaming manifests`() {
        assertTrue(MusicDownloadManager.isUnsupportedStreamContentType("text/html; charset=utf-8"))
        assertTrue(MusicDownloadManager.isUnsupportedStreamContentType("application/vnd.apple.mpegurl"))
        assertTrue(MusicDownloadManager.isUnsupportedStreamContentType("application/dash+xml"))
        assertTrue(MusicDownloadManager.isUnsupportedStreamContentType("application/json"))
        assertFalse(MusicDownloadManager.isUnsupportedStreamContentType("audio/mpeg"))
        assertFalse(MusicDownloadManager.isUnsupportedStreamContentType("audio/mp4"))
    }

    @Test
    fun `inferAudioExtension detects common audio formats`() {
        assertEquals("m4a", MusicDownloadManager.inferAudioExtension("https://cdn.example.com/a.m4a", "audio/mp4"))
        assertEquals("aac", MusicDownloadManager.inferAudioExtension("https://cdn.example.com/a.aac", "audio/aac"))
        assertEquals("ogg", MusicDownloadManager.inferAudioExtension("https://cdn.example.com/a.ogg", "audio/ogg"))
        assertEquals("flac", MusicDownloadManager.inferAudioExtension("https://cdn.example.com/a.flac", "audio/flac"))
        assertEquals("mp3", MusicDownloadManager.inferAudioExtension("https://cdn.example.com/stream?id=1", "audio/mpeg"))
    }

    @Test
    fun `sanitizeTrackKey strips unsafe filename characters`() {
        val sanitized = MusicDownloadManager.sanitizeTrackKey("../deezer:track/123?foo=bar")
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains(":"))
    }
}
