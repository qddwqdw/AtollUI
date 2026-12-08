package io.github.atollui.xposed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import io.github.atollui.config.IslandConfig
import io.github.atollui.config.IslandIPC
import io.github.atollui.island.model.IslandAction
import io.github.atollui.island.model.IslandItem
import io.github.atollui.island.model.IslandStateManager
import io.github.atollui.island.model.ModuleType
import io.github.atollui.island.modules.DisplayBehaviorController
import io.github.atollui.island.modules.LiveActivityModule
import io.github.atollui.island.modules.MediaModule
import io.github.atollui.island.modules.NotificationModule
import io.github.atollui.island.modules.SystemStateModule
import io.github.atollui.island.ui.IslandOverlayController
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object IslandEngine {
    private const val TAG = "[AtollUI]"
    private const val LOCAL_CONFIG_FILE = "atoll_ui_config.json"

    private val initialized = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    @Volatile
    private var currentConfig: IslandConfig = IslandConfig()

    private lateinit var stateManager: IslandStateManager
    private lateinit var overlayController: IslandOverlayController
    private lateinit var displayController: DisplayBehaviorController
    private lateinit var liveActivityModule: LiveActivityModule
    private lateinit var mediaModule: MediaModule
    private lateinit var notificationModule: NotificationModule
    private lateinit var systemStateModule: SystemStateModule

    fun init(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val ctx = context.applicationContext ?: context
        appContext = ctx

        try {
            currentConfig = loadInitialConfig(ctx)
            stateManager = IslandStateManager { primary, _, count ->
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    overlayController.onActiveStateChanged(primary, count)
                } else {
                    mainHandler.post {
                        overlayController.onActiveStateChanged(primary, count)
                    }
                }
            }
            displayController = DisplayBehaviorController { screenOn, landscapeHidden, locked ->
                mainHandler.post {
                    overlayController.updateDisplayState(screenOn, landscapeHidden, locked)
                }
            }
            overlayController = IslandOverlayController(
                context = ctx,
                stateManager = stateManager,
                isScreenLockedProvider = { displayController.isLockscreenCurrentlyLocked() },
            )
            liveActivityModule = LiveActivityModule(stateManager)
            mediaModule = MediaModule(stateManager)
            notificationModule = NotificationModule(stateManager, liveActivityModule, mediaModule)
            systemStateModule = SystemStateModule(stateManager)

            overlayController.updateConfig(currentConfig)
            displayController.start(ctx, currentConfig)
            liveActivityModule.start(ctx, currentConfig)
            mediaModule.start(ctx, currentConfig)
            notificationModule.start(ctx, currentConfig)
            systemStateModule.start(ctx, currentConfig)

            registerIpcReceiver(ctx)
            XposedBridge.log("$TAG Initialized cleanly in SystemUI (pid=${Process.myPid()})")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG Init error: ${t.stackTraceToString()}")
        }
    }

    fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (!initialized.get() || sbn == null) return
        mainHandler.post {
            try {
                notificationModule.onNotificationPosted(sbn)
            } catch (t: Throwable) {
                XposedBridge.log("$TAG onNotificationPosted error: ${t.message}")
            }
        }
    }

    fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (!initialized.get() || sbn == null) return
        mainHandler.post {
            try {
                notificationModule.onNotificationRemoved(sbn)
            } catch (t: Throwable) {
                XposedBridge.log("$TAG onNotificationRemoved error: ${t.message}")
            }
        }
    }

    private fun loadInitialConfig(ctx: Context): IslandConfig {
        try {
            val prefs = XSharedPreferences(IslandIPC.PACKAGE_NAME, IslandIPC.PREFS_NAME)
            prefs.makeWorldReadable()
            prefs.reload()
            val raw = prefs.getString(IslandIPC.KEY_CONFIG_JSON, null)
            if (!raw.isNullOrBlank()) {
                persistLocalConfig(ctx, raw)
                return IslandConfig.fromJson(raw)
            }
        } catch (_: Throwable) {
        }
        return try {
            val f = File(ctx.filesDir, LOCAL_CONFIG_FILE)
            if (f.exists()) {
                IslandConfig.fromJson(f.readText())
            } else {
                IslandConfig()
            }
        } catch (_: Throwable) {
            IslandConfig()
        }
    }

    private fun persistLocalConfig(ctx: Context, json: String) {
        try {
            File(ctx.filesDir, LOCAL_CONFIG_FILE).writeText(json)
        } catch (_: Throwable) {
        }
    }

    private fun applyConfig(newCfg: IslandConfig) {
        currentConfig = newCfg.clamped()
        overlayController.updateConfig(currentConfig)
        displayController.onConfigChanged(currentConfig)
        liveActivityModule.onConfigChanged(currentConfig)
        mediaModule.onConfigChanged(currentConfig)
        notificationModule.onConfigChanged(currentConfig)
        systemStateModule.onConfigChanged(currentConfig)
    }

    private fun registerIpcReceiver(ctx: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                val act = intent?.action ?: return
                when (act) {
                    IslandIPC.ACTION_CONFIG_UPDATED -> {
                        val json = intent.getStringExtra(IslandIPC.EXTRA_CONFIG_JSON)
                        if (!json.isNullOrBlank()) {
                            persistLocalConfig(ctx, json)
                            val parsed = IslandConfig.fromJson(json)
                            mainHandler.post { applyConfig(parsed) }
                        }
                    }
                    IslandIPC.ACTION_PING -> {
                        sendPong(ctx)
                    }
                    IslandIPC.ACTION_PREVIEW -> {
                        val type = intent.getStringExtra(IslandIPC.EXTRA_PREVIEW_TYPE) ?: "notification"
                        mainHandler.post { showPreview(type) }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(IslandIPC.ACTION_CONFIG_UPDATED)
            addAction(IslandIPC.ACTION_PING)
            addAction(IslandIPC.ACTION_PREVIEW)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                ctx.registerReceiver(receiver, filter)
            }
        } catch (t: Throwable) {
            XposedBridge.log("$TAG registerIpcReceiver failed: ${t.message}")
        }
    }

    private fun sendPong(ctx: Context) {
        try {
            val pong = Intent(IslandIPC.ACTION_PONG).apply {
                setPackage(IslandIPC.PACKAGE_NAME)
                putExtra(IslandIPC.EXTRA_PID, Process.myPid())
                putExtra(IslandIPC.EXTRA_VERSION, IslandIPC.MOD_VERSION)
                putExtra(IslandIPC.EXTRA_ACTIVE_MODULES, currentConfig.activeModuleSummary())
            }
            ctx.sendBroadcast(pong)
        } catch (_: Throwable) {
        }
    }

    private fun showPreview(type: String) {
        if (!currentConfig.enabled) return
        val now = System.currentTimeMillis()
        val item = when (type) {
            "media" -> IslandItem(
                id = "preview:capsule",
                moduleType = ModuleType.MEDIA,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "Midnight City (Preview)",
                subtitle = "M83 · 流体动态预览",
                accentColor = 0xFFA78BFA.toInt(),
                progress = 42,
                isPlaying = true,
                expiresAtMs = now + 5000L,
                updatedAtMs = now,
            )
            "charging" -> IslandItem(
                id = "preview:capsule",
                moduleType = ModuleType.PREVIEW,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "超级闪充 · 88%",
                subtitle = "充电状态胶囊预览",
                badgeText = "88%",
                accentColor = 0xFF34D399.toInt(),
                progress = 88,
                expiresAtMs = now + 4500L,
                updatedAtMs = now,
            )
            "bluetooth" -> IslandItem(
                id = "preview:capsule",
                moduleType = ModuleType.PREVIEW,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "AirPods Pro",
                subtitle = "蓝牙设备已连接 · 电量 90%",
                badgeText = "90%",
                accentColor = 0xFF3B82F6.toInt(),
                progress = 90,
                expiresAtMs = now + 4500L,
                updatedAtMs = now,
            )
            "timer" -> IslandItem(
                id = "preview:capsule",
                moduleType = ModuleType.PREVIEW,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "倒计时",
                subtitle = "实时活动计时预览",
                accentColor = 0xFFFF9F0A.toInt(),
                chronometerBaseElapsedMs = SystemClock.elapsedRealtime() + 185_000L,
                isCountDown = true,
                expiresAtMs = now + 5500L,
                updatedAtMs = now,
            )
            "call" -> IslandItem(
                id = "preview:capsule",
                moduleType = ModuleType.PREVIEW,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "语音通话",
                subtitle = "点击展开查看操作按钮",
                accentColor = 0xFF30D158.toInt(),
                chronometerBaseElapsedMs = SystemClock.elapsedRealtime() - 24_000L,
                isCountDown = false,
                actions = listOf(IslandAction("静音"), IslandAction("挂断")),
                expiresAtMs = now + 5500L,
                updatedAtMs = now,
            )
            "geometry" -> IslandItem(
                id = "preview:capsule",
                moduleType = ModuleType.PREVIEW,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "位置尺寸对齐中",
                subtitle = "X=${currentConfig.offsetXdp}dp Y=${currentConfig.offsetYdp}dp",
                badgeText = "${currentConfig.pillWidthDp}x${currentConfig.pillHeightDp}",
                accentColor = 0xFF60A5FA.toInt(),
                expiresAtMs = now + 4500L,
                updatedAtMs = now,
            )
            else -> IslandItem(
                id = "preview:capsule",
                moduleType = ModuleType.PREVIEW,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "AtollUI 消息预览",
                subtitle = "无无障碍低功耗运行于 SystemUI 内核",
                badgeText = "预览",
                accentColor = 0xFF60A5FA.toInt(),
                expiresAtMs = now + 4500L,
                updatedAtMs = now,
            )
        }
        stateManager.upsert(item, now)
    }
}
