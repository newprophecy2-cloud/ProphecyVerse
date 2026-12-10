package com.example.core.search

import android.content.Context
import com.example.data.local.AnimeEntry
import com.example.feature.musicsports.data.MusicSportsRepository
import com.example.feature.musicsports.data.MusicTrack
import com.example.feature.musicsports.data.SportsMatch
import com.example.feature.musicsports.data.SportsTeam
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.util.Locale
import kotlin.math.min

enum class UnifiedSearchCategory(val label: String) {
    ALL("All"),
    ANIME("Anime"),
    MOVIES("Movies"),
    SERIES("TV Series"),
    MUSIC("Music"),
    SPORTS("Sports"),
}

data class UnifiedMusicSportsResults(
    val tracks: List<MusicTrack> = emptyList(),
    val matches: List<SportsMatch> = emptyList(),
    val teams: List<SportsTeam> = emptyList(),
    val suggestions: List<String> = emptyList(),
)

object UnifiedSmartSearchEngine {

    private val searchCache = mutableMapOf<String, Pair<Long, UnifiedMusicSportsResults>>()

    fun normalize(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }

    /**
     * Scores how well [candidates] match [query], prioritizing exact matches,
     * prefix matches, substring/romanized token matches, and minor typo tolerance.
     */
    fun scoreMatch(query: String, candidates: List<String>): Int {
        val q = normalize(query)
        if (q.isBlank()) return 0
        val qTokens = q.split(" ").filter { it.length >= 2 }
        var best = 0
        for (raw in candidates) {
            val c = normalize(raw)
            if (c.isBlank()) continue
            if (c == q) return 1000
            if (c.startsWith(q)) best = maxOf(best, 850)
            else if (c.contains(q)) best = maxOf(best, 700)

            val cTokens = c.split(" ").filter { it.isNotBlank() }
            var tokenScore = 0
            for (qt in qTokens) {
                for (ct in cTokens) {
                    if (ct == qt) {
                        tokenScore += 120
                        break
                    } else if (ct.startsWith(qt) || qt.startsWith(ct)) {
                        tokenScore += 80
                        break
                    } else if (qt.length >= 4 && levenshtein(qt, ct) <= 2) {
                        tokenScore += 55
                        break
                    }
                }
            }
            best = maxOf(best, tokenScore)
        }
        return best
    }

    fun rankAnimeResults(query: String, items: List<AnimeEntry>): List<AnimeEntry> {
        if (query.isBlank()) return items
        return items.sortedByDescending { entry ->
            scoreMatch(
                query,
                listOfNotNull(
                    entry.titleEnglish,
                    entry.titleRomaji,
                    entry.titleNative
                )
            )
        }
    }

    suspend fun searchMusicAndSports(context: Context, query: String): UnifiedMusicSportsResults = coroutineScope {
        val key = normalize(query)
        if (key.length < 2) return@coroutineScope UnifiedMusicSportsResults()
        val cached = searchCache[key]
        if (cached != null && (System.currentTimeMillis() - cached.first) < 60_000L) {
            return@coroutineScope cached.second
        }
        val repo = MusicSportsRepository(context.applicationContext)
        val musicDeferred = async { repo.searchMusic(query).getOrNull()?.first.orEmpty() }
        val sportsHomeDeferred = async { repo.fetchSportsHome().getOrNull()?.first }
        val teamsDeferred = async { repo.searchTeams(query) }

        val tracks = musicDeferred.await()
            .sortedByDescending { scoreMatch(query, listOf(it.title, it.artistName, it.albumTitle)) }
            .take(12)

        val sportsHome = sportsHomeDeferred.await()
        val allMatches = (sportsHome?.live.orEmpty() + sportsHome?.upcoming.orEmpty() + sportsHome?.results.orEmpty())
        val matchedGames = allMatches.mapNotNull { m ->
            val sc = scoreMatch(query, listOf(m.homeTeam, m.awayTeam, m.competition, m.sport))
            if (sc >= 55) sc to m else null
        }.sortedByDescending { it.first }.map { it.second }.take(10)

        val teams = teamsDeferred.await()
            .sortedByDescending { scoreMatch(query, listOf(it.name, it.league, it.sport)) }
            .take(8)

        val suggestions = if (tracks.isEmpty() && matchedGames.isEmpty() && teams.isEmpty()) {
            listOf("Champions League", "Premier League", "Lo-Fi", "Anime OST", "Bangla", "Cricket")
        } else emptyList()

        val result = UnifiedMusicSportsResults(
            tracks = tracks,
            matches = matchedGames,
            teams = teams,
            suggestions = suggestions,
        )
        searchCache[key] = System.currentTimeMillis() to result
        result
    }
}
