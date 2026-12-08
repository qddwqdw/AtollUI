package io.github.atollui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import io.github.atollui.config.IslandConfig
import io.github.atollui.config.IslandIPC
import io.github.atollui.ui.AppFilterBottomSheet
import io.github.atollui.ui.AppearanceTab
import io.github.atollui.ui.ConfigRepository
import io.github.atollui.ui.ModulesTab
import io.github.atollui.ui.OverviewTab
import io.github.atollui.ui.SettingsTab
import io.github.atollui.ui.SystemUiStatus
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.Layers
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides this@MainActivity,
            ) {
                AtollUiApp()
            }
        }
    }
}

@Composable
private fun AtollUiApp() {
    val context = LocalContext.current
    val repository = remember(context) { ConfigRepository(context) }

    var config by remember { mutableStateOf(repository.loadConfig()) }
    var status by remember { mutableStateOf(SystemUiStatus()) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val showAppFilter = remember { mutableStateOf(false) }

    val colorMode = when (config.themeMode) {
        1 -> ColorSchemeMode.Light
        2 -> ColorSchemeMode.Dark
        3 -> ColorSchemeMode.MonetSystem
        else -> ColorSchemeMode.System
    }
    val themeController = remember(colorMode) { ThemeController(colorMode) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == IslandIPC.ACTION_PONG) {
                    status = SystemUiStatus(
                        active = true,
                        sysuiPid = intent.getIntExtra(IslandIPC.EXTRA_PID, -1),
                        version = intent.getStringExtra(IslandIPC.EXTRA_VERSION) ?: "",
                        activeModules = intent.getStringExtra(IslandIPC.EXTRA_ACTIVE_MODULES) ?: "",
                        lastCheckedMs = System.currentTimeMillis(),
                    )
                }
            }
        }
        val filter = IntentFilter(IslandIPC.ACTION_PONG)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Throwable) {
            }
        }
    }

    LaunchedEffect(Unit) {
        repository.pingSystemUI()
    }

    val updateConfig: (IslandConfig) -> Unit = { newCfg ->
        val saved = repository.saveAndPush(newCfg)
        config = saved
        repository.pingSystemUI()
    }

    val tabTitles = listOf("AtollUI", "功能模块", "外观与位置", "设置与激活")

    MiuixTheme(controller = themeController) {
        val scrollBehavior = MiuixScrollBehavior()
        Scaffold(
            topBar = {
                TopAppBar(
                    title = tabTitles[selectedTab],
                    scrollBehavior = scrollBehavior,
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = MiuixIcons.GridView,
                        label = "概览",
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = MiuixIcons.Layers,
                        label = "模块",
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = MiuixIcons.Tune,
                        label = "外观",
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = MiuixIcons.Settings,
                        label = "设置",
                    )
                }
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize()) {
                when (selectedTab) {
                    0 -> OverviewTab(
                        config = config,
                        status = status,
                        scrollBehavior = scrollBehavior,
                        innerPadding = innerPadding,
                        onUpdateConfig = updateConfig,
                        onPing = { repository.pingSystemUI() },
                        onPreview = { type -> repository.sendPreview(type) },
                    )
                    1 -> ModulesTab(
                        config = config,
                        scrollBehavior = scrollBehavior,
                        innerPadding = innerPadding,
                        onUpdateConfig = updateConfig,
                        onOpenAppFilter = { showAppFilter.value = true },
                    )
                    2 -> AppearanceTab(
                        config = config,
                        scrollBehavior = scrollBehavior,
                        innerPadding = innerPadding,
                        onUpdateConfig = updateConfig,
                        onGeometryPreview = { repository.sendPreview("geometry") },
                    )
                    else -> SettingsTab(
                        config = config,
                        scrollBehavior = scrollBehavior,
                        innerPadding = innerPadding,
                        onUpdateConfig = updateConfig,
                        onForceSync = {
                            repository.pushConfigBroadcast(config)
                            repository.pingSystemUI()
                        },
                        onResetDefaults = {
                            updateConfig(IslandConfig())
                        },
                    )
                }

                AppFilterBottomSheet(
                    show = showAppFilter,
                    config = config,
                    repository = repository,
                    onUpdateConfig = updateConfig,
                )
            }
        }
    }
}
