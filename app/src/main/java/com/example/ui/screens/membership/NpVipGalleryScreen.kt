package com.example.ui.screens.membership

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.membership.GalleryItem
import com.example.ui.theme.GoldenAccentBright
import com.example.ui.theme.GoldenBorder
import com.example.ui.theme.MovieBoxBorder
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.MembershipViewModel

@Composable
fun NpVipGalleryScreen(
    viewModel: MembershipViewModel,
    onBack: () -> Unit
) {
    val entitlement by viewModel.entitlement.collectAsStateWithLifecycle()
    val galleryItems by viewModel.galleryItems.collectAsStateWithLifecycle()
    val downloadHistory by viewModel.galleryDownloadHistory.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val isOffline by viewModel.isOffline.collectAsStateWithLifecycle()
    val backendMessage by viewModel.backendStatusMessage.collectAsStateWithLifecycle()
    val actionState by viewModel.actionState.collectAsStateWithLifecycle()

    val hasAccess = entitlement.canUseNpVipGallery()
    var selectedCategory by remember { mutableStateOf("All") }
    var previewItem by remember { mutableStateOf<GalleryItem?>(null) }

    val categories = remember(galleryItems) {
        listOf("All") + galleryItems.map { it.category }.distinct().sorted()
    }
    val filteredItems = remember(galleryItems, selectedCategory) {
        if (selectedCategory == "All") galleryItems else galleryItems.filter { it.category == selectedCategory }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark)
            .testTag("np_vip_gallery_screen")
    ) {
        MembershipTopBar(
            title = "NP-VIP Exclusive Gallery",
            isRefreshing = isRefreshing,
            onBack = onBack,
            onRefresh = { viewModel.refresh(forceConfigRefresh = true) }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ActionBanner(
                    state = actionState,
                    isOffline = isOffline,
                    backendMessage = backendMessage
                )
            }

            item(key = "gallery_ad_slot") {
                com.example.ads.AdPlacementSlot(com.example.ads.AdPlacementRegistry.GALLERY)
            }

            if (!hasAccess) {
                item {
                    MembershipCard(borderColor = GoldenBorder) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = GoldenAccentBright, modifier = Modifier.size(36.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("NP-VIP Membership Required", color = GoldenAccentBright, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "The in-app exclusive artwork & wallpaper gallery is unlocked only for active authoritative NP-VIP accounts.",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            } else {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(categories) { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }
                }

                if (isRefreshing && filteredItems.isEmpty()) {
                    item { LoadingStateBox("Loading exclusive gallery...") }
                } else if (filteredItems.isEmpty()) {
                    item {
                        MembershipCard {
                            Text(
                                text = "No gallery artwork published yet. Admin artwork metadata loads from `gallery_metadata`.",
                                color = TextMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    items(filteredItems.chunked(2)) { rowPair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowPair.forEach { item ->
                                MembershipCard(
                                    borderColor = MovieBoxBorder,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { previewItem = item }
                                ) {
                                    AsyncImage(
                                        model = item.thumbnailUrl ?: item.imageUrl,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(0.75f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(SurfaceVariantDark)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(item.title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text(item.category, color = GoldenAccentBright, fontSize = 10.sp)
                                }
                            }
                            if (rowPair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Gallery Download History (${downloadHistory.size})",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (downloadHistory.isEmpty()) {
                    item {
                        MembershipCard {
                            Text("No gallery images downloaded yet.", color = TextMuted, fontSize = 12.sp)
                        }
                    }
                } else {
                    items(downloadHistory, key = { it.id }) { hist ->
                        MembershipCard {
                            MembershipKeyValueRow("Title", hist.title)
                            MembershipKeyValueRow("Category", hist.category)
                            MembershipKeyValueRow("Saved", formatTimestamp(hist.downloadedAtMs))
                        }
                    }
                }
            }
        }
    }

    previewItem?.let { item ->
        AlertDialog(
            onDismissRequest = { previewItem = null },
            containerColor = SurfaceDark,
            title = { Text(item.title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column {
                    AsyncImage(
                        model = item.imageUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(SurfaceVariantDark)
                    )
                    if (item.description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(item.description, color = TextSecondary, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                if (item.downloadable) {
                    Button(
                        onClick = {
                            viewModel.downloadGalleryItem(item)
                            previewItem = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Image", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { previewItem = null }) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
    }
}
