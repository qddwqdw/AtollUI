package io.github.atollui.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.atollui.island.ui.IslandIconType
import io.github.atollui.island.ui.IslandIconView

/**
 * Dynamic-Island-styled icon badge for settings and module rows, reusing [IslandIconView]
 * so the app UI and the live status-bar island share one consistent visual language.
 */
@Composable
fun FeatureIconBadge(
    iconType: IslandIconType,
    containerColor: Color = Color(0xFF1F2430),
    tintColor: Int = android.graphics.Color.WHITE,
    progress: Int = 78,
    size: Dp = 30.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .padding(end = 12.dp)
            .size(size)
            .clip(RoundedCornerShape(9.dp))
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = Modifier.size(size * 0.68f),
            factory = { ctx -> IslandIconView(ctx) },
            update = { view ->
                view.setIcon(
                    bmp = null,
                    type = iconType,
                    tintColor = tintColor,
                    circle = true,
                    progress = progress,
                )
            },
        )
    }
}
