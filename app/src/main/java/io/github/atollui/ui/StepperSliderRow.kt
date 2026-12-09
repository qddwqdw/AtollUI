package io.github.atollui.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/**
 * Precision slider row with circular minus / plus stepper buttons on both sides.
 * Supports smooth live integer updates while dragging so the live island tracks continuously
 * without flickering, plus exact 1-step fine nudging via the side buttons.
 */
@Composable
fun StepperSliderRow(
    label: String,
    value: Int,
    range: IntRange,
    unit: String,
    step: Int = 1,
    enabled: Boolean = true,
    liveUpdate: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    onValueCommit: (Int) -> Unit,
) {
    var sliderPos by remember(value) { mutableFloatStateOf(value.toFloat()) }
    var lastEmitted by remember(value) { mutableFloatStateOf(value.toFloat()) }

    fun applyStep(target: Int) {
        val clamped = target.coerceIn(range.first, range.last)
        if (clamped == sliderPos.roundToInt()) return
        sliderPos = clamped.toFloat()
        lastEmitted = clamped.toFloat()
        onValueCommit(clamped)
    }

    val currentInt = sliderPos.roundToInt().coerceIn(range.first, range.last)

    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                if (leadingIcon != null) {
                    leadingIcon()
                }
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.body1,
                    color = if (enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.disabledOnSurface,
                )
            }
            Text(
                text = "$currentInt $unit",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepperCircleButton(
                symbol = "−",
                enabled = enabled && currentInt > range.first,
                onClick = { applyStep(currentInt - step) },
            )
            Spacer(modifier = Modifier.width(8.dp))
            Slider(
                value = sliderPos,
                onValueChange = { raw ->
                    sliderPos = raw
                    val snapped = raw.roundToInt().coerceIn(range.first, range.last)
                    if (liveUpdate && snapped != lastEmitted.roundToInt()) {
                        lastEmitted = snapped.toFloat()
                        onValueCommit(snapped)
                    }
                },
                onValueChangeFinished = {
                    val snapped = sliderPos.roundToInt().coerceIn(range.first, range.last)
                    sliderPos = snapped.toFloat()
                    if (snapped != lastEmitted.roundToInt()) {
                        lastEmitted = snapped.toFloat()
                        onValueCommit(snapped)
                    }
                },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            StepperCircleButton(
                symbol = "+",
                enabled = enabled && currentInt < range.last,
                onClick = { applyStep(currentInt + step) },
            )
        }
    }
}

@Composable
private fun StepperCircleButton(
    symbol: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val bgColor = if (enabled) {
        MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
    } else {
        MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    }
    val fgColor = if (enabled) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f)
    }
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            textAlign = TextAlign.Center,
        )
    }
}
