package com.example.feature.manga.data

enum class MangaReadingStatus(val label: String) {
    READING("Reading"),
    COMPLETED("Completed"),
    ON_HOLD("On Hold"),
    PLAN_TO_READ("Plan to Read"),
    DROPPED("Dropped"),
}

enum class MangaReadingMode(val label: String) {
    VERTICAL("Vertical Scroll"),
    CONTINUOUS_VERTICAL("Continuous Scroll"),
    LTR_HORIZONTAL("Left to Right"),
    RTL_HORIZONTAL("Right to Left"),
    DOUBLE_PAGE("Double Page"),
}

enum class MangaReaderBg(val label: String, val colorHex: Long) {
    BLACK("Pure Black", 0xFF000000),
    DARK_GRAY("Dark Gray", 0xFF18181F),
    SEPIA("Warm Sepia", 0xFF2B231A),
}

enum class MangaDownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

enum class MangaIntegrityStatus {
    PENDING,
    VERIFIED,
    CORRUPTED,
}

enum class MangaSidebarDest(val label: String, val group: String) {
    DISCOVER("Discover", "DISCOVER"),
    TRENDING("Trending", "DISCOVER"),
    POPULAR("Popular", "DISCOVER"),
    LATEST_UPDATES("Latest Updates", "DISCOVER"),
    RECENTLY_ADDED("Recently Added", "DISCOVER"),
    RECOMMENDED("Recommended", "DISCOVER"),

    BOOKMARKS("Bookmarks", "MY LIBRARY"),
    READING("Reading", "MY LIBRARY"),
    COMPLETED("Completed", "MY LIBRARY"),
    ON_HOLD("On Hold", "MY LIBRARY"),
    PLAN_TO_READ("Plan to Read", "MY LIBRARY"),
    DROPPED("Dropped", "MY LIBRARY"),
    HISTORY("Reading History", "MY LIBRARY"),
    DOWNLOADS("Downloads", "MY LIBRARY"),

    NEW_CHAPTERS("New Chapters", "UPDATES"),
    UPDATE_HISTORY("Update History", "UPDATES"),

    CAT_MANGA("Manga", "CATEGORIES"),
    CAT_MANHWA("Manhwa", "CATEGORIES"),
    CAT_MANHUA("Manhua", "CATEGORIES"),
    CAT_WEBTOON("Webtoon", "CATEGORIES"),
    CAT_COMICS("Comics", "CATEGORIES"),

    LANGUAGES("Languages", "PREFERENCES"),
    READER_SETTINGS("Reader Settings", "PREFERENCES"),
}

data class MangaLanguageOption(
    val code: String,
    val name: String,
    val nativeName: String,
)

data class ChapterLanguageOption(
    val lang: String,
    val chapterId: String,
    val chapter: String,
    val pagesCount: Int,
)

object MangaLanguages {
    val ALL = listOf(
        MangaLanguageOption("en", "English", "English (Default)"),
        MangaLanguageOption("ja", "Japanese", "日本語"),
        MangaLanguageOption("ko", "Korean", "한국어"),
        MangaLanguageOption("zh", "Chinese", "中文"),
        MangaLanguageOption("bn", "Bengali", "বাংলা"),
        MangaLanguageOption("hi", "Hindi", "हिन्दी"),
        MangaLanguageOption("ur", "Urdu", "اردو"),
        MangaLanguageOption("ar", "Arabic", "العربية"),
        MangaLanguageOption("th", "Thai", "ไทย"),
        MangaLanguageOption("id", "Indonesian", "Bahasa Indonesia"),
        MangaLanguageOption("vi", "Vietnamese", "Tiếng Việt"),
        MangaLanguageOption("es", "Spanish", "Español"),
        MangaLanguageOption("pt", "Portuguese", "Português"),
        MangaLanguageOption("fr", "French", "Français"),
        MangaLanguageOption("de", "German", "Deutsch"),
        MangaLanguageOption("it", "Italian", "Italiano"),
        MangaLanguageOption("tr", "Turkish", "Türkçe"),
        MangaLanguageOption("ru", "Russian", "Русский"),
    )

    fun displayName(code: String): String =
        ALL.firstOrNull { it.code.equals(code, ignoreCase = true) }?.name ?: code.uppercase()
}

data class MangaTag(
    val id: String,
    val name: String,
    val group: String = "genre",
)

data class MangaSeries(
    val id: String,
    val providerId: String = "mangadex",
    val title: String,
    val altTitles: List<String> = emptyList(),
    val synopsis: String = "",
    val coverUrl: String = "",
    val author: String = "",
    val artist: String = "",
    val genres: List<String> = emptyList(),
    val originalLanguage: String = "ja",
    val category: String = "Manga",
    val publicationStatus: String = "ongoing",
    val year: Int? = null,
    val availableLanguages: List<String> = emptyList(),
    val latestChapter: String = "",
    val defaultReadingMode: MangaReadingMode = MangaReadingMode.VERTICAL,
    val updatedAt: String = "",
)

data class MangaChapter(
    val id: String,
    val providerId: String = "mangadex",
    val chapter: String,
    val volume: String = "",
    val title: String = "",
    val translatedLanguage: String = "en",
    val pagesCount: Int = 0,
    val publishAt: String = "",
    val scanlationGroup: String = "",
)

data class MangaChapterPages(
    val chapterId: String,
    val providerId: String = "mangadex",
    val pages: List<String>,
    val pagesDataSaver: List<String> = emptyList(),
)

data class MangaChapterPageResult(
    val chapters: List<MangaChapter>,
    val total: Int,
    val offset: Int,
    val hasMore: Boolean,
    val isIncomplete: Boolean = false,
)

data class MangaHomeData(
    val trending: List<MangaSeries> = emptyList(),
    val popularManga: List<MangaSeries> = emptyList(),
    val popularManhwa: List<MangaSeries> = emptyList(),
    val popularManhua: List<MangaSeries> = emptyList(),
    val latestUpdates: List<MangaSeries> = emptyList(),
    val recentlyAdded: List<MangaSeries> = emptyList(),
    val topRated: List<MangaSeries> = emptyList(),
    val ongoing: List<MangaSeries> = emptyList(),
    val completed: List<MangaSeries> = emptyList(),
    val recommended: List<MangaSeries> = emptyList(),
)

data class MangaLibraryEntry(
    val mangaId: String,
    val providerId: String = "mangadex",
    val title: String,
    val coverUrl: String = "",
    val status: MangaReadingStatus = MangaReadingStatus.READING,
    val bookmarked: Boolean = false,
    val notifyEnabled: Boolean = true,
    val selectedLang: String = "en",
    val lastChapterId: String = "",
    val lastChapterNum: String = "",
    val lastPage: Int = 0,
    val readingPercent: Float = 0f,
    val readingMode: MangaReadingMode = MangaReadingMode.VERTICAL,
    val lastReadMs: Long = 0L,
    val latestKnownChapterId: String = "",
    val latestKnownChapterNum: String = "",
    val unreadCount: Int = 0,
    val readChapterIds: Set<String> = emptySet(),
)

data class MangaReaderPrefs(
    val defaultMode: MangaReadingMode = MangaReadingMode.VERTICAL,
    val dataSaver: Boolean = false,
    val background: MangaReaderBg = MangaReaderBg.BLACK,
    val autoNextChapter: Boolean = true,
    val brightness: Float = 1.0f,
)

data class MangaUpdateEvent(
    val id: String,
    val mangaId: String,
    val mangaTitle: String,
    val chapterId: String,
    val chapterNum: String,
    val lang: String,
    val coverUrl: String,
    val detectedAtMs: Long,
)

data class MangaChapterDownload(
    val providerId: String = "mangadex",
    val mangaId: String,
    val mangaTitle: String,
    val chapterId: String,
    val chapterNum: String,
    val lang: String = "en",
    val downloadedPages: Int,
    val totalPages: Int,
    val bytesSize: Long,
    val status: MangaDownloadStatus = MangaDownloadStatus.QUEUED,
    val integrityStatus: MangaIntegrityStatus = MangaIntegrityStatus.PENDING,
    val errorMessage: String? = null,
    val localPaths: List<String> = emptyList(),
    val autoResumeOnReconnect: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis(),
) {
    val key: String get() = "${providerId}_${chapterId}_${lang}"
    val completed: Boolean get() = status == MangaDownloadStatus.COMPLETED && integrityStatus == MangaIntegrityStatus.VERIFIED
    val paused: Boolean get() = status == MangaDownloadStatus.PAUSED
    val progressFraction: Float get() = if (totalPages > 0) (downloadedPages.toFloat() / totalPages.toFloat()).coerceIn(0f, 1f) else 0f
}
