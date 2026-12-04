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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.local.PlaybackHistory
import com.example.ui.components.EmptyState
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.LocalAppThemePalette
import com.example.ui.theme.MovieBoxBorder
import com.example.ui.theme.MovieBoxBrand
import com.example.ui.theme.MovieBoxBrandBright
import com.example.ui.theme.MovieBoxBrandDarkBg
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceHighlight
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.LibraryViewModel

@Composable
fun HistoryScreen(
    viewModel: LibraryViewModel,
    onAnimeClick: (String) -> Unit,
    onPlayHistoryClick: (String, String) -> Unit
) {
    val history by viewModel.history.collectAsStateWithLifecycle()
    val episodeCounts by viewModel.historyEpisodeCounts.collectAsStateWithLifecycle()
    val palette = LocalAppThemePalette.current
    var pendingDeleteItem by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<PlaybackHistory?>(null) }
    var confirmClearAll by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark)
            .testTag("history_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(palette.brandDarkBg.copy(alpha = 0.42f), SpaceDark)
                    )
                )
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    tint = palette.brandBright,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Watch History",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }

            if (history.isNotEmpty()) {
                Surface(
                    onClick = { confirmClearAll = true },
                    shape = RoundedCornerShape(6.dp),
                    color = SurfaceDark,
                    border = BorderStroke(1.dp, MovieBoxBorder),
                    modifier = Modifier.testTag("clear_history_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = "Clear History",
                            tint = ErrorRed,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Clear",
                            color = ErrorRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        if (history.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    title = "No Watch History Yet",
                    message = "Movies and episodes you stream will appear here so you can resume anytime."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(history, key = { it.animeId }) { item ->
                    MovieBoxHistoryCard(
                        item = item,
                        watchedEpisodesCount = episodeCounts[item.animeId] ?: 1,
                        onTitleClick = { onAnimeClick(item.animeId) },
                        onResumeClick = { onPlayHistoryClick(item.animeId, item.episodeId) },
                        onDeleteClick = { pendingDeleteItem = item }
                    )
                }
            }
        }
    }

    pendingDeleteItem?.let { target ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingDeleteItem = null },
            containerColor = SurfaceDark,
            title = { Text("Remove History Item", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Delete \"${target.animeTitle ?: target.animeId}\" from your Watch History?",
                    color = TextSecondary
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        viewModel.deleteHistoryItem(target.animeId)
                        pendingDeleteItem = null
                    }
                ) { Text("Delete", color = ErrorRed, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingDeleteItem = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (confirmClearAll) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            containerColor = SurfaceDark,
            title = { Text("Delete All History", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Clear your entire Watch History across synced devices?", color = TextSecondary) },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        viewModel.clearHistory()
                        confirmClearAll = false
                    }
                ) { Text("Delete All", color = ErrorRed, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmClearAll = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun MovieBoxHistoryCard(
    item: PlaybackHistory,
    watchedEpisodesCount: Int,
    onTitleClick: () -> Unit,
    onResumeClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val palette = LocalAppThemePalette.current
    val progress = if (item.durationMs > 0L) {
        (item.positionMs.toFloat() / item.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SurfaceDark,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onResumeClick() }
            .testTag("history_card_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = item.posterUrl,
                contentDescription = item.animeTitle ?: item.animeId,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(60.dp)
                    .height(84.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(SurfaceVariantDark)
                    .clickable { onTitleClick() }
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.animeTitle?.takeIf { it.isNotBlank() } ?: item.animeId,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                val typeLabel = (item.mediaType ?: "ANIME").uppercase()
                Text(
                    text = buildString {
                        append(typeLabel)
                        append(" • ")
                        if (item.seasonNumber > 0) append("S${item.seasonNumber} ")
                        append("Ep ${item.episodeNumber}")
                        if (watchedEpisodesCount > 1) append(" ($watchedEpisodesCount eps watched)")
                    },
                    color = TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (item.durationMs > 0L) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = palette.brandBright,
                        trackColor = SurfaceHighlight
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${formatHistoryDuration(item.positionMs)} / ${formatHistoryDuration(item.durationMs)}",
                        color = TextMuted,
                        fontSize = 10.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("delete_history_${item.animeId}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Delete History",
                    tint = ErrorRed.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
            }

            Surface(
                onClick = onResumeClick,
                shape = RoundedCornerShape(6.dp),
                color = palette.brand,
                modifier = Modifier.height(32.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Resume",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("Play", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun formatHistoryDuration(ms: Long): String {
    val sec = (ms / 1000L).coerceAtLeast(0L)
    val m = sec / 60L
    val s = sec % 60L
    return String.format("%d:%02d", m, s)
}
