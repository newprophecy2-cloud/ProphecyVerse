package com.example.feature.manga.presentation

import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.membership.MembershipRepository
import com.example.data.membership.MembershipStatus
import com.example.data.membership.MembershipTier
import com.example.feature.manga.data.MangaChapterDownload
import com.example.feature.manga.data.MangaDownloadStatus
import com.example.feature.manga.data.MangaLanguages

@Composable
fun MangaDownloadManagerScreen(
    vm: MangaViewModel = viewModel(),
    onBack: (() -> Unit)? = null,
    onUpgradeToPremium: () -> Unit = {},
) {
    val context = LocalContext.current
    val membershipRepo = remember { MembershipRepository.getInstance(context) }
    val entitlement by membershipRepo.entitlement.collectAsStateWithLifecycle()
    val effectiveTier = entitlement.effectiveTier()
    val isExpiredOrRevoked = entitlement.status == MembershipStatus.EXPIRED || entitlement.status == MembershipStatus.REVOKED
    val hasPremiumAccess = !isExpiredOrRevoked && (effectiveTier == MembershipTier.PREMIUM || effectiveTier == MembershipTier.NP_VIP)

    if (!hasPremiumAccess) {
        MangaPremiumLockView(
            isExpired = isExpiredOrRevoked,
            onUpgrade = onUpgradeToPremium,
            onRefresh = { membershipRepo.refreshAll(forceConfigRefresh = true) },
            onBack = onBack,
        )
        return
    }

    val downloads by vm.downloadManager.downloads.collectAsState()
    val activeChapter by vm.activeChapter.collectAsState()
    val detailSeries by vm.detailSeries.collectAsState()
    val readerPages by vm.readerPages.collectAsState()
    val activeChapterLang by vm.activeChapterLang.collectAsState()
    val availableChapterLanguages by vm.availableChapterLanguages.collectAsState()
    val detailChapters by vm.detailChapters.collectAsState()
    val readerInitialPage by vm.readerInitialPage.collectAsState()
    val readerMode by vm.readerMode.collectAsState()
    val readerPrefs by vm.readerPrefs.collectAsState()
    val readerLoading by vm.readerLoading.collectAsState()
    val readerError by vm.readerError.collectAsState()

    // Open offline downloaded chapter directly in Reader
    if (detailSeries != null && activeChapter != null) {
        MangaReaderScreen(
            series = detailSeries!!,
            chapter = activeChapter!!,
            activeLang = activeChapterLang,
            availableLanguages = availableChapterLanguages,
            downloadedKeys = downloads.filter { it.completed }.map { it.key }.toSet(),
            allChapters = detailChapters,
            pages = readerPages,
            initialPage = readerInitialPage,
            mode = readerMode,
            prefs = readerPrefs,
            loading = readerLoading,
            error = readerError,
            onModeChange = vm::setReaderMode,
            onPrefsChange = vm::updateReaderPrefs,
            onSelectChapter = { ch -> vm.openChapterDownloadFirst(ch) },
            onSelectLanguage = vm::switchReaderLanguage,
            onProgressChanged = { pageIdx, pct -> vm.saveProgress(detailSeries!!, activeChapter!!, pageIdx, pct, readerMode) },
            onRetry = { vm.openChapterDownloadFirst(activeChapter!!) },
            onBack = vm::closeReader,
        )
        return
    }

    val activeList = downloads.filter { !it.completed }
    val completedList = downloads.filter { it.completed }
    val groupedSeries = completedList.groupBy { it.mangaId }

    val totalMangaBytes = vm.downloadManager.totalStorageBytes()
    val freeBytes = vm.downloadManager.availableDeviceBytes()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0D14))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF14121D))
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
            }
            Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                Text("Manga Download Manager", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Manga Used: ${Formatter.formatFileSize(context, totalMangaBytes)} • Device Free: ${Formatter.formatFileSize(context, freeBytes)}",
                    color = Color(0xFFA1A1B5),
                    fontSize = 11.sp
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (activeList.isNotEmpty()) {
                item {
                    Text("Active & Pending Downloads (${activeList.size})", color = Color(0xFFA855F7), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                items(activeList, key = { "act_${it.key}" }) { dl ->
                    ActiveDownloadCard(
                        dl = dl,
                        onPause = { vm.downloadManager.pauseDownload(dl.key) },
                        onRetry = { vm.retryDownload(dl) },
                        onCancel = { vm.downloadManager.cancelDownload(dl.key) },
                    )
                }
            }

            if (groupedSeries.isNotEmpty()) {
                item {
                    Text(
                        "Downloaded Manga (${groupedSeries.size} Series • ${completedList.size} Chapters)",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                groupedSeries.forEach { (mangaId, chapters) ->
                    val seriesBytes = chapters.sumOf { it.bytesSize }
                    val seriesTitle = chapters.firstOrNull()?.mangaTitle ?: "Manga"
                    item(key = "ser_$mangaId") {
                        Surface(
                            color = Color(0xFF171522),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.08f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Text(seriesTitle, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(Formatter.formatFileSize(context, seriesBytes), color = Color(0xFFA855F7), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                                chapters.forEach { ch ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFF100E18), RoundedCornerShape(8.dp))
                                            .clickable { vm.openOfflineChapter(ch) }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Chapter ${ch.chapterNum}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "${MangaLanguages.displayName(ch.lang)} • ${ch.totalPages} pages • ${Formatter.formatFileSize(context, ch.bytesSize)}",
                                                color = Color(0xFF10B981),
                                                fontSize = 11.sp
                                            )
                                        }
                                        IconButton(onClick = { vm.deleteDownload(ch) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF5C77), modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (activeList.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.DownloadDone, contentDescription = null, tint = Color(0xFFA1A1B5), modifier = Modifier.size(44.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("No offline Manga chapters downloaded yet.", color = Color(0xFFA1A1B5), fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveDownloadCard(
    dl: MangaChapterDownload,
    onPause: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(
        color = Color(0xFF171522),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${dl.mangaTitle} - Ch. ${dl.chapterNum}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${MangaLanguages.displayName(dl.lang)} • ${dl.downloadedPages}/${dl.totalPages} pages • ${dl.status.name}",
                        color = if (dl.status == MangaDownloadStatus.FAILED) Color(0xFFFF5C77) else Color(0xFFA855F7),
                        fontSize = 11.sp
                    )
                    if (!dl.errorMessage.isNullOrBlank()) {
                        Text(dl.errorMessage, color = Color(0xFFFF5C77), fontSize = 10.5.sp)
                    }
                }
                if (dl.status == MangaDownloadStatus.DOWNLOADING) {
                    IconButton(onClick = onPause) {
                        Icon(Icons.Default.Pause, contentDescription = "Pause", tint = Color.White)
                    }
                } else {
                    IconButton(onClick = onRetry) {
                        Icon(Icons.Default.Refresh, contentDescription = "Resume/Retry", tint = Color(0xFFA855F7))
                    }
                }
                IconButton(onClick = onCancel) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel", tint = Color(0xFFFF5C77))
                }
            }
            LinearProgressIndicator(
                progress = { dl.progressFraction },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = Color(0xFFA855F7),
                trackColor = Color.White.copy(alpha = 0.1f)
            )
        }
    }
}
