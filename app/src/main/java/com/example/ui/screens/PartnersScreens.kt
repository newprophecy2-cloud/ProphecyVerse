package com.example.ui.screens

import com.example.ui.tv.tvFocusHighlight
import com.example.ui.tv.tvFocusableClickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.collab.PartnerProfile
import com.example.data.collab.PartnersCollabRepository
import com.example.ui.theme.LocalAppThemePalette
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun parsePartnerColor(hex: String, fallback: Color): Color {
    return runCatching { Color(android.graphics.Color.parseColor(hex.trim())) }.getOrDefault(fallback)
}

@Composable
private fun PartnerCoverImage(
    url: String,
    contentDescription: String,
    height: Dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalAppThemePalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF1A1E26), Color(0xFF0E1117))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (PartnersCollabRepository.isValidExternalUrl(url)) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(url)
                    .crossfade(true)
                    .build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            color = palette.brandBright,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                },
                error = {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Handshake,
                            contentDescription = null,
                            tint = TextMuted.copy(alpha = 0.5f),
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            )
        } else {
            Icon(
                Icons.Default.Handshake,
                contentDescription = null,
                tint = TextMuted.copy(alpha = 0.45f),
                modifier = Modifier.size(34.dp)
            )
        }
    }
}

@Composable
private fun PartnerLogoImage(
    url: String,
    contentDescription: String,
    size: Dp,
    shape: RoundedCornerShape = RoundedCornerShape(12.dp)
) {
    val context = LocalContext.current
    val palette = LocalAppThemePalette.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(SurfaceVariantDark),
        contentAlignment = Alignment.Center
    ) {
        if (PartnersCollabRepository.isValidExternalUrl(url)) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(url)
                    .crossfade(true)
                    .build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = {
                    Icon(Icons.Default.Handshake, contentDescription = null, tint = palette.brandBright)
                }
            )
        } else {
            Icon(Icons.Default.Handshake, contentDescription = null, tint = palette.brandBright)
        }
    }
}

@Composable
fun PartnersScreen(
    onOpenPartner: (String) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalAppThemePalette.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var selectedSection by remember { mutableStateOf(0) } // 0 = Partnership, 1 = Sponsorship
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var partners by remember { mutableStateOf<List<PartnerProfile>>(emptyList()) }

    val partnershipList = remember(partners) {
        partners.filter { !it.category.equals("SPONSORSHIP", ignoreCase = true) }
    }
    val sponsorshipList = remember(partners) {
        partners.filter { it.category.equals("SPONSORSHIP", ignoreCase = true) }
    }
    val activeList = if (selectedSection == 0) partnershipList else sponsorshipList

    fun load(q: String) {
        scope.launch {
            isLoading = true
            errorMessage = null
            val res = PartnersCollabRepository.fetchPartners(q)
            res.onSuccess { list ->
                partners = list
            }.onFailure { err ->
                errorMessage = err.message ?: "Unable to load partners."
            }
            isLoading = false
        }
    }

    LaunchedEffect(query) {
        if (query.isNotBlank()) delay(300)
        load(query)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Handshake, contentDescription = null, tint = palette.brandBright, modifier = Modifier.size(22.dp))
                Text("Partnership & Sponsorship", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            IconButton(
                onClick = { load(query) },
                modifier = Modifier.tvFocusHighlight(shape = CircleShape)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = TextSecondary)
            }
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = SurfaceVariantDark,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Search, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 13.sp),
                    cursorBrush = SolidColor(palette.brandBright),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (query.isEmpty()) {
                            Text(
                                if (selectedSection == 0) "Search partners & communities..." else "Search sponsors & promotions...",
                                color = TextMuted,
                                fontSize = 13.sp
                            )
                        }
                        inner()
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "Partnership (${partnershipList.size})",
                "Sponsorship (${sponsorshipList.size})"
            ).forEachIndexed { idx, label ->
                val isSelected = selectedSection == idx
                Surface(
                    onClick = { selectedSection = idx },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) palette.brand else SurfaceVariantDark,
                    border = BorderStroke(1.dp, if (isSelected) palette.brand else palette.border),
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) Color.Black else TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when {
            isLoading && partners.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.brandBright)
                }
            }
            errorMessage != null && partners.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(errorMessage ?: "Failed to load", color = TextSecondary, fontSize = 13.sp)
                        Button(
                            onClick = { load(query) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.brand),
                            modifier = Modifier.tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                        ) {
                            Text("Retry", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            activeList.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Handshake, contentDescription = null, tint = TextMuted, modifier = Modifier.size(44.dp))
                        Text(
                            if (selectedSection == 0) "No Partners Configured Yet" else "No Sponsorships Configured Yet",
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (selectedSection == 0) {
                                "Official ProphecyVerse partners and community collaborations will appear here dynamically."
                            } else {
                                "Official ProphecyVerse sponsors and sponsored campaigns will appear here dynamically."
                            },
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            }
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(activeList, key = { it.id }) { partner ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = SurfaceDark,
                            border = BorderStroke(1.dp, if (partner.isFeatured) palette.brand else palette.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenPartner(partner.id) }
                        ) {
                            Column {
                                PartnerCoverImage(
                                    url = partner.coverBannerUrl,
                                    contentDescription = "${partner.name} cover",
                                    height = 148.dp
                                )
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        PartnerLogoImage(
                                            url = partner.logoUrl,
                                            contentDescription = partner.name,
                                            size = 48.dp
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = partner.name,
                                                    color = TextPrimary,
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (partner.isFeatured) {
                                                    Icon(Icons.Default.Star, contentDescription = "Featured", tint = palette.brandBright, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                            if (partner.title.isNotBlank()) {
                                                Text(
                                                    text = partner.title,
                                                    color = palette.brandBright,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (partner.shortDescription.isNotBlank()) {
                                                Text(
                                                    text = partner.shortDescription,
                                                    color = TextSecondary,
                                                    fontSize = 12.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        if (PartnersCollabRepository.isValidExternalUrl(partner.exploreUrl)) {
                                            Button(
                                                onClick = { PartnersCollabRepository.openExternalUrl(context, partner.exploreUrl) },
                                                colors = ButtonDefaults.buttonColors(containerColor = palette.brand),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(
                                                    if (partner.category.equals("SPONSORSHIP", ignoreCase = true)) "Explore Sponsor" else "Explore Partner",
                                                    color = Color.Black,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        if (PartnersCollabRepository.isValidExternalUrl(partner.joinCommunityUrl)) {
                                            OutlinedButton(
                                                onClick = { PartnersCollabRepository.openExternalUrl(context, partner.joinCommunityUrl) },
                                                border = BorderStroke(1.dp, palette.border),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("Join Community", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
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
fun PartnerProfileScreen(
    partnerId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalAppThemePalette.current
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var partner by remember { mutableStateOf<PartnerProfile?>(null) }

    LaunchedEffect(partnerId) {
        isLoading = true
        errorMessage = null
        PartnersCollabRepository.fetchPartnerProfile(partnerId)
            .onSuccess { partner = it }
            .onFailure { errorMessage = it.message ?: "Partner unavailable." }
        isLoading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.brandBright)
                }
            }
            errorMessage != null || partner == null -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                        }
                        Text("Partner Profile", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(errorMessage ?: "Partner not found.", color = TextSecondary, fontSize = 14.sp)
                    }
                }
            }
            else -> {
                val p = partner!!
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 28.dp)
                ) {
                    // Full-Width Cover Photo Header with Back Button & Gradient
                    Box(modifier = Modifier.fillMaxWidth().height(220.dp)) {
                        PartnerCoverImage(
                            url = p.coverBannerUrl,
                            contentDescription = "${p.name} cover banner",
                            height = 220.dp
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Black.copy(alpha = 0.45f),
                                            Color.Transparent,
                                            palette.background
                                        )
                                    )
                                )
                        )
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp)
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.6f))
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            PartnerLogoImage(
                                url = p.logoUrl,
                                contentDescription = p.name,
                                size = 68.dp,
                                shape = RoundedCornerShape(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = p.name,
                                        color = TextPrimary,
                                        fontSize = 21.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (p.isFeatured) {
                                        Icon(Icons.Default.Star, contentDescription = "Featured", tint = palette.brandBright, modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (p.shortDescription.isNotBlank()) {
                                    Text(
                                        text = p.shortDescription,
                                        color = TextSecondary,
                                        fontSize = 13.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Dedicated Partner-Specific Get Redeem Code Button (hidden if empty/invalid/disabled)
                        if (p.redeemButtonEnabled && PartnersCollabRepository.isValidExternalUrl(p.redeemCodeUrl)) {
                            val btnBg = parsePartnerColor(p.redeemButtonColor, palette.brand)
                            Button(
                                onClick = { PartnersCollabRepository.openExternalUrl(context, p.redeemCodeUrl) },
                                colors = ButtonDefaults.buttonColors(containerColor = btnBg),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(vertical = 13.dp, horizontal = 16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.ConfirmationNumber, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = p.redeemButtonText.ifBlank { "Get Redeem Code" },
                                    color = Color.Black,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Explore & Join Community Action Buttons
                        val hasExplore = PartnersCollabRepository.isValidExternalUrl(p.exploreUrl)
                        val hasJoin = PartnersCollabRepository.isValidExternalUrl(p.joinCommunityUrl)
                        if (hasExplore || hasJoin) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                if (hasExplore) {
                                    Button(
                                        onClick = { PartnersCollabRepository.openExternalUrl(context, p.exploreUrl) },
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.brand),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Explore Partner", color = Color.Black, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (hasJoin) {
                                    OutlinedButton(
                                        onClick = { PartnersCollabRepository.openExternalUrl(context, p.joinCommunityUrl) },
                                        border = BorderStroke(1.dp, palette.border),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Join Community", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }

                        if (p.aboutText.isNotBlank()) {
                            Surface(shape = RoundedCornerShape(12.dp), color = SurfaceDark, border = BorderStroke(1.dp, palette.border), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("About Partner", color = palette.brandBright, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(p.aboutText, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                                }
                            }
                        }

                        if (p.communityInfo.isNotBlank()) {
                            Surface(shape = RoundedCornerShape(12.dp), color = SurfaceDark, border = BorderStroke(1.dp, palette.border), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Community Information", color = palette.brandBright, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(p.communityInfo, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                                }
                            }
                        }

                        if (p.collaborationInfo.isNotBlank()) {
                            Surface(shape = RoundedCornerShape(12.dp), color = SurfaceDark, border = BorderStroke(1.dp, palette.border), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Collaboration Information", color = palette.brandBright, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(p.collaborationInfo, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                                }
                            }
                        }

                        val links = buildList {
                            if (PartnersCollabRepository.isValidExternalUrl(p.websiteUrl)) add("Official Website" to p.websiteUrl)
                            if (PartnersCollabRepository.isValidExternalUrl(p.facebookPageUrl)) add("Facebook Page" to p.facebookPageUrl)
                            if (PartnersCollabRepository.isValidExternalUrl(p.facebookGroupUrl)) add("Facebook Group" to p.facebookGroupUrl)
                            p.socialLinks.forEach { add(it.label to it.url) }
                        }

                        if (links.isNotEmpty()) {
                            Surface(shape = RoundedCornerShape(12.dp), color = SurfaceDark, border = BorderStroke(1.dp, palette.border), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Links & Social Media", color = palette.brandBright, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    links.forEach { (label, url) ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = SurfaceVariantDark,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { PartnersCollabRepository.openExternalUrl(context, url) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Icon(
                                                        if (label.contains("Group", true)) Icons.Default.Groups else Icons.Default.Language,
                                                        contentDescription = null,
                                                        tint = palette.brandBright,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(label, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                                }
                                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = TextMuted, modifier = Modifier.size(15.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
