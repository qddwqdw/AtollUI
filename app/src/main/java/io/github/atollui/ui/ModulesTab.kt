package io.github.atollui.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import io.github.atollui.config.IslandConfig
import io.github.atollui.island.ui.IslandIconType
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import kotlin.math.roundToInt

@Composable
fun ModulesTab(
    config: IslandConfig,
    scrollBehavior: ScrollBehavior,
    innerPadding: PaddingValues,
    onUpdateConfig: (IslandConfig) -> Unit,
    onOpenAppFilter: () -> Unit,
    onOpenAutoExpandApps: () -> Unit,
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
        // 1. Notification Module
        item {
            SmallTitle(text = "消息通知模块")
            Card(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                SuperSwitch(
                    checked = config.moduleNotification,
                    onCheckedChange = { onUpdateConfig(config.copy(moduleNotification = it)) },
                    title = "通知灵动弹窗",
                    summary = "从 SystemUI 内部直接接收消息，无需通知读取权与无障碍",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.NOTIFICATION_DEFAULT,
                            containerColor = Color(0xFF0284C7),
                        )
                    },
                )
                StepperSliderRow(
                    label = "胶囊停留时长",
                    value = (config.notifTimeoutMs / 1000f).roundToInt(),
                    range = 2..10,
                    unit = "秒",
                    enabled = config.moduleNotification,
                    liveUpdate = false,
                    leadingIcon = {
                        FeatureIconBadge(
                            iconType = IslandIconType.TIMER_COUNTDOWN,
                            containerColor = Color(0xFF9A3412),
                        )
                    },
                    onValueCommit = { sec ->
                        onUpdateConfig(config.copy(notifTimeoutMs = sec * 1000L))
                    },
                )
                SuperSwitch(
                    checked = config.hideContentOnLockscreen,
                    onCheckedChange = { onUpdateConfig(config.copy(hideContentOnLockscreen = it)) },
                    title = "锁屏隐藏消息正文",
                    summary = "锁定状态下仅显示应用名称，解锁后再查看内容",
                    enabled = config.moduleNotification,
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.REPLY_BUBBLE,
                            containerColor = Color(0xFF334155),
                        )
                    },
                )
                val filterModes = listOf("全部应用允许", "黑名单（屏蔽所选）", "白名单（仅允许所选）")
                val modeIdx = when (config.filterMode) {
                    "all" -> 0
                    "whitelist" -> 2
                    else -> 1
                }
                SuperDropdown(
                    items = filterModes,
                    selectedIndex = modeIdx,
                    title = "应用过滤模式",
                    summary = "控制哪些应用的消息可以弹出灵动岛",
                    enabled = config.moduleNotification,
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.GEOMETRY_ALIGN,
                            containerColor = Color(0xFF1D4ED8),
                        )
                    },
                    onSelectedIndexChange = { idx ->
                        val m = when (idx) {
                            0 -> "all"
                            2 -> "whitelist"
                            else -> "blacklist"
                        }
                        onUpdateConfig(config.copy(filterMode = m))
                    },
                )
                SuperArrow(
                    title = "选择过滤应用列表",
                    summary = "当前已勾选 ${config.filteredPackages.size} 个应用",
                    enabled = config.moduleNotification && config.filterMode != "all",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.EXPAND_CHEVRON,
                            containerColor = Color(0xFF475569),
                        )
                    },
                    onClick = onOpenAppFilter,
                )
                SuperArrow(
                    title = "消息自动展开应用列表",
                    summary = "当前已勾选 ${config.autoExpandPackages.size} 个应用（来消息时自动从胶囊展开）",
                    enabled = config.moduleNotification,
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.REPLY_BUBBLE,
                            containerColor = Color(0xFF0EA5E9),
                        )
                    },
                    onClick = onOpenAutoExpandApps,
                )
            }
        }

        // 2. Media Module
        item {
            SmallTitle(text = "音乐媒体模块")
            Card(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                SuperSwitch(
                    checked = config.moduleMedia,
                    onCheckedChange = { onUpdateConfig(config.copy(moduleMedia = it)) },
                    title = "媒体播放胶囊",
                    summary = "展示专辑封面、动态频谱，胶囊左右滑切歌、点击展开控播",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.MUSIC_FALLBACK,
                            containerColor = Color(0xFF0284C7),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.mediaDynamicColor,
                    onCheckedChange = { onUpdateConfig(config.copy(mediaDynamicColor = it)) },
                    title = "专辑封面动态取色",
                    summary = "根据播放封面主色自动点亮波形与高光描边",
                    enabled = config.moduleMedia,
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.WAVEFORM_STATIC,
                            containerColor = Color(0xFF7C3AED),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.mediaShowProgress,
                    onCheckedChange = { onUpdateConfig(config.copy(mediaShowProgress = it)) },
                    title = "展开时显示播放进度条",
                    summary = "仅在展开且亮屏时刷新进度，收起后零定时唤醒",
                    enabled = config.moduleMedia,
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.MEDIA_PLAY,
                            containerColor = Color(0xFF2563EB),
                        )
                    },
                )
            }
        }

        // 3. System State Module
        item {
            SmallTitle(text = "系统状态模块")
            Card(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                SuperSwitch(
                    checked = config.moduleSystemState,
                    onCheckedChange = { onUpdateConfig(config.copy(moduleSystemState = it)) },
                    title = "系统状态事件胶囊",
                    summary = "纯事件驱动广播监听，关闭子项即彻底取消监听",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.BATTERY_CIRCLE,
                            containerColor = Color(0xFF15803D),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.sysCharging,
                    onCheckedChange = { onUpdateConfig(config.copy(sysCharging = it)) },
                    title = "充电接入与充满提醒",
                    summary = "插入/拔出充电器或充满时弹出电量百分比胶囊",
                    enabled = config.moduleSystemState,
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.CHARGING_BOLT_CIRCLE,
                            containerColor = Color(0xFF16A34A),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.sysBluetooth,
                    onCheckedChange = { onUpdateConfig(config.copy(sysBluetooth = it)) },
                    title = "蓝牙耳机连接与电量",
                    summary = "蓝牙音频连接时展示设备名与耳机电量",
                    enabled = config.moduleSystemState,
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.HEADPHONES,
                            containerColor = Color(0xFF0284C7),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.sysRinger,
                    onCheckedChange = { onUpdateConfig(config.copy(sysRinger = it)) },
                    title = "静音 / 振动 / 勿扰切换提示",
                    summary = "系统声音模式或勿扰开关变化时短暂弹出状态胶囊",
                    enabled = config.moduleSystemState,
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.RINGER_SILENT,
                            containerColor = Color(0xFFDC2626),
                        )
                    },
                )
            }
        }

        // 4. Live Activity Module
        item {
            SmallTitle(text = "实时活动模块")
            Card(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                SuperSwitch(
                    checked = config.moduleLiveActivity,
                    onCheckedChange = { onUpdateConfig(config.copy(moduleLiveActivity = it)) },
                    title = "实时活动长驻胶囊",
                    summary = "关闭不需要的子项可进一步节省电量与唤醒",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.STOPWATCH,
                            containerColor = Color(0xFFEA580C),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.liveCall,
                    onCheckedChange = { onUpdateConfig(config.copy(liveCall = it)) },
                    title = "通话状态与快捷操作",
                    summary = "来电与通话过程中常驻计时并支持快速操作",
                    enabled = config.moduleLiveActivity,
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.CALL_ANSWER_CIRCLE,
                            containerColor = Color(0xFF15803D),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.liveTimer,
                    onCheckedChange = { onUpdateConfig(config.copy(liveTimer = it)) },
                    title = "计时器 / 倒计时",
                    summary = "时钟倒计时与秒表实时读秒（息屏自动暂停刷新）",
                    enabled = config.moduleLiveActivity,
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.TIMER_COUNTDOWN,
                            containerColor = Color(0xFFB45309),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.liveRecording,
                    onCheckedChange = { onUpdateConfig(config.copy(liveRecording = it)) },
                    title = "麦克风录音指示",
                    summary = "应用调用录音时展示红色 REC 指示",
                    enabled = config.moduleLiveActivity,
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.RECORDING_CIRCLE,
                            containerColor = Color(0xFFDC2626),
                        )
                    },
                )
                SuperSwitch(
                    checked = config.liveDownload,
                    onCheckedChange = { onUpdateConfig(config.copy(liveDownload = it)) },
                    title = "下载实时进度",
                    summary = "追踪系统与浏览器下载百分比进度",
                    enabled = config.moduleLiveActivity,
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.DOWNLOAD_PROGRESS,
                            containerColor = Color(0xFF0369A1),
                        )
                    },
                )
            }
        }
    }
}
