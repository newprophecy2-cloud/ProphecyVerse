package com.example.ui.screens.originals

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.originals.*
import com.example.ui.theme.LocalAppThemePalette
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun OriginalsScreen(
    onOpenProduction: (String) -> Unit,
    onOpenStudio: (String) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalAppThemePalette.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Content, 1 = Studio (exactly two tabs)
    var homePayload by remember { mutableStateOf<OriginalHomePayload?>(null) }
    var studios by remember { mutableStateOf<List<OriginalStudio>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        loading = true
        errorMsg = null
        val hRes = OriginalsRepository.fetchHome(context)
        val sRes = OriginalsRepository.fetchStudios(context)
        hRes.onSuccess { homePayload = it }.onFailure { errorMsg = it.message }
        sRes.onSuccess { studios = it }
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Prophecy Verse Originals",
                    color = TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Official Dubs, Studios & Premieres",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        // Exactly TWO primary tabs: Content | Studio
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = palette.surfaceBg,
            contentColor = palette.brandBright
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Content", fontWeight = FontWeight.SemiBold) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Studio", fontWeight = FontWeight.SemiBold) }
            )
        }

        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.brandBright)
            }
            errorMsg != null && homePayload == null && studios.isEmpty() -> Box(
                Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(errorMsg ?: "Unable to load Originals", color = TextSecondary, fontSize = 13.sp)
            }
            selectedTab == 0 -> OriginalsContentTab(
                payload = homePayload,
                onOpenProduction = onOpenProduction
            )
            else -> OriginalsStudioTab(
                studios = studios,
                onOpenStudio = onOpenStudio
            )
        }
    }
}

@Composable
private fun OriginalsContentTab(
    payload: OriginalHomePayload?,
    onOpenProduction: (String) -> Unit
) {
    val palette = LocalAppThemePalette.current
    val sections = payload?.sections.orEmpty()
    if (sections.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                "No published Originals yet. Published productions from Admin Panel will appear here automatically.",
                color = TextSecondary,
                fontSize = 13.sp
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        items(sections, key = { it.sectionKey }) { section ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = section.title,
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                if (section.upcomingEpisodes.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(section.upcomingEpisodes, key = { it.episodeId }) { ep ->
                            val countdown = OriginalsRepository.formatCountdown(
                                ep.scheduledAtMs,
                                payload?.serverNowMs ?: System.currentTimeMillis(),
                                payload?.clientElapsedMs ?: 0L,
                                "Coming"
                            )
                            Surface(
                                color = palette.surfaceBg,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .width(210.dp)
                                    .clickable { onOpenProduction(ep.productionId) }
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(ep.productionTitle, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("S${ep.seasonNumber}E${ep.episodeNumber} · ${ep.episodeTitle}", color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(countdown, color = palette.brandBright, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                if (section.items.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(section.items, key = { "${section.sectionKey}_${it.productionId}" }) { prod ->
                            OriginalProductionCard(
                                prod = prod,
                                serverNowMs = payload?.serverNowMs ?: System.currentTimeMillis(),
                                clientElapsedMs = payload?.clientElapsedMs ?: 0L,
                                onClick = { onOpenProduction(prod.productionId) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OriginalProductionCard(
    prod: OriginalProduction,
    serverNowMs: Long,
    clientElapsedMs: Long,
    onClick: () -> Unit
) {
    val palette = LocalAppThemePalette.current
    Column(
        modifier = Modifier
            .width(136.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surfaceBg)
        ) {
            if (prod.posterUrl.isNotBlank()) {
                AsyncImage(
                    model = prod.posterUrl,
                    contentDescription = prod.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (prod.primaryDubLanguage.isNotBlank()) {
                Surface(
                    color = Color(0xCC0D9488),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                ) {
                    Text(
                        text = prod.primaryDubLanguage,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (prod.productionStatus == "UPCOMING" && prod.premiereAtMs != null) {
                Surface(
                    color = Color(0xCC000000),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                ) {
                    Text(
                        text = OriginalsRepository.formatCountdown(prod.premiereAtMs, serverNowMs, clientElapsedMs, "In"),
                        color = palette.brandBright,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = prod.displayTitle,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val meta = listOfNotNull(
            prod.releaseYear?.toString(),
            prod.contentType.replace("_", " "),
            prod.dubbingStatus
        ).filter { it.isNotBlank() }.joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OriginalsStudioTab(
    studios: List<OriginalStudio>,
    onOpenStudio: (String) -> Unit
) {
    val palette = LocalAppThemePalette.current
    var verifiedOnly by remember { mutableStateOf(false) }
    val filtered = remember(studios, verifiedOnly) {
        if (verifiedOnly) studios.filter { it.isVerified } else studios
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !verifiedOnly,
                onClick = { verifiedOnly = false },
                label = { Text("All Studios (${studios.size})", fontSize = 12.sp) }
            )
            FilterChip(
                selected = verifiedOnly,
                onClick = { verifiedOnly = true },
                label = { Text("Verified", fontSize = 12.sp) }
            )
        }

        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("No dubbing studios found.", color = TextSecondary, fontSize = 13.sp)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered, key = { it.studioId }) { studio ->
                    Surface(
                        color = palette.surfaceBg,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenStudio(studio.studioId) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AsyncImage(
                                model = studio.logoUrl.ifBlank { studio.coverUrl },
                                contentDescription = studio.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(palette.background)
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(studio.name, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    if (studio.isVerified) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = "Verified", tint = palette.brandBright, modifier = Modifier.size(16.dp))
                                    }
                                }
                                val sub = listOfNotNull(
                                    studio.country.takeIf { it.isNotBlank() },
                                    studio.languages.takeIf { it.isNotEmpty() }?.joinToString(", "),
                                    "${studio.totalProductions} Productions"
                                ).joinToString(" · ")
                                Text(sub, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (studio.specialization.isNotBlank()) {
                                    Text(studio.specialization, color = palette.brandBright, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OriginalDetailScreen(
    productionId: String,
    onBack: () -> Unit,
    onPlayEpisode: (productionId: String, episodeId: String) -> Unit,
    onOpenStudio: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenCharacter: (String) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalAppThemePalette.current
    var detail by remember { mutableStateOf<OriginalProductionDetail?>(null) }
    var loading by remember { mutableStateOf(true) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val detailTabs = listOf("Overview", "Episodes", "Characters", "All Dubbers", "Dubbing Studio", "Credits")

    LaunchedEffect(productionId) {
        loading = true
        OriginalsRepository.fetchProductionDetail(context, productionId).onSuccess { detail = it }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(palette.background).statusBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
            }
            Text(
                text = detail?.production?.displayTitle ?: "Production Details",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (loading || detail == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.brandBright)
            }
            return
        }

        val d = detail!!
        val p = d.production

        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = palette.surfaceBg,
            contentColor = palette.brandBright,
            edgePadding = 12.dp
        ) {
            detailTabs.forEachIndexed { idx, label ->
                Tab(selected = selectedTab == idx, onClick = { selectedTab = idx }, text = { Text(label, fontSize = 12.sp) })
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selectedTab == 0) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AsyncImage(
                            model = p.posterUrl,
                            contentDescription = p.displayTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.width(110.dp).height(160.dp).clip(RoundedCornerShape(10.dp)).background(palette.surfaceBg)
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(p.displayTitle, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            if (p.originalTitle != p.displayTitle) {
                                Text(p.originalTitle, color = TextSecondary, fontSize = 12.sp)
                            }
                            Text(
                                listOfNotNull(p.releaseYear?.toString(), p.country, p.ageRating, p.primaryDubLanguage)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                color = palette.brandBright,
                                fontSize = 12.sp
                            )
                            Text("Status: ${p.productionStatus} · Dub: ${p.dubbingStatus}", color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
                if (p.productionStatus == "UPCOMING" && p.premiereAtMs != null) {
                    item {
                        val prefix = if (p.contentType.contains("MOVIE")) "This Movie Coming" else "This Anime Coming"
                        val text = OriginalsRepository.formatCountdown(p.premiereAtMs, d.serverNowMs, d.clientElapsedMs, prefix)
                        Surface(color = palette.surfaceBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Schedule, contentDescription = null, tint = palette.brandBright)
                                Text(text, color = palette.brandBright, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    }
                }
                if (p.synopsis.isNotBlank()) {
                    item {
                        Text(p.synopsis, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                    }
                }
            }

            if (selectedTab == 1) {
                d.nextEpisodeCountdown?.let { nextEp ->
                    item {
                        val text = OriginalsRepository.formatCountdown(nextEp.scheduledAtMs, d.serverNowMs, d.clientElapsedMs, "Next Episode Coming")
                        Surface(color = palette.surfaceBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Schedule, contentDescription = null, tint = palette.brandBright)
                                Text("$text (S${nextEp.seasonNumber}E${nextEp.episodeNumber})", color = palette.brandBright, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
                items(d.episodes, key = { it.episodeId }) { ep ->
                    Surface(
                        color = palette.surfaceBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = ep.isPlayable) { onPlayEpisode(p.productionId, ep.episodeId) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                if (ep.isPlayable) Icons.Default.PlayArrow else Icons.Default.Schedule,
                                contentDescription = null,
                                tint = if (ep.isPlayable) palette.brandBright else TextSecondary
                            )
                            Column(Modifier.weight(1f)) {
                                Text("S${ep.seasonNumber}E${ep.episodeNumber} · ${ep.title}", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                val sub = if (ep.isPlayable) {
                                    ep.dubVersions.joinToString(", ") { "${it.dubLanguage} (${it.dubVersion})" }.ifBlank { p.primaryDubLanguage }
                                } else {
                                    ep.scheduledAtMs?.let {
                                        OriginalsRepository.formatCountdown(it, d.serverNowMs, d.clientElapsedMs, "Coming")
                                    } ?: ep.status
                                }
                                Text(sub, color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            if (selectedTab == 2) {
                items(d.characters, key = { it.characterId }) { ch ->
                    Surface(
                        color = palette.surfaceBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenCharacter(ch.characterId) }
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AsyncImage(model = ch.imageUrl, contentDescription = ch.name, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(CircleShape).background(palette.background))
                            Column {
                                Text(ch.name, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("${ch.role}${if (ch.originalVaName.isNotBlank()) " · Orig: ${ch.originalVaName}" else ""}", color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            if (selectedTab == 3) {
                val dubbers = d.credits.filter { it.artistId.isNotBlank() }
                items(dubbers, key = { it.creditId }) { cr ->
                    Surface(
                        color = palette.surfaceBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenArtist(cr.artistId) }
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AsyncImage(model = cr.artistPhoto, contentDescription = cr.artistName, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(CircleShape).background(palette.background))
                            Column {
                                Text(cr.artistName, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(listOfNotNull(cr.characterName.takeIf { it.isNotBlank() }, cr.dubLanguage, cr.episodeRange).joinToString(" · "), color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            if (selectedTab == 4) {
                items(d.studios, key = { it.studioId }) { st ->
                    Surface(
                        color = palette.surfaceBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenStudio(st.studioId) }
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AsyncImage(model = st.logoUrl, contentDescription = st.name, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(CircleShape).background(palette.background))
                            Column {
                                Text(st.name, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("${st.assocRole} · ${st.country}", color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            if (selectedTab == 5) {
                items(d.credits, key = { it.creditId }) { cr ->
                    Surface(color = palette.surfaceBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(cr.creditType.replace("_", " "), color = palette.brandBright, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text(listOfNotNull(cr.artistName, cr.studioName, cr.dubLanguage, cr.episodeRange).filter { it.isNotBlank() }.joinToString(" · "), color = TextPrimary, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioProfileScreen(studioId: String, onBack: () -> Unit, onOpenProduction: (String) -> Unit) {
    val context = LocalContext.current
    val palette = LocalAppThemePalette.current
    var studio by remember { mutableStateOf<OriginalStudio?>(null) }
    var prods by remember { mutableStateOf<List<OriginalProduction>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(studioId) {
        loading = true
        OriginalsRepository.fetchStudioDetail(context, studioId).onSuccess { (s, p) ->
            studio = s
            prods = p
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(palette.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary) }
            Text(studio?.name ?: "Studio Profile", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        if (loading || studio == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = palette.brandBright) }
            return
        }
        val s = studio!!
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(model = s.logoUrl, contentDescription = s.name, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(CircleShape).background(palette.surfaceBg))
                    Column {
                        Text(s.name, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("${s.country} · ${s.totalProductions} Productions · ${s.totalVoiceArtists} Artists", color = TextSecondary, fontSize = 12.sp)
                        if (s.specialization.isNotBlank()) Text(s.specialization, color = palette.brandBright, fontSize = 12.sp)
                    }
                }
            }
            if (s.description.isNotBlank()) {
                item { Text(s.description, color = TextSecondary, fontSize = 13.sp) }
            }
            if (s.socialLinks.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(s.socialLinks.entries.toList(), key = { it.key }) { (platform, url) ->
                            val safeUrl = url.trim()
                            if (safeUrl.startsWith("https://") || safeUrl.startsWith("http://")) {
                                AssistChip(
                                    onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl))) } },
                                    label = { Text(platform.replaceFirstChar { it.uppercase() }, fontSize = 12.sp) }
                                )
                            }
                        }
                    }
                }
            }
            item { Text("Studio Productions (${prods.size})", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            items(prods, key = { it.productionId }) { p ->
                Surface(color = palette.surfaceBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().clickable { onOpenProduction(p.productionId) }) {
                    Column(Modifier.padding(12.dp)) {
                        Text(p.displayTitle, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("${p.contentType.replace("_", " ")} · ${p.primaryDubLanguage} · ${p.dubbingStatus}", color = TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun ArtistProfileScreen(artistId: String, onBack: () -> Unit, onOpenProduction: (String) -> Unit) {
    val context = LocalContext.current
    val palette = LocalAppThemePalette.current
    var artist by remember { mutableStateOf<OriginalVoiceArtist?>(null) }
    var history by remember { mutableStateOf<List<OriginalArtistCreditHistory>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(artistId) {
        loading = true
        OriginalsRepository.fetchArtistDetail(context, artistId).onSuccess { (a, h) ->
            artist = a
            history = h
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(palette.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary) }
            Text(artist?.displayName ?: "Voice Artist", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        if (loading || artist == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = palette.brandBright) }
            return
        }
        val a = artist!!
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(model = a.photoUrl, contentDescription = a.displayName, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(CircleShape).background(palette.surfaceBg))
                    Column {
                        Text(a.displayName, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("${a.voiceType} · ${a.totalCharactersDubbed} Characters · ${a.totalProductions} Productions", color = TextSecondary, fontSize = 12.sp)
                    }
                }
            }
            if (a.biography.isNotBlank()) item { Text(a.biography, color = TextSecondary, fontSize = 13.sp) }
            item { Text("Dubbing History (${history.size})", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            items(history, key = { it.creditId }) { h ->
                Surface(color = palette.surfaceBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().clickable { onOpenProduction(h.productionId) }) {
                    Column(Modifier.padding(12.dp)) {
                        Text(h.productionTitle, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(listOfNotNull(h.characterName.takeIf { it.isNotBlank() }, h.dubLanguage, h.studioName, h.episodeRange).joinToString(" · "), color = TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun CharacterProfileScreen(characterId: String, onBack: () -> Unit, onOpenArtist: (String) -> Unit) {
    val context = LocalContext.current
    val palette = LocalAppThemePalette.current
    var character by remember { mutableStateOf<OriginalCharacter?>(null) }
    var dubs by remember { mutableStateOf<List<OriginalCredit>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(characterId) {
        loading = true
        OriginalsRepository.fetchCharacterDetail(context, characterId).onSuccess { (c, d) ->
            character = c
            dubs = d
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(palette.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary) }
            Text(character?.name ?: "Character Profile", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        if (loading || character == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = palette.brandBright) }
            return
        }
        val ch = character!!
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(model = ch.imageUrl, contentDescription = ch.name, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(CircleShape).background(palette.surfaceBg))
                    Column {
                        Text(ch.name, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("${ch.role} · ${ch.productionTitle}", color = TextSecondary, fontSize = 12.sp)
                        if (ch.originalVaName.isNotBlank()) Text("Original VA: ${ch.originalVaName}", color = palette.brandBright, fontSize = 12.sp)
                    }
                }
            }
            if (ch.biography.isNotBlank()) item { Text(ch.biography, color = TextSecondary, fontSize = 13.sp) }
            item { Text("Prophecy Verse Voice Artists (${dubs.size})", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            items(dubs, key = { it.creditId }) { d ->
                Surface(color = palette.surfaceBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().clickable { if (d.artistId.isNotBlank()) onOpenArtist(d.artistId) }) {
                    Column(Modifier.padding(12.dp)) {
                        Text(d.artistName.ifBlank { "Voice Artist" }, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("${d.dubLanguage} (${d.dubVersion}) · ${d.episodeRange}", color = TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
