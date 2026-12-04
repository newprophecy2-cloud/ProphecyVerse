package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.AnimeCard
import com.example.ui.components.EmptyState
import com.example.ui.components.MovieBoxUnderlineTabBar
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.LibraryViewModel

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onAnimeClick: (String) -> Unit,
    onPlayHistoryClick: (String, String) -> Unit = { _, _ -> }
) {
    val watchlistWithEntries by viewModel.watchlistWithEntries.collectAsStateWithLifecycle()
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) } // 0: My List, 1: Favorites, 2: Continue

    val displayedList = remember(watchlistWithEntries, selectedTab) {
        when (selectedTab) {
            1 -> watchlistWithEntries.filter { it.first.isFavorite }
            else -> watchlistWithEntries
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark)
            .testTag("library_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(com.example.ui.theme.LocalAppThemePalette.current.brandDarkBg.copy(alpha = 0.35f), SpaceDark)
                    )
                )
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Bookmark,
                contentDescription = null,
                tint = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "My List",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }

        MovieBoxUnderlineTabBar(
            tabs = listOf(
                "My List (${watchlistWithEntries.size})",
                "Favorites (${watchlistWithEntries.count { it.first.isFavorite }})",
                "Continue (${continueWatching.size})"
            ),
            selectedIndex = selectedTab,
            onTabSelected = { selectedTab = it },
            scrollable = false
        )

        if (selectedTab == 2) {
            if (continueWatching.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        title = "Nothing in Progress",
                        message = "Resume any movie or episode you started watching."
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(continueWatching, key = { it.id }) { hist ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SurfaceDark,
                            border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPlayHistoryClick(hist.animeId, hist.episodeId) }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = hist.animeTitle?.takeIf { it.isNotBlank() } ?: hist.animeId,
                                        color = TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "S${hist.seasonNumber} E${hist.episodeNumber}",
                                        color = TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                                Surface(
                                    onClick = { onPlayHistoryClick(hist.animeId, hist.episodeId) },
                                    shape = RoundedCornerShape(6.dp),
                                    color = com.example.ui.theme.LocalAppThemePalette.current.brand
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text("Resume", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (displayedList.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    title = if (selectedTab == 1) "No Favorites Yet" else "Your List is Empty",
                    message = "Tap My List or Like on any title while watching to save it here."
                )
            }
        } else {
            val withMetadata = displayedList.mapNotNull { (w, anime) ->
                anime?.let { w to it }
            }
            val unmapped = displayedList.filter { it.second == null }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val gridRows = withMetadata.chunked(3)
                items(gridRows, key = { r -> "lib_row_${r.first().second.id}" }) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEach { (_, anime) ->
                            AnimeCard(
                                anime = anime,
                                modifier = Modifier.weight(1f),
                                onClick = { onAnimeClick(anime.id) }
                            )
                        }
                        repeat(3 - row.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                items(unmapped, key = { "unmapped_${it.first.animeId}" }) { (entry, _) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SurfaceDark,
                        border = BorderStroke(1.dp, com.example.ui.theme.LocalAppThemePalette.current.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onAnimeClick(entry.animeId) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Saved Title #${entry.animeId}",
                                    color = TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.status,
                                    color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                text = "Watch",
                                color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
