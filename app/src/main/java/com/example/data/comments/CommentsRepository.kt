package com.example.data.comments

import android.content.Context
import com.example.data.cloudflare.CloudflareApiClient
import org.json.JSONObject

data class MovieComment(
    val id: String,
    val mediaKey: String,
    val mediaTitle: String,
    val uid: String,
    val authorName: String,
    val authorPhotoUrl: String? = null,
    val authorTier: String = "NORMAL",
    val text: String,
    val imageUrl: String? = null,
    val parentId: String? = null,
    val repliesCount: Int = 0,
    val likesCount: Int = 0,
    val likedByMe: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

object CommentsRepository {

    private val URL_REGEX = Regex(
        """(https?://|www\.|[a-zA-Z0-9-]+\.(com|net|org|io|tv|me|xyz|top|cc|gg|tk|info|biz|in|bd)(/|\b))""",
        RegexOption.IGNORE_CASE
    )

    fun canonicalMediaKey(raw: String): String =
        raw.trim().replace(Regex("""(?:_s\d+_e\d+|:s\d+:e\d+|_ep?\d+)$""", RegexOption.IGNORE_CASE), "")

    fun containsUrl(text: String): Boolean = URL_REGEX.containsMatchIn(text)

    suspend fun loadComments(
        context: Context,
        mediaKey: String,
        limit: Int = 60,
        offset: Int = 0
    ): List<MovieComment> {
        val canonicalKey = canonicalMediaKey(mediaKey)
        val enc = java.net.URLEncoder.encode(canonicalKey, "UTF-8")
        val res = CloudflareApiClient.get(
            context,
            "/v1/comments?mediaKey=$enc&limit=$limit&offset=$offset",
            authenticated = true
        )
        val arr = res.optJSONArray("comments") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(parseComment(o, canonicalKey))
            }
        }
    }

    suspend fun uploadCommentPhoto(
        context: Context,
        bytes: ByteArray,
        contentType: String = "image/jpeg"
    ): Result<String> {
        if (bytes.isEmpty() || bytes.size > 3 * 1024 * 1024) {
            return Result.failure(IllegalArgumentException("Image must be under 3 MB."))
        }
        val normalizedType = when {
            contentType.contains("png", ignoreCase = true) -> "image/png"
            contentType.contains("webp", ignoreCase = true) -> "image/webp"
            else -> "image/jpeg"
        }
        val res = CloudflareApiClient.postBinary(context, "/v1/comments/photo", bytes, normalizedType)
        val url = res.optString("imageUrl").takeIf { res.optBoolean("ok", false) && it.isNotBlank() }
        return if (url != null) {
            Result.success(url)
        } else {
            Result.failure(IllegalStateException(res.optString("error", "Photo upload failed.")))
        }
    }

    sealed class PostResult {
        data class Success(val comment: MovieComment) : PostResult()
        data class Rejected(val reason: String) : PostResult()
    }

    suspend fun postComment(
        context: Context,
        mediaKey: String,
        mediaTitle: String,
        rawText: String,
        imageUrl: String? = null,
        parentId: String? = null
    ): PostResult {
        val trimmed = rawText.trim()
        if (imageUrl.isNullOrBlank() && trimmed.length < 2) {
            return PostResult.Rejected("Comment is too short.")
        }
        if (trimmed.length > 500) return PostResult.Rejected("Comment must be 500 characters or fewer.")
        if (trimmed.isNotEmpty() && containsUrl(trimmed)) {
            return PostResult.Rejected("Links and URLs are not allowed in comments.")
        }

        val body = JSONObject().apply {
            put("mediaKey", mediaKey)
            put("mediaTitle", mediaTitle)
            put("text", trimmed)
            if (!imageUrl.isNullOrBlank()) put("imageUrl", imageUrl)
            if (!parentId.isNullOrBlank()) put("parentId", parentId)
        }
        val res = CloudflareApiClient.post(context, "/v1/comments", body)
        if (!res.optBoolean("ok", false)) {
            return PostResult.Rejected(res.optString("error", "Failed to post comment."))
        }
        val o = res.optJSONObject("comment")
            ?: return PostResult.Success(
                MovieComment(
                    id = "cmt_${System.currentTimeMillis()}",
                    mediaKey = mediaKey,
                    mediaTitle = mediaTitle,
                    uid = CloudflareApiClient.getUid(context) ?: "guest",
                    authorName = "Viewer",
                    text = trimmed,
                    imageUrl = imageUrl,
                    parentId = parentId
                )
            )
        return PostResult.Success(parseComment(o, mediaKey))
    }

    suspend fun toggleLike(context: Context, commentId: String): Pair<Boolean, Int>? {
        val res = CloudflareApiClient.post(context, "/v1/comments/like", JSONObject().put("id", commentId))
        if (!res.optBoolean("ok", false)) return null
        return res.optBoolean("liked", false) to res.optInt("likesCount", 0)
    }

    suspend fun likeComment(context: Context, commentId: String) {
        toggleLike(context, commentId)
    }

    private fun parseComment(o: JSONObject, fallbackMediaKey: String): MovieComment =
        MovieComment(
            id = o.optString("id"),
            mediaKey = o.optString("media_key", fallbackMediaKey),
            mediaTitle = o.optString("media_title"),
            uid = o.optString("uid"),
            authorName = o.optString("author_name", "Viewer"),
            authorPhotoUrl = o.optString("author_photo_url").takeIf { it.isNotBlank() && it != "null" },
            authorTier = o.optString("author_tier", "NORMAL"),
            text = o.optString("text"),
            imageUrl = o.optString("image_url").takeIf { it.isNotBlank() && it != "null" },
            parentId = o.optString("parent_id").takeIf { it.isNotBlank() && it != "null" },
            repliesCount = o.optInt("replies_count", 0),
            likesCount = o.optInt("likes_count", 0),
            likedByMe = o.optBoolean("liked_by_me", false),
            createdAtMs = o.optLong("created_at_ms", System.currentTimeMillis())
        )
}
