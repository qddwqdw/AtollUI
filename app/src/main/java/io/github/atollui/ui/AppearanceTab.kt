package io.github.atollui.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import io.github.atollui.config.IslandConfig
import io.github.atollui.island.ui.IslandIconType
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AppearanceTab(
    config: IslandConfig,
    scrollBehavior: ScrollBehavior,
    innerPadding: PaddingValues,
    alignPreviewExpanded: Boolean,
    onToggleAlignPreviewExpanded: (Boolean) -> Unit,
    onUpdateConfig: (IslandConfig) -> Unit,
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
        // High-contrast alignment hint: preview stays live at the top of the screen
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                insideMargin = PaddingValues(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FeatureIconBadge(
                        iconType = IslandIconType.GEOMETRY_ALIGN,
                        containerColor = Color(0xFF1D4ED8),
                        size = 34.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (alignPreviewExpanded) "顶部展开卡片已常驻预览" else "顶部灵动岛已常驻显示",
                            style = MiuixTheme.textStyles.headline2,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "调节期间顶部岛以青蓝描边高亮边界，可随时切换紧凑/展开状态实时微调；离开本页自动恢复。",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }

        item {
            SmallTitle(text = "紧凑胶囊位置与摄像头避让")
            Card(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                SuperDropdown(
                    items = listOf(
                        "左上角挖孔（左侧避让）",
                        "顶部居中挖孔（中间避让）",
                        "右上角挖孔（右侧避让）",
                    ),
                    selectedIndex = config.cutoutPreset,
                    title = "摄像头挖孔位置",
                    summary = "自动避让前置摄像头，避免图标与文字被挖孔遮挡",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.GEOMETRY_ALIGN,
                            containerColor = Color(0xFF0284C7),
                        )
                    },
                    onSelectedIndexChange = { idx ->
                        onToggleAlignPreviewExpanded(false)
                        onUpdateConfig(config.copy(cutoutPreset = idx, offsetXdp = 0))
                    },
                )
                StepperSliderRow(
                    label = "水平微调 X（相对挖孔锚点）",
                    value = config.offsetXdp,
                    range = -150..150,
                    unit = "dp",
                    onValueCommit = { v ->
                        onToggleAlignPreviewExpanded(false)
                        onUpdateConfig(config.copy(offsetXdp = v))
                    },
                )
                StepperSliderRow(
                    label = "垂直偏移 Y（距屏幕顶部）",
                    value = config.offsetYdp,
                    range = 0..60,
                    unit = "dp",
                    onValueCommit = { v ->
                        onToggleAlignPreviewExpanded(false)
                        onUpdateConfig(config.copy(offsetYdp = v))
                    },
                )
                StepperSliderRow(
                    label = "摄像头挖孔避让宽度",
                    value = config.cutoutAvoidDp,
                    range = 0..60,
                    unit = "dp",
                    onValueCommit = { v ->
                        onToggleAlignPreviewExpanded(false)
                        onUpdateConfig(config.copy(cutoutAvoidDp = v))
                    },
                )
                StepperSliderRow(
                    label = "胶囊宽度增量（基准 ${config.pillWidthDp}dp）",
                    value = config.sizeAddXdp,
                    range = -40..80,
                    unit = "dp",
                    onValueCommit = { v ->
                        onToggleAlignPreviewExpanded(false)
                        onUpdateConfig(config.copy(sizeAddXdp = v))
                    },
                )
                StepperSliderRow(
                    label = "胶囊高度增量（基准 ${config.pillHeightDp}dp）",
                    value = config.sizeAddYdp,
                    range = -10..40,
                    unit = "dp",
                    onValueCommit = { v ->
                        onToggleAlignPreviewExpanded(false)
                        onUpdateConfig(config.copy(sizeAddYdp = v))
                    },
                )
            }
        }

        item {
            SmallTitle(text = "展开后位置与尺寸")
            Card(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                SuperSwitch(
                    checked = alignPreviewExpanded,
                    onCheckedChange = onToggleAlignPreviewExpanded,
                    title = "实时预览展开状态",
                    summary = "开启后在顶部常驻展开卡片，拖动下方滑块可实时看到变化",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.EXPAND_CHEVRON,
                            containerColor = Color(0xFF0EA5E9),
                        )
                    },
                )
                StepperSliderRow(
                    label = "展开距顶部距离（上边距 Y）",
                    value = config.expandedOffsetYdp,
                    range = 0..160,
                    unit = "dp",
                    onValueCommit = { v ->
                        onToggleAlignPreviewExpanded(true)
                        onUpdateConfig(config.copy(expandedOffsetYdp = v))
                    },
                )
                StepperSliderRow(
                    label = "展开水平微调（左右偏移 X）",
                    value = config.expandedOffsetXdp,
                    range = -120..120,
                    unit = "dp",
                    onValueCommit = { v ->
                        onToggleAlignPreviewExpanded(true)
                        onUpdateConfig(config.copy(expandedOffsetXdp = v))
                    },
                )
                StepperSliderRow(
                    label = "展开卡片宽度增量",
                    value = config.expandedWidthAddDp,
                    range = -120..80,
                    unit = "dp",
                    onValueCommit = { v ->
                        onToggleAlignPreviewExpanded(true)
                        onUpdateConfig(config.copy(expandedWidthAddDp = v))
                    },
                )
                StepperSliderRow(
                    label = "展开卡片高度增量",
                    value = config.expandedHeightAddDp,
                    range = -40..120,
                    unit = "dp",
                    onValueCommit = { v ->
                        onToggleAlignPreviewExpanded(true)
                        onUpdateConfig(config.copy(expandedHeightAddDp = v))
                    },
                )
                StepperSliderRow(
                    label = "展开卡片圆角",
                    value = config.expandedRadiusDp,
                    range = 18..46,
                    unit = "dp",
                    onValueCommit = { v ->
                        onToggleAlignPreviewExpanded(true)
                        onUpdateConfig(config.copy(expandedRadiusDp = v))
                    },
                )
            }
        }

        item {
            SmallTitle(text = "流体动效与显示策略")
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
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.WAVEFORM_STATIC,
                            containerColor = Color(0xFF7C3AED),
                        )
                    },
                    onSelectedIndexChange = { idx ->
                        onUpdateConfig(config.copy(springPreset = idx))
                    },
                )
                SuperDropdown(
                    items = listOf(
                        "纯黑曜石 (极简融合挖孔)",
                        "微透高光玻璃边 (流体质感)",
                    ),
                    selectedIndex = config.capsuleStyle,
                    title = "胶囊表面质感",
                    summary = "纯硬件绘制描边高光，无 Android 11 实时模糊卡顿风险",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.EXPAND_CHEVRON,
                            containerColor = Color(0xFF334155),
                        )
                    },
                    onSelectedIndexChange = { idx ->
                        onUpdateConfig(config.copy(capsuleStyle = idx))
                    },
                )
                SuperSwitch(
                    checked = config.hapticFeedback,
                    onCheckedChange = { onUpdateConfig(config.copy(hapticFeedback = it)) },
                    title = "按压与手势微触觉反馈",
                    summary = "点击、滑动切歌或右滑关闭时触发轻量线性马达反馈",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.RINGER_VIBRATE,
                            containerColor = Color(0xFFDC2626),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.autoHideInForegroundApp,
                    onCheckedChange = { onUpdateConfig(config.copy(autoHideInForegroundApp = it)) },
                    title = "对应应用在前台时自动隐藏",
                    summary = "在音乐应用内隐藏播放胶囊，在聊天应用内收到其消息不弹窗",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.MUSIC_FALLBACK,
                            containerColor = Color(0xFF2563EB),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.hideOnNotificationShade,
                    onCheckedChange = { onUpdateConfig(config.copy(hideOnNotificationShade = it)) },
                    title = "下拉通知栏时自动隐藏已有胶囊",
                    summary = "下拉通知栏时隐藏已有胶囊，期间新触发（如静音/勿扰）照常显示，收起后恢复",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.NOTIFICATION_DEFAULT,
                            containerColor = Color(0xFF0EA5E9),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.showOnLockscreen,
                    onCheckedChange = { onUpdateConfig(config.copy(showOnLockscreen = it)) },
                    title = "锁屏时也显示灵动岛",
                    summary = "关闭时锁屏期间保持隐藏，解锁后恢复",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.NOTIFICATION_DEFAULT,
                            containerColor = Color(0xFF0284C7),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.hideInLandscape,
                    onCheckedChange = { onUpdateConfig(config.copy(hideInLandscape = it)) },
                    title = "横屏全屏自动隐藏",
                    summary = "横屏看视频或玩游戏时自动隐藏并暂停绘制",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.BATTERY_CIRCLE,
                            containerColor = Color(0xFF0F766E),
                        )
                    },
                )
            }
        }
    }
}
