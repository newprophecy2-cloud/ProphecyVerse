package com.example.ui.screens

import android.content.Context
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.download.DownloadManager
import com.example.data.download.DownloadUiStatus
import com.example.data.local.DownloadEntry
import com.example.data.membership.MembershipRepository
import com.example.data.membership.MembershipStatus
import com.example.ui.components.EmptyState
import com.example.ui.components.MovieBoxUnderlineTabBar
import com.example.ui.theme.AccentGold
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MovieBoxBrandBlue
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceHighlight
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.DownloadsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException

data class DownloadSeasonGroup(
    val seasonNumber: Int,
    val episodes: List<DownloadEntry>,
    val totalBytes: Long
)

data class DownloadAnimeGroup(
    val animeId: String,
    val animeTitle: String,
    val posterUrl: String?,
    val seasons: List<DownloadSeasonGroup>,
    val totalEpisodes: Int,
    val totalBytes: Long,
    val isMovie: Boolean = false,
    val latestTimestamp: Long
)

fun groupDownloads(items: List<DownloadEntry>): List<DownloadAnimeGroup> {
    return items.groupBy { it.animeId }
        .map { (animeId, entries) ->
            val first = entries.first()
            val isMovie = entries.any {
                it.mediaType.equals("movie", ignoreCase = true) || it.seasonNumber == 0
            }
            val seasonGroups = entries.groupBy { it.seasonNumber }
                .map { (sNum, eps) ->
                    DownloadSeasonGroup(
                        seasonNumber = sNum,
                        episodes = eps.sortedBy { it.episodeNumber },
                        totalBytes = eps.sumOf { it.totalBytes.coerceAtLeast(it.downloadedBytes) }
                    )
                }
                .sortedBy { it.seasonNumber }

            DownloadAnimeGroup(
                animeId = animeId,
                animeTitle = first.animeTitle,
                posterUrl = first.posterUrl,
                seasons = seasonGroups,
                totalEpisodes = entries.size,
                totalBytes = entries.sumOf { it.totalBytes.coerceAtLeast(it.downloadedBytes) },
                isMovie = isMovie,
                latestTimestamp = entries.maxOfOrNull { it.createdAt } ?: 0L
            )
        }
        .sortedByDescending { it.latestTimestamp }
}

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    onPlayOffline: (String, String) -> Unit,
    onAnimeClick: (String) -> Unit,
    onGoToMangaDownloads: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val membershipRepo = remember(context) { MembershipRepository.getInstance(context) }
    val entitlement by membershipRepo.entitlement.collectAsStateWithLifecycle()
    val dynamicConfig by membershipRepo.dynamicConfig.collectAsStateWithLifecycle()

    val canSaveToPhoneStorage = remember(entitlement, dynamicConfig) {
        entitlement.isAuthoritative &&
            entitlement.effectiveStatus() == MembershipStatus.ACTIVE &&
            dynamicConfig.saveInPhoneStorageConfig.isTierEligible(entitlement.effectiveTier())
    }

    val activeDownloads by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val completedDownloads by viewModel.completedDownloads.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val liveProgressMap by viewModel.liveProgressMap.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Downloaded, 1: Downloading
    var itemToDelete by remember { mutableStateOf<DownloadEntry?>(null) }
    var pendingSaveEntry by remember { mutableStateOf<DownloadEntry?>(null) }
    var savingItemId by remember { mutableStateOf<String?>(null) }
    var savingProgress by remember { mutableFloatStateOf(0f) }
    var saveFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4")
    ) { destUri: Uri? ->
        val entry = pendingSaveEntry
        pendingSaveEntry = null
        if (destUri == null || entry == null) {
            if (entry != null) {
                saveFeedback = false to "Save cancelled."
            }
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            savingItemId = entry.id
            savingProgress = 0f
            saveFeedback = null
            val res = copyDownloadedVideoToSafUri(
                context = context,
                entry = entry,
                destUri = destUri,
                onProgress = { pct -> savingProgress = pct }
            )
            savingItemId = null
            res.onSuccess {
                saveFeedback = true to "Saved ${entry.animeTitle} (S${entry.seasonNumber} E${entry.episodeNumber}) to Phone Storage."
            }.onFailure { err ->
                saveFeedback = false to (err.message ?: "Unable to save video to phone storage.")
            }
        }
    }

    val onRequestSaveToPhoneStorage: (DownloadEntry) -> Unit = { entry ->
        if (savingItemId == null) {
            scope.launch {
                saveFeedback = null
                val check = membershipRepo.verifySaveInPhoneStorageEligibility()
                check.onSuccess {
                    if (!canAccessDownloadedVideo(context, entry)) {
                        saveFeedback = false to "Downloaded video file is missing or inaccessible."
                    } else {
                        pendingSaveEntry = entry
                        createDocumentLauncher.launch(suggestedExportFileName(entry))
                    }
                }.onFailure { err ->
                    saveFeedback = false to (err.message ?: "Not eligible to save to phone storage.")
                }
            }
        }
    }

    val groupedCompleted = remember(completedDownloads) {
        groupDownloads(completedDownloads)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark)
            .testTag("downloads_screen")
    ) {
        // MovieBox Clean Header + Storage Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(com.example.ui.theme.LocalAppThemePalette.current.brandDarkBg.copy(alpha = 0.35f), SpaceDark)
                    )
                )
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Downloads",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                if (storageStats.totalDeviceBytes > 0L) {
                    val freeStr = Formatter.formatFileSize(context, storageStats.freeBytes)
                    val totalStr = Formatter.formatFileSize(context, storageStats.totalDeviceBytes)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = SurfaceDark,
                        border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border)
                    ) {
                        Text(
                            text = "$freeStr free / $totalStr",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (storageStats.totalDeviceBytes > 0L) {
                Spacer(modifier = Modifier.height(8.dp))
                val usedFraction = ((storageStats.totalDeviceBytes - storageStats.freeBytes).toFloat() /
                    storageStats.totalDeviceBytes.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { usedFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    trackColor = SurfaceHighlight
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onGoToMangaDownloads,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6440A4)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Go to Manga Download", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        // MovieBox Underline Tabs
        MovieBoxUnderlineTabBar(
            tabs = listOf(
                "Downloaded (${completedDownloads.size})",
                "Queue (${activeDownloads.size})"
            ),
            selectedIndex = selectedTab,
            onTabSelected = { selectedTab = it },
            scrollable = false,
            itemModifierProvider = { idx ->
                Modifier.testTag(if (idx == 0) "tab_downloaded" else "tab_downloading")
            }
        )

        if (saveFeedback != null) {
            val (isOk, msg) = saveFeedback!!
            Surface(
                color = if (isOk) Color(0xFF064E3B) else Color(0xFF7F1D1D),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = msg,
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { saveFeedback = null }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        if (selectedTab == 0) {
            if (groupedCompleted.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        title = "No Offline Downloads",
                        message = "Tap Download on any movie or episode to watch offline."
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(groupedCompleted, key = { it.animeId }) { group ->
                        AnimeDownloadGroupCard(
                            group = group,
                            canSaveToPhoneStorage = canSaveToPhoneStorage,
                            savingItemId = savingItemId,
                            savingProgress = savingProgress,
                            onAnimeClick = { onAnimeClick(group.animeId) },
                            onPlayOffline = { item -> onPlayOffline(item.animeId, item.id) },
                            onSaveToPhoneStorage = onRequestSaveToPhoneStorage,
                            onRequestDelete = { item -> itemToDelete = item }
                        )
                    }
                }
            }
        } else {
            if (activeDownloads.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        title = "Queue is Empty",
                        message = "Active and paused downloads will appear here."
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(activeDownloads, key = { it.id }) { item ->
                        ActiveDownloadCard(
                            item = item,
                            live = liveProgressMap[item.id],
                            onPause = { viewModel.pauseDownload(item.id) },
                            onResume = { viewModel.resumeDownload(item.id) },
                            onCancel = { viewModel.cancelDownload(item.id) }
                        )
                    }
                    item(key = "downloads_ad_slot") {
                        com.example.ads.AdPlacementSlot(com.example.ads.AdPlacementRegistry.DOWNLOADS)
                    }
                }
            }
        }
    }

    if (itemToDelete != null) {
        val toDel = itemToDelete!!
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            containerColor = SurfaceDark,
            title = {
                Text("Delete Download?", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 16.sp)
            },
            text = {
                Text(
                    text = "Remove ${toDel.animeTitle} (S${toDel.seasonNumber} E${toDel.episodeNumber}) from device storage?",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteDownload(toDel.id)
                        itemToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun AnimeDownloadGroupCard(
    group: DownloadAnimeGroup,
    canSaveToPhoneStorage: Boolean,
    savingItemId: String?,
    savingProgress: Float,
    onAnimeClick: () -> Unit,
    onPlayOffline: (DownloadEntry) -> Unit,
    onSaveToPhoneStorage: (DownloadEntry) -> Unit,
    onRequestDelete: (DownloadEntry) -> Unit
) {
    val context = LocalContext.current
    var isExpanded by remember { mutableStateOf(true) }
    val sizeStr = Formatter.formatFileSize(context, group.totalBytes)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SurfaceDark,
        border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_anime_group_${group.animeId}")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = group.posterUrl,
                    contentDescription = group.animeTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(56.dp)
                        .height(78.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceVariantDark)
                        .clickable { onAnimeClick() }
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.animeTitle,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${group.totalEpisodes} ${if (group.totalEpisodes == 1) "file" else "episodes"} • $sizeStr",
                        color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                IconButton(onClick = { isExpanded = !isExpanded }) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = TextSecondary
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    group.seasons.forEach { seasonGroup ->
                        if (group.seasons.size > 1) {
                            Text(
                                text = "Season ${seasonGroup.seasonNumber} (${seasonGroup.episodes.size})",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            seasonGroup.episodes.forEach { item ->
                                OfflineEpisodeItemRow(
                                    item = item,
                                    canSaveToPhoneStorage = canSaveToPhoneStorage,
                                    isSaving = savingItemId == item.id,
                                    savingProgress = if (savingItemId == item.id) savingProgress else 0f,
                                    isAnySaving = savingItemId != null,
                                    onPlay = { onPlayOffline(item) },
                                    onSaveToPhoneStorage = { onSaveToPhoneStorage(item) },
                                    onDelete = { onRequestDelete(item) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineEpisodeItemRow(
    item: DownloadEntry,
    canSaveToPhoneStorage: Boolean,
    isSaving: Boolean,
    savingProgress: Float,
    isAnySaving: Boolean,
    onPlay: () -> Unit,
    onSaveToPhoneStorage: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val sizeStr = Formatter.formatFileSize(context, item.totalBytes.coerceAtLeast(item.downloadedBytes))
    val fileAccessible = remember(item.id, item.localFilePath, item.publicMediaUri, item.downloadStatus) {
        canAccessDownloadedVideo(context, item)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceVariantDark)
            .clickable { onPlay() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("downloaded_card_${item.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).testTag("downloaded_row_${item.id}")) {
                Text(
                    text = "Ep ${item.episodeNumber}${if (!item.episodeTitle.isNullOrBlank()) ": ${item.episodeTitle}" else ""}",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append("${item.quality ?: "HD"} • $sizeStr")
                        if (item.isPublicMobileStorage) {
                            append(" • ${DownloadUiStatus.PUBLIC_MOVIES_SUCCESS_MESSAGE}")
                        }
                    },
                    color = if (item.isPublicMobileStorage) com.example.ui.theme.LocalAppThemePalette.current.brandBright else TextMuted,
                    fontSize = 10.sp
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = onPlay,
                    shape = RoundedCornerShape(6.dp),
                    color = com.example.ui.theme.LocalAppThemePalette.current.brand,
                    modifier = Modifier.height(30.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("Play", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = TextMuted, modifier = Modifier.size(16.dp))
                }
            }
        }

        if (canSaveToPhoneStorage && fileAccessible) {
            if (isSaving) {
                LinearProgressIndicator(
                    progress = { savingProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    trackColor = SurfaceHighlight
                )
            }
            OutlinedButton(
                onClick = onSaveToPhoneStorage,
                enabled = !isAnySaving,
                border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.brand.copy(alpha = 0.7f)),
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
            ) {
                Icon(
                    Icons.Default.SaveAlt,
                    contentDescription = null,
                    tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isSaving) "Saving ${(savingProgress * 100).toInt()}%..." else "Save in Phone Storage",
                    color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private fun canAccessDownloadedVideo(context: Context, entry: DownloadEntry): Boolean {
    if (!entry.isCompleted) return false
    val path = entry.localFilePath?.trim().orEmpty()
    if (path.isNotBlank()) {
        val f = File(path)
        if (f.exists() && f.isFile && f.canRead() && f.length() > 0L) return true
    }
    val uriStr = entry.publicMediaUri?.trim().orEmpty()
    if (uriStr.isNotBlank()) {
        val ok = runCatching {
            context.contentResolver.openAssetFileDescriptor(Uri.parse(uriStr), "r")?.use { afd ->
                afd.length != 0L
            } ?: false
        }.getOrDefault(false)
        if (ok) return true
    }
    return false
}

private fun suggestedExportFileName(entry: DownloadEntry): String {
    val safeTitle = entry.animeTitle.replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_').ifBlank { "ProphecyVerse" }
    val rawPath = entry.localFilePath.orEmpty()
    val ext = when {
        rawPath.endsWith(".mkv", ignoreCase = true) -> "mkv"
        rawPath.endsWith(".webm", ignoreCase = true) -> "webm"
        else -> "mp4"
    }
    return if (entry.seasonNumber > 0) {
        "${safeTitle}_S${entry.seasonNumber}E${entry.episodeNumber}.$ext"
    } else {
        "${safeTitle}_E${entry.episodeNumber}.$ext"
    }
}

private suspend fun copyDownloadedVideoToSafUri(
    context: Context,
    entry: DownloadEntry,
    destUri: Uri,
    onProgress: (Float) -> Unit
): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
        val path = entry.localFilePath?.trim().orEmpty()
        val localFile = path.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.canRead() && it.length() > 0L }
        val totalBytes = localFile?.length() ?: entry.totalBytes.coerceAtLeast(entry.downloadedBytes).coerceAtLeast(1L)

        val inputStream = when {
            localFile != null -> FileInputStream(localFile)
            !entry.publicMediaUri.isNullOrBlank() -> context.contentResolver.openInputStream(Uri.parse(entry.publicMediaUri))
            else -> null
        } ?: throw IOException("Downloaded video file is missing or cannot be read.")

        inputStream.use { input ->
            val out = context.contentResolver.openOutputStream(destUri, "w")
                ?: throw IOException("Unable to open destination file in Phone Storage.")
            out.use { output ->
                val buffer = ByteArray(64 * 1024)
                var copied = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    copied += read
                    onProgress((copied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                }
                output.flush()
            }
        }
    }.recoverCatching { err ->
        val msg = err.message.orEmpty()
        if (msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true)) {
            throw IOException("Insufficient storage space on device.")
        }
        throw err
    }
}

@Composable
private fun ActiveDownloadCard(
    item: DownloadEntry,
    live: DownloadManager.LiveProgress?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val downloaded = (live?.downloadedBytes ?: item.downloadedBytes).coerceAtLeast(0L)
    val total = (live?.totalBytes?.takeIf { it > 0L } ?: item.totalBytes).coerceAtLeast(0L)
    val hasKnownTotal = total > 0L
    val isVerifying = item.downloadStatus in setOf("VERIFYING", "SAVING_TO_STORAGE")
    val rawPct = if (hasKnownTotal) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
    val pct = when {
        item.downloadStatus == "COMPLETED" -> 100
        isVerifying -> 100
        hasKnownTotal -> rawPct.coerceAtMost(99)
        else -> 0
    }
    val progress = (pct / 100f).coerceIn(0f, 1f)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SurfaceDark,
        border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.animeTitle,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "S${item.seasonNumber} E${item.episodeNumber} • ${item.quality ?: "HD"}",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                Row {
                    if (item.downloadStatus == "DOWNLOADING" || item.downloadStatus in setOf("PREPARING", "RECONNECTING", "REFRESHING_SOURCE", "FINALIZING")) {
                        IconButton(onClick = onPause, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Pause, contentDescription = "Pause", tint = AccentGold, modifier = Modifier.size(18.dp))
                        }
                    } else if (item.downloadStatus == "PAUSED" || item.downloadStatus == "FAILED") {
                        IconButton(onClick = onResume, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = if (item.downloadStatus == "FAILED") Icons.Default.Refresh else Icons.Default.PlayArrow,
                                contentDescription = "Resume",
                                tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel", tint = ErrorRed, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            if (!hasKnownTotal && item.downloadStatus in setOf("QUEUED", "PENDING_RESOLUTION", "RESUMING", "DOWNLOADING", "PREPARING", "RECONNECTING", "REFRESHING_SOURCE", "FINALIZING")) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    trackColor = SurfaceHighlight
                )
            } else {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = if (item.downloadStatus == "FAILED") ErrorRed else com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    trackColor = SurfaceHighlight
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (hasKnownTotal || isVerifying || item.downloadStatus == "COMPLETED") {
                        "${DownloadUiStatus.labelFor(item.downloadStatus)} • $pct%"
                    } else {
                        DownloadUiStatus.labelFor(item.downloadStatus)
                    },
                    color = if (item.downloadStatus == "FAILED") ErrorRed else com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (hasKnownTotal) {
                        "${Formatter.formatFileSize(context, downloaded)} / ${Formatter.formatFileSize(context, total)}"
                    } else {
                        "${Formatter.formatFileSize(context, downloaded)} / Unknown"
                    },
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
            if (item.downloadStatus == "FAILED" && !item.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.errorMessage,
                    color = ErrorRed,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // Live speed (Phase 5): only while actually downloading; VERIFYING/COMPLETED
            // intentionally show no speed — the transfer is finished.
            val liveSpeed = live?.speedBytesPerSec ?: 0L
            if ((item.downloadStatus == "DOWNLOADING" || item.downloadStatus in setOf("PREPARING", "RECONNECTING", "REFRESHING_SOURCE", "FINALIZING")) && liveSpeed > 0L) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Speed: ${Formatter.formatFileSize(context, liveSpeed)}/s",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
        }
    }
}
