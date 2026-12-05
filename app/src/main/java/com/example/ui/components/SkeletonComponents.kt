package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceHighlight
import com.example.ui.theme.SurfaceVariantDark

/**
 * Reusable shimmer brush that animates only while composed in the loading branch,
 * avoiding background battery drain once real content renders.
 */
@Composable
fun rememberSkeletonBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "pv_skeleton_shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pv_skeleton_offset"
    )
    return Brush.linearGradient(
        colors = listOf(
            SurfaceDark,
            SurfaceVariantDark.copy(alpha = 0.85f),
            SurfaceHighlight.copy(alpha = 0.55f),
            SurfaceDark
        ),
        start = Offset(translateAnim - 300f, 0f),
        end = Offset(translateAnim, 260f)
    )
}

@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    brush: Brush = rememberSkeletonBrush()
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(brush)
    )
}

@Composable
fun SkeletonHomeRail(modifier: Modifier = Modifier) {
    val brush = rememberSkeletonBrush()
    LazyRow(
        modifier = modifier.testTag("skeleton_home_rail"),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        items(4) {
            Column(modifier = Modifier.width(114.dp)) {
                SkeletonBox(
                    modifier = Modifier
                        .width(114.dp)
                        .height(152.dp),
                    shape = RoundedCornerShape(8.dp),
                    brush = brush
                )
                Spacer(modifier = Modifier.height(6.dp))
                SkeletonBox(
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .height(11.dp),
                    shape = RoundedCornerShape(4.dp),
                    brush = brush
                )
            }
        }
    }
}

@Composable
fun SkeletonPosterGrid(
    columns: Int = 3,
    rows: Int = 2,
    modifier: Modifier = Modifier
) {
    val brush = rememberSkeletonBrush()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("skeleton_poster_grid"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                repeat(columns) {
                    Column(modifier = Modifier.weight(1f)) {
                        SkeletonBox(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.68f),
                            shape = RoundedCornerShape(8.dp),
                            brush = brush
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        SkeletonBox(
                            modifier = Modifier
                                .fillMaxWidth(0.8f)
                                .height(11.dp),
                            shape = RoundedCornerShape(4.dp),
                            brush = brush
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SkeletonDetailsAndEpisodes(
    episodeCount: Int = 6,
    modifier: Modifier = Modifier
) {
    val brush = rememberSkeletonBrush()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("skeleton_details_episodes"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SkeletonBox(modifier = Modifier.fillMaxWidth(0.6f).height(20.dp), brush = brush)
        SkeletonBox(modifier = Modifier.fillMaxWidth().height(48.dp), brush = brush)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SkeletonBox(modifier = Modifier.width(96.dp).height(30.dp), brush = brush)
            SkeletonBox(modifier = Modifier.width(96.dp).height(30.dp), brush = brush)
        }
        repeat(episodeCount) {
            SkeletonBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(10.dp),
                brush = brush
            )
        }
    }
}

@Composable
fun SkeletonHistoryList(
    count: Int = 4,
    modifier: Modifier = Modifier
) {
    val brush = rememberSkeletonBrush()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("skeleton_history_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(count) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonBox(modifier = Modifier.width(104.dp).height(64.dp), brush = brush)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkeletonBox(modifier = Modifier.fillMaxWidth(0.75f).height(14.dp), brush = brush)
                    SkeletonBox(modifier = Modifier.fillMaxWidth(0.45f).height(10.dp), brush = brush)
                    SkeletonBox(modifier = Modifier.fillMaxWidth().height(5.dp), brush = brush)
                }
            }
        }
    }
}

@Composable
fun SkeletonProfileAndWallet(modifier: Modifier = Modifier) {
    val brush = rememberSkeletonBrush()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(14.dp)
            .testTag("skeleton_profile_wallet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SkeletonBox(modifier = Modifier.size(56.dp), shape = CircleShape, brush = brush)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SkeletonBox(modifier = Modifier.width(140.dp).height(16.dp), brush = brush)
                SkeletonBox(modifier = Modifier.width(100.dp).height(12.dp), brush = brush)
            }
        }
        SkeletonBox(modifier = Modifier.fillMaxWidth().height(88.dp), shape = RoundedCornerShape(12.dp), brush = brush)
    }
}

@Composable
fun SkeletonWatchPackages(
    count: Int = 3,
    modifier: Modifier = Modifier
) {
    val brush = rememberSkeletonBrush()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .testTag("skeleton_watch_packages"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(count) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceVariantDark.copy(alpha = 0.4f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SkeletonBox(modifier = Modifier.width(140.dp).height(14.dp), brush = brush)
                    SkeletonBox(modifier = Modifier.width(64.dp).height(26.dp), shape = RoundedCornerShape(8.dp), brush = brush)
                }
                SkeletonBox(modifier = Modifier.fillMaxWidth().height(6.dp), shape = RoundedCornerShape(3.dp), brush = brush)
                SkeletonBox(modifier = Modifier.width(96.dp).height(10.dp), brush = brush)
            }
        }
    }
}
