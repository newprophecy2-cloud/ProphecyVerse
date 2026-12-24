package com.example.data.collab

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.cloudflare.CloudflareApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class PartnerSocialLink(
    val label: String,
    val url: String
)

data class PartnerProfile(
    val id: String,
    val name: String,
    val slug: String,
    val category: String = "PARTNERSHIP", // "PARTNERSHIP" | "SPONSORSHIP"
    val title: String = "",
    val shortDescription: String,
    val aboutText: String,
    val communityInfo: String,
    val collaborationInfo: String = "",
    val logoUrl: String,
    val coverBannerUrl: String,
    val facebookPageUrl: String,
    val facebookGroupUrl: String,
    val websiteUrl: String,
    val socialLinks: List<PartnerSocialLink>,
    val exploreUrl: String,
    val joinCommunityUrl: String,
    val redeemButtonText: String = "Get Redeem Code",
    val redeemCodeUrl: String = "",
    val redeemButtonIcon: String = "redeem",
    val redeemButtonColor: String = "#F59E0B",
    val redeemButtonEnabled: Boolean = false,
    val isFeatured: Boolean,
    val isActive: Boolean,
    val displayOrder: Int
)

enum class HeroCollabMode {
    NORMAL,
    NORMAL_PLUS_SINGLE,
    NORMAL_PLUS_MULTI,
    COLLAB_ONLY;

    companion object {
        fun fromRaw(raw: String?): HeroCollabMode = when (raw?.trim()?.uppercase()) {
            "NORMAL_PLUS_SINGLE" -> NORMAL_PLUS_SINGLE
            "NORMAL_PLUS_MULTI" -> NORMAL_PLUS_MULTI
            "COLLAB_ONLY" -> COLLAB_ONLY
            else -> NORMAL
        }
    }
}

data class HeroCollabCover(
    val id: String,
    val title: String,
    val imageUrl: String,
    val destinationUrl: String,
    val fitMode: String = "cover",
    val displayOrder: Int = 0
)

data class HeroCollabConfig(
    val mode: HeroCollabMode = HeroCollabMode.NORMAL,
    val normalBannerEnabled: Boolean = true,
    val normalBannerUrl: String = "",
    val normalBannerLink: String = "",
    val covers: List<HeroCollabCover> = emptyList(),
    val updatedAtMs: Long = 0L
)

data class CollabPopupButton(
    val id: String,
    val label: String,
    val url: String,
    val icon: String = "",
    val textColor: String = "#FFFFFF",
    val bgColor: String = "#F59E0B",
    val size: String = "medium",
    val position: String = "below_image",
    val displayOrder: Int = 0
)

data class CollabPopupConfig(
    val imageUrl: String = "",
    val imageClickUrl: String = "",
    val headline: String = "",
    val subtitle: String = "",
    val sizePreset: String = "large",
    val customWidth: Int = 380,
    val customHeight: Int = 540,
    val mobileWidth: Int = 360,
    val mobileHeight: Int = 540,
    val desktopWidth: Int = 520,
    val desktopHeight: Int = 620,
    val maxWidth: Int = 600,
    val maxHeight: Int = 620,
    val responsiveScaling: Boolean = true,
    val lockAspectRatio: Boolean = true,
    val fitMode: String = "contain",
    val borderRadius: Int = 20,
    val position: String = "center",
    val frequency: String = "once_per_session",
    val customFrequencyHours: Int = 24,
    val isEnabled: Boolean = false,
    val updatedAtMs: Long = 0L,
    val buttons: List<CollabPopupButton> = emptyList()
)

data class CollabConfigState(
    val version: Long = 0L,
    val partnersSectionEnabled: Boolean = false,
    val isAuthorized: Boolean = false,
    val hero: HeroCollabConfig = HeroCollabConfig(),
    val popup: CollabPopupConfig = CollabPopupConfig()
)

object PartnersCollabRepository {
    private const val PREFS_NAME = "pv_collab_popup_prefs"
    private const val KEY_LAST_SHOWN_AT_MS = "last_shown_at_ms"
    private const val KEY_LAST_SHOWN_VERSION = "last_shown_version"
    private const val KEY_CACHED_COLLAB_JSON = "cached_collab_config_json"

    private val _collabConfig = MutableStateFlow(CollabConfigState())
    val collabConfig: StateFlow<CollabConfigState> = _collabConfig.asStateFlow()

    @Volatile
    private var shownInCurrentSessionVersion: Long = -1L

    @Volatile
    private var cacheInitialized = false

    fun initFromCache(context: Context) {
        if (cacheInitialized) return
        cacheInitialized = true
        runCatching {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CACHED_COLLAB_JSON, null)
                ?.trim()
                .orEmpty()
            if (raw.isNotBlank()) {
                val parsed = parseCollabConfigJson(JSONObject(raw))
                if (parsed != null && !_collabConfig.value.isAuthorized) {
                    _collabConfig.value = parsed
                }
            }
        }
    }

    fun isValidExternalUrl(raw: String?): Boolean {
        val s = raw?.trim().orEmpty()
        if (s.isBlank()) return false
        val u = runCatching { Uri.parse(s) }.getOrNull() ?: return false
        val scheme = u.scheme?.lowercase().orEmpty()
        return (scheme == "http" || scheme == "https") && !u.host.isNullOrBlank()
    }

    fun openExternalUrl(context: Context, rawUrl: String?): Boolean {
        if (!isValidExternalUrl(rawUrl)) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl!!.trim()))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    suspend fun fetchPartners(query: String = "", context: Context? = null): Result<List<PartnerProfile>> = withContext(Dispatchers.IO) {
        runCatching {
            val qPart = if (query.isNotBlank()) "?q=${Uri.encode(query.trim())}" else ""
            val root = CloudflareApiClient.getPublic("/v1/partners$qPart", context)
            if (!root.optBoolean("ok", false)) {
                val msg = root.optString("error").ifBlank {
                    val code = root.optInt("_httpCode", 0)
                    if (code > 0) "HTTP $code" else "Unable to load partners"
                }
                error(msg)
            }
            val arr = root.optJSONObject("data")?.optJSONArray("items") ?: JSONArray()
            (0 until arr.length()).mapNotNull { parsePartner(arr.optJSONObject(it)) }
        }
    }

    suspend fun fetchPartnerProfile(idOrSlug: String, context: Context? = null): Result<PartnerProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val root = CloudflareApiClient.getPublic("/v1/partners/${Uri.encode(idOrSlug)}", context)
            if (!root.optBoolean("ok", false)) {
                val msg = root.optString("error").ifBlank {
                    val code = root.optInt("_httpCode", 0)
                    if (code > 0) "HTTP $code" else "Partner not found"
                }
                error(msg)
            }
            val obj = root.optJSONObject("data")?.optJSONObject("partner")
                ?: error("Partner not found")
            parsePartner(obj) ?: error("Invalid partner response")
        }
    }

    internal fun parseCollabConfigJson(root: JSONObject): CollabConfigState? {
        if (!root.optBoolean("ok", false)) return null
        val d = root.optJSONObject("data") ?: return null
        val heroObj = d.optJSONObject("hero") ?: return null
        val coversArr = heroObj.optJSONArray("covers") ?: JSONArray()
        val covers = (0 until coversArr.length()).mapNotNull { idx ->
            val c = coversArr.optJSONObject(idx) ?: return@mapNotNull null
            val img = c.optString("imageUrl").trim()
            if (!isValidExternalUrl(img)) return@mapNotNull null
            HeroCollabCover(
                id = c.optString("id"),
                title = c.optString("title"),
                imageUrl = img,
                destinationUrl = c.optString("destinationUrl").trim(),
                fitMode = c.optString("fitMode", "cover"),
                displayOrder = c.optInt("displayOrder", idx)
            )
        }.sortedBy { it.displayOrder }

        val hero = HeroCollabConfig(
            mode = HeroCollabMode.fromRaw(heroObj.optString("mode")),
            normalBannerEnabled = heroObj.optBoolean("normalBannerEnabled", true),
            normalBannerUrl = heroObj.optString("normalBannerUrl").trim(),
            normalBannerLink = heroObj.optString("normalBannerLink").trim(),
            covers = covers,
            updatedAtMs = heroObj.optLong("updatedAtMs", 0L)
        )

        val popObj = d.optJSONObject("popup") ?: JSONObject()
        val btnsArr = popObj.optJSONArray("buttons") ?: JSONArray()
        val buttons = (0 until btnsArr.length()).mapNotNull { idx ->
            val b = btnsArr.optJSONObject(idx) ?: return@mapNotNull null
            val label = b.optString("label").trim()
            val url = b.optString("url").trim()
            if (label.isBlank() || !isValidExternalUrl(url)) return@mapNotNull null
            CollabPopupButton(
                id = b.optString("id"),
                label = label,
                url = url,
                icon = b.optString("icon"),
                textColor = b.optString("textColor", "#FFFFFF"),
                bgColor = b.optString("bgColor", "#F59E0B"),
                size = b.optString("size", "medium"),
                position = b.optString("position", "below_image"),
                displayOrder = b.optInt("displayOrder", idx)
            )
        }.sortedBy { it.displayOrder }

        val popup = CollabPopupConfig(
            imageUrl = normalizeMediaUrl(popObj.optString("imageUrl")),
            imageClickUrl = popObj.optString("imageClickUrl").trim(),
            headline = popObj.optString("headline").trim(),
            subtitle = popObj.optString("subtitle").trim(),
            sizePreset = popObj.optString("sizePreset", "large"),
            customWidth = popObj.optInt("customWidth", 380),
            customHeight = popObj.optInt("customHeight", 540),
            mobileWidth = popObj.optInt("mobileWidth", 360),
            mobileHeight = popObj.optInt("mobileHeight", 540),
            desktopWidth = popObj.optInt("desktopWidth", 520),
            desktopHeight = popObj.optInt("desktopHeight", 620),
            maxWidth = popObj.optInt("maxWidth", 600),
            maxHeight = popObj.optInt("maxHeight", 620),
            responsiveScaling = popObj.optBoolean("responsiveScaling", true),
            lockAspectRatio = popObj.optBoolean("lockAspectRatio", true),
            fitMode = popObj.optString("fitMode", "contain"),
            borderRadius = popObj.optInt("borderRadius", 20),
            position = popObj.optString("position", "center"),
            frequency = popObj.optString("frequency", "once_per_session"),
            customFrequencyHours = popObj.optInt("customFrequencyHours", 24),
            isEnabled = popObj.optBoolean("isEnabled", false),
            updatedAtMs = popObj.optLong("updatedAtMs", 0L),
            buttons = buttons
        )

        val partnersEnabled = if (d.has("partnersSectionEnabled")) {
            d.optBoolean("partnersSectionEnabled", true)
        } else {
            true
        }

        return CollabConfigState(
            version = d.optLong("version", 0L),
            partnersSectionEnabled = partnersEnabled,
            isAuthorized = true,
            hero = hero,
            popup = popup
        )
    }

    suspend fun refreshCollabConfig(context: Context? = null): Result<CollabConfigState> = withContext(Dispatchers.IO) {
        if (context != null) initFromCache(context)
        runCatching {
            val root = CloudflareApiClient.getPublic("/v1/collab/config", context)
            val parsed = parseCollabConfigJson(root)
                ?: error(root.optString("error").ifBlank { "Invalid collaboration configuration response" })
            _collabConfig.value = parsed
            if (context != null) {
                runCatching {
                    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_CACHED_COLLAB_JSON, root.toString())
                        .apply()
                }
            }
            parsed
        }
    }

    fun shouldShowPopup(context: Context, popup: CollabPopupConfig): Boolean {
        if (!popup.isEnabled || !isValidExternalUrl(popup.imageUrl)) return false
        val version = popup.updatedAtMs
        if (shownInCurrentSessionVersion == version) return false

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastAt = prefs.getLong(KEY_LAST_SHOWN_AT_MS, 0L)
        val lastVer = prefs.getLong(KEY_LAST_SHOWN_VERSION, -1L)
        if (lastVer != version) return true

        val now = System.currentTimeMillis()
        return when (popup.frequency) {
            "once_per_day" -> (now - lastAt) >= 24L * 60L * 60L * 1000L
            "custom" -> (now - lastAt) >= popup.customFrequencyHours.coerceAtLeast(1).toLong() * 60L * 60L * 1000L
            else -> false // once_per_session already checked above via shownInCurrentSessionVersion
        }
    }

    fun markPopupShown(context: Context, popup: CollabPopupConfig) {
        shownInCurrentSessionVersion = popup.updatedAtMs
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_SHOWN_AT_MS, System.currentTimeMillis())
            .putLong(KEY_LAST_SHOWN_VERSION, popup.updatedAtMs)
            .apply()
    }

    private fun normalizeMediaUrl(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.isBlank()) return ""
        return if (s.startsWith("https://prophecyverse.tech/v1/media/")) {
            s.replaceFirst("https://prophecyverse.tech/v1/media/", "${CloudflareApiClient.BASE_URL}/v1/media/")
        } else if (s.startsWith("/v1/media/")) {
            "${CloudflareApiClient.BASE_URL}$s"
        } else {
            s
        }
    }

    private fun okhttp3.Response.statusCodeCompat(): Int = this.code

    private fun parsePartner(o: JSONObject?): PartnerProfile? {
        if (o == null) return null
        val id = o.optString("id").trim()
        val name = o.optString("name").trim()
        if (id.isBlank() || name.isBlank()) return null
        val socArr = o.optJSONArray("socialLinks") ?: JSONArray()
        val socials = (0 until socArr.length()).mapNotNull { idx ->
            val s = socArr.optJSONObject(idx) ?: return@mapNotNull null
            val u = s.optString("url").trim()
            if (!isValidExternalUrl(u)) return@mapNotNull null
            PartnerSocialLink(
                label = s.optString("label", "Link").trim(),
                url = u
            )
        }
        val rawCategory = o.optString("category")
            .ifBlank { o.optString("section") }
            .ifBlank { o.optString("type") }
            .trim()
            .uppercase()
        val category = if (rawCategory.contains("SPONSOR")) "SPONSORSHIP" else "PARTNERSHIP"
        val redeemUrl = o.optString("redeemCodeUrl")
            .ifBlank { o.optString("externalUrl") }
            .trim()
        val redeemEnabled = o.optBoolean("redeemButtonEnabled", redeemUrl.isNotBlank()) && isValidExternalUrl(redeemUrl)
        return PartnerProfile(
            id = id,
            name = name,
            slug = o.optString("slug", id),
            category = category,
            title = o.optString("title").trim(),
            shortDescription = o.optString("shortDescription"),
            aboutText = o.optString("aboutText"),
            communityInfo = o.optString("communityInfo"),
            collaborationInfo = o.optString("collaborationInfo"),
            logoUrl = normalizeMediaUrl(o.optString("logoUrl")),
            coverBannerUrl = normalizeMediaUrl(o.optString("coverBannerUrl")),
            facebookPageUrl = o.optString("facebookPageUrl").trim(),
            facebookGroupUrl = o.optString("facebookGroupUrl").trim(),
            websiteUrl = o.optString("websiteUrl").trim(),
            socialLinks = socials,
            exploreUrl = o.optString("exploreUrl").trim(),
            joinCommunityUrl = o.optString("joinCommunityUrl").trim(),
            redeemButtonText = o.optString("buttonText")
                .ifBlank { o.optString("redeemButtonText", "Get Redeem Code") }
                .ifBlank { "Get Redeem Code" },
            redeemCodeUrl = redeemUrl,
            redeemButtonIcon = o.optString("redeemButtonIcon", "redeem"),
            redeemButtonColor = o.optString("redeemButtonColor", "#F59E0B").ifBlank { "#F59E0B" },
            redeemButtonEnabled = redeemEnabled,
            isFeatured = o.optBoolean("isFeatured", false),
            isActive = o.optBoolean("isActive", true),
            displayOrder = o.optInt("displayOrder", 0)
        )
    }
}
