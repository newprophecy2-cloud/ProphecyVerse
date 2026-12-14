package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.subtitles.SubtitleLibraryItem
import com.example.data.subtitles.SubtitleRepository
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PlayerAudioDelaySection(
    audioDelayMs: Long,
    onSetAudioDelayMs: (Long) -> Unit,
    onResetAudioDelay: () -> Unit
) {
    val palette = com.example.ui.theme.LocalAppThemePalette.current
    val statusText = when {
        audioDelayMs < 0L -> "Audio Earlier"
        audioDelayMs > 0L -> "Audio Later"
        else -> "Neutral"
    }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Audio Delay: $audioDelayMs ms ($statusText)",
                color = TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            if (audioDelayMs != 0L) {
                Surface(
                    onClick = onResetAudioDelay,
                    shape = RoundedCornerShape(6.dp),
                    color = SurfaceVariantDark,
                    border = BorderStroke(1.dp, palette.brand)
                ) {
                    Text(
                        text = "Reset 0 ms",
                        color = palette.brandBright,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(-100L to "-100", -25L to "-25", 25L to "+25", 100L to "+100").forEach { (delta, label) ->
                Surface(
                    onClick = { onSetAudioDelayMs(audioDelayMs + delta) },
                    shape = RoundedCornerShape(6.dp),
                    color = SurfaceVariantDark,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "${label}ms",
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun PlayerSubtitleSearchAndAiSection(
    titleId: String,
    titleName: String,
    episodeId: String,
    seasonNumber: Int,
    episodeNumber: Int,
    mediaUrl: String,
    onSelectSubtitleUrl: (name: String, url: String, lang: String) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = com.example.ui.theme.LocalAppThemePalette.current

    var query by remember { mutableStateOf("") }
    var selectedLang by remember { mutableStateOf("all") }
    var isSearching by remember { mutableStateOf(false) }
    var isGenerating by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var searchResults by remember { mutableStateOf<List<SubtitleLibraryItem>>(emptyList()) }

    androidx.compose.runtime.LaunchedEffect(titleId, episodeId, episodeNumber, selectedLang) {
        if (titleId.isNotBlank() || titleName.isNotBlank()) {
            val auto = SubtitleRepository.loadEpisodeSubtitles(
                context = context,
                titleId = titleId,
                titleName = titleName,
                episodeId = episodeId,
                episodeNumber = episodeNumber,
                language = selectedLang
            )
            if (auto.isNotEmpty() || query.isBlank()) {
                searchResults = auto
            }
        }
    }

    val quickLangs = listOf(
        "all" to "All",
        "bn" to "Bengali",
        "en" to "English",
        "ja" to "Japanese",
        "hi" to "Hindi",
        "ar" to "Arabic",
        "ko" to "Korean",
        "es" to "Spanish",
        "fr" to "French"
    )

    Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text(
            text = "Subtitle Search & AI (Speechmatics)",
            color = TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickLangs.forEach { (code, name) ->
                val selected = selectedLang == code
                Surface(
                    onClick = { selectedLang = code },
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) Color(0x33F59E0B) else SurfaceVariantDark,
                    border = BorderStroke(1.dp, if (selected) palette.brand else palette.border)
                ) {
                    Text(
                        text = name,
                        color = if (selected) palette.brandBright else TextPrimary,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = SurfaceVariantDark,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = TextPrimary, fontSize = 12.sp),
                cursorBrush = SolidColor(palette.brandBright),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                decorationBox = { inner ->
                    if (query.isEmpty()) {
                        Text("Search any title / episode...", color = TextMuted, fontSize = 12.sp)
                    }
                    inner()
                }
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(
                onClick = {
                    if (isSearching) return@Surface
                    isSearching = true
                    statusMessage = null
                    scope.launch {
                        val res = SubtitleRepository.searchSubtitles(
                            context = context,
                            query = query,
                            language = selectedLang
                        )
                        searchResults = res
                        isSearching = false
                        if (res.isEmpty()) {
                            statusMessage = "No matching subtitles found."
                        }
                    }
                },
                shape = RoundedCornerShape(6.dp),
                color = SurfaceVariantDark,
                border = BorderStroke(1.dp, palette.brand),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = if (isSearching) "Searching..." else "Search",
                    color = palette.brandBright,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(vertical = 7.dp, horizontal = 8.dp)
                )
            }

            Surface(
                onClick = {
                    if (isGenerating) return@Surface
                    val targetLang = if (selectedLang == "all") "en" else selectedLang
                    if (mediaUrl.isBlank()) {
                        statusMessage = "Stream URL unavailable for AI generation."
                        return@Surface
                    }
                    isGenerating = true
                    statusMessage = "Submitting Speechmatics AI job ($targetLang)..."
                    scope.launch {
                        val reqRes = SubtitleRepository.requestAiGeneration(
                            context = context,
                            titleId = titleId.ifBlank { "unknown" },
                            titleName = titleName,
                            episodeId = episodeId.ifBlank { "ep_1" },
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber,
                            language = targetLang,
                            mediaUrl = mediaUrl
                        )
                        if (reqRes.status == "COMPLETED" && reqRes.subtitle != null) {
                            val sub = reqRes.subtitle
                            SubtitleRepository.cacheSubtitleItem(titleId, episodeId, episodeNumber, sub.language, sub)
                            searchResults = (listOf(sub) + searchResults).distinctBy { it.id }
                            val url = sub.externalUrl ?: "${com.example.data.cloudflare.CloudflareApiClient.BASE_URL}${sub.contentUrl}?format=srt"
                            val badge = if (sub.isPremiumOnly) "ProphecyVerse AI • Premium" else "External • Free"
                            onSelectSubtitleUrl("${sub.languageName} ($badge)", url, sub.language)
                            statusMessage = "AI subtitle active (${sub.languageName})."
                            isGenerating = false
                            return@launch
                        }
                        if (reqRes.status == "FAILED" || reqRes.jobId.isBlank()) {
                            statusMessage = reqRes.errorMessage ?: "AI generation unavailable."
                            isGenerating = false
                            return@launch
                        }
                        statusMessage = "Processing AI subtitle (${reqRes.jobId})..."
                        for (i in 0 until 20) {
                            delay(3000L)
                            val st = SubtitleRepository.getJobStatus(context, reqRes.jobId)
                            if (st.status == "COMPLETED" && st.subtitle != null) {
                                val sub = st.subtitle
                                SubtitleRepository.cacheSubtitleItem(titleId, episodeId, episodeNumber, sub.language, sub)
                                searchResults = (listOf(sub) + searchResults).distinctBy { it.id }
                                val url = sub.externalUrl ?: "${com.example.data.cloudflare.CloudflareApiClient.BASE_URL}${sub.contentUrl}?format=srt"
                                val badge = if (sub.isPremiumOnly) "ProphecyVerse AI • Premium" else "External • Free"
                                onSelectSubtitleUrl("${sub.languageName} ($badge)", url, sub.language)
                                statusMessage = "AI subtitle active (${sub.languageName})."
                                isGenerating = false
                                return@launch
                            }
                            if (st.status == "FAILED" || st.status == "REJECTED") {
                                statusMessage = st.errorMessage ?: "AI generation failed."
                                isGenerating = false
                                return@launch
                            }
                        }
                        statusMessage = "Job still processing (${reqRes.jobId}). Check again shortly."
                        isGenerating = false
                    }
                },
                shape = RoundedCornerShape(6.dp),
                color = SurfaceVariantDark,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = if (isGenerating) "Generating..." else "Generate AI",
                    color = TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(vertical = 7.dp, horizontal = 8.dp)
                )
            }
        }

        statusMessage?.let { msg ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = msg, color = TextMuted, fontSize = 10.sp)
        }

        searchResults.take(8).forEach { item ->
            Spacer(modifier = Modifier.height(4.dp))
            val badge = if (item.isPremiumOnly) "ProphecyVerse AI • Premium" else "External • Free"
            Surface(
                onClick = {
                    val url = item.externalUrl ?: "${com.example.data.cloudflare.CloudflareApiClient.BASE_URL}${item.contentUrl}?format=srt"
                    statusMessage = "Loading ${item.languageName} subtitle..."
                    onSelectSubtitleUrl("${item.languageName} ($badge)", url, item.language)
                    statusMessage = "Subtitle selected: ${item.languageName}"
                },
                shape = RoundedCornerShape(6.dp),
                color = SurfaceVariantDark,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Text(
                        text = "${item.titleName.ifBlank { item.titleId }} • Ep ${item.episodeNumber} (${item.languageName})",
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(text = badge, color = TextMuted, fontSize = 10.sp)
                }
            }
        }
    }
}
