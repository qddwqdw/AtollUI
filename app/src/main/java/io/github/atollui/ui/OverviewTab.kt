package io.github.atollui.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.atollui.config.IslandConfig
import io.github.atollui.island.ui.IslandIconType
import top.yukonga.miuix.kmp.basic.Button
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

        // 2. Master Switch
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
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.GEOMETRY_ALIGN,
                            containerColor = Color(0xFF2563EB),
                        )
                    },
                )
            }
        }

        // 3. Top Status-Bar Live Previews (triggers real SystemUI island at top of screen, never in-app)
        item {
            SmallTitle(text = "顶部灵动岛实时预览")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                insideMargin = PaddingValues(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "点击下方按钮将直接在屏幕顶部弹出真实灵动岛，支持点击展开与手势交互测试",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    val previewItems = listOf(
                        Triple("notification", "消息通知", IslandIconType.NOTIFICATION_DEFAULT),
                        Triple("media", "音乐媒体", IslandIconType.MUSIC_FALLBACK),
                        Triple("charging", "充电状态", IslandIconType.CHARGING_BOLT_CIRCLE),
                        Triple("bluetooth", "蓝牙耳机", IslandIconType.HEADPHONES),
                        Triple("timer", "倒计时", IslandIconType.TIMER_COUNTDOWN),
                        Triple("call", "语音通话", IslandIconType.CALL_ANSWER_CIRCLE),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        previewItems.forEach { (key, label, iconType) ->
                            Button(
                                onClick = { onPreview(key) },
                                enabled = config.enabled,
                                minHeight = 38.dp,
                                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    FeatureIconBadge(
                                        iconType = iconType,
                                        containerColor = Color(0xFF1F2430),
                                        size = 22.dp,
                                    )
                                    Text(
                                        text = label,
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
