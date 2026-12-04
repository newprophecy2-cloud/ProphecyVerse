package com.example.ui.screens.membership

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.membership.MembershipTier
import com.example.ui.theme.AccentGold
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.GoldenAccentBright
import com.example.ui.theme.GoldenDarkBg
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.ActionBannerState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MembershipTopBar(
    title: String,
    isRefreshing: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SpaceDark)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = TextPrimary
            )
        }
        Text(
            text = title,
            color = TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRefresh, enabled = !isRefreshing) {
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh",
                    tint = TextSecondary
                )
            }
        }
    }
}

@Composable
fun TierBadgePill(tier: MembershipTier) {
    val (bg, fg) = when (tier) {
        MembershipTier.NP_VIP -> GoldenDarkBg to GoldenAccentBright
        MembershipTier.PREMIUM -> AccentGold.copy(alpha = 0.16f) to AccentGold
        MembershipTier.NORMAL -> SurfaceVariantDark to TextSecondary
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.45f))
    ) {
        Text(
            text = tier.displayLabel,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun MembershipCard(
    modifier: Modifier = Modifier,
    borderColor: Color = com.example.ui.theme.LocalAppThemePalette.current.border,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SurfaceDark,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), content = content)
    }
}

@Composable
fun ActionBanner(
    state: ActionBannerState,
    isOffline: Boolean,
    backendMessage: String?,
    onDismiss: () -> Unit = {}
) {
    if (isOffline) {
        NoticeBanner(
            icon = Icons.Default.CloudOff,
            color = ErrorRed,
            text = "Offline mode: cached view only. Online verification is required for membership, rewards, and downloads."
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
    if (!backendMessage.isNullOrBlank()) {
        NoticeBanner(
            icon = Icons.Default.Info,
            color = AccentGold,
            text = backendMessage
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
    when (state) {
        ActionBannerState.Idle -> Unit
        ActionBannerState.Loading -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceVariantDark, RoundedCornerShape(8.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 2.dp
                )
                Text("Verifying with server...", color = TextPrimary, fontSize = 12.sp)
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
        is ActionBannerState.Success -> {
            NoticeBanner(
                icon = Icons.Default.CheckCircle,
                color = com.example.ui.theme.LocalAppThemePalette.current.brandBright,
                text = state.message
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        is ActionBannerState.Error -> {
            NoticeBanner(
                icon = Icons.Default.ErrorOutline,
                color = ErrorRed,
                text = state.message
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        is ActionBannerState.BackendUnavailable -> {
            NoticeBanner(
                icon = Icons.Default.Info,
                color = AccentGold,
                text = state.message
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        is ActionBannerState.PermissionRequired -> {
            NoticeBanner(
                icon = Icons.Default.Lock,
                color = AccentGold,
                text = state.message
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun NoticeBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    text: String
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Text(text = text, color = TextPrimary, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
fun MembershipKeyValueRow(label: String, value: String, valueColor: Color = TextPrimary) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = TextSecondary, fontSize = 12.sp)
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

fun formatTimestamp(ms: Long?): String {
    if (ms == null || ms <= 0L) return "—"
    return SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ms))
}

fun formatShortDate(ms: Long?): String {
    if (ms == null || ms <= 0L) return "—"
    return SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(ms))
}

@Composable
fun LoadingStateBox(message: String = "Loading...") {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = com.example.ui.theme.LocalAppThemePalette.current.brand, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
            Spacer(modifier = Modifier.height(8.dp))
            Text(message, color = TextMuted, fontSize = 12.sp)
        }
    }
}
