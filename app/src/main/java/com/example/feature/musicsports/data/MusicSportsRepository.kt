package com.example.feature.musicsports.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.example.data.cloudflare.CloudflareApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class MusicSportsRepository(private val appContext: Context) {

    private val prefs = appContext.getSharedPreferences("pv_music_sports_cache", Context.MODE_PRIVATE)

    private data class CachedSearchEntry(
        val result: Triple<List<MusicTrack>, List<MusicArtist>, List<MusicAlbum>>,
        val storedAtMs: Long,
    )

    private val searchCacheLock = Any()
    private val searchCache = object : LinkedHashMap<String, CachedSearchEntry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSearchEntry>?): Boolean = size > 30
    }

    suspend fun fetchConfig(): MusicSportsConfig = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/config/music-sports", authenticated = false)
        }.getOrNull()
        if (raw != null && raw.optBoolean("success", false)) {
            prefs.edit().putString("cfg_json", raw.toString()).apply()
            return@withContext parseConfig(raw.optJSONObject("data"))
        }
        val cached = prefs.getString("cfg_json", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        parseConfig(cached?.optJSONObject("data"))
    }

    suspend fun getCachedMusicHome(): MusicHomeData? = withContext(Dispatchers.IO) {
        val cached = prefs.getString("music_home_json", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return@withContext null
        val parsed = parseMusicHome(cached.optJSONObject("data"))
        if (parsed.trending.isNotEmpty() || parsed.sections.isNotEmpty()) parsed else null
    }

    suspend fun fetchMusicHome(): Result<Pair<MusicHomeData, Boolean>> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/music/home", authenticated = false)
        }.getOrNull()
        if (raw != null && raw.optBoolean("success", false)) {
            val parsed = parseMusicHome(raw.optJSONObject("data"))
            if (parsed.trending.isNotEmpty() || parsed.sections.isNotEmpty()) {
                prefs.edit().putString("music_home_json", raw.toString()).apply()
                return@withContext Result.success(parsed to false)
            }
        }
        val cached = prefs.getString("music_home_json", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (cached != null) {
            return@withContext Result.success(parseMusicHome(cached.optJSONObject("data")) to true)
        }
        Result.failure(IllegalStateException("Unable to load Music catalog. Please check your connection."))
    }

    suspend fun searchMusic(query: String): Result<Triple<List<MusicTrack>, List<MusicArtist>, List<MusicAlbum>>> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) return@withContext Result.success(Triple(emptyList(), emptyList(), emptyList()))
            val cacheKey = clean.lowercase()
            val now = System.currentTimeMillis()
            synchronized(searchCacheLock) {
                val hit = searchCache[cacheKey]
                if (hit != null && (now - hit.storedAtMs) < 5 * 60_000L) {
                    return@withContext Result.success(hit.result)
                }
            }
            val raw = runCatching {
                CloudflareApiClient.get(appContext, "/api/v1/music/search?q=${Uri.encode(clean)}", authenticated = false)
            }.getOrNull()
            if (raw != null && raw.optBoolean("success", false)) {
                val d = raw.optJSONObject("data") ?: JSONObject()
                val tracks = parseTracks(d.optJSONArray("tracks"))
                val artists = parseArtists(d.optJSONArray("artists"))
                val albums = parseAlbums(d.optJSONArray("albums"))
                val result = Triple(tracks, artists, albums)
                if (tracks.isNotEmpty() || artists.isNotEmpty() || albums.isNotEmpty()) {
                    synchronized(searchCacheLock) {
                        searchCache[cacheKey] = CachedSearchEntry(result, System.currentTimeMillis())
                    }
                }
                return@withContext Result.success(result)
            }
            Result.failure(IllegalStateException("Music search unavailable right now."))
        }

    suspend fun fetchTrackDetailsAndLyrics(trackId: String): Pair<MusicTrack?, MusicLyrics> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/music/tracks/${Uri.encode(trackId)}", authenticated = false)
        }.getOrNull() ?: return@withContext null to MusicLyrics()
        val d = raw.optJSONObject("data") ?: return@withContext null to MusicLyrics()
        val track = d.optJSONObject("track")?.let { parseTrack(it) }
        val lObj = d.optJSONObject("lyrics")
        val lyrics = MusicLyrics(
            plain = lObj?.optString("plain")?.takeIf { it.isNotBlank() && it != "null" },
            synced = lObj?.optString("synced")?.takeIf { it.isNotBlank() && it != "null" },
        )
        track to lyrics
    }

    suspend fun resolveAuthorizedPlaybackUrl(track: MusicTrack): Result<String> = withContext(Dispatchers.IO) {
        if (track.playbackType == PlaybackCapabilityType.FULL_LOCAL && track.streamUrl.isNotBlank()) {
            return@withContext Result.success(track.streamUrl)
        }
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/music/playback/${Uri.encode(track.id)}", authenticated = true)
        }.getOrNull()
        if (raw != null && raw.optBoolean("success", false)) {
            val stream = raw.optJSONObject("data")?.optString("streamUrl", "")?.trim().orEmpty()
            if (stream.startsWith("http://") || stream.startsWith("https://")) {
                return@withContext Result.success(stream)
            }
        }
        if (track.streamUrl.startsWith("http://") || track.streamUrl.startsWith("https://")) {
            return@withContext Result.success(track.streamUrl)
        }
        val errMsg = raw?.optJSONObject("error")?.optString("message") ?: "No authorized playback available."
        Result.failure(IllegalStateException(errMsg))
    }

    suspend fun fetchAlbum(albumId: String): Result<Pair<MusicAlbum, List<MusicTrack>>> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/music/albums/${Uri.encode(albumId)}", authenticated = false)
        }.getOrNull()
        val d = raw?.optJSONObject("data")
        if (raw?.optBoolean("success", false) == true && d != null) {
            val album = MusicAlbum(
                id = d.optString("id", albumId),
                title = d.optString("title", "Album"),
                artistName = d.optString("artistName", ""),
                artworkUrl = d.optString("artworkUrl", ""),
                releaseDate = d.optString("releaseDate", ""),
            )
            return@withContext Result.success(album to parseTracks(d.optJSONArray("tracks")))
        }
        Result.failure(IllegalStateException("Album unavailable"))
    }

    suspend fun fetchArtist(artistId: String): Result<Pair<MusicArtist, List<MusicTrack>>> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/music/artists/${Uri.encode(artistId)}", authenticated = false)
        }.getOrNull()
        val d = raw?.optJSONObject("data")
        if (raw?.optBoolean("success", false) == true && d != null) {
            val artist = MusicArtist(
                id = d.optString("id", artistId),
                name = d.optString("name", "Artist"),
                artworkUrl = d.optString("artworkUrl", ""),
                fans = d.optLong("fans", 0L),
            )
            return@withContext Result.success(artist to parseTracks(d.optJSONArray("topTracks")))
        }
        Result.failure(IllegalStateException("Artist unavailable"))
    }

    suspend fun fetchPlaylist(playlistId: String): Result<Pair<MusicPlaylist, List<MusicTrack>>> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/music/playlists/${Uri.encode(playlistId)}", authenticated = false)
        }.getOrNull()
        val d = raw?.optJSONObject("data")
        if (raw?.optBoolean("success", false) == true && d != null) {
            val tracks = parseTracks(d.optJSONArray("tracks"))
            val pl = MusicPlaylist(
                id = d.optString("id", playlistId),
                title = d.optString("title", "Playlist"),
                artworkUrl = d.optString("artworkUrl", ""),
                trackCount = tracks.size,
            )
            return@withContext Result.success(pl to tracks)
        }
        Result.failure(IllegalStateException("Playlist unavailable"))
    }

    suspend fun loadLocalDeviceTracks(): List<MusicTrack> = withContext(Dispatchers.IO) {
        val list = mutableListOf<MusicTrack>()
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
        )
        runCatching {
            appContext.contentResolver.query(
                uri,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                "${MediaStore.Audio.Media.TITLE} ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                while (cursor.moveToNext() && list.size < 200) {
                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(uri, id).toString()
                    val albumId = cursor.getLong(albumIdCol)
                    val artUri = ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId
                    ).toString()
                    list.add(
                        MusicTrack(
                            id = "local_$id",
                            providerId = "local",
                            providerTrackId = id.toString(),
                            title = cursor.getString(titleCol) ?: "Audio Track",
                            artistName = cursor.getString(artistCol) ?: "Unknown Artist",
                            albumTitle = cursor.getString(albumCol) ?: "",
                            artworkUrl = artUri,
                            durationSec = (cursor.getLong(durCol) / 1000L).toInt(),
                            playbackType = PlaybackCapabilityType.FULL_LOCAL,
                            isPreview = false,
                            streamUrl = contentUri,
                        )
                    )
                }
            }
        }
        list
    }

    // ==================== SPORTS ====================

    suspend fun fetchSportsHome(sportFilter: String? = null): Result<Pair<SportsHomeData, Boolean>> = withContext(Dispatchers.IO) {
        val q = if (!sportFilter.isNullOrBlank() && !sportFilter.equals("All", true)) {
            "?sport=${Uri.encode(sportFilter)}"
        } else ""
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/sports/home$q", authenticated = false)
        }.getOrNull()
        if (raw != null && raw.optBoolean("success", false)) {
            prefs.edit().putString("sports_home_${sportFilter ?: "all"}", raw.toString()).apply()
            return@withContext Result.success(parseSportsHome(raw.optJSONObject("data")) to false)
        }
        val cached = prefs.getString("sports_home_${sportFilter ?: "all"}", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (cached != null) {
            return@withContext Result.success(parseSportsHome(cached.optJSONObject("data")) to true)
        }
        Result.failure(IllegalStateException("Unable to load Sports scores. Please check your connection."))
    }

    suspend fun fetchMatchDetails(matchId: String): Result<MatchDetailData> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/sports/matches/${Uri.encode(matchId)}", authenticated = false)
        }.getOrNull()
        val d = raw?.optJSONObject("data")
        val mObj = d?.optJSONObject("match")
        if (raw?.optBoolean("success", false) == true && mObj != null) {
            val gArr = d.optJSONArray("goals") ?: JSONArray()
            val goals = List(gArr.length()) { idx ->
                val g = gArr.optJSONObject(idx) ?: JSONObject()
                val rawMin = g.opt("minute")?.toString()?.takeIf { it != "null" && it.isNotBlank() } ?: ""
                MatchGoalEvent(
                    minute = rawMin,
                    score = g.optString("score", ""),
                    scorer = g.optString("scorer", ""),
                    isPenalty = g.optBoolean("isPenalty", false),
                    isOwnGoal = g.optBoolean("isOwnGoal", false),
                )
            }
            val sArr = d.optJSONArray("statistics") ?: JSONArray()
            val stats = List(sArr.length()) { idx ->
                val s = sArr.optJSONObject(idx) ?: JSONObject()
                MatchStat(
                    label = s.optString("label", ""),
                    home = s.optString("home", "-"),
                    away = s.optString("away", "-"),
                )
            }.filter { it.label.isNotBlank() }
            val lArr = d.optJSONArray("lineups") ?: JSONArray()
            val lineups = List(lArr.length()) { idx ->
                val l = lArr.optJSONObject(idx) ?: JSONObject()
                val pArr = l.optJSONArray("players") ?: JSONArray()
                val players = List(pArr.length()) { pIdx ->
                    val p = pArr.optJSONObject(pIdx) ?: JSONObject()
                    MatchLineupPlayer(
                        name = p.optString("name", ""),
                        position = p.optString("position", ""),
                        jersey = p.optString("jersey", ""),
                        starter = p.optBoolean("starter", true),
                    )
                }.filter { it.name.isNotBlank() }
                MatchLineupTeam(
                    team = l.optString("team", ""),
                    players = players,
                )
            }.filter { it.team.isNotBlank() && it.players.isNotEmpty() }
            return@withContext Result.success(
                MatchDetailData(
                    match = parseMatch(mObj),
                    goals = goals,
                    statistics = stats,
                    lineups = lineups,
                    description = d.optString("description", ""),
                    season = d.optString("season", ""),
                    round = d.optString("round", ""),
                )
            )
        }
        Result.failure(IllegalStateException("Match details unavailable"))
    }

    suspend fun fetchMatchStreams(matchId: String): Pair<Boolean, List<SportsStream>> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/sports/matches/${Uri.encode(matchId)}/streams", authenticated = false)
        }.getOrNull()
        val d = raw?.optJSONObject("data")
        if (raw?.optBoolean("success", false) == true && d != null) {
            val available = d.optBoolean("video_available", false)
            val arr = d.optJSONArray("streams") ?: JSONArray()
            val streams = List(arr.length()) { idx ->
                val o = arr.optJSONObject(idx) ?: JSONObject()
                parseSportsStream(o, matchId)
            }.filter { it.streamId.isNotBlank() && it.authorizationStatus == "verified" }
            return@withContext (available && streams.isNotEmpty()) to streams
        }
        false to emptyList()
    }

    suspend fun resolveStreamPlayback(streamId: String): Result<SportsStream> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/sports/playback/${Uri.encode(streamId)}", authenticated = true)
        }.getOrNull()
        val d = raw?.optJSONObject("data")
        if (raw?.optBoolean("success", false) == true && d != null) {
            val stream = parseSportsStream(d, d.optString("matchId", ""))
            val url = stream.streamUrl.orEmpty()
            if (url.startsWith("https://") && stream.authorizationStatus == "verified") {
                return@withContext Result.success(stream)
            }
            return@withContext Result.failure(IllegalStateException("Stream URL is not authorized or not HTTPS."))
        }
        val errMsg = raw?.optJSONObject("error")?.optString("message") ?: "Unable to resolve authorized stream."
        Result.failure(IllegalStateException(errMsg))
    }

    suspend fun submitMusicRewardHeartbeat(
        sessionId: String,
        trackId: String,
        activeSeconds: Int,
        intervalIndex: Int,
    ): Pair<Boolean, Int> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("sessionId", sessionId)
            put("trackId", trackId)
            put("activeSeconds", activeSeconds)
            put("intervalIndex", intervalIndex)
        }
        val raw = runCatching {
            CloudflareApiClient.post(appContext, "/api/v1/music/rewards/heartbeat", body, authenticated = true)
        }.getOrNull() ?: return@withContext false to 0
        if (raw.optBoolean("success", false)) {
            val d = raw.optJSONObject("data")
            val awarded = d?.optBoolean("awarded", false) == true
            val pts = d?.optInt("pointsAwarded", 0) ?: 0
            return@withContext awarded to pts
        }
        false to 0
    }

    suspend fun fetchMatchVideo(matchId: String): SportsVideoInfo = withContext(Dispatchers.IO) {
        val (multiAvailable, multiStreams) = fetchMatchStreams(matchId)
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/sports/matches/${Uri.encode(matchId)}/video", authenticated = false)
        }.getOrNull()
        val d = raw?.optJSONObject("data")
        val legacyAvailable = raw?.optBoolean("success", false) == true && d?.optBoolean("available", false) == true
        val legacyUrl = d?.optString("streamUrl", "")?.takeIf { it.startsWith("https://") }
        val allStreams = if (multiStreams.isNotEmpty()) {
            multiStreams
        } else if (legacyAvailable && legacyUrl != null) {
            listOf(
                SportsStream(
                    streamId = "legacy_$matchId",
                    matchId = matchId,
                    providerId = "admin_registered",
                    streamUrl = legacyUrl,
                    format = parseStreamFormat(d?.optString("streamType", "HLS") ?: "HLS"),
                    quality = "Auto",
                    language = "Default",
                    availability = StreamAvailability.AVAILABLE,
                    authorizationStatus = "verified",
                )
            )
        } else {
            emptyList()
        }
        SportsVideoInfo(
            matchId = matchId,
            available = multiAvailable || (legacyAvailable && legacyUrl != null),
            message = d?.optString("message", "Live video is currently unavailable.") ?: "Live video is currently unavailable.",
            title = d?.optString("title", "") ?: "",
            competition = d?.optString("competition", "") ?: "",
            streamUrl = legacyUrl,
            streamType = d?.optString("streamType", "")?.takeIf { it.isNotBlank() && it != "null" },
            thumbnailUrl = d?.optString("thumbnailUrl", "") ?: "",
            isLive = d?.optBoolean("isLive", false) ?: (multiAvailable),
            streams = allStreams,
        )
    }

    suspend fun fetchTeamDetails(teamId: String): Result<TeamDetailData> = withContext(Dispatchers.IO) {
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/sports/teams/${Uri.encode(teamId)}", authenticated = false)
        }.getOrNull()
        val d = raw?.optJSONObject("data")
        if (raw?.optBoolean("success", false) == true && d != null) {
            val team = SportsTeam(
                id = d.optString("id", teamId),
                name = d.optString("name", ""),
                sport = d.optString("sport", ""),
                league = d.optString("league", ""),
                badgeUrl = d.optString("badgeUrl", ""),
                country = d.optString("country", ""),
            )
            val recent = (d.optJSONArray("recentResults") ?: JSONArray()).let { arr ->
                List(arr.length()) { parseMatch(arr.optJSONObject(it) ?: JSONObject()) }.filter { it.id.isNotBlank() }
            }
            val upcoming = (d.optJSONArray("upcomingFixtures") ?: JSONArray()).let { arr ->
                List(arr.length()) { parseMatch(arr.optJSONObject(it) ?: JSONObject()) }.filter { it.id.isNotBlank() }
            }
            return@withContext Result.success(
                TeamDetailData(
                    team = team,
                    stadium = d.optString("stadium", ""),
                    description = d.optString("description", ""),
                    recentResults = recent,
                    upcomingFixtures = upcoming,
                )
            )
        }
        Result.failure(IllegalStateException("Team details unavailable"))
    }

    suspend fun searchTeams(query: String): List<SportsTeam> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val raw = runCatching {
            CloudflareApiClient.get(appContext, "/api/v1/sports/search?q=${Uri.encode(clean)}", authenticated = false)
        }.getOrNull() ?: return@withContext emptyList()
        val arr = raw.optJSONObject("data")?.optJSONArray("teams") ?: return@withContext emptyList()
        List(arr.length()) { i ->
            val t = arr.optJSONObject(i) ?: JSONObject()
            SportsTeam(
                id = t.optString("id", ""),
                name = t.optString("name", ""),
                sport = t.optString("sport", ""),
                league = t.optString("league", ""),
                badgeUrl = t.optString("badgeUrl", ""),
                country = t.optString("country", ""),
            )
        }.filter { it.id.isNotBlank() }
    }

    // Local Favorites / Liked storage (instant UX + Worker sync when signed in)
    fun getLikedTracks(): List<MusicTrack> {
        val raw = prefs.getString("liked_tracks_json", "[]") ?: "[]"
        return runCatching { parseTracks(JSONArray(raw)) }.getOrDefault(emptyList())
    }

    fun toggleLikeTrack(track: MusicTrack): List<MusicTrack> {
        val current = getLikedTracks().toMutableList()
        val exists = current.any { it.id == track.id }
        if (exists) current.removeAll { it.id == track.id } else current.add(0, track)
        prefs.edit().putString("liked_tracks_json", serializeTracks(current).toString()).apply()
        return current
    }

    fun getFavoriteTeams(): List<SportsTeam> {
        val raw = prefs.getString("fav_teams_json", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return List(arr.length()) { i ->
            val o = arr.optJSONObject(i) ?: JSONObject()
            SportsTeam(
                id = o.optString("id", ""),
                name = o.optString("name", ""),
                sport = o.optString("sport", ""),
                league = o.optString("league", ""),
                badgeUrl = o.optString("badgeUrl", ""),
                country = o.optString("country", ""),
            )
        }.filter { it.id.isNotBlank() }
    }

    fun toggleFavoriteTeam(team: SportsTeam): List<SportsTeam> {
        val current = getFavoriteTeams().toMutableList()
        if (current.any { it.id == team.id }) {
            current.removeAll { it.id == team.id }
        } else {
            current.add(0, team)
        }
        val arr = JSONArray()
        current.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("name", t.name)
                put("sport", t.sport)
                put("league", t.league)
                put("badgeUrl", t.badgeUrl)
                put("country", t.country)
            })
        }
        prefs.edit().putString("fav_teams_json", arr.toString()).apply()
        return current
    }

    // ==================== JSON PARSERS ====================

    private fun parseConfig(d: JSONObject?): MusicSportsConfig {
        if (d == null) return MusicSportsConfig()
        val spArr = d.optJSONArray("supportedSports")
        val sports = if (spArr != null && spArr.length() > 0) {
            List(spArr.length()) { spArr.optString(it) }.filter { it.isNotBlank() }
        } else listOf("Football", "Cricket", "Basketball", "Tennis", "Volleyball", "Badminton")
        val a = d.optJSONObject("ads")
        val adsCfg = MusicSportsAdsConfig(
            enabled = a?.optBoolean("enabled", true) ?: true,
            maxImpressionsPerHour = (a?.optInt("max_impressions_per_hour", 2) ?: 2).coerceIn(0, 3),
            minimumIntervalMinutes = (a?.optInt("minimum_interval_minutes", 20) ?: 20).coerceAtLeast(1),
            musicAdsEnabled = a?.optBoolean("music_ads_enabled", true) ?: true,
            sportsAdsEnabled = a?.optBoolean("sports_ads_enabled", true) ?: true,
            bannerEnabled = a?.optBoolean("banner_enabled", true) ?: true,
            interstitialEnabled = a?.optBoolean("interstitial_enabled", true) ?: true,
            bannerPlacementId = a?.optString("banner_placement_id", "BP_Banner_Android")?.ifBlank { "BP_Banner_Android" } ?: "BP_Banner_Android",
            interstitialPlacementId = a?.optString("interstitial_placement_id", "BP_Interstitial_Android")?.ifBlank { "BP_Interstitial_Android" } ?: "BP_Interstitial_Android",
        )
        return MusicSportsConfig(
            musicEnabled = d.optBoolean("musicEnabled", true),
            sportsEnabled = d.optBoolean("sportsEnabled", true),
            musicMaintenance = d.optBoolean("musicMaintenance", false),
            sportsMaintenance = d.optBoolean("sportsMaintenance", false),
            supportedSports = sports,
            ads = adsCfg,
        )
    }

    private fun parseMusicHome(d: JSONObject?): MusicHomeData {
        if (d == null) return MusicHomeData()
        val secArr = d.optJSONArray("sections") ?: JSONArray()
        val sections = List(secArr.length()) { i ->
            val s = secArr.optJSONObject(i) ?: JSONObject()
            MusicSection(
                id = s.optString("id", "sec_$i"),
                title = s.optString("title", ""),
                tracks = parseTracks(s.optJSONArray("tracks")),
            )
        }.filter { it.tracks.isNotEmpty() }
        val plArr = d.optJSONArray("playlists") ?: JSONArray()
        val playlists = List(plArr.length()) { i ->
            val p = plArr.optJSONObject(i) ?: JSONObject()
            MusicPlaylist(
                id = p.optString("id", ""),
                title = p.optString("title", ""),
                artworkUrl = p.optString("artworkUrl", ""),
                trackCount = p.optInt("trackCount", 0),
                providerId = p.optString("providerId", "deezer"),
            )
        }.filter { it.id.isNotBlank() }

        return MusicHomeData(
            trending = parseTracks(d.optJSONArray("trending")),
            artists = parseArtists(d.optJSONArray("artists")),
            albums = parseAlbums(d.optJSONArray("albums")),
            playlists = playlists,
            sections = sections,
        )
    }

    private fun parseTracks(arr: JSONArray?): List<MusicTrack> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i -> parseTrack(arr.optJSONObject(i) ?: JSONObject()) }.filter { it.id.isNotBlank() }
    }

    private fun parseTrack(o: JSONObject): MusicTrack {
        val cap = when (o.optString("playbackType", "PREVIEW_ONLY").uppercase()) {
            "FULL_LOCAL" -> PlaybackCapabilityType.FULL_LOCAL
            "FULL", "FULL_STREAM" -> PlaybackCapabilityType.FULL_STREAM
            "SUBSCRIPTION_REQUIRED" -> PlaybackCapabilityType.SUBSCRIPTION_REQUIRED
            "REGION_RESTRICTED" -> PlaybackCapabilityType.REGION_RESTRICTED
            "UNAVAILABLE" -> PlaybackCapabilityType.UNAVAILABLE
            else -> PlaybackCapabilityType.PREVIEW_ONLY
        }
        return MusicTrack(
            id = o.optString("id", ""),
            providerId = o.optString("providerId", "deezer"),
            providerTrackId = o.optString("providerTrackId", ""),
            title = o.optString("title", "Unknown Track"),
            artistId = o.optString("artistId", ""),
            artistName = o.optString("artistName", "Unknown Artist"),
            albumId = o.optString("albumId", ""),
            albumTitle = o.optString("albumTitle", ""),
            artworkUrl = o.optString("artworkUrl", ""),
            durationSec = o.optInt("durationSec", 0),
            playbackType = cap,
            isPreview = o.optBoolean("isPreview", cap == PlaybackCapabilityType.PREVIEW_ONLY),
            streamUrl = o.optString("streamUrl", ""),
            explicit = o.optBoolean("explicit", false),
        )
    }

    private fun serializeTracks(list: List<MusicTrack>): JSONArray {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("providerId", t.providerId)
                put("providerTrackId", t.providerTrackId)
                put("title", t.title)
                put("artistId", t.artistId)
                put("artistName", t.artistName)
                put("albumId", t.albumId)
                put("albumTitle", t.albumTitle)
                put("artworkUrl", t.artworkUrl)
                put("durationSec", t.durationSec)
                put("playbackType", t.playbackType.name)
                put("isPreview", t.isPreview)
                // Do not persist remote expiring stream URLs permanently; only local URIs
                put("streamUrl", if (t.playbackType == PlaybackCapabilityType.FULL_LOCAL) t.streamUrl else "")
            })
        }
        return arr
    }

    private fun parseArtists(arr: JSONArray?): List<MusicArtist> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val a = arr.optJSONObject(i) ?: JSONObject()
            MusicArtist(
                id = a.optString("id", ""),
                name = a.optString("name", ""),
                artworkUrl = a.optString("artworkUrl", ""),
                fans = a.optLong("fans", 0L),
                providerId = a.optString("providerId", "deezer"),
            )
        }.filter { it.id.isNotBlank() }
    }

    private fun parseAlbums(arr: JSONArray?): List<MusicAlbum> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val a = arr.optJSONObject(i) ?: JSONObject()
            MusicAlbum(
                id = a.optString("id", ""),
                title = a.optString("title", ""),
                artistName = a.optString("artistName", ""),
                artworkUrl = a.optString("artworkUrl", ""),
                releaseDate = a.optString("releaseDate", ""),
                providerId = a.optString("providerId", "deezer"),
            )
        }.filter { it.id.isNotBlank() }
    }

    private fun parseSportsHome(d: JSONObject?): SportsHomeData {
        if (d == null) return SportsHomeData()
        val spArr = d.optJSONArray("supportedSports")
        val sports = if (spArr != null && spArr.length() > 0) {
            List(spArr.length()) { spArr.optString(it) }
        } else listOf("Football", "Cricket", "Basketball", "Tennis", "Volleyball", "Badminton")
        return SportsFeedProcessor.reconcileFeed(
            SportsHomeData(
                supportedSports = sports,
                live = parseMatches(d.optJSONArray("live")),
                upcoming = parseMatches(d.optJSONArray("upcoming")),
                results = parseMatches(d.optJSONArray("results")),
            )
        )
    }

    private fun parseMatches(arr: JSONArray?): List<SportsMatch> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i -> parseMatch(arr.optJSONObject(i) ?: JSONObject()) }.filter { it.id.isNotBlank() }
    }

    private fun parseMatch(m: JSONObject): SportsMatch {
        val state = when (m.optString("matchState", "UPCOMING").uppercase()) {
            "LIVE" -> MatchState.LIVE
            "FINISHED" -> MatchState.FINISHED
            else -> MatchState.UPCOMING
        }
        return SportsMatch(
            id = m.optString("id", ""),
            sport = m.optString("sport", "Football"),
            competition = m.optString("competition", ""),
            competitionBadge = m.optString("competitionBadge", ""),
            homeTeam = m.optString("homeTeam", "Home"),
            awayTeam = m.optString("awayTeam", "Away"),
            homeTeamId = m.optString("homeTeamId", ""),
            awayTeamId = m.optString("awayTeamId", ""),
            homeBadge = m.optString("homeBadge", ""),
            awayBadge = m.optString("awayBadge", ""),
            homeScore = if (m.isNull("homeScore")) null else m.optInt("homeScore"),
            awayScore = if (m.isNull("awayScore")) null else m.optInt("awayScore"),
            status = m.optString("status", ""),
            matchState = state,
            startTimeUtc = m.optString("startTimeUtc", ""),
            venue = m.optString("venue", ""),
            thumbnailUrl = m.optString("thumbnailUrl", ""),
            hasLiveVideo = m.optBoolean("hasLiveVideo", false),
        )
    }

    private fun parseStreamFormat(raw: String): StreamFormat = when (raw.uppercase()) {
        "HLS", "M3U8" -> StreamFormat.HLS
        "DASH", "MPD" -> StreamFormat.DASH
        "MP4" -> StreamFormat.MP4
        else -> StreamFormat.OTHER
    }

    private fun parseStreamAvailability(raw: String): StreamAvailability = when (raw.uppercase()) {
        "AVAILABLE" -> StreamAvailability.AVAILABLE
        "TEMPORARILY_UNAVAILABLE" -> StreamAvailability.TEMPORARILY_UNAVAILABLE
        "EXPIRED" -> StreamAvailability.EXPIRED
        "OFFLINE" -> StreamAvailability.OFFLINE
        else -> StreamAvailability.UNKNOWN
    }

    private fun parseSportsStream(o: JSONObject, fallbackMatchId: String): SportsStream {
        val headersObj = o.optJSONObject("headers")
        val headersMap = mutableMapOf<String, String>()
        if (headersObj != null) {
            headersObj.keys().forEach { k ->
                headersMap[k] = headersObj.optString(k, "")
            }
        }
        return SportsStream(
            streamId = o.optString("streamId", o.optString("stream_id", "")),
            matchId = o.optString("matchId", o.optString("match_id", fallbackMatchId)),
            providerId = o.optString("providerId", o.optString("provider", "")),
            streamUrl = o.optString("streamUrl", "").takeIf { it.isNotBlank() && it != "null" },
            format = parseStreamFormat(o.optString("format", "HLS")),
            quality = o.optString("quality", "").takeIf { it.isNotBlank() && it != "null" },
            language = o.optString("language", "").takeIf { it.isNotBlank() && it != "null" },
            headers = headersMap,
            expiresAt = o.optString("expiresAt", o.optString("expires_at", "")).takeIf { it.isNotBlank() && it != "null" },
            availability = parseStreamAvailability(o.optString("availability", "AVAILABLE")),
            authorizationStatus = o.optString("authorizationStatus", o.optString("authorization_status", "pending")),
        )
    }

    fun getReminders(): List<SportsReminder> {
        val raw = prefs.getString("sports_reminders_json", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return List(arr.length()) { i ->
            val o = arr.optJSONObject(i) ?: JSONObject()
            SportsReminder(
                matchId = o.optString("matchId", ""),
                title = o.optString("title", ""),
                competition = o.optString("competition", ""),
                kickoffUtc = o.optString("kickoffUtc", ""),
                remindBeforeMinutes = o.optInt("remindBeforeMinutes", 15),
                enabled = o.optBoolean("enabled", true),
            )
        }.filter { it.matchId.isNotBlank() }
    }

    fun saveReminders(list: List<SportsReminder>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(JSONObject().apply {
                put("matchId", r.matchId)
                put("title", r.title)
                put("competition", r.competition)
                put("kickoffUtc", r.kickoffUtc)
                put("remindBeforeMinutes", r.remindBeforeMinutes)
                put("enabled", r.enabled)
            })
        }
        prefs.edit().putString("sports_reminders_json", arr.toString()).apply()
    }

    fun getNotificationPrefs(): SportsNotificationPrefs {
        val raw = prefs.getString("sports_notif_prefs_json", null) ?: return SportsNotificationPrefs()
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return SportsNotificationPrefs()
        return SportsNotificationPrefs(
            enabled = o.optBoolean("enabled", true),
            remindersEnabled = o.optBoolean("remindersEnabled", true),
            goalAlertsEnabled = o.optBoolean("goalAlertsEnabled", true),
            scoreUpdatesEnabled = o.optBoolean("scoreUpdatesEnabled", true),
            defaultRemindMinutes = o.optInt("defaultRemindMinutes", 15),
        )
    }

    fun saveNotificationPrefs(np: SportsNotificationPrefs) {
        val o = JSONObject().apply {
            put("enabled", np.enabled)
            put("remindersEnabled", np.remindersEnabled)
            put("goalAlertsEnabled", np.goalAlertsEnabled)
            put("scoreUpdatesEnabled", np.scoreUpdatesEnabled)
            put("defaultRemindMinutes", np.defaultRemindMinutes)
        }
        prefs.edit().putString("sports_notif_prefs_json", o.toString()).apply()
    }
}
