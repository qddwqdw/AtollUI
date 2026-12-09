package io.github.atollui.xposed

import android.app.ActivityManager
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
    private var activityManager: ActivityManager? = null
    @Volatile
    private var currentConfig: IslandConfig = IslandConfig()
    private var alignModeActive = false
    @Volatile
    private var currentForegroundPkg: String? = null
    @Volatile
    private var taskStackHookReceived = false
    private var hasActivePackageBoundItem = false
    private var isScreenCurrentlyOn = true

    private lateinit var stateManager: IslandStateManager
    private lateinit var overlayController: IslandOverlayController
    private lateinit var displayController: DisplayBehaviorController
    private lateinit var liveActivityModule: LiveActivityModule
    private lateinit var mediaModule: MediaModule
    private lateinit var notificationModule: NotificationModule
    private lateinit var systemStateModule: SystemStateModule

    // Lightweight fallback poll ONLY when screen is ON, an app-bound capsule (e.g. Media) is active,
    // autoHideInForegroundApp is enabled, and the ROM didn't emit TaskStackChangeListeners callbacks.
    private val foregroundFallbackPoll = object : Runnable {
        override fun run() {
            if (!initialized.get() || !isScreenCurrentlyOn || !hasActivePackageBoundItem || !currentConfig.autoHideInForegroundApp) {
                return
            }
            refreshForegroundPackage()
            if (!taskStackHookReceived) {
                mainHandler.postDelayed(this, 1200L)
            }
        }
    }

    fun init(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val ctx = context.applicationContext ?: context
        appContext = ctx
        activityManager = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

        try {
            currentConfig = loadInitialConfig(ctx)
            stateManager = IslandStateManager { primary, secondary, count ->
                val dispatch = {
                    hasActivePackageBoundItem = !primary?.packageName.isNullOrBlank()
                    if (hasActivePackageBoundItem && currentConfig.autoHideInForegroundApp) {
                        refreshForegroundPackage()
                        scheduleFallbackPollIfNeeded()
                    } else {
                        mainHandler.removeCallbacks(foregroundFallbackPoll)
                    }
                    overlayController.onActiveStateChanged(primary, secondary, count)
                }
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    dispatch()
                } else {
                    mainHandler.post(dispatch)
                }
            }
            displayController = DisplayBehaviorController { screenOn, landscapeHidden, locked ->
                mainHandler.post {
                    isScreenCurrentlyOn = screenOn
                    if (screenOn) {
                        refreshForegroundPackage()
                        scheduleFallbackPollIfNeeded()
                    } else {
                        mainHandler.removeCallbacks(foregroundFallbackPoll)
                    }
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
            notificationModule = NotificationModule(
                stateManager = stateManager,
                liveActivityModule = liveActivityModule,
                mediaModule = mediaModule,
                isForegroundPackage = { pkg -> isPackageCurrentlyForeground(pkg) },
            )
            systemStateModule = SystemStateModule(stateManager)

            overlayController.updateConfig(currentConfig)
            displayController.start(ctx, currentConfig)
            liveActivityModule.start(ctx, currentConfig)
            mediaModule.start(ctx, currentConfig)
            notificationModule.start(ctx, currentConfig)
            systemStateModule.start(ctx, currentConfig)

            refreshForegroundPackage()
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

    fun onNotificationShadeChanged(expanded: Boolean) {
        if (!initialized.get()) return
        mainHandler.post {
            try {
                overlayController.updateShadeState(expanded)
            } catch (_: Throwable) {
            }
        }
    }

    fun onTaskStackChanged() {
        if (!initialized.get()) return
        taskStackHookReceived = true
        mainHandler.removeCallbacks(foregroundFallbackPoll)
        mainHandler.post {
            refreshForegroundPackage()
        }
    }

    private fun scheduleFallbackPollIfNeeded() {
        mainHandler.removeCallbacks(foregroundFallbackPoll)
        if (!taskStackHookReceived && isScreenCurrentlyOn && hasActivePackageBoundItem && currentConfig.autoHideInForegroundApp) {
            mainHandler.postDelayed(foregroundFallbackPoll, 1200L)
        }
    }

    private fun isPackageCurrentlyForeground(pkg: String): Boolean {
        if (pkg.isBlank()) return false
        val fg = resolveForegroundPackage() ?: currentForegroundPkg
        if (fg != null && fg != currentForegroundPkg) {
            currentForegroundPkg = fg
            overlayController.updateForegroundPackage(fg)
        }
        return !fg.isNullOrBlank() && fg == pkg
    }

    private fun refreshForegroundPackage() {
        val fg = resolveForegroundPackage()
        if (fg != currentForegroundPkg) {
            currentForegroundPkg = fg
            if (initialized.get()) {
                overlayController.updateForegroundPackage(fg)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveForegroundPackage(): String? {
        val am = activityManager ?: return currentForegroundPkg
        return try {
            val tasks = am.getRunningTasks(1)
            tasks?.firstOrNull()?.topActivity?.packageName
        } catch (_: Throwable) {
            currentForegroundPkg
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
        scheduleFallbackPollIfNeeded()
        if (!currentConfig.enabled && alignModeActive) {
            setAlignMode(false)
        }
    }

    private fun setAlignMode(active: Boolean, expanded: Boolean = false) {
        val wasActive = alignModeActive
        alignModeActive = active && currentConfig.enabled
        overlayController.setAlignPreviewMode(alignModeActive, expanded && alignModeActive)
        if (alignModeActive) {
            if (!wasActive) {
                val now = System.currentTimeMillis()
                stateManager.upsert(
                    IslandItem(
                        id = ALIGN_PREVIEW_ID,
                        moduleType = ModuleType.PREVIEW,
                        priority = IslandItem.PRIORITY_PREVIEW + 10,
                        title = "位置对齐",
                        subtitle = "正在顶部实时调节紧凑与展开卡片的位置、宽高和圆角",
                        badgeText = "对齐",
                        accentColor = 0xFF38BDF8.toInt(),
                        expiresAtMs = 0L,
                        updatedAtMs = now,
                        compactLayoutStyle = CompactStyle.STANDARD,
                        iconType = IslandIconType.GEOMETRY_ALIGN,
                        expandedIconType = IslandIconType.GEOMETRY_ALIGN,
                    ),
                    nowMs = now,
                )
            }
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
                        val expanded = intent.getBooleanExtra(IslandIPC.EXTRA_ALIGN_EXPANDED, false)
                        mainHandler.post { setAlignMode(active, expanded) }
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
                accentColor = 0xFF34D399.toInt(),
                progress = 88,
                expiresAtMs = now + 4500L,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.SYSTEM_TEXT_LEFT,
                iconType = IslandIconType.BATTERY_CHARGING,
                expandedIconType = IslandIconType.BATTERY_CHARGING,
                rightIconType = IslandIconType.NONE,
                expandable = true,
                liveChargingPower = true,
            )
            "bluetooth" -> IslandItem(
                id = "preview:capsule",
                moduleType = ModuleType.PREVIEW,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "AirPods Pro",
                subtitle = "蓝牙设备已连接 · 电量 90%",
                badgeText = "90%",
                accentColor = 0xFF34D399.toInt(),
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
                moduleType = ModuleType.NOTIFICATION,
                priority = IslandItem.PRIORITY_PREVIEW,
                title = "AtollUI 消息预览",
                subtitle = "展开后可右滑关闭，点击跳转",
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
