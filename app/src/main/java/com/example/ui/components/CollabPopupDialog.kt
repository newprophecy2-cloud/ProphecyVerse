package com.example.ui.components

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.collab.CollabPopupButton
import com.example.data.collab.CollabPopupConfig
import com.example.data.collab.PartnersCollabRepository
import com.example.ui.theme.LocalAppThemePalette
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceHighlight
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private fun parseColorSafe(hex: String, fallback: Color): Color {
    return runCatching { Color(android.graphics.Color.parseColor(hex.trim())) }.getOrDefault(fallback)
}

@Composable
fun CollabPopupDialog(
    popup: CollabPopupConfig,
    onDismiss: () -> Unit
) {
    if (!popup.isEnabled || !PartnersCollabRepository.isValidExternalUrl(popup.imageUrl)) return
    val context = LocalContext.current
    val palette = LocalAppThemePalette.current
    val cfg = LocalConfiguration.current
    val screenW = cfg.screenWidthDp
    val screenH = cfg.screenHeightDp
    val isTabletOrDesktop = screenW >= 600
    val scrollState = rememberScrollState()

    val alignment = when (popup.position) {
        "top" -> Alignment.TopCenter
        "bottom" -> Alignment.BottomCenter
        else -> Alignment.Center
    }

    val targetWidth = when (popup.sizePreset) {
        "small" -> 300
        "medium" -> 340
        "custom" -> popup.customWidth
        else -> if (isTabletOrDesktop) popup.desktopWidth else popup.mobileWidth
    }.coerceAtMost(popup.maxWidth.coerceAtLeast(280))

    val safeMaxWidth = if (popup.responsiveScaling) {
        targetWidth.coerceAtMost((screenW * 0.94f).toInt().coerceAtLeast(280))
    } else {
        targetWidth
    }

    val targetHeight = when (popup.sizePreset) {
        "small" -> 380
        "medium" -> 480
        "custom" -> popup.customHeight
        else -> if (isTabletOrDesktop) popup.desktopHeight else popup.mobileHeight
    }.coerceAtMost(popup.maxHeight.coerceAtLeast(320))

    val safeMaxHeight = if (popup.responsiveScaling) {
        targetHeight.coerceAtMost((screenH * 0.86f).toInt().coerceAtLeast(320))
    } else {
        targetHeight
    }

    val imgHeightDp = (safeMaxHeight - 210).coerceIn(200, 420).dp
    val radius = popup.borderRadius.coerceIn(0, 36).dp
    val scale = if (popup.fitMode == "cover") ContentScale.Crop else ContentScale.Fit

    val aboveBtns = popup.buttons.filter { it.position == "above_image" }
    val overlayBtns = popup.buttons.filter { it.position == "overlay_bottom" }
    val belowBtns = popup.buttons.filter { it.position != "above_image" && it.position != "overlay_bottom" }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.68f))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 12.dp, vertical = 16.dp),
            contentAlignment = alignment
        ) {
            Surface(
                shape = RoundedCornerShape(radius),
                color = SurfaceDark,
                border = BorderStroke(1.dp, SurfaceHighlight),
                tonalElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = safeMaxWidth.dp)
                    .heightIn(max = safeMaxHeight.dp)
                    .clickable(enabled = false) {}
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    // Notice-Popup style Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(palette.brand, palette.brandBright))),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Handshake, contentDescription = null, tint = Color.Black, modifier = Modifier.size(19.dp))
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = popup.headline.ifBlank { "Featured Collaboration" },
                                    color = TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (popup.subtitle.isNotBlank()) {
                                    Text(
                                        text = popup.subtitle,
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMuted, modifier = Modifier.size(20.dp))
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        aboveBtns.forEach { btn ->
                            CollabPopupActionButton(btn = btn, onClick = {
                                PartnersCollabRepository.openExternalUrl(context, btn.url)
                            })
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(imgHeightDp)
                                .clip(RoundedCornerShape((popup.borderRadius - 6).coerceAtLeast(8).dp))
                                .background(Color(0xFF0D0F12))
                        ) {
                            AsyncImage(
                                model = popup.imageUrl,
                                contentDescription = popup.headline.ifBlank { "Collaboration Promotion" },
                                contentScale = scale,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable(enabled = PartnersCollabRepository.isValidExternalUrl(popup.imageClickUrl)) {
                                        PartnersCollabRepository.openExternalUrl(context, popup.imageClickUrl)
                                    }
                            )

                            if (overlayBtns.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    overlayBtns.forEach { btn ->
                                        CollabPopupActionButton(btn = btn, onClick = {
                                            PartnersCollabRepository.openExternalUrl(context, btn.url)
                                        })
                                    }
                                }
                            }
                        }

                        belowBtns.forEach { btn ->
                            CollabPopupActionButton(btn = btn, onClick = {
                                PartnersCollabRepository.openExternalUrl(context, btn.url)
                            })
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onDismiss,
                        border = BorderStroke(1.dp, SurfaceHighlight),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text("Close", color = TextSecondary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun CollabPopupActionButton(
    btn: CollabPopupButton,
    onClick: () -> Unit
) {
    val bg = parseColorSafe(btn.bgColor, Color(0xFFF59E0B))
    val fg = parseColorSafe(btn.textColor, Color.White)
    val vPad = when (btn.size) {
        "small" -> 7.dp
        "large" -> 14.dp
        else -> 11.dp
    }
    val fSize = when (btn.size) {
        "small" -> 12.sp
        "large" -> 15.sp
        else -> 13.sp
    }
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = vPad),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text = btn.label, color = fg, fontSize = fSize, fontWeight = FontWeight.Bold)
    }
}
