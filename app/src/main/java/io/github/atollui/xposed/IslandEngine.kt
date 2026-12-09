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
import io.github.atollui.island.model.CompactStyle
import io.github.atollui.island.model.IslandAction
import io.github.atollui.island.model.IslandItem
import io.github.atollui.island.model.IslandStateManager
import io.github.atollui.island.model.ModuleType
import io.github.atollui.island.modules.DisplayBehaviorController
import io.github.atollui.island.modules.LiveActivityModule
import io.github.atollui.island.modules.MediaModule
import io.github.atollui.island.modules.NotificationModule
import io.github.atollui.island.modules.SystemStateModule
import io.github.atollui.island.ui.IslandIconType
import io.github.atollui.island.ui.IslandOverlayController
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object IslandEngine {
    private const val TAG = "[AtollUI]"
    private const val LOCAL_CONFIG_FILE = "atoll_ui_config.json"
    private const val ALIGN_PREVIEW_ID = "preview:align"

    private val initialized = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    @Volatile
    private var currentConfig: IslandConfig = IslandConfig()
    private var alignModeActive = false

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
            stateManager = IslandStateManager { primary, secondary, count ->
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    overlayController.onActiveStateChanged(primary, secondary, count)
                } else {
                    mainHandler.post {
                        overlayController.onActiveStateChanged(primary, secondary, count)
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
        if (!currentConfig.enabled && alignModeActive) {
            setAlignMode(false)
        }
    }

    private fun setAlignMode(active: Boolean) {
        alignModeActive = active && currentConfig.enabled
        overlayController.setAlignPreviewMode(alignModeActive)
        if (alignModeActive) {
            val now = System.currentTimeMillis()
            stateManager.upsert(
                IslandItem(
                    id = ALIGN_PREVIEW_ID,
                    moduleType = ModuleType.PREVIEW,
                    priority = IslandItem.PRIORITY_PREVIEW + 1,
                    title = "位置对齐",
                    subtitle = "正在顶部实时调节位置、尺寸与摄像头避让",
                    badgeText = "对齐",
                    accentColor = 0xFF38BDF8.toInt(),
                    expiresAtMs = 0L, // Persistent while on AppearanceTab
                    updatedAtMs = now,
                    compactLayoutStyle = CompactStyle.STANDARD,
                    iconType = IslandIconType.GEOMETRY_ALIGN,
                    expandedIconType = IslandIconType.GEOMETRY_ALIGN,
                ),
                nowMs = now,
            )
        } else {
            stateManager.remove(ALIGN_PREVIEW_ID)
        }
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
                    IslandIPC.ACTION_ALIGN_MODE -> {
                        val active = intent.getBooleanExtra(IslandIPC.EXTRA_ALIGN_ACTIVE, false)
                        mainHandler.post { setAlignMode(active) }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(IslandIPC.ACTION_CONFIG_UPDATED)
            addAction(IslandIPC.ACTION_PING)
            addAction(IslandIPC.ACTION_PREVIEW)
            addAction(IslandIPC.ACTION_ALIGN_MODE)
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
                actions = listOf(
                    IslandAction(label = "上一首", actionTag = MediaModule.ACTION_PREV, iconType = IslandIconType.MEDIA_PREV),
                    IslandAction(label = "暂停", actionTag = MediaModule.ACTION_PLAY_PAUSE, iconType = IslandIconType.MEDIA_PAUSE),
                    IslandAction(label = "下一首", actionTag = MediaModule.ACTION_NEXT, iconType = IslandIconType.MEDIA_NEXT),
                ),
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.MEDIA,
                iconType = IslandIconType.MUSIC_FALLBACK,
                expandedIconType = IslandIconType.MUSIC_FALLBACK,
            )
            "charging" -> IslandItem(
                id = "preview:capsule",
                moduleType = ModuleType.PREVIEW,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "正在充电",
                subtitle = "超级闪充 · 当前电量 88%",
                badgeText = "88%",
                accentColor = 0xFF64FD47.toInt(),
                progress = 88,
                expiresAtMs = now + 4500L,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.SYSTEM_TEXT_LEFT,
                iconType = IslandIconType.CHARGING_BOLT_CIRCLE,
                expandedIconType = IslandIconType.CHARGING_BOLT_CIRCLE,
                rightIconType = IslandIconType.BATTERY_CHARGING,
            )
            "bluetooth" -> IslandItem(
                id = "preview:capsule",
                moduleType = ModuleType.PREVIEW,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "AirPods Pro",
                subtitle = "蓝牙设备已连接 · 电量 90%",
                badgeText = "90%",
                accentColor = 0xFF64FD47.toInt(),
                progress = 90,
                expiresAtMs = now + 4500L,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.SYSTEM_TEXT_LEFT,
                iconType = IslandIconType.HEADPHONES,
                expandedIconType = IslandIconType.HEADPHONES,
                rightIconType = IslandIconType.BLUETOOTH_PILL,
            )
            "timer" -> IslandItem(
                id = "preview:capsule",
                moduleType = ModuleType.PREVIEW,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "倒计时",
                subtitle = "实时活动计时预览",
                accentColor = 0xFFF79C00.toInt(),
                chronometerBaseElapsedMs = SystemClock.elapsedRealtime() + 185_000L,
                isCountDown = true,
                expiresAtMs = now + 5500L,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.TIMER,
                iconType = IslandIconType.TIMER_COUNTDOWN,
                expandedIconType = IslandIconType.TIMER_COUNTDOWN,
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
                actions = listOf(
                    IslandAction("静音", iconType = IslandIconType.CALL_MUTE_CIRCLE),
                    IslandAction("免提", iconType = IslandIconType.CALL_SPEAKER_CIRCLE),
                    IslandAction("挂断", iconType = IslandIconType.CALL_HANGUP_CIRCLE),
                ),
                expiresAtMs = now + 5500L,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.CALL,
                iconType = IslandIconType.CONTACT_DUMMY,
                expandedIconType = IslandIconType.CONTACT_DUMMY,
                rightIconType = IslandIconType.CALL_HANDSET,
            )
            "geometry" -> IslandItem(
                id = ALIGN_PREVIEW_ID,
                moduleType = ModuleType.PREVIEW,
                priority = IslandItem.PRIORITY_PREVIEW + 1,
                title = "位置对齐",
                subtitle = "X=${currentConfig.offsetXdp}dp Y=${currentConfig.offsetYdp}dp",
                badgeText = "${currentConfig.pillWidthDp}x${currentConfig.pillHeightDp}",
                accentColor = 0xFF38BDF8.toInt(),
                expiresAtMs = if (alignModeActive) 0L else now + 4500L,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.STANDARD,
                iconType = IslandIconType.GEOMETRY_ALIGN,
                expandedIconType = IslandIconType.GEOMETRY_ALIGN,
            )
            else -> IslandItem(
                id = "preview:capsule",
                moduleType = ModuleType.PREVIEW,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "AtollUI 消息预览",
                subtitle = "无无障碍低功耗运行于 SystemUI 内核",
                badgeText = "新消息",
                accentColor = 0xFF0B84C6.toInt(),
                expiresAtMs = now + 4500L,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.STANDARD,
                iconType = IslandIconType.NOTIFICATION_DEFAULT,
                expandedIconType = IslandIconType.NOTIFICATION_DEFAULT,
                rightIconType = IslandIconType.REPLY_BUBBLE,
            )
        }
        stateManager.upsert(item, now)
    }
}
