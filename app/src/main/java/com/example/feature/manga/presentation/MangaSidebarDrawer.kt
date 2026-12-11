package com.example.feature.manga.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.feature.manga.data.MangaSidebarDest

private fun iconForDest(d: MangaSidebarDest): ImageVector = when (d) {
    MangaSidebarDest.DISCOVER -> Icons.Default.Explore
    MangaSidebarDest.TRENDING -> Icons.Default.Whatshot
    MangaSidebarDest.POPULAR -> Icons.Default.Star
    MangaSidebarDest.LATEST_UPDATES -> Icons.Default.Update
    MangaSidebarDest.RECENTLY_ADDED -> Icons.Default.NewReleases
    MangaSidebarDest.RECOMMENDED -> Icons.Default.ThumbUp
    MangaSidebarDest.BOOKMARKS -> Icons.Default.Bookmark
    MangaSidebarDest.READING -> Icons.AutoMirrored.Filled.MenuBook
    MangaSidebarDest.COMPLETED -> Icons.Default.CheckCircle
    MangaSidebarDest.ON_HOLD -> Icons.Default.PauseCircle
    MangaSidebarDest.PLAN_TO_READ -> Icons.Default.Schedule
    MangaSidebarDest.DROPPED -> Icons.Default.Cancel
    MangaSidebarDest.HISTORY -> Icons.Default.History
    MangaSidebarDest.DOWNLOADS -> Icons.Default.Download
    MangaSidebarDest.NEW_CHAPTERS -> Icons.Default.NotificationsActive
    MangaSidebarDest.UPDATE_HISTORY -> Icons.Default.Timeline
    MangaSidebarDest.CAT_MANGA,
    MangaSidebarDest.CAT_MANHWA,
    MangaSidebarDest.CAT_MANHUA,
    MangaSidebarDest.CAT_WEBTOON,
    MangaSidebarDest.CAT_COMICS -> Icons.Default.Category
    MangaSidebarDest.LANGUAGES -> Icons.Default.Translate
    MangaSidebarDest.READER_SETTINGS -> Icons.Default.Tune
}

@Composable
fun MangaSidebarContent(
    selected: MangaSidebarDest,
    unreadCount: Int,
    onSelect: (MangaSidebarDest) -> Unit,
    modifier: Modifier = Modifier,
) {
    val groups = listOf("DISCOVER", "MY LIBRARY", "UPDATES", "CATEGORIES", "PREFERENCES")
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .width(270.dp)
            .fillMaxHeight()
            .background(Color(0xFF100E18))
            .verticalScroll(scrollState)
            .padding(vertical = 14.dp, horizontal = 12.dp)
    ) {
        Text(
            text = "PROPHECY MANGA",
            color = Color(0xFFA855F7),
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        )
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 6.dp))

        groups.forEach { groupName ->
            Text(
                text = groupName,
                color = Color(0xFF9CA3AF),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.padding(start = 10.dp, top = 12.dp, bottom = 4.dp)
            )
            MangaSidebarDest.entries.filter { it.group == groupName }.forEach { dest ->
                val active = selected == dest
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) Color(0xFF6440A4).copy(alpha = 0.28f) else Color.Transparent)
                        .clickable { onSelect(dest) }
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                ) {
                    Icon(
                        imageVector = iconForDest(dest),
                        contentDescription = dest.label,
                        tint = if (active) Color(0xFFD8B4FE) else Color(0xFFB3B3C3),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = dest.label,
                        color = if (active) Color.White else Color(0xFFD1D5DB),
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    if (dest == MangaSidebarDest.NEW_CHAPTERS && unreadCount > 0) {
                        Surface(
                            color = Color(0xFFE21B24),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = unreadCount.toString(),
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
