package com.example.feature.manga.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import com.example.core.device.LocalIsTvDevice
import com.example.ui.tv.tvFocusHighlight
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.example.feature.manga.data.*

@Composable
fun MangaReaderScreen(
    series: MangaSeries,
    chapter: MangaChapter,
    activeLang: String,
    availableLanguages: List<ChapterLanguageOption>,
    downloadedKeys: Set<String>,
    allChapters: List<MangaChapter>,
    pages: List<String>,
    initialPage: Int,
    mode: MangaReadingMode,
    prefs: MangaReaderPrefs,
    loading: Boolean,
    error: String?,
    onModeChange: (MangaReadingMode) -> Unit,
    onPrefsChange: (MangaReaderPrefs) -> Unit,
    onSelectChapter: (MangaChapter) -> Unit,
    onSelectLanguage: (ChapterLanguageOption) -> Unit,
    onProgressChanged: (pageIndex: Int, percent: Float) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val ctx = LocalContext.current
    var showControls by remember { mutableStateOf(true) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showModeDialog by remember { mutableStateOf(false) }
    var showChapterDialog by remember { mutableStateOf(false) }
    var currentPage by remember(chapter.id, activeLang) { mutableIntStateOf(initialPage.coerceAtLeast(0)) }
    var zoomScale by remember { mutableFloatStateOf(1f) }

    // Preload next 3 pages without loading entire chapter into memory
    LaunchedEffect(currentPage, pages) {
        val loader = ctx.imageLoader
        for (offset in 1..3) {
            val url = pages.getOrNull(currentPage + offset) ?: continue
            loader.enqueue(ImageRequest.Builder(ctx).data(url).build())
        }
        if (pages.isNotEmpty()) {
            val pct = ((currentPage + 1).toFloat() / pages.size.toFloat()).coerceIn(0f, 1f)
            onProgressChanged(currentPage, pct)
        }
    }

    val currentChapterIdx = allChapters.indexOfFirst { it.id == chapter.id || it.chapter == chapter.chapter }
    val prevChapter = if (currentChapterIdx in 0 until allChapters.lastIndex) allChapters[currentChapterIdx + 1] else null
    val nextChapter = if (currentChapterIdx > 0) allChapters[currentChapterIdx - 1] else null

    val isTv = LocalIsTvDevice.current
    val readerFocusRequester = remember { FocusRequester() }
    LaunchedEffect(showControls, isTv) {
        if (isTv && !showControls) {
            runCatching { readerFocusRequester.requestFocus() }
        }
    }
    BackHandler(enabled = isTv && showControls) {
        showControls = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(prefs.background.colorHex))
            .then(
                if (isTv) {
                    Modifier
                        .focusRequester(readerFocusRequester)
                        .focusable()
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.nativeKeyEvent.action != android.view.KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                            when (keyEvent.nativeKeyEvent.keyCode) {
                                android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                                android.view.KeyEvent.KEYCODE_ENTER -> {
                                    if (!showControls) {
                                        showControls = true
                                        true
                                    } else {
                                        false
                                    }
                                }
                                android.view.KeyEvent.KEYCODE_BACK -> {
                                    if (showControls) {
                                        showControls = false
                                        true
                                    } else {
                                        false
                                    }
                                }
                                android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    if (!showControls && prevChapter != null) {
                                        onSelectChapter(prevChapter)
                                        true
                                    } else {
                                        false
                                    }
                                }
                                android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    if (!showControls && nextChapter != null) {
                                        onSelectChapter(nextChapter)
                                        true
                                    } else {
                                        false
                                    }
                                }
                                else -> false
                            }
                        }
                } else {
                    Modifier
                }
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showControls = !showControls },
                    onDoubleTap = { zoomScale = if (zoomScale > 1.1f) 1f else 1.75f }
                )
            }
    ) {
        when {
            loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color(0xFFA855F7))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            "Preparing ${chapter.formattedTitle()} (${MangaLanguages.displayName(activeLang)})...",
                            color = Color.White,
                            fontSize = 13.sp
                        )
                    }
                }
            }
            error != null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Default.BrokenImage, contentDescription = null, tint = Color(0xFFFF5C77), modifier = Modifier.size(44.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(error, color = Color.White, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = onRetry) { Text("Retry") }
                    }
                }
            }
            pages.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No readable pages available.", color = Color.LightGray, fontSize = 13.sp)
                }
            }
            mode == MangaReadingMode.VERTICAL || mode == MangaReadingMode.CONTINUOUS_VERTICAL -> {
                val listState = rememberLazyListState(
                    initialFirstVisibleItemIndex = initialPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                )
                LaunchedEffect(listState.firstVisibleItemIndex) {
                    currentPage = listState.firstVisibleItemIndex
                }
                // No detectTransformGestures on LazyColumn so vertical scroll never stalls or jumps
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(scaleX = zoomScale, scaleY = zoomScale)
                ) {
                    itemsIndexed(pages, key = { idx, u -> "${chapter.id}_${activeLang}_${idx}_$u" }) { idx, url ->
                        ReaderPageImage(url = url, pageNum = idx + 1, fillWidth = true)
                    }
                    if (nextChapter != null) {
                        item(key = "next_ch_footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Button(
                                    onClick = { onSelectChapter(nextChapter) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6440A4))
                                ) {
                                    Text("Next: ${nextChapter.formattedTitle()}", color = Color.White)
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                val isRtl = mode == MangaReadingMode.RTL_HORIZONTAL
                val isDouble = mode == MangaReadingMode.DOUBLE_PAGE
                val pageChunks = remember(pages, isDouble) {
                    if (isDouble) pages.chunked(2) else pages.map { listOf(it) }
                }
                val pagerState = rememberPagerState(
                    initialPage = (if (isDouble) initialPage / 2 else initialPage).coerceIn(0, (pageChunks.size - 1).coerceAtLeast(0)),
                    pageCount = { pageChunks.size }
                )
                LaunchedEffect(pagerState.currentPage) {
                    currentPage = if (isDouble) pagerState.currentPage * 2 else pagerState.currentPage
                }
                HorizontalPager(
                    state = pagerState,
                    reverseLayout = isRtl,
                    modifier = Modifier.fillMaxSize()
                ) { pageIdx ->
                    val chunk = pageChunks[pageIdx]
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(scaleX = zoomScale, scaleY = zoomScale),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        chunk.forEachIndexed { subIdx, url ->
                            ReaderPageImage(
                                url = url,
                                pageNum = pageIdx + subIdx + 1,
                                fillWidth = false,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                }
            }
        }

        // Brightness dimming overlay
        if (prefs.brightness < 0.99f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (1f - prefs.brightness).coerceIn(0f, 0.75f)))
            )
        }

        // Top & Bottom Reader Controls
        if (showControls) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xCC100E18))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(series.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${chapter.formattedTitle()} • ${MangaLanguages.displayName(activeLang)} • ${currentPage + 1}/${pages.size.coerceAtLeast(1)}",
                        color = Color(0xFFD8B4FE),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { zoomScale = if (zoomScale > 1.1f) 1f else 1.75f }) {
                    Icon(
                        imageVector = if (zoomScale > 1.1f) Icons.Default.ZoomOut else Icons.Default.ZoomIn,
                        contentDescription = "Zoom",
                        tint = Color.White
                    )
                }
                IconButton(onClick = { showChapterDialog = true }) {
                    Icon(Icons.Default.Menu, contentDescription = "Chapters", tint = Color.White)
                }
                // Three-dot menu -> Language, Reading Mode, Background
                Box {
                    IconButton(onClick = { showOverflowMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Reader Menu", tint = Color.White)
                    }
                    DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Default.Translate, contentDescription = null) },
                            text = { Text("Language (${MangaLanguages.displayName(activeLang)})") },
                            onClick = {
                                showOverflowMenu = false
                                showLanguageDialog = true
                            }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null) },
                            text = { Text("Reading Mode (${mode.label})") },
                            onClick = {
                                showOverflowMenu = false
                                showModeDialog = true
                            }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Default.SkipNext, contentDescription = null) },
                            text = { Text(if (prefs.autoNextChapter) "Auto Next Chapter: ON" else "Auto Next Chapter: OFF") },
                            onClick = {
                                showOverflowMenu = false
                                onPrefsChange(prefs.copy(autoNextChapter = !prefs.autoNextChapter))
                            }
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xCC100E18))
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .align(Alignment.BottomCenter)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    IconButton(enabled = prevChapter != null, onClick = { prevChapter?.let(onSelectChapter) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Chapter", tint = if (prevChapter != null) Color.White else Color.Gray)
                    }
                    Slider(
                        value = currentPage.toFloat().coerceIn(0f, (pages.size - 1).coerceAtLeast(1).toFloat()),
                        onValueChange = { currentPage = it.toInt() },
                        valueRange = 0f..(pages.size - 1).coerceAtLeast(1).toFloat(),
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = Color(0xFFA855F7), activeTrackColor = Color(0xFF6440A4))
                    )
                    IconButton(enabled = nextChapter != null, onClick = { nextChapter?.let(onSelectChapter) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Chapter", tint = if (nextChapter != null) Color.White else Color.Gray)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Brightness6, contentDescription = null, tint = Color.LightGray, modifier = Modifier.size(16.dp))
                    Slider(
                        value = prefs.brightness,
                        onValueChange = { onPrefsChange(prefs.copy(brightness = it)) },
                        valueRange = 0.25f..1.0f,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                    Text("${((currentPage + 1) * 100 / pages.size.coerceAtLeast(1))}%", color = Color.LightGray, fontSize = 11.sp)
                }
            }
        }

        // Language Dialog (ONLY accessible via Reader -> Three-dot menu -> Language)
        if (showLanguageDialog) {
            AlertDialog(
                onDismissRequest = { showLanguageDialog = false },
                title = { Text("Chapter ${chapter.chapter} Language") },
                text = {
                    if (availableLanguages.isEmpty()) {
                        Text("Only ${MangaLanguages.displayName(activeLang)} is available for this chapter.")
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                            itemsIndexed(availableLanguages) { _, opt ->
                                val isCurrent = opt.lang.equals(activeLang, ignoreCase = true)
                                val isDownloaded = downloadedKeys.contains("${series.providerId}_${opt.chapterId}_${opt.lang}")
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showLanguageDialog = false
                                            if (!isCurrent) onSelectLanguage(opt)
                                        }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = MangaLanguages.displayName(opt.lang) + if (opt.lang == "en") " (Default)" else "",
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isCurrent) Color(0xFFA855F7) else Color.Unspecified
                                        )
                                        Text(
                                            text = if (isDownloaded) "Downloaded (${opt.pagesCount} pages)" else "${opt.pagesCount} pages • Download required",
                                            fontSize = 11.sp,
                                            color = if (isDownloaded) Color(0xFF10B981) else Color.Gray
                                        )
                                    }
                                    if (isCurrent) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFFA855F7))
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showLanguageDialog = false }) { Text("Close") }
                }
            )
        }

        // Reading Mode & Background Dialog
        if (showModeDialog) {
            AlertDialog(
                onDismissRequest = { showModeDialog = false },
                title = { Text("Reader Mode & Background") },
                text = {
                    Column {
                        MangaReadingMode.entries.forEach { m ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showModeDialog = false
                                        onModeChange(m)
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = m == mode, onClick = {
                                    showModeDialog = false
                                    onModeChange(m)
                                })
                                Text(m.label, fontSize = 13.sp)
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        MangaReaderBg.entries.forEach { bg ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showModeDialog = false
                                        onPrefsChange(prefs.copy(background = bg))
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = bg == prefs.background, onClick = {
                                    showModeDialog = false
                                    onPrefsChange(prefs.copy(background = bg))
                                })
                                Text("Background: ${bg.label}", fontSize = 13.sp)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showModeDialog = false }) { Text("Close") }
                }
            )
        }

        if (showChapterDialog) {
            AlertDialog(
                onDismissRequest = { showChapterDialog = false },
                title = { Text("Select Chapter") },
                text = {
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        itemsIndexed(allChapters) { _, ch ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showChapterDialog = false
                                        onSelectChapter(ch)
                                    }
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ch.formattedTitle(),
                                    fontWeight = if (ch.id == chapter.id) FontWeight.Bold else FontWeight.Normal,
                                    color = if (ch.id == chapter.id) Color(0xFFA855F7) else Color.Unspecified
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showChapterDialog = false }) { Text("Close") }
                }
            )
        }
    }
}

@Composable
private fun ReaderPageImage(
    url: String,
    pageNum: Int,
    fillWidth: Boolean,
    modifier: Modifier = Modifier,
) {
    var retryTick by remember(url) { mutableIntStateOf(0) }
    SubcomposeAsyncImage(
        model = ImageRequest.Builder(LocalContext.current)
            .data(url)
            .setParameter("retry", retryTick, memoryCacheKey = null)
            .crossfade(false)
            .build(),
        contentDescription = "Page $pageNum",
        contentScale = if (fillWidth) ContentScale.FillWidth else ContentScale.Fit,
        modifier = if (fillWidth) modifier.fillMaxWidth().heightIn(min = 240.dp) else modifier,
        loading = {
            Box(
                modifier = Modifier.fillMaxWidth().height(340.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Color(0xFFA855F7), modifier = Modifier.size(28.dp))
            }
        },
        error = {
            Column(
                modifier = Modifier.fillMaxWidth().height(220.dp).background(Color(0xFF1F1D2B)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("Page $pageNum failed to load", color = Color(0xFFFF5C77), fontSize = 12.sp)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = { retryTick++ }) {
                    Text("Retry", fontSize = 11.5.sp, color = Color.White)
                }
            }
        }
    )
}
