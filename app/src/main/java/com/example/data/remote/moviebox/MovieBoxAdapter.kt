package com.example.data.remote.moviebox

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.pow

data class MovieBoxCatalogItem(
    val subjectId: String,
    val title: String,
    val mediaType: String,
    val format: String,
    val year: Int? = null,
    val score: Double? = null,
    val genres: List<String> = emptyList(),
    val description: String? = null,
    val posterUrl: String? = null,
    val bannerUrl: String? = null,
    val countryName: String? = null,
    val seasonCount: Int? = null,
    val groupTitle: String? = null
)

data class MovieBoxSeason(
    val seasonNumber: Int,
    val episodeNumbers: List<Int>
)

data class MovieBoxDubTrack(
    val subjectId: String,
    val language: String,
    val label: String
)

data class MovieBoxDetails(
    val subjectId: String,
    val title: String,
    val mediaType: String,
    val format: String,
    val year: Int? = null,
    val score: Double? = null,
    val description: String? = null,
    val posterUrl: String? = null,
    val bannerUrl: String? = null,
    val genres: List<String> = emptyList(),
    val durationMinutes: Int? = null,
    val seasons: List<MovieBoxSeason> = emptyList(),
    val dubs: List<MovieBoxDubTrack> = emptyList()
)

data class MovieBoxMirror(
    val label: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val directFile: Boolean = true
)

data class MovieBoxRelease(
    val filename: String,
    val quality: String? = null,
    val codec: String? = null,
    val language: String? = null,
    val sizeBytes: Long? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val mirrors: List<MovieBoxMirror> = emptyList(),
    val resourceId: String? = null
) {
    val directUrl: String? get() = mirrors.firstOrNull()?.url

    val resolutionNumber: Int
        get() = quality?.filter { it.isDigit() }?.toIntOrNull() ?: 0
}

data class MovieBoxSubtitle(
    val name: String,
    val url: String
)

/**
 * Full Kotlin port of MovieBox-Tui's `providers/moviebox/adapt.rs` & `title.rs`.
 */
object MovieBoxAdapter {
    private val moshi: Moshi = Moshi.Builder().build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    private val YEAR_REGEX = Regex("""\b(19|20)\d{2}\b""")
    private val RES_LINK_REGEX = Regex("""(\d{3,4})P""", RegexOption.IGNORE_CASE)
    private val TRAILING_TAG_PATTERNS = listOf(
        Regex("""\s*[-–—]\s*(Hindi|English|Tamil|Telugu|Korean|Japanese|Chinese|Spanish|Dual|Multi)?\s*(Dub|Sub|Dubbed|Subbed)\b.*$""", RegexOption.IGNORE_CASE),
        Regex("""\s+(?:S\d{1,2}|Season\s+\d{1,2})\s*$""", RegexOption.IGNORE_CASE),
        Regex("""_\d{3,4}[pP]\s*$""")
    )

    fun cleanMovieBoxTitle(rawTitle: String): String {
        var title = rawTitle.trim()
        if (title.isEmpty()) return ""

        while (title.startsWith("[")) {
            val closePos = title.indexOf(']')
            if (closePos >= 0) {
                val remainder = title.substring(closePos + 1).trim()
                if (remainder.isNotEmpty()) {
                    title = remainder
                } else {
                    break
                }
            } else {
                break
            }
        }

        val openBracket = title.indexOf('[')
        if (openBracket > 0) {
            title = title.substring(0, openBracket).trim()
        }

        val openParen = title.indexOf('(')
        if (openParen > 0) {
            val inside = title.substring(openParen + 1).substringBefore(')')
            val isYear = inside.length == 4 && inside.all { it.isDigit() }
            if (!isYear) {
                title = title.substring(0, openParen).trim()
            }
        }

        for (pattern in TRAILING_TAG_PATTERNS) {
            title = pattern.replace(title, "").trim()
        }

        return title
    }

    fun isDeprecationNoticeUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return lower.contains("1c7de0bd3393702d9191801f15f88f8d") ||
            lower.contains("9a0461bc39da389663bf3dbb17091d3f") ||
            lower.contains("b164fbfb4347792950bdfbfb563d39d9") ||
            lower.contains("/notice.mp4") ||
            (lower.contains("macdn.aoneroom.com") && lower.contains("/other/"))
    }

    private fun toDashMpd(urlStr: String): String? {
        val base = urlStr.trimEnd('*', '/')
        return if (base.isNotEmpty() &&
            (base.startsWith("http://") || base.startsWith("https://")) &&
            base.contains("/dash/")
        ) {
            "$base/index.mpd"
        } else {
            null
        }
    }

    fun resolveDashManifestFromPolicy(signCookie: String): String? {
        if (signCookie.isBlank()) return null
        for (rawPart in signCookie.split(';')) {
            val trimmed = rawPart.trim()
            val urlPrefixIdx = trimmed.indexOf("urlprefix=")
            if (urlPrefixIdx >= 0) {
                val prefixPart = trimmed.substring(urlPrefixIdx + "urlprefix=".length)
                val b64Token = prefixPart.substringBefore(':').trim()
                val decoded = decodeBase64Flexible(b64Token)
                if (decoded != null) {
                    val urlStr = String(decoded, StandardCharsets.UTF_8)
                    toDashMpd(urlStr)?.let { return it }
                }
            }
            if (trimmed.startsWith("CloudFront-Policy=")) {
                val policyClean = trimmed.removePrefix("CloudFront-Policy=").trim()
                    .replace('-', '+')
                    .replace('_', '=')
                    .replace('~', '/')
                val decoded = decodeBase64Flexible(policyClean) ?: continue
                val parsed = runCatching {
                    mapAdapter.fromJson(String(decoded, StandardCharsets.UTF_8))
                }.getOrNull() ?: continue
                val statements = asList(parsed["Statement"])
                val first = statements.firstOrNull()?.let { asMap(it) } ?: continue
                val resource = str(first["Resource"]) ?: continue
                toDashMpd(resource)?.let { return it }
            }
        }
        return null
    }

    fun inferMediaTypeAndFormat(
        subjectType: Int,
        genres: List<String>,
        countryName: String? = null,
        groupTitle: String? = null
    ): Pair<String, String> {
        val isSeriesLike = subjectType == 2 || subjectType == 7
        if (!isSeriesLike) return "movie" to "MOVIE"
        val lowerGenres = genres.map { it.lowercase(Locale.ROOT) }
        val lowerGroup = groupTitle?.lowercase(Locale.ROOT).orEmpty()
        val lowerCountry = countryName?.lowercase(Locale.ROOT).orEmpty()

        return when {
            lowerGenres.any { it.contains("anime") || it.contains("animation") } ||
                lowerGroup.contains("anime") -> "anime" to "ANIME"
            lowerCountry.contains("korea") || lowerGroup.contains("k-drama") ||
                lowerGroup.contains("kdrama") || lowerGroup.contains("korean") -> "kdrama" to "KDRAMA"
            else -> "series" to "SERIES"
        }
    }

    fun parseSubjectToCatalogItem(
        subject: Map<String, Any?>,
        groupTitle: String? = null
    ): MovieBoxCatalogItem? {
        val idStr = MovieBoxClient.extractStringId(subject["subjectId"] ?: subject["id"]) ?: return null
        val rawTitle = str(subject["title"] ?: subject["name"]) ?: "Unknown"
        val title = cleanMovieBoxTitle(rawTitle).ifBlank { rawTitle }
        val stype = intVal(subject["subjectType"] ?: subject["stype"]) ?: 1
        val genres = parseGenres(subject["genre"] ?: subject["genres"])
        val countryName = str(subject["countryName"])
        val (mediaType, format) = inferMediaTypeAndFormat(stype, genres, countryName, groupTitle)

        val yearStr = str(subject["releaseDate"] ?: subject["year"] ?: subject["releaseInfo"])
        val year = yearStr?.let { YEAR_REGEX.find(it)?.value?.toIntOrNull() }
        val score = doubleVal(subject["imdbRatingValue"] ?: subject["imdbRate"] ?: subject["rating"])
            ?.takeIf { it > 0.0 }
        val description = str(subject["description"] ?: subject["intro"])
        val coverUrl = extractImageUrl(subject["cover"])
            ?: str(subject["coverUrl"] ?: subject["poster"] ?: subject["pic"])
        val stillsUrl = extractImageUrl(subject["stills"])
            ?: extractImageUrl(subject["image"])
            ?: str(subject["bannerUrl"] ?: subject["backdrop"])
            ?: coverUrl
        val seasonCount = intVal(subject["season"])

        return MovieBoxCatalogItem(
            subjectId = idStr,
            title = title,
            mediaType = mediaType,
            format = format,
            year = year,
            score = score,
            genres = genres,
            description = description,
            posterUrl = coverUrl,
            bannerUrl = stillsUrl,
            countryName = countryName,
            seasonCount = seasonCount,
            groupTitle = groupTitle
        )
    }

    fun parseHomepageItems(payload: Map<String, Any?>): List<MovieBoxCatalogItem> {
        val items = ArrayList<MovieBoxCatalogItem>()
        val seenIds = HashSet<String>()
        val groups = asList(payload["items"]).ifEmpty { asList(payload["_items"]) }

        for (rawGroup in groups) {
            val group = asMap(rawGroup) ?: continue
            val groupTitle = str(group["title"] ?: group["name"])
            val subjects = ArrayList<Map<String, Any?>>()

            val bannerObj = asMap(group["banner"])
            for (bRaw in asList(bannerObj?.get("banners"))) {
                val bMap = asMap(bRaw) ?: continue
                val bannerImg = extractImageUrl(bMap["image"]) ?: str(bMap["url"])
                val subj = asMap(bMap["subject"])?.toMutableMap() ?: continue
                if (!bannerImg.isNullOrBlank() && subj["bannerUrl"] == null) {
                    subj["bannerUrl"] = bannerImg
                }
                subjects.add(subj)
            }

            val customData = asMap(group["customData"])
            for (cRaw in asList(customData?.get("items"))) {
                val cMap = asMap(cRaw) ?: continue
                asMap(cMap["subject"])?.let { subjects.add(it) }
            }

            val rankingListData = asMap(group["rankingListData"])
            for (tabRaw in asList(rankingListData?.get("items"))) {
                val tabMap = asMap(tabRaw) ?: continue
                for (sRaw in asList(tabMap["subjects"])) {
                    asMap(sRaw)?.let { subjects.add(it) }
                }
            }

            val rankingData = asMap(group["rankingData"])
            for (rRaw in asList(rankingData?.get("items"))) {
                val rMap = asMap(rRaw) ?: continue
                (asMap(rMap["subject"]) ?: rMap).let { subjects.add(it) }
            }

            for (sRaw in asList(group["subjects"])) {
                asMap(sRaw)?.let { subjects.add(it) }
            }

            for (subjectMap in subjects) {
                val catalogItem = parseSubjectToCatalogItem(subjectMap, groupTitle) ?: continue
                if (seenIds.add(catalogItem.subjectId)) {
                    items.add(catalogItem)
                }
            }
        }
        return items
    }

    fun parseSearchItems(payload: Map<String, Any?>): List<MovieBoxCatalogItem> {
        val results = asList(payload["results"])
        val firstSubjects = results.firstOrNull()?.let { asMap(it) }?.let { asList(it["subjects"]) }
        val slice = if (!firstSubjects.isNullOrEmpty()) {
            firstSubjects
        } else {
            asList(payload["list"]).ifEmpty {
                results.flatMap { asList(asMap(it)?.get("subjects")) }
            }
        }

        val items = ArrayList<MovieBoxCatalogItem>()
        val seenIds = HashSet<String>()
        for (raw in slice) {
            val subj = asMap(raw) ?: continue
            if (subj["hasResource"] == false) continue
            val item = parseSubjectToCatalogItem(subj) ?: continue
            if (seenIds.add(item.subjectId)) {
                items.add(item)
            }
        }
        return items
    }

    fun parseDetails(payload: Map<String, Any?>): MovieBoxDetails? {
        val subject = asMap(payload["subject"]) ?: payload
        val idStr = MovieBoxClient.extractStringId(subject["subjectId"] ?: subject["id"]) ?: return null
        val rawTitle = str(subject["title"]) ?: "Unknown"
        val title = cleanMovieBoxTitle(rawTitle).ifBlank { rawTitle }
        val stype = intVal(subject["subjectType"] ?: subject["stype"]) ?: 1
        val genres = parseGenres(subject["genre"] ?: subject["genres"])
        val countryName = str(subject["countryName"])
        val (mediaType, format) = inferMediaTypeAndFormat(stype, genres, countryName)

        val yearStr = str(subject["releaseDate"] ?: subject["year"])
        val year = yearStr?.let { YEAR_REGEX.find(it)?.value?.toIntOrNull() }
        val description = str(subject["description"] ?: subject["intro"])
        val score = doubleVal(subject["imdbRatingValue"] ?: subject["imdbRate"] ?: subject["rating"])?.takeIf { it > 0.0 }
        val posterUrl = extractImageUrl(subject["cover"]) ?: str(subject["coverUrl"])
        val bannerUrl = extractImageUrl(subject["stills"]) ?: posterUrl

        val durationRaw = subject["duration"]
        val durationMin = when (durationRaw) {
            is Number -> (durationRaw.toLong() / 60L).toInt().takeIf { it > 0 }
            is String -> durationRaw.trim().filter { it.isDigit() }.toIntOrNull()?.takeIf { it > 0 }
            else -> null
        }

        val seasonsField = payload["seasons"] ?: subject["seasons"]
        val seasonsListRaw = when (seasonsField) {
            is Map<*, *> -> asList(asMap(seasonsField)?.get("seasons"))
            is List<*> -> seasonsField
            else -> emptyList()
        }

        val seasons = ArrayList<MovieBoxSeason>()
        for (sRaw in seasonsListRaw) {
            val sMap = asMap(sRaw) ?: continue
            val seNum = intVal(sMap["se"]) ?: 1
            val epNums = ArrayList<Int>()
            val explicitEps = asList(sMap["episodeNumbers"])
            if (explicitEps.isNotEmpty()) {
                for (eRaw in explicitEps) {
                    intVal(eRaw)?.takeIf { it > 0 }?.let { epNums.add(it) }
                }
            } else {
                val maxEp = intVal(sMap["maxEp"]) ?: 0
                for (epNum in 1..maxEp) {
                    epNums.add(epNum)
                }
            }
            if (epNums.isNotEmpty()) {
                seasons.add(MovieBoxSeason(seasonNumber = seNum, episodeNumbers = epNums.distinct().sorted()))
            }
        }

        val dubs = ArrayList<MovieBoxDubTrack>()
        for (dRaw in asList(subject["dubs"])) {
            val dMap = asMap(dRaw) ?: continue
            val subId = MovieBoxClient.extractStringId(dMap["subjectId"] ?: dMap["id"]).orEmpty()
            val lang = str(dMap["lanName"] ?: dMap["language"] ?: dMap["lang"]) ?: "Unknown"
            val label = str(dMap["title"] ?: dMap["name"] ?: dMap["lanName"]) ?: lang
            // Do not treat subtitle-only editions ("Arabic sub", "Spanish sub") as audio dub tracks
            val lower = lang.lowercase(Locale.ROOT)
            if (lower.endsWith(" sub") || lower.contains(" subtitle")) continue
            dubs.add(MovieBoxDubTrack(subjectId = subId, language = lang, label = label))
        }

        return MovieBoxDetails(
            subjectId = idStr,
            title = title,
            mediaType = mediaType,
            format = format,
            year = year,
            score = score,
            description = description,
            posterUrl = posterUrl,
            bannerUrl = bannerUrl,
            genres = genres,
            durationMinutes = durationMin,
            seasons = seasons,
            dubs = dubs
        )
    }

    fun parseResourceItemToRelease(item: Map<String, Any?>): MovieBoxRelease {
        val filename = str(item["fileName"] ?: item["title"]) ?: "Unknown Release"
        val resolution = item["resolution"]?.let { res ->
            when (res) {
                is Number -> "${res.toInt()}p"
                is String -> res.trim().takeIf { it.isNotEmpty() }?.let {
                    if (it.all { ch -> ch.isDigit() }) "${it}p" else it
                }
                else -> null
            }
        }
        val codec = str(item["codecName"] ?: item["codec"])
        val language = str(item["language"] ?: item["lanName"])
        val sizeBytes = longVal(item["size"])
        val season = intVal(item["se"])
        val episode = intVal(item["ep"])
        val resourceId = MovieBoxClient.extractStringId(item["resourceId"] ?: item["id"])

        val mirrors = ArrayList<MovieBoxMirror>()
        val link = str(item["resourceLink"] ?: item["url"])
            ?.takeIf { it.isNotEmpty() && !isDeprecationNoticeUrl(it) }
        if (link != null) {
            val label = str(item["uploadBy"] ?: item["source"]) ?: "Direct"
            mirrors.add(MovieBoxMirror(label = label, url = link, headers = emptyMap(), directFile = false))
        }

        return MovieBoxRelease(
            filename = filename,
            quality = resolution,
            codec = codec,
            language = language,
            sizeBytes = sizeBytes,
            season = season,
            episode = episode,
            mirrors = mirrors,
            resourceId = resourceId
        )
    }

    fun parseResourcePositionToRelease(
        payload: Map<String, Any?>,
        original: MovieBoxRelease,
        userAgent: String
    ): MovieBoxRelease? {
        val targetResourceId = original.resourceId ?: return null
        val items = asList(payload["list"])
        for (raw in items) {
            val itemMap = asMap(raw) ?: continue
            val candidate = parseResourceItemToRelease(itemMap)
            if (candidate.resourceId != targetResourceId ||
                candidate.season != original.season ||
                candidate.episode != original.episode
            ) {
                continue
            }
            val url = candidate.directUrl ?: continue
            val scheme = runCatching { URI(url).scheme?.lowercase(Locale.ROOT) }.getOrNull()
            if (scheme != "http" && scheme != "https") continue

            val recoveredMirrors = candidate.mirrors.map { m ->
                val isBcdn = isBcdnNoRefererHost(m.url)
                m.copy(
                    directFile = true,
                    headers = if (isBcdn) {
                        mapOf("User-Agent" to userAgent)
                    } else {
                        mapOf(
                            "Referer" to MovieBoxClient.STREAM_REFERER,
                            "User-Agent" to userAgent
                        )
                    }
                )
            }
            return original.copy(
                mirrors = recoveredMirrors,
                sizeBytes = candidate.sizeBytes ?: original.sizeBytes
            )
        }
        return null
    }

    fun parseDetectorToReleases(
        details: Map<String, Any?>,
        season: Int,
        episode: Int,
        userAgent: String
    ): List<MovieBoxRelease> {
        val detectors = asList(details["resourceDetectors"])
        if (detectors.isEmpty()) return emptyList()
        val title = str(details["title"]).orEmpty()

        val items = ArrayList<Map<String, Any?>>()
        for (dRaw in detectors) {
            val detector = asMap(dRaw) ?: continue
            val resList = asList(detector["resolutionList"])
            if (resList.isNotEmpty()) {
                resList.mapNotNullTo(items) { asMap(it) }
                continue
            }
            val downloadUrl = str(detector["downloadUrl"]) ?: continue
            val sourceLink = str(detector["resourceLink"]).orEmpty()
            val synthetic = LinkedHashMap<String, Any?>()
            synthetic["title"] = title
            synthetic["resourceLink"] = downloadUrl
            synthetic["se"] = 0
            synthetic["ep"] = 0
            detector["firstSize"]?.let { synthetic["size"] = it }
            detector["codecName"]?.let { synthetic["codecName"] = it }
            detector["resourceId"]?.let { synthetic["resourceId"] = it }
            detector["uploadBy"]?.let { synthetic["uploadBy"] = it }
            RES_LINK_REGEX.find(sourceLink)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { res ->
                synthetic["resolution"] = res
            }
            items.add(synthetic)
        }

        val releases = ArrayList<MovieBoxRelease>()
        for (itemMap in items) {
            val rel = parseResourceItemToRelease(itemMap)
            if ((rel.season ?: 0) != season || (rel.episode ?: 0) != episode) continue
            val url = rel.directUrl ?: continue
            val scheme = runCatching { URI(url).scheme?.lowercase(Locale.ROOT) }.getOrNull()
            if (scheme != "http" && scheme != "https") continue
            releases.add(
                rel.copy(
                    mirrors = rel.mirrors.map { m ->
                        val isBcdn = isBcdnNoRefererHost(m.url)
                        m.copy(
                            directFile = true,
                            headers = if (isBcdn) {
                                mapOf("User-Agent" to userAgent)
                            } else {
                                mapOf(
                                    "Referer" to MovieBoxClient.STREAM_REFERER,
                                    "User-Agent" to userAgent
                                )
                            }
                        )
                    }
                )
            )
        }
        return releases
    }

    fun parsePlayInfoToReleases(
        payload: Map<String, Any?>,
        season: Int,
        episode: Int,
        userAgent: String
    ): List<MovieBoxRelease> {
        val rawTitlePrefix = str(payload["title"]) ?: "Direct Stream"
        val titlePrefix = cleanMovieBoxTitle(rawTitlePrefix).ifBlank { "Direct Stream" }
        val streams = asList(payload["streams"])
        if (streams.isEmpty()) return emptyList()

        val releases = ArrayList<MovieBoxRelease>()
        for (sRaw in streams) {
            val stream = asMap(sRaw) ?: continue
            val streamId = MovieBoxClient.extractStringId(stream["id"])
            val formatType = str(stream["format"]) ?: "MP4"
            val codec = str(stream["codecName"] ?: stream["codec"])
            val sizeBytes = longVal(stream["size"])
            val resolutionsStr = str(stream["resolutions"] ?: payload["displayResolutions"]) ?: "1080,720,480"
            val signCookie = str(stream["signCookie"]).orEmpty()
            val streamUrl = str(stream["url"]).orEmpty()

            val playableUrl = resolveDashManifestFromPolicy(signCookie) ?: run {
                if (isDeprecationNoticeUrl(streamUrl)) null
                else if (streamUrl.startsWith("http")) streamUrl
                else null
            } ?: continue

            val headers = LinkedHashMap<String, String>()
            if (!isBcdnNoRefererHost(playableUrl)) {
                headers["Referer"] = MovieBoxClient.STREAM_REFERER
            }
            headers["User-Agent"] = userAgent
            if (signCookie.isNotEmpty()) {
                val cleanCookie = signCookie.trimEnd(';')
                    .split(';')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString("; ")
                if (cleanCookie.isNotEmpty()) {
                    headers["Cookie"] = cleanCookie
                }
            }

            val parsedRes = resolutionsStr.split(',')
                .mapNotNull { it.trim().toIntOrNull() }
                .distinct()
                .sortedDescending()
            val resList = if (parsedRes.isEmpty()) listOf(1080) else parsedRes
            val codecDisp = codec ?: formatType
            val highestRes = (resList.firstOrNull() ?: 1080).toDouble()

            for (res in resList) {
                val resLabel = "${res}p"
                val filename = if (season > 0 && episode > 0) {
                    "$titlePrefix S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')} $resLabel $codecDisp"
                } else {
                    "$titlePrefix $resLabel $codecDisp"
                }
                val scaledSize = sizeBytes?.let { total ->
                    if (res >= highestRes || highestRes <= 0.0) {
                        total
                    } else {
                        val scale = (res.toDouble() / highestRes).pow(1.6).coerceIn(0.15, 1.0)
                        (total.toDouble() * scale).toLong()
                    }
                }
                val isManifest = playableUrl.contains(".mpd", ignoreCase = true) ||
                    playableUrl.contains(".m3u8", ignoreCase = true) ||
                    formatType.equals("DASH", ignoreCase = true) ||
                    formatType.equals("HLS", ignoreCase = true)
                releases.add(
                    MovieBoxRelease(
                        filename = filename,
                        quality = resLabel,
                        codec = codec,
                        language = null,
                        sizeBytes = scaledSize,
                        season = season.takeIf { it > 0 },
                        episode = episode.takeIf { it > 0 },
                        mirrors = listOf(
                            MovieBoxMirror(
                                label = "$resLabel $codecDisp",
                                url = playableUrl,
                                headers = headers,
                                directFile = !isManifest
                            )
                        ),
                        resourceId = if (isManifest) null else streamId
                    )
                )
            }
        }
        return releases
    }

    fun parseCaptions(payload: Map<String, Any?>): List<MovieBoxSubtitle> {
        val captions = asList(payload["extCaptions"])
        if (captions.isEmpty()) return emptyList()
        val seenUrls = HashSet<String>()
        val result = ArrayList<MovieBoxSubtitle>()
        for (cRaw in captions) {
            val cap = asMap(cRaw) ?: continue
            val url = str(cap["url"]) ?: continue
            if (url.contains("aa348f2541d13ffe")) continue
            val size = longVal(cap["size"]) ?: 0L
            if (size in 1L..50L) continue
            val name = str(cap["lanName"]) ?: str(cap["lan"]) ?: "Unknown"
            if (name.equals("in", ignoreCase = true) && (size == 0L || size <= 100L)) continue
            if (seenUrls.add(url)) {
                result.add(MovieBoxSubtitle(name = name, url = url))
            }
        }
        return result
    }

    fun extractEpisodeDurationSeconds(
        resourcesPayload: Map<String, Any?>,
        season: Int,
        episode: Int
    ): Long? {
        val list = asList(resourcesPayload["list"])
        val match = list.firstNotNullOfOrNull { raw ->
            val item = asMap(raw) ?: return@firstNotNullOfOrNull null
            val se = intVal(item["se"]) ?: 0
            val ep = intVal(item["ep"]) ?: 0
            if (se == season && ep == episode) item else null
        } ?: return null
        return longVal(match["duration"])?.takeIf { it > 0L }
    }

    fun extractInvalidPlayInfoUrls(
        playInfoPayload: Map<String, Any?>,
        expectedDurationSeconds: Long?
    ): Set<String> {
        val streams = asList(playInfoPayload["streams"])
        if (streams.isEmpty()) return emptySet()
        val expected = expectedDurationSeconds?.takeIf { it >= 300L }
        val invalid = HashSet<String>()
        val minAcceptableSeconds = expected?.let { (it * 85L) / 100L }
        for (raw in streams) {
            val stream = asMap(raw) ?: continue
            val url = str(stream["url"]) ?: continue
            val base = url.substringBefore('?')
            val duration = longVal(stream["duration"])
            val isPreviewPath = base.lowercase(Locale.ROOT).contains("/preview/")
            val isShortPreviewDuration = if (minAcceptableSeconds != null) {
                duration != null && duration > 0L && duration < minAcceptableSeconds
            } else {
                duration != null && duration in 1L..960L
            }
            if (isPreviewPath || isShortPreviewDuration) {
                invalid.add(base)
            }
        }
        return invalid
    }

    fun isBcdnNoRefererHost(url: String): Boolean {
        val host = runCatching { URI(url).host?.lowercase(Locale.ROOT) }.getOrNull() ?: return false
        return BCDN_HOST_REGEX.matches(host)
    }

    private val BCDN_HOST_REGEX = Regex("^(?:bcdn|macdn)[0-9]*\\..*")

    fun placeholderStreamCount(payload: Map<String, Any?>): Int =
        asList(payload["streams"]).count { raw ->
            val url = str(asMap(raw)?.get("url")) ?: return@count false
            isDeprecationNoticeUrl(url)
        }

    // --- Safe Map/List/Scalar Helpers ---

    @Suppress("UNCHECKED_CAST")
    fun asMap(raw: Any?): Map<String, Any?>? = raw as? Map<String, Any?>

    fun asList(raw: Any?): List<Any?> = raw as? List<Any?> ?: emptyList()

    fun str(raw: Any?): String? = (raw as? String)?.trim()?.takeIf { it.isNotEmpty() }

    fun intVal(raw: Any?): Int? = when (raw) {
        is Number -> raw.toInt()
        is String -> raw.trim().toIntOrNull()
        else -> null
    }

    fun longVal(raw: Any?): Long? = when (raw) {
        is Number -> raw.toLong()
        is String -> raw.trim().toLongOrNull()
        else -> null
    }

    fun doubleVal(raw: Any?): Double? = when (raw) {
        is Number -> raw.toDouble()
        is String -> raw.trim().toDoubleOrNull()
        else -> null
    }

    private fun extractImageUrl(raw: Any?): String? =
        asMap(raw)?.let { str(it["url"]) } ?: str(raw)

    private fun parseGenres(raw: Any?): List<String> = when (raw) {
        is List<*> -> raw.mapNotNull { str(it) }
        is String -> raw.split(',', '/', '|').map { it.trim() }.filter { it.isNotEmpty() }
        else -> emptyList()
    }
}
