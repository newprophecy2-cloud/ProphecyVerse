package com.example.feature.tv

import android.content.Context
import android.net.Uri
import com.example.data.cloudflare.CloudflareApiClient
import org.json.JSONArray
import org.json.JSONObject

data class TvStreamSource(
    val id: String,
    val sourceRepo: String,
    val streamUrl: String,
    val streamFormat: String,
    val quality: String,
    val referrer: String,
    val userAgent: String,
    val healthStatus: String,
    val priority: Int
)

data class TvChannel(
    val id: String,
    val canonicalKey: String,
    val name: String,
    val logoUrl: String,
    val category: String,
    val country: String,
    val countryCode: String,
    val language: String,
    val epgChannelId: String,
    val streamUrl: String,
    val sources: List<TvStreamSource>
)

data class TvGroupedData(
    val trending: List<TvChannel>,
    val latest: List<TvChannel>,
    val categories: Map<String, List<TvChannel>>,
    val total: Int
)

data class TvCountryOption(
    val country: String,
    val count: Int
)

object TvRepository {
    private fun parseSource(obj: JSONObject): TvStreamSource? {
        val url = obj.optString("stream_url", "").trim()
        if (url.isBlank()) return null
        return TvStreamSource(
            id = obj.optString("id", ""),
            sourceRepo = obj.optString("source_repo", ""),
            streamUrl = url,
            streamFormat = obj.optString("stream_format", "hls"),
            quality = obj.optString("quality", "HD"),
            referrer = obj.optString("referrer", ""),
            userAgent = obj.optString("user_agent", ""),
            healthStatus = obj.optString("health_status", "ACTIVE"),
            priority = obj.optInt("priority", 50)
        )
    }

    private fun parseChannel(obj: JSONObject): TvChannel? {
        val id = obj.optString("id", "").trim()
        val name = obj.optString("name", "").trim()
        if (id.isBlank() || name.isBlank()) return null
        val srcArr = obj.optJSONArray("sources") ?: JSONArray()
        val sources = buildList {
            for (i in 0 until srcArr.length()) {
                val item = srcArr.optJSONObject(i) ?: continue
                parseSource(item)?.let { add(it) }
            }
        }
        val primaryUrl = obj.optString("streamUrl", "").trim().ifBlank {
            sources.firstOrNull()?.streamUrl.orEmpty()
        }
        return TvChannel(
            id = id,
            canonicalKey = obj.optString("canonical_key", id),
            name = name,
            logoUrl = obj.optString("logo_url", "").trim(),
            category = obj.optString("category", "General").ifBlank { "General" },
            country = obj.optString("country", "International").ifBlank { "International" },
            countryCode = obj.optString("country_code", ""),
            language = obj.optString("language", "English"),
            epgChannelId = obj.optString("epg_channel_id", ""),
            streamUrl = primaryUrl,
            sources = sources
        )
    }

    private fun parseChannelArray(arr: JSONArray?): List<TvChannel> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseChannel(obj)?.let { ch ->
                    if (ch.streamUrl.isNotBlank() || ch.sources.isNotEmpty()) add(ch)
                }
            }
        }
    }

    suspend fun fetchGroupedChannels(
        context: Context,
        country: String = "",
        query: String = ""
    ): Result<TvGroupedData> = runCatching {
        val params = buildList {
            add("grouped=1")
            if (country.isNotBlank()) add("country=${Uri.encode(country)}")
            if (query.isNotBlank()) add("q=${Uri.encode(query)}")
        }.joinToString("&")
        val json = CloudflareApiClient.get(context, "/v1/tv/channels?$params", authenticated = false)
        if (!json.optBoolean("ok", true)) {
            throw IllegalStateException(json.optString("error", "Unable to load live TV channels."))
        }
        val trending = parseChannelArray(json.optJSONArray("trending"))
        val latest = parseChannelArray(json.optJSONArray("latest"))
        val catObj = json.optJSONObject("categories") ?: JSONObject()
        val categories = linkedMapOf<String, List<TvChannel>>()
        val keys = catObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val list = parseChannelArray(catObj.optJSONArray(k))
            if (list.isNotEmpty()) categories[k] = list
        }
        TvGroupedData(
            trending = trending,
            latest = latest,
            categories = categories,
            total = json.optInt("total", trending.size)
        )
    }

    suspend fun fetchChannelById(context: Context, channelId: String): Result<TvChannel> = runCatching {
        val json = CloudflareApiClient.get(
            context,
            "/v1/tv/channels/${Uri.encode(channelId)}",
            authenticated = false
        )
        val chObj = json.optJSONObject("channel")
            ?: throw IllegalStateException(json.optString("error", "TV channel unavailable."))
        parseChannel(chObj) ?: throw IllegalStateException("TV channel unavailable.")
    }

    suspend fun fetchCountries(context: Context): Result<List<TvCountryOption>> = runCatching {
        val json = CloudflareApiClient.get(context, "/v1/tv/countries", authenticated = false)
        val arr = json.optJSONArray("countries") ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("country", "").trim()
                if (name.isNotBlank()) {
                    add(TvCountryOption(name, o.optInt("count", 0)))
                }
            }
        }
    }

    suspend fun recordPlay(context: Context, channelId: String) {
        runCatching {
            CloudflareApiClient.post(
                context,
                "/v1/tv/channels/${Uri.encode(channelId)}/play",
                JSONObject(),
                authenticated = false
            )
        }
    }

    suspend fun reportSourceHealth(context: Context, sourceId: String, ok: Boolean) {
        if (sourceId.isBlank()) return
        runCatching {
            CloudflareApiClient.post(
                context,
                "/v1/tv/sources/${Uri.encode(sourceId)}/report",
                JSONObject().put("ok", ok),
                authenticated = false
            )
        }
    }
}
