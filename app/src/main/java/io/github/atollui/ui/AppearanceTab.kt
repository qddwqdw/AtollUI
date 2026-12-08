package io.github.atollui.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.atollui.config.IslandConfig
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun AppearanceTab(
    config: IslandConfig,
    scrollBehavior: ScrollBehavior,
    innerPadding: PaddingValues,
    onUpdateConfig: (IslandConfig) -> Unit,
    onGeometryPreview: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            top = innerPadding.calculateTopPadding() + 8.dp,
            bottom = innerPadding.calculateBottomPadding() + 20.dp,
            start = 12.dp,
            end = 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            SmallTitle(text = "摄像头挖孔与位置对齐")
            Card(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                SuperDropdown(
                    items = listOf("左上角挖孔（ColorOS 默认）", "顶部居中挖孔", "右上角挖孔"),
                    selectedIndex = config.cutoutPreset,
                    title = "挖孔位置预设",
                    summary = "松开下方滑块会自动在状态栏弹出实时位置对齐预览",
                    onSelectedIndexChange = { idx ->
                        val defaultX = 0
                        onUpdateConfig(config.copy(cutoutPreset = idx, offsetXdp = defaultX))
                        onGeometryPreview()
                    },
                )

                GeometrySliderRow(
                    label = "水平 X 偏移",
                    initial = config.offsetXdp.toFloat(),
                    range = -150f..150f,
                    onCommit = { v ->
                        onUpdateConfig(config.copy(offsetXdp = v.roundToInt()))
                        onGeometryPreview()
                    },
                )
                GeometrySliderRow(
                    label = "垂直 Y 偏移（距顶部）",
                    initial = config.offsetYdp.toFloat(),
                    range = 0f..60f,
                    onCommit = { v ->
                        onUpdateConfig(config.copy(offsetYdp = v.roundToInt()))
                        onGeometryPreview()
                    },
                )
                GeometrySliderRow(
                    label = "挖孔避让宽度",
                    initial = config.cutoutAvoidDp.toFloat(),
                    range = 0f..60f,
                    onCommit = { v ->
                        onUpdateConfig(config.copy(cutoutAvoidDp = v.roundToInt()))
                        onGeometryPreview()
                    },
                )
                GeometrySliderRow(
                    label = "收起胶囊宽度",
                    initial = config.pillWidthDp.toFloat(),
                    range = 100f..240f,
                    onCommit = { v ->
                        onUpdateConfig(config.copy(pillWidthDp = v.roundToInt()))
                        onGeometryPreview()
                    },
                )
                GeometrySliderRow(
                    label = "收起胶囊高度",
                    initial = config.pillHeightDp.toFloat(),
                    range = 26f..48f,
                    onCommit = { v ->
                        onUpdateConfig(config.copy(pillHeightDp = v.roundToInt()))
                        onGeometryPreview()
                    },
                )
                GeometrySliderRow(
                    label = "展开卡片圆角",
                    initial = config.expandedRadiusDp.toFloat(),
                    range = 18f..46f,
                    onCommit = { v ->
                        onUpdateConfig(config.copy(expandedRadiusDp = v.roundToInt()))
                        onGeometryPreview()
                    },
                )
            }
        }

        item {
            SmallTitle(text = "Apple 流体动效与质感")
            Card(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                SuperDropdown(
                    items = listOf(
                        "克制精准 (ζ=1.0 · 无回弹)",
                        "苹果流体 (ζ=0.82 · 推荐)",
                        "灵动弹性 (ζ=0.68 · 较活泼)",
                    ),
                    selectedIndex = config.springPreset,
                    title = "物理弹簧手感",
                    summary = "基于 Choreographer 实时速度交接的可中断阻尼弹簧",
                    onSelectedIndexChange = { idx ->
                        onUpdateConfig(config.copy(springPreset = idx))
                        onGeometryPreview()
                    },
                )
                SuperDropdown(
                    items = listOf(
                        "纯黑曜石 (极简融合挖孔)",
                        "微透高光玻璃边 (苹果流体质感)",
                    ),
                    selectedIndex = config.capsuleStyle,
                    title = "胶囊表面质感",
                    summary = "纯硬件绘制描边高光，无 Android 11 实时模糊卡顿风险",
                    onSelectedIndexChange = { idx ->
                        onUpdateConfig(config.copy(capsuleStyle = idx))
                        onGeometryPreview()
                    },
                )
                SuperSwitch(
                    checked = config.hapticFeedback,
                    onCheckedChange = { onUpdateConfig(config.copy(hapticFeedback = it)) },
                    title = "按压与手势微触觉反馈",
                    summary = "点击、滑动切卡或操作按钮时触发轻量线性马达反馈",
                )
                SuperSwitch(
                    checked = config.hideInLandscape,
                    onCheckedChange = { onUpdateConfig(config.copy(hideInLandscape = it)) },
                    title = "横屏全屏自动隐藏",
                    summary = "横屏看视频或玩游戏时自动隐藏并暂停绘制",
                )
            }
        }
    }
}

/**
 * Slider row with dynamicSpot-style stepper buttons: one tap moves exactly 1 dp so the
 * user can nudge the island past the slider's touch precision.
 */
@Composable
private fun GeometrySliderRow(
    label: String,
    initial: Float,
    range: ClosedFloatingPointRange<Float>,
    onCommit: (Float) -> Unit,
) {
    var localValue by remember(initial) { mutableFloatStateOf(initial) }

    fun apply(newValue: Float) {
        val clamped = newValue.coerceIn(range.start, range.endInclusive)
        if (clamped == localValue) return
        localValue = clamped
        onCommit(clamped)
    }

    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = label, style = MiuixTheme.textStyles.body1)
            Text(
                text = "${localValue.roundToInt()} dp",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepButton(symbol = "−", enabled = localValue > range.start) { apply(localValue - 1f) }
            Slider(
                value = localValue,
                onValueChange = { localValue = it },
                onValueChangeFinished = { onCommit(localValue.roundToInt().toFloat()) },
                valueRange = range,
                modifier = Modifier.weight(1f),
            )
            StepButton(symbol = "+", enabled = localValue < range.endInclusive) { apply(localValue + 1f) }
        }
    }
}

@Composable
private fun StepButton(symbol: String, enabled: Boolean, onClick: () -> Unit) {
    val color = if (enabled) {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f)
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            color = color,
            textAlign = TextAlign.Center,
        )
    }
}
