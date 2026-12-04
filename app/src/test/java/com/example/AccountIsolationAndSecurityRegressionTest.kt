package com.example

import com.example.data.firebase.AppUser
import com.example.data.firebase.AuthManager
import com.example.data.firebase.DownloadEligibility
import com.example.data.firebase.SessionStatus
import com.example.data.firebase.UserProfile
import com.example.data.local.DownloadEntry
import com.example.data.local.LocalProfile
import com.example.data.local.PlaybackHistory
import com.example.data.local.WatchlistEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountIsolationAndSecurityRegressionTest {

    @Test
    fun `entities default to guest ownerId and preserve explicit account ownership`() {
        val guestHistory = PlaybackHistory(
            id = "history_guest_anime1",
            animeId = "anime1",
            episodeId = "ep1",
            seasonNumber = 1,
            episodeNumber = 1
        )
        val userAHistory = guestHistory.copy(id = "history_userA_anime1", ownerId = "userA")
        val userBWatchlist = WatchlistEntry(animeId = "anime1", status = "WATCHING", ownerId = "userB")
        val userADownload = DownloadEntry(
            id = "ep1",
            animeId = "anime1",
            animeTitle = "Solo Leveling",
            seasonNumber = 1,
            episodeNumber = 1,
            downloadStatus = "COMPLETED",
            ownerId = "userA"
        )
        val userBProfile = LocalProfile(id = "profile_userB", ownerId = "userB")

        assertEquals("guest", guestHistory.ownerId)
        assertEquals("userA", userAHistory.ownerId)
        assertEquals("userB", userBWatchlist.ownerId)
        assertEquals("userA", userADownload.ownerId)
        assertEquals("userB", userBProfile.ownerId)
    }

    @Test
    fun `download eligibility rejects guest and suspended accounts`() {
        val guestRes = AuthManager.evaluateDownloadEligibility(
            user = null,
            profile = UserProfile(uid = "guest_1", isAnonymous = true)
        )
        assertTrue(guestRes is DownloadEligibility.RequiresLogin)

        val suspendedRes = AuthManager.evaluateDownloadEligibility(
            user = AppUser(uid = "u1", email = "u1@test.com", isAnonymous = false),
            profile = UserProfile(uid = "u1", isAnonymous = false, status = "suspended", suspensionReason = "Abuse")
        )
        assertTrue(suspendedRes is DownloadEligibility.Suspended)

        val eligibleRes = AuthManager.evaluateDownloadEligibility(
            user = AppUser(uid = "u1", email = "u1@test.com", isAnonymous = false),
            profile = UserProfile(uid = "u1", isAnonymous = false, status = "active", downloadBlocked = false)
        )
        assertTrue(eligibleRes is DownloadEligibility.Eligible)
    }

    @Test
    fun `session status enum covers all lifecycle states`() {
        val states = SessionStatus.values().map { it.name }.toSet()
        assertEquals(
            setOf("GUEST", "AUTHENTICATED", "SESSION_EXPIRED", "SESSION_REFRESHING", "LOGGED_OUT"),
            states
        )
    }
}
