package com.example.ui.tv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.device.LocalIsTvDevice
import com.example.ui.theme.MovieBoxBrandBright
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceHighlight

/**
 * Isolated TV focus & D-pad modifier.
 * On Mobile (!LocalIsTvDevice.current), this delegates directly to standard `.clickable`
 * so existing Mobile UI appearance and touch behavior remain 100% unchanged.
 * On Android TV, it adds a single focus target via `.onFocusChanged` + `.clickable`,
 * a high-contrast focus border, optional focus tint, and subtle scale feedback.
 */
fun Modifier.tvFocusableClickable(
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(10.dp),
    focusedBorderColor: Color = MovieBoxBrandBright,
    focusedBorderWidth: Dp = 2.5.dp,
    focusedScale: Float = 1.03f,
    focusedContainerColor: Color = Color.Transparent,
    onFocused: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    val isTv = LocalIsTvDevice.current
    if (!isTv) {
        this.clickable(enabled = enabled, onClick = onClick)
    } else {
        var isFocused by remember { mutableStateOf(false) }
        val scale by animateFloatAsState(
            targetValue = if (isFocused) focusedScale else 1f,
            label = "tv_focus_scale"
        )
        this
            .scale(scale)
            .then(
                if (isFocused && focusedContainerColor != Color.Transparent) {
                    Modifier.background(focusedContainerColor, shape)
                } else {
                    Modifier
                }
            )
            .then(
                if (isFocused) {
                    Modifier.border(focusedBorderWidth, focusedBorderColor, shape)
                } else {
                    Modifier
                }
            )
            .onFocusChanged {
                val now = it.isFocused
                if (now && !isFocused) onFocused?.invoke()
                isFocused = now
            }
            .clickable(enabled = enabled, onClick = onClick)
    }
}

/**
 * Visual focus highlight wrapper for existing Material buttons, IconButtons, and Surfaces
 * that already define their own onClick / semantics. No-op on mobile.
 */
fun Modifier.tvFocusHighlight(
    shape: Shape = RoundedCornerShape(10.dp),
    focusedBorderColor: Color = MovieBoxBrandBright,
    focusedBorderWidth: Dp = 2.5.dp,
    focusedScale: Float = 1.04f
): Modifier = composed {
    val isTv = LocalIsTvDevice.current
    if (!isTv) {
        this
    } else {
        var isFocused by remember { mutableStateOf(false) }
        val scale by animateFloatAsState(
            targetValue = if (isFocused) focusedScale else 1f,
            label = "tv_btn_focus_scale"
        )
        this
            .scale(scale)
            .then(
                if (isFocused) {
                    Modifier.border(focusedBorderWidth, focusedBorderColor, shape)
                } else {
                    Modifier
                }
            )
            .onFocusChanged { isFocused = it.isFocused }
    }
}

/**
 * Adds TV overscan-safe padding only when running on Android TV. No-op on mobile.
 */
fun Modifier.tvOverscanPadding(
    horizontal: Dp = 24.dp,
    vertical: Dp = 12.dp
): Modifier = composed {
    if (LocalIsTvDevice.current) {
        this.padding(horizontal = horizontal, vertical = vertical)
    } else {
        this
    }
}

/**
 * TV-friendly right-side panel / dialog that replaces touch-oriented ModalBottomSheet on Android TV.
 * Automatically requests focus on open and dismisses cleanly on Back key.
 */
@Composable
fun TvSidePanelDialog(
    onDismiss: () -> Unit,
    maxWidth: Dp = 460.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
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
                .padding(horizontal = 28.dp, vertical = 20.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SurfaceDark,
                border = BorderStroke(1.5.dp, SurfaceHighlight),
                tonalElevation = 12.dp,
                modifier = Modifier
                    .widthIn(min = 320.dp, max = maxWidth)
                    .fillMaxHeight(0.92f)
                    .focusRequester(focusRequester)
            ) {
                Box(modifier = Modifier.fillMaxSize(), content = content)
            }
        }
    }
}

fun safeOpenExternalUrl(context: Context, rawUrl: String) {
    val clean = rawUrl.trim()
    if (clean.isBlank()) return
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
        } else {
            Toast.makeText(context, "No browser app available on this device.", Toast.LENGTH_SHORT).show()
        }
    }.onFailure {
        Toast.makeText(context, "Unable to open link on this device.", Toast.LENGTH_SHORT).show()
    }
}
