package com.example.data.originals

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.example.data.cloudflare.CloudflareApiClient
import com.example.data.local.AnimeEntry
import com.example.data.local.AppDatabase
import com.example.data.local.EpisodeEntry
import com.example.data.local.SeasonEntry
import com.example.data.remote.DirectPlayData
import com.example.data.remote.ProphecySourceDto
import com.example.data.repository.VerifiedEpisodePlayback
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object OriginalsRepository {

    fun formatCountdown(
        targetUtcMs: Long,
        serverNowMs: Long,
        clientElapsedAtFetchMs: Long,
        prefix: String
    ): String {
        val elapsedSinceFetch = (SystemClock.elapsedRealtime() - clientElapsedAtFetchMs).coerceAtLeast(0L)
        val authoritativeNow = serverNowMs + elapsedSinceFetch
        val diff = targetUtcMs - authoritativeNow
        if (diff <= 0L) return "Releasing Today"
        val days = TimeUnit.MILLISECONDS.toDays(diff)
        return when {
            days >= 2L -> "$prefix in $days Days"
            days == 1L -> "Coming Tomorrow"
            else -> {
                val hours = TimeUnit.MILLISECONDS.toHours(diff).coerceAtLeast(1L)
                "Releasing Today (${hours}h)"
            }
        }
    }

    private fun jsonArrToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "").trim()
                if (s.isNotBlank()) add(s)
            }
        }
    }

    private fun jsonObjToMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        return buildMap {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k, "").trim()
                if (v.isNotBlank()) put(k, v)
            }
        }
    }

    private fun parseProduction(o: JSONObject): OriginalProduction = OriginalProduction(
        productionId = o.optString("productionId", ""),
        slug = o.optString("slug", ""),
        originalTitle = o.optString("originalTitle", ""),
        dubTitle = o.optString("dubTitle", ""),
        contentType = o.optString("contentType", "ANIME_SERIES"),
        posterUrl = o.optString("posterUrl", ""),
        bannerUrl = o.optString("bannerUrl", ""),
        synopsis = o.optString("synopsis", ""),
        genres = jsonArrToList(o.optJSONArray("genres")),
        releaseYear = if (o.isNull("releaseYear")) null else o.optInt("releaseYear"),
        country = o.optString("country", ""),
        originalLanguage = o.optString("originalLanguage", ""),
        originalStudio = o.optString("originalStudio", ""),
        director = o.optString("director", ""),
        author = o.optString("author", ""),
        producer = o.optString("producer", ""),
        durationMin = o.optInt("durationMin", 0),
        ageRating = o.optString("ageRating", ""),
        productionStatus = o.optString("productionStatus", "ONGOING"),
        dubbingStatus = o.optString("dubbingStatus", "ONGOING"),
        primaryDubLanguage = o.optString("primaryDubLanguage", ""),
        availableLanguages = jsonArrToList(o.optJSONArray("availableLanguages")),
        premiereAtMs = if (o.isNull("premiereAtMs")) null else o.optLong("premiereAtMs"),
        isFeatured = o.optBoolean("isFeatured", false),
        isTrending = o.optBoolean("isTrending", false),
        isPopular = o.optBoolean("isPopular", false)
    )

    private fun parseStudio(o: JSONObject): OriginalStudio = OriginalStudio(
        studioId = o.optString("studioId", ""),
        name = o.optString("name", ""),
        logoUrl = o.optString("logoUrl", ""),
        coverUrl = o.optString("coverUrl", ""),
        description = o.optString("description", ""),
        founder = o.optString("founder", ""),
        establishedYear = if (o.isNull("establishedYear")) null else o.optInt("establishedYear"),
        country = o.optString("country", ""),
        location = o.optString("location", ""),
        businessEmail = o.optString("businessEmail", ""),
        contactInfo = o.optString("contactInfo", ""),
        website = o.optString("website", ""),
        languages = jsonArrToList(o.optJSONArray("languages")),
        specialization = o.optString("specialization", ""),
        isVerified = o.optBoolean("isVerified", false),
        socialLinks = jsonObjToMap(o.optJSONObject("socialLinks")),
        totalProductions = o.optInt("totalProductions", 0),
        totalAnimeProductions = o.optInt("totalAnimeProductions", 0),
        totalMovieProductions = o.optInt("totalMovieProductions", 0),
        totalVoiceArtists = o.optInt("totalVoiceArtists", 0),
        assocRole = o.optString("assocRole", ""),
        assocLanguage = o.optString("assocLanguage", "")
    )

    private fun parseArtist(o: JSONObject): OriginalVoiceArtist = OriginalVoiceArtist(
        artistId = o.optString("artistId", ""),
        fullName = o.optString("fullName", ""),
        stageName = o.optString("stageName", ""),
        photoUrl = o.optString("photoUrl", ""),
        coverUrl = o.optString("coverUrl", ""),
        biography = o.optString("biography", ""),
        country = o.optString("country", ""),
        location = o.optString("location", ""),
        languages = jsonArrToList(o.optJSONArray("languages")),
        voiceType = o.optString("voiceType", ""),
        experience = o.optString("experience", ""),
        specialization = o.optString("specialization", ""),
        studioIds = jsonArrToList(o.optJSONArray("studioIds")),
        socialLinks = jsonObjToMap(o.optJSONObject("socialLinks")),
        totalCharactersDubbed = o.optInt("totalCharactersDubbed", 0),
        totalProductions = o.optInt("totalProductions", 0)
    )

    private fun parseUpcomingEp(o: JSONObject): OriginalUpcomingEpisode = OriginalUpcomingEpisode(
        episodeId = o.optString("episodeId", ""),
        productionId = o.optString("productionId", ""),
        productionTitle = o.optString("productionTitle", ""),
        posterUrl = o.optString("posterUrl", ""),
        seasonNumber = o.optInt("seasonNumber", 1),
        episodeNumber = o.optInt("episodeNumber", 1),
        episodeTitle = o.optString("episodeTitle", o.optString("title", "")),
        status = o.optString("status", "SCHEDULED"),
        scheduledAtMs = o.optLong("scheduledAtMs", 0L),
        dubLanguage = o.optString("dubLanguage", ""),
        contentType = o.optString("contentType", "ANIME_SERIES")
    )

    suspend fun fetchHome(context: Context): Result<OriginalHomePayload> = runCatching {
        val elapsed = SystemClock.elapsedRealtime()
        val json = CloudflareApiClient.get(context, "/v1/originals/home", authenticated = false)
        val serverNowMs = json.optLong("serverNowMs", System.currentTimeMillis())

        val upcomingArr = json.optJSONArray("upcomingEpisodes") ?: JSONArray()
        val upcoming = buildList {
            for (i in 0 until upcomingArr.length()) add(parseUpcomingEp(upcomingArr.getJSONObject(i)))
        }

        val secArr = json.optJSONArray("sections") ?: JSONArray()
        val sections = buildList {
            for (i in 0 until secArr.length()) {
                val s = secArr.getJSONObject(i)
                val itemsArr = s.optJSONArray("items") ?: JSONArray()
                val items = buildList {
                    for (j in 0 until itemsArr.length()) add(parseProduction(itemsArr.getJSONObject(j)))
                }
                val secUpcomingArr = s.optJSONArray("upcomingEpisodes")
                val secUpcoming = if (secUpcomingArr != null) {
                    buildList {
                        for (j in 0 until secUpcomingArr.length()) add(parseUpcomingEp(secUpcomingArr.getJSONObject(j)))
                    }
                } else emptyList()
                add(
                    OriginalHomeSection(
                        sectionKey = s.optString("sectionKey", ""),
                        title = s.optString("title", ""),
                        sortOrder = s.optInt("sortOrder", 0),
                        items = items,
                        upcomingEpisodes = secUpcoming
                    )
                )
            }
        }
        OriginalHomePayload(serverNowMs, elapsed, sections, upcoming)
    }

    suspend fun fetchStudios(context: Context): Result<List<OriginalStudio>> = runCatching {
        val json = CloudflareApiClient.get(context, "/v1/originals/studios", authenticated = false)
        val arr = json.optJSONArray("studios") ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) add(parseStudio(arr.getJSONObject(i)))
        }
    }

    suspend fun fetchStudioDetail(context: Context, studioId: String): Result<Pair<OriginalStudio, List<OriginalProduction>>> = runCatching {
        val json = CloudflareApiClient.get(context, "/v1/originals/studios/${Uri.encode(studioId)}", authenticated = false)
        val studio = parseStudio(json.getJSONObject("studio"))
        val arr = json.optJSONArray("productions") ?: JSONArray()
        val prods = buildList {
            for (i in 0 until arr.length()) add(parseProduction(arr.getJSONObject(i)))
        }
        studio to prods
    }

    suspend fun fetchArtistDetail(context: Context, artistId: String): Result<Pair<OriginalVoiceArtist, List<OriginalArtistCreditHistory>>> = runCatching {
        val json = CloudflareApiClient.get(context, "/v1/originals/artists/${Uri.encode(artistId)}", authenticated = false)
        val artist = parseArtist(json.getJSONObject("artist"))
        val arr = json.optJSONArray("history") ?: JSONArray()
        val history = buildList {
            for (i in 0 until arr.length()) {
                val h = arr.getJSONObject(i)
                add(
                    OriginalArtistCreditHistory(
                        creditId = h.optString("creditId", ""),
                        productionId = h.optString("productionId", ""),
                        productionTitle = h.optString("productionTitle", ""),
                        posterUrl = h.optString("posterUrl", ""),
                        contentType = h.optString("contentType", ""),
                        releaseYear = if (h.isNull("releaseYear")) null else h.optInt("releaseYear"),
                        characterId = h.optString("characterId", ""),
                        characterName = h.optString("characterName", ""),
                        characterImage = h.optString("characterImage", ""),
                        dubLanguage = h.optString("dubLanguage", ""),
                        dubVersion = h.optString("dubVersion", "Standard"),
                        studioId = h.optString("studioId", ""),
                        studioName = h.optString("studioName", ""),
                        creditType = h.optString("creditType", ""),
                        episodeRange = h.optString("episodeRange", "")
                    )
                )
            }
        }
        artist to history
    }

    suspend fun fetchCharacterDetail(context: Context, characterId: String): Result<Pair<OriginalCharacter, List<OriginalCredit>>> = runCatching {
        val json = CloudflareApiClient.get(context, "/v1/originals/characters/${Uri.encode(characterId)}", authenticated = false)
        val c = json.getJSONObject("character")
        val ch = OriginalCharacter(
            characterId = c.optString("characterId", ""),
            productionId = c.optString("productionId", ""),
            productionTitle = c.optString("productionTitle", ""),
            name = c.optString("name", ""),
            imageUrl = c.optString("imageUrl", ""),
            aliases = jsonArrToList(c.optJSONArray("aliases")),
            description = c.optString("description", ""),
            biography = c.optString("biography", ""),
            role = c.optString("role", "MAIN"),
            originalVaName = c.optString("originalVaName", ""),
            originalVaBio = c.optString("originalVaBio", "")
        )
        val arr = json.optJSONArray("dubArtists") ?: JSONArray()
        val dubs = buildList {
            for (i in 0 until arr.length()) {
                val d = arr.getJSONObject(i)
                add(
                    OriginalCredit(
                        creditId = "${ch.characterId}_$i",
                        productionId = ch.productionId,
                        seasonId = "",
                        episodeId = "",
                        characterId = ch.characterId,
                        characterName = ch.name,
                        artistId = d.optString("artistId", ""),
                        artistName = d.optString("artistName", ""),
                        artistPhoto = d.optString("artistPhoto", ""),
                        studioId = "",
                        studioName = "",
                        creditType = "VOICE_ARTIST",
                        dubLanguage = d.optString("dubLanguage", ""),
                        dubVersion = d.optString("dubVersion", "Standard"),
                        episodeRange = d.optString("episodeRange", ""),
                        notes = ""
                    )
                )
            }
        }
        ch to dubs
    }

    suspend fun fetchProductionDetail(context: Context, productionId: String): Result<OriginalProductionDetail> = runCatching {
        val elapsed = SystemClock.elapsedRealtime()
        val json = CloudflareApiClient.get(context, "/v1/originals/productions/${Uri.encode(productionId)}", authenticated = false)
        val serverNowMs = json.optLong("serverNowMs", System.currentTimeMillis())
        val prod = parseProduction(json.getJSONObject("production"))
        val premiereCountdownMs = if (json.isNull("premiereCountdownMs")) null else json.optLong("premiereCountdownMs")

        val nextEpObj = json.optJSONObject("nextEpisodeCountdown")
        val nextEpCountdown = if (nextEpObj != null) {
            OriginalNextEpisodeCountdown(
                episodeId = nextEpObj.optString("episodeId", ""),
                seasonNumber = nextEpObj.optInt("seasonNumber", 1),
                episodeNumber = nextEpObj.optInt("episodeNumber", 1),
                title = nextEpObj.optString("title", ""),
                scheduledAtMs = nextEpObj.optLong("scheduledAtMs", 0L),
                remainingMs = nextEpObj.optLong("remainingMs", 0L),
                status = nextEpObj.optString("status", "SCHEDULED")
            )
        } else null

        val seasonsArr = json.optJSONArray("seasons") ?: JSONArray()
        val seasons = buildList {
            for (i in 0 until seasonsArr.length()) {
                val s = seasonsArr.getJSONObject(i)
                add(
                    OriginalSeason(
                        seasonId = s.optString("seasonId", ""),
                        seasonNumber = s.optInt("seasonNumber", 1),
                        title = s.optString("title", ""),
                        synopsis = s.optString("synopsis", ""),
                        posterUrl = s.optString("posterUrl", ""),
                        releaseYear = if (s.isNull("releaseYear")) null else s.optInt("releaseYear")
                    )
                )
            }
        }

        val epsArr = json.optJSONArray("episodes") ?: JSONArray()
        val episodes = buildList {
            for (i in 0 until epsArr.length()) {
                val e = epsArr.getJSONObject(i)
                val dvArr = e.optJSONArray("dubVersions") ?: JSONArray()
                val versions = buildList {
                    for (j in 0 until dvArr.length()) {
                        val v = dvArr.getJSONObject(j)
                        add(
                            OriginalDubVersion(
                                assetId = v.optString("assetId", ""),
                                dubLanguage = v.optString("dubLanguage", ""),
                                dubVersion = v.optString("dubVersion", "Standard"),
                                availableQualities = jsonArrToList(v.optJSONArray("availableQualities")),
                                durationSec = v.optDouble("durationSec", 0.0)
                            )
                        )
                    }
                }
                add(
                    OriginalEpisode(
                        episodeId = e.optString("episodeId", ""),
                        seasonId = e.optString("seasonId", ""),
                        seasonNumber = e.optInt("seasonNumber", 1),
                        episodeNumber = e.optInt("episodeNumber", 1),
                        title = e.optString("title", ""),
                        synopsis = e.optString("synopsis", ""),
                        thumbnailUrl = e.optString("thumbnailUrl", ""),
                        durationSec = e.optInt("durationSec", 0),
                        status = e.optString("status", "DRAFT"),
                        scheduledAtMs = if (e.isNull("scheduledAtMs")) null else e.optLong("scheduledAtMs"),
                        publishedAtMs = if (e.isNull("publishedAtMs")) null else e.optLong("publishedAtMs"),
                        isPlayable = e.optBoolean("isPlayable", false),
                        dubVersions = versions
                    )
                )
            }
        }

        val studiosArr = json.optJSONArray("studios") ?: JSONArray()
        val studios = buildList {
            for (i in 0 until studiosArr.length()) add(parseStudio(studiosArr.getJSONObject(i)))
        }

        val charsArr = json.optJSONArray("characters") ?: JSONArray()
        val chars = buildList {
            for (i in 0 until charsArr.length()) {
                val c = charsArr.getJSONObject(i)
                add(
                    OriginalCharacter(
                        characterId = c.optString("characterId", ""),
                        productionId = prod.productionId,
                        productionTitle = prod.displayTitle,
                        name = c.optString("name", ""),
                        imageUrl = c.optString("imageUrl", ""),
                        aliases = jsonArrToList(c.optJSONArray("aliases")),
                        description = c.optString("description", ""),
                        biography = c.optString("biography", ""),
                        role = c.optString("role", "MAIN"),
                        originalVaName = c.optString("originalVaName", ""),
                        originalVaBio = c.optString("originalVaBio", "")
                    )
                )
            }
        }

        val creditsArr = json.optJSONArray("credits") ?: JSONArray()
        val credits = buildList {
            for (i in 0 until creditsArr.length()) {
                val cr = creditsArr.getJSONObject(i)
                add(
                    OriginalCredit(
                        creditId = cr.optString("creditId", ""),
                        productionId = cr.optString("productionId", ""),
                        seasonId = cr.optString("seasonId", ""),
                        episodeId = cr.optString("episodeId", ""),
                        characterId = cr.optString("characterId", ""),
                        characterName = cr.optString("characterName", ""),
                        artistId = cr.optString("artistId", ""),
                        artistName = cr.optString("artistName", ""),
                        artistPhoto = cr.optString("artistPhoto", ""),
                        studioId = cr.optString("studioId", ""),
                        studioName = cr.optString("studioName", ""),
                        creditType = cr.optString("creditType", ""),
                        dubLanguage = cr.optString("dubLanguage", ""),
                        dubVersion = cr.optString("dubVersion", "Standard"),
                        episodeRange = cr.optString("episodeRange", ""),
                        notes = cr.optString("notes", "")
                    )
                )
            }
        }

        val detail = OriginalProductionDetail(
            serverNowMs = serverNowMs,
            clientElapsedMs = elapsed,
            production = prod,
            premiereCountdownMs = premiereCountdownMs,
            nextEpisodeCountdown = nextEpCountdown,
            seasons = seasons,
            episodes = episodes,
            studios = studios,
            characters = chars,
            credits = credits
        )
        syncProductionToLocalDb(context, detail)
        detail
    }

    private suspend fun syncProductionToLocalDb(context: Context, detail: OriginalProductionDetail) {
        runCatching {
            val db = AppDatabase.getInstance(context)
            val animeDao = db.animeDao()
            val episodeDao = db.episodeDao()
            val p = detail.production
            animeDao.upsertAnime(
                AnimeEntry(
                    id = p.productionId,
                    backendAnimeId = p.productionId,
                    preferredTitle = p.displayTitle,
                    synopsis = p.synopsis,
                    year = p.releaseYear?.toString(),
                    format = p.contentType,
                    status = p.productionStatus,
                    genres = p.genres.joinToString(", "),
                    posterUrl = p.posterUrl,
                    bannerUrl = p.bannerUrl.ifBlank { p.posterUrl },
                    isPlayable = true,
                    mediaCategory = "ORIGINAL_${p.contentType}"
                )
            )
            if (detail.seasons.isNotEmpty()) {
                episodeDao.upsertSeasons(
                    detail.seasons.map { s ->
                        SeasonEntry(
                            id = s.seasonId,
                            animeId = p.productionId,
                            seasonNumber = s.seasonNumber,
                            backendSeasonId = s.seasonId,
                            title = s.title.ifBlank { "Season ${s.seasonNumber}" }
                        )
                    }
                )
            }
            val playableEps = detail.episodes.filter { it.isPlayable }
            if (playableEps.isNotEmpty()) {
                episodeDao.upsertEpisodes(
                    playableEps.map { ep ->
                        EpisodeEntry(
                            id = ep.episodeId,
                            animeId = p.productionId,
                            seasonNumber = ep.seasonNumber,
                            episodeNumber = ep.episodeNumber,
                            title = ep.title,
                            overview = ep.synopsis,
                            isAvailable = true
                        )
                    }
                )
            }
        }
    }

    suspend fun search(context: Context, query: String): Result<OriginalSearchResult> = runCatching {
        val json = CloudflareApiClient.get(context, "/v1/originals/search?q=${Uri.encode(query.trim())}", authenticated = false)
        val pArr = json.optJSONArray("productions") ?: JSONArray()
        val sArr = json.optJSONArray("studios") ?: JSONArray()
        val aArr = json.optJSONArray("artists") ?: JSONArray()
        val cArr = json.optJSONArray("characters") ?: JSONArray()
        val eArr = json.optJSONArray("episodes") ?: JSONArray()

        OriginalSearchResult(
            productions = buildList { for (i in 0 until pArr.length()) add(parseProduction(pArr.getJSONObject(i))) },
            studios = buildList { for (i in 0 until sArr.length()) add(parseStudio(sArr.getJSONObject(i))) },
            artists = buildList { for (i in 0 until aArr.length()) add(parseArtist(aArr.getJSONObject(i))) },
            characters = buildList {
                for (i in 0 until cArr.length()) {
                    val c = cArr.getJSONObject(i)
                    add(
                        OriginalCharacter(
                            characterId = c.optString("characterId", ""),
                            productionId = c.optString("productionId", ""),
                            productionTitle = c.optString("productionTitle", ""),
                            name = c.optString("name", ""),
                            imageUrl = c.optString("imageUrl", ""),
                            aliases = emptyList(),
                            description = "",
                            biography = "",
                            role = c.optString("role", "MAIN"),
                            originalVaName = "",
                            originalVaBio = ""
                        )
                    )
                }
            },
            episodes = buildList { for (i in 0 until eArr.length()) add(parseUpcomingEp(eArr.getJSONObject(i))) }
        )
    }

    suspend fun resolvePlayback(
        context: Context,
        episodeId: String,
        preferredQualityOrSourceId: String? = null
    ): Result<VerifiedEpisodePlayback> = runCatching {
        val started = SystemClock.elapsedRealtime()
        val json = CloudflareApiClient.get(context, "/v1/originals/episodes/${Uri.encode(episodeId)}/playback", authenticated = true)
        val autoUrl = json.optString("autoStreamUrl", "")
        val dubLang = json.optString("dubLanguage", "Bangla")
        val dubVersion = json.optString("dubVersion", "Standard")
        val qArr = json.optJSONArray("qualities") ?: JSONArray()

        val candidates = mutableListOf<ProphecySourceDto>()
        val qualityUrlMap = mutableMapOf<String, String>()
        candidates.add(
            ProphecySourceDto(
                id = "orig_auto",
                label = "Originals Adaptive ($dubLang · $dubVersion)",
                quality = "Auto",
                language = dubLang
            )
        )
        qualityUrlMap["orig_auto"] = autoUrl

        for (i in 0 until qArr.length()) {
            val q = qArr.getJSONObject(i)
            val label = q.optString("quality", "")
            val allowed = q.optBoolean("allowed", false)
            val qUrl = q.optString("url", "")
            if (allowed && qUrl.isNotBlank()) {
                val srcId = "orig_$label"
                candidates.add(
                    ProphecySourceDto(
                        id = srcId,
                        label = "Originals $label ($dubLang)",
                        quality = label,
                        language = dubLang
                    )
                )
                qualityUrlMap[srcId] = qUrl
            }
        }

        val chosen = candidates.firstOrNull { it.id == preferredQualityOrSourceId } ?: candidates.first()
        val chosenUrl = qualityUrlMap[chosen.id].orEmpty().ifBlank { autoUrl }
        require(chosenUrl.isNotBlank()) { "No playable Mux stream URL returned" }

        VerifiedEpisodePlayback(
            source = chosen,
            directData = DirectPlayData(
                mode = "direct",
                sourceId = chosen.id,
                playbackUrl = chosenUrl,
                urlType = "hls",
                compatibility = "verified",
                requiresHeaders = false,
                headers = emptyList(),
                contentType = "application/x-mpegURL"
            ),
            candidates = candidates,
            cacheTier = "ORIGINALS_MUX",
            resolveDurationMs = SystemClock.elapsedRealtime() - started
        )
    }
}
