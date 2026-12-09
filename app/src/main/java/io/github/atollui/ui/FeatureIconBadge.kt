package io.github.atollui.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.atollui.island.ui.IslandIconType
import io.github.atollui.island.ui.IslandIconView

/**
 * Unified v2.1 squircle icon badge for settings and module rows.
 * Renders pure white single-layer vector glyphs (`glyphOnly = true`) over a subtle vertical
 * gradient squircle, eliminating double-container circle-in-square artifacts.
 */
@Composable
fun FeatureIconBadge(
    iconType: IslandIconType,
    containerColor: Color = Color(0xFF1F2430),
    tintColor: Int = android.graphics.Color.WHITE,
    progress: Int = 76,
    size: Dp = 30.dp,
    modifier: Modifier = Modifier,
) {
    val topColor = lerp(containerColor, Color.White, 0.16f)
    val bottomColor = lerp(containerColor, Color.Black, 0.12f)
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier
            .padding(end = 12.dp)
            .size(size)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .border(0.6.dp, Color.White.copy(alpha = 0.22f), shape),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = Modifier.size(size * 0.64f),
            factory = { ctx -> IslandIconView(ctx) },
            update = { view ->
                view.setIcon(
                    bmp = null,
                    type = iconType,
                    tintColor = tintColor,
                    circle = true,
                    progress = progress,
                    glyphOnly = true,
                )
            },
        )
    }
}
