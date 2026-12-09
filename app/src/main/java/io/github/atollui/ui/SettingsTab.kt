package io.github.atollui.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import io.github.atollui.BuildConfig
import io.github.atollui.config.IslandConfig
import io.github.atollui.island.ui.IslandIconType
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun SettingsTab(
    config: IslandConfig,
    scrollBehavior: ScrollBehavior,
    innerPadding: PaddingValues,
    onUpdateConfig: (IslandConfig) -> Unit,
    onForceSync: () -> Unit,
    onResetDefaults: () -> Unit,
) {
    val showResetDialog = remember { mutableStateOf(false) }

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
            SmallTitle(text = "界面风格")
            Card(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                SuperDropdown(
                    items = listOf("跟随系统 (HyperOS 风格)", "始终浅色", "始终深色", "Monet 动态取色 (Android 12+)"),
                    selectedIndex = config.themeMode,
                    title = "设置面板配色模式",
                    summary = "仅影响本设置 App 自身界面外观",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.WAVEFORM_STATIC,
                            containerColor = Color(0xFF7C3AED),
                        )
                    },
                    onSelectedIndexChange = { idx ->
                        onUpdateConfig(config.copy(themeMode = idx))
                    },
                )
            }
        }

        item {
            SmallTitle(text = "配置与诊断")
            Card(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                SuperArrow(
                    title = "立即同步配置到 SystemUI",
                    summary = "主动向系统界面广播当前 JSON 配置并刷新检测",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.DOWNLOAD_PROGRESS,
                            containerColor = Color(0xFF0284C7),
                        )
                    },
                    onClick = onForceSync,
                )
                SuperArrow(
                    title = "恢复默认配置",
                    summary = "将所有开关、边距与动画手感还原至出厂默认值",
                    startAction = {
                        FeatureIconBadge(
                            iconType = IslandIconType.RINGER_SILENT,
                            containerColor = Color(0xFFDC2626),
                        )
                    },
                    onClick = { showResetDialog.value = true },
                )
            }
        }

        item {
            SmallTitle(text = "架构与 LSPosed 激活指南")
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                insideMargin = PaddingValues(18.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "零无障碍 · 零保活工作原理", style = MiuixTheme.textStyles.headline2)
                    Text(
                        text = "1. 请在 Magisk (Zygisk) 下安装 Zygisk-LSPosed，在 LSPosed「模块」中启用 AtollUI 并勾选「系统界面 (com.android.systemui)」，随后重启手机。\n" +
                            "2. 灵动岛全部渲染、消息监听、媒体控制与物理弹簧均运行在 SystemUI 内存内，与本设置 App 彻底解耦。\n" +
                            "3. 修改完设置后可直接上划杀掉本 App，不占任何后台服务，也无需无障碍权限或通知读取权限。\n" +
                            "4. ⚠️ 切勿将 AtollUI 加入 Magisk 排除列表（DenyList），亦勿在系统界面外强制停用系统界面。",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "版本 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · MIT 开源",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }

    SuperDialog(
        show = showResetDialog.value,
        title = "恢复默认配置",
        summary = "确认将所有模块开关、位置尺寸与应用过滤恢复为默认设置？",
        onDismissRequest = { showResetDialog.value = false },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Button(
                onClick = { showResetDialog.value = false },
                colors = ButtonDefaults.buttonColors(),
            ) {
                Text(text = "取消")
            }
            Spacer(modifier = Modifier.width(12.dp))
            Button(
                onClick = {
                    showResetDialog.value = false
                    onResetDefaults()
                },
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(text = "确认恢复", color = MiuixTheme.colorScheme.onPrimary)
            }
        }
    }
}
