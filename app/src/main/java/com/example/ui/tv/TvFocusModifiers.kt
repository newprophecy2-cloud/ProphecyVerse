package com.example.ui.tv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.device.LocalIsTvDevice
import com.example.ui.theme.MovieBoxBrandBright

/**
 * Isolated TV focus & D-pad modifier.
 * On Mobile (!LocalIsTvDevice.current), this delegates directly to standard `.clickable`
 * so existing Mobile UI appearance and touch behavior remain 100% unchanged.
 * On Android TV, it adds focusability, a high-contrast focus border, and subtle scale feedback.
 */
fun Modifier.tvFocusableClickable(
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(10.dp),
    focusedBorderColor: Color = MovieBoxBrandBright,
    focusedBorderWidth: Dp = 2.5.dp,
    focusedScale: Float = 1.03f,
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
                if (isFocused) {
                    Modifier.border(focusedBorderWidth, focusedBorderColor, shape)
                } else {
                    Modifier
                }
            )
            .onFocusChanged { isFocused = it.isFocused }
            .focusable(enabled = enabled)
            .clickable(enabled = enabled, onClick = onClick)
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
