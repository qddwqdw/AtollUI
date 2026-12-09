package io.github.atollui.island.modules

import android.app.Notification
import android.content.Context
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import io.github.atollui.config.IslandConfig
import io.github.atollui.island.model.CompactStyle
import io.github.atollui.island.model.IslandAction
import io.github.atollui.island.model.IslandItem
import io.github.atollui.island.model.IslandStateManager
import io.github.atollui.island.model.ModuleType
import io.github.atollui.island.ui.IslandIconType
import io.github.atollui.island.util.BitmapUtils

class LiveActivityModule(
    private val stateManager: IslandStateManager,
) : IslandFeatureModule {

    override val moduleName: String = "LiveActivityModule"

    private var appContext: Context? = null
    private var config: IslandConfig = IslandConfig()
    private var audioManager: AudioManager? = null
    private var recordingRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            if (!config.enabled || !config.moduleLiveActivity || !config.liveRecording) {
                stateManager.remove(RECORDING_ID)
                return
            }
            val active = configs?.firstOrNull()
            if (active != null) {
                val baseMs = SystemClock.elapsedRealtime()
                stateManager.upsert(
                    IslandItem(
                        id = RECORDING_ID,
                        moduleType = ModuleType.LIVE_ACTIVITY,
                        priority = IslandItem.PRIORITY_LIVE_ACTIVITY + 5,
                        title = "正在录音",
                        subtitle = "麦克风正在使用中",
                        badgeText = "REC",
                        accentColor = 0xFFFF453A.toInt(),
                        chronometerBaseElapsedMs = baseMs,
                        isCountDown = false,
                        isPlaying = true,
                        updatedAtMs = System.currentTimeMillis(),
                        compactLayoutStyle = CompactStyle.RECORDING,
                        iconType = IslandIconType.RECORDING_CIRCLE,
                        expandedIconType = IslandIconType.RECORDING_CIRCLE,
                    )
                )
            } else {
                stateManager.remove(RECORDING_ID)
            }
        }
    }

    override fun start(context: Context, config: IslandConfig) {
        this.appContext = context.applicationContext
        this.config = config
        this.audioManager = this.appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        syncRecordingListener()
    }

    override fun onConfigChanged(config: IslandConfig) {
        this.config = config
        if (!config.enabled || !config.moduleLiveActivity) {
            unregisterRecording()
            stateManager.removeByModule(ModuleType.LIVE_ACTIVITY)
            return
        }
        syncRecordingListener()
        if (!config.liveRecording) stateManager.remove(RECORDING_ID)
        val snap = stateManager.snapshot()
        for (item in snap) {
            if (item.moduleType != ModuleType.LIVE_ACTIVITY) continue
            if (!config.liveCall && item.id.startsWith("call:")) stateManager.remove(item.id)
            if (!config.liveTimer && item.id.startsWith("timer:")) stateManager.remove(item.id)
            if (!config.liveDownload && item.id.startsWith("dl:")) stateManager.remove(item.id)
        }
    }

    override fun stop() {
        unregisterRecording()
        stateManager.removeByModule(ModuleType.LIVE_ACTIVITY)
        appContext = null
    }

    fun tryConsumeNotification(sbn: StatusBarNotification, currentConfig: IslandConfig): Boolean {
        val ctx = appContext ?: return false
        if (!currentConfig.enabled || !currentConfig.moduleLiveActivity) return false
        val n = sbn.notification ?: return false
        val extras = n.extras ?: return false

        // 1. Ongoing Call
        if (currentConfig.liveCall && n.category == Notification.CATEGORY_CALL &&
            (n.flags and Notification.FLAG_ONGOING_EVENT != 0 || n.fullScreenIntent != null)
        ) {
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                .ifEmpty { BitmapUtils.resolveAppLabel(ctx, sbn.packageName) }
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
                .ifEmpty { "通话中" }
            val bmp = n.getLargeIcon()?.let { BitmapUtils.fromIcon(ctx, it, sbn.packageName, 72) }
            val acts = extractCallActions(n)
            val baseElapsed = if (n.`when` > 0) {
                SystemClock.elapsedRealtime() + (n.`when` - System.currentTimeMillis())
            } else {
                SystemClock.elapsedRealtime()
            }
            stateManager.upsert(
                IslandItem(
                    id = "call:${sbn.key}",
                    moduleType = ModuleType.LIVE_ACTIVITY,
                    priority = IslandItem.PRIORITY_CALL,
                    title = title,
                    subtitle = text,
                    accentColor = 0xFF30D158.toInt(),
                    icon = bmp,
                    chronometerBaseElapsedMs = if (extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)) baseElapsed else 0L,
                    contentIntent = n.contentIntent,
                    actions = acts,
                    packageName = sbn.packageName,
                    compactLayoutStyle = CompactStyle.CALL,
                    iconType = IslandIconType.CONTACT_DUMMY,
                    expandedIconType = IslandIconType.CONTACT_DUMMY,
                    rightIconType = IslandIconType.CALL_HANDSET,
                )
            )
            return true
        }

        // 2. Chronometer / Timer
        val showChrono = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        if (currentConfig.liveTimer && showChrono && n.`when` > 0L &&
            (n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        ) {
            val isCountDown = extras.getBoolean("android.chronometerCountDown", false)
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                .ifEmpty { if (isCountDown) "计时器" else "秒表" }
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            val timerIcon = if (isCountDown) IslandIconType.TIMER_COUNTDOWN else IslandIconType.STOPWATCH
            val baseElapsed = SystemClock.elapsedRealtime() + (n.`when` - System.currentTimeMillis())
            stateManager.upsert(
                IslandItem(
                    id = "timer:${sbn.key}",
                    moduleType = ModuleType.LIVE_ACTIVITY,
                    priority = IslandItem.PRIORITY_LIVE_ACTIVITY + 2,
                    title = title,
                    subtitle = text,
                    accentColor = 0xFFF79C00.toInt(),
                    icon = null,
                    chronometerBaseElapsedMs = baseElapsed,
                    isCountDown = isCountDown,
                    contentIntent = n.contentIntent,
                    actions = extractActions(n),
                    packageName = sbn.packageName,
                    compactLayoutStyle = CompactStyle.TIMER,
                    iconType = timerIcon,
                    expandedIconType = timerIcon,
                )
            )
            return true
        }

        // 3. Download / Progress Notification
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val cur = extras.getInt(Notification.EXTRA_PROGRESS, -1)
        val indet = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        if (currentConfig.liveDownload && !indet && max > 0 && cur in 0..max &&
            (n.flags and Notification.FLAG_ONGOING_EVENT != 0 ||
                sbn.packageName == "com.android.providers.downloads")
        ) {
            val pct = ((cur * 100L) / max).toInt().coerceIn(0, 100)
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                .ifEmpty { "正在下载" }
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
                .ifEmpty { "$pct%" }
            stateManager.upsert(
                IslandItem(
                    id = "dl:${sbn.key}",
                    moduleType = ModuleType.LIVE_ACTIVITY,
                    priority = IslandItem.PRIORITY_LIVE_ACTIVITY,
                    title = title,
                    subtitle = text,
                    badgeText = "$pct%",
                    accentColor = 0xFF0A84FF.toInt(),
                    icon = null,
                    progress = pct,
                    progressMax = 100,
                    contentIntent = n.contentIntent,
                    packageName = sbn.packageName,
                    compactLayoutStyle = CompactStyle.DOWNLOAD,
                    iconType = IslandIconType.DOWNLOAD_PROGRESS,
                    expandedIconType = IslandIconType.DOWNLOAD_PROGRESS,
                )
            )
            return true
        }

        return false
    }

    fun onNotificationRemoved(key: String) {
        stateManager.remove("call:$key")
        stateManager.remove("timer:$key")
        stateManager.remove("dl:$key")
    }

    private fun extractActions(n: Notification): List<IslandAction> {
        val src = n.actions ?: return emptyList()
        val list = ArrayList<IslandAction>(2)
        for (a in src) {
            val t = a?.title?.toString()?.trim().orEmpty()
            if (t.isNotEmpty() && a.actionIntent != null) {
                list.add(IslandAction(label = t, pendingIntent = a.actionIntent))
                if (list.size >= 2) break
            }
        }
        return list
    }

    private fun extractCallActions(n: Notification): List<IslandAction> {
        val src = n.actions ?: return emptyList()
        val list = ArrayList<IslandAction>(3)
        for (a in src) {
            val t = a?.title?.toString()?.trim().orEmpty()
            if (t.isNotEmpty() && a.actionIntent != null) {
                val lower = t.lowercase()
                val iconType = when {
                    lower.contains("挂断") || lower.contains("decline") || lower.contains("end") || lower.contains("hang") || lower.contains("拒绝") ->
                        IslandIconType.CALL_HANGUP_CIRCLE
                    lower.contains("接听") || lower.contains("answer") || lower.contains("accept") ->
                        IslandIconType.CALL_ANSWER_CIRCLE
                    lower.contains("静音") || lower.contains("mute") ->
                        IslandIconType.CALL_MUTE_CIRCLE
                    lower.contains("扬声器") || lower.contains("免提") || lower.contains("speaker") ->
                        IslandIconType.CALL_SPEAKER_CIRCLE
                    else -> IslandIconType.NONE
                }
                list.add(IslandAction(label = t, pendingIntent = a.actionIntent, iconType = iconType))
                if (list.size >= 3) break
            }
        }
        return list
    }

    private fun syncRecordingListener() {
        if (config.enabled && config.moduleLiveActivity && config.liveRecording) {
            if (!recordingRegistered) {
                try {
                    audioManager?.registerAudioRecordingCallback(recordingCallback, mainHandler)
                    recordingRegistered = true
                } catch (_: Throwable) {
                }
            }
        } else {
            unregisterRecording()
        }
    }

    private fun unregisterRecording() {
        if (recordingRegistered) {
            try {
                audioManager?.unregisterAudioRecordingCallback(recordingCallback)
            } catch (_: Throwable) {
            }
            recordingRegistered = false
        }
    }

    companion object {
        private const val RECORDING_ID = "live:recording"
    }
}
