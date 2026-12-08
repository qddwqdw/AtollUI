package io.github.atollui.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.atollui.config.IslandConfig
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverviewTab(
    config: IslandConfig,
    status: SystemUiStatus,
    scrollBehavior: ScrollBehavior,
    innerPadding: PaddingValues,
    onUpdateConfig: (IslandConfig) -> Unit,
    onPing: () -> Unit,
    onPreview: (String) -> Unit,
) {
    var stageExpanded by remember { mutableStateOf(false) }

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
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Live SystemUI LSPosed Injection Status Card
        item {
            val dotColor by animateColorAsState(
                targetValue = if (status.active) Color(0xFF34D399) else Color(0xFFF59E0B),
                label = "statusDot",
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                insideMargin = PaddingValues(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (status.active) "SystemUI 内核已激活" else "等待 LSPosed 模块激活",
                                style = MiuixTheme.textStyles.headline1,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = if (status.active) {
                                    "PID ${status.sysuiPid} · v${status.version} · 已启用：${status.activeModules}"
                                } else {
                                    "请在 LSPosed 中勾选「系统界面 (com.android.systemui)」并重启手机"
                                },
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = onPing,
                        minWidth = 76.dp,
                        minHeight = 36.dp,
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(text = "检测", style = MiuixTheme.textStyles.body2, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        // 2. Interactive Apple Fluid Preview Stage
        item {
            SmallTitle(text = "灵动岛实时样式预览")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 20.dp,
                insideMargin = PaddingValues(16.dp),
                onClick = { stageExpanded = !stageExpanded },
            ) {
                val animWidth by animateDpAsState(
                    targetValue = if (stageExpanded) 296.dp else config.pillWidthDp.dp.coerceIn(112.dp, 220.dp),
                    animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
                    label = "previewW",
                )
                val animHeight by animateDpAsState(
                    targetValue = if (stageExpanded) 92.dp else config.pillHeightDp.dp,
                    animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
                    label = "previewH",
                )
                val animRadius by animateDpAsState(
                    targetValue = if (stageExpanded) config.expandedRadiusDp.dp else (config.pillHeightDp / 2f).dp,
                    animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
                    label = "previewR",
                )

                val align = when (config.cutoutPreset) {
                    0 -> Alignment.TopStart
                    2 -> Alignment.TopEnd
                    else -> Alignment.TopCenter
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(124.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF0E1424), Color(0xFF17223B)),
                            ),
                        )
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(align)
                            .width(animWidth)
                            .height(animHeight)
                            .clip(RoundedCornerShape(animRadius))
                            .background(if (config.capsuleStyle == 1) Color(0xE80A0D14) else Color.Black)
                            .border(
                                width = 1.dp,
                                color = Color(0x3DFFFFFF),
                                shape = RoundedCornerShape(animRadius),
                            )
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (!stageExpanded) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF60A5FA)),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "AtollUI",
                                    color = Color.White,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "预览",
                                    color = Color(0xFF93C5FD),
                                    style = MiuixTheme.textStyles.footnote1,
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF34D399)),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "AtollUI 零功耗运行中",
                                            color = Color.White,
                                            style = MiuixTheme.textStyles.body1,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = "Apple 弹簧手感 · 免无障碍 · 免 App 保活",
                                            color = Color(0xB8FFFFFF),
                                            style = MiuixTheme.textStyles.footnote1,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = "点击上方胶囊预览展开/收起弹簧效果",
                        color = Color(0x88FFFFFF),
                        style = MiuixTheme.textStyles.footnote2,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "在状态栏实时触发各模块预览胶囊：",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val samples = listOf(
                        "notification" to "消息通知",
                        "media" to "音乐媒体",
                        "charging" to "充电状态",
                        "bluetooth" to "蓝牙耳机",
                        "timer" to "倒计时",
                        "call" to "通话胶囊",
                    )
                    samples.forEach { (key, label) ->
                        Button(
                            onClick = { onPreview(key) },
                            colors = ButtonDefaults.buttonColors(),
                            minHeight = 34.dp,
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(text = label, style = MiuixTheme.textStyles.footnote1)
                        }
                    }
                }
            }
        }

        // 3. Master Switch & Zero-KeepAlive Guarantee
        item {
            SmallTitle(text = "总控开关")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
            ) {
                SuperSwitch(
                    checked = config.enabled,
                    onCheckedChange = { checked ->
                        onUpdateConfig(config.copy(enabled = checked))
                    },
                    title = "启用 AtollUI 灵动岛",
                    summary = "设置 App 仅用于修改配置，配置保存后可直接划掉或退出，不占后台内存",
                )
            }
        }
    }
}
