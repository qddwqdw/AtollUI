package io.github.atollui.island.modules

import android.app.PendingIntent
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import io.github.atollui.config.IslandConfig
import io.github.atollui.island.model.CompactStyle
import io.github.atollui.island.model.IslandAction
import io.github.atollui.island.model.IslandItem
import io.github.atollui.island.model.IslandStateManager
import io.github.atollui.island.model.ModuleType
import io.github.atollui.island.ui.IslandIconType
import io.github.atollui.island.util.BitmapUtils

class MediaModule(
    private val stateManager: IslandStateManager,
) : IslandFeatureModule {

    override val moduleName: String = "MediaModule"

    private var appContext: Context? = null
    private var config: IslandConfig = IslandConfig()
    private var sessionManager: MediaSessionManager? = null
    private var listenerRegistered = false
    private var currentController: MediaController? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            pushFromController(currentController)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            pushFromController(currentController)
        }

        override fun onSessionDestroyed() {
            detachCurrentController()
            stateManager.remove(MEDIA_ID)
        }
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        onSessionsUpdated(controllers)
    }

    override fun start(context: Context, config: IslandConfig) {
        this.appContext = context.applicationContext
        this.config = config
        this.sessionManager = this.appContext?.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        syncRegistration()
    }

    override fun onConfigChanged(config: IslandConfig) {
        this.config = config
        if (!config.enabled || !config.moduleMedia) {
            unregisterListener()
            stateManager.remove(MEDIA_ID)
            return
        }
        syncRegistration()
        pushFromController(currentController)
    }

    override fun stop() {
        unregisterListener()
        stateManager.remove(MEDIA_ID)
        appContext = null
    }

    fun onNotificationMediaHint() {
        if (!config.enabled || !config.moduleMedia) return
        mainHandler.post {
            try {
                val list = sessionManager?.getActiveSessions(null)
                onSessionsUpdated(list)
            } catch (_: Throwable) {
            }
        }
    }

    private fun syncRegistration() {
        if (!config.enabled || !config.moduleMedia) return
        val mgr = sessionManager ?: return
        if (!listenerRegistered) {
            try {
                mgr.addOnActiveSessionsChangedListener(sessionsListener, null, mainHandler)
                listenerRegistered = true
                onSessionsUpdated(mgr.getActiveSessions(null))
            } catch (_: Throwable) {
            }
        }
    }

    private fun unregisterListener() {
        if (listenerRegistered) {
            try {
                sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
            } catch (_: Throwable) {
            }
            listenerRegistered = false
        }
        detachCurrentController()
    }

    private fun onSessionsUpdated(controllers: List<MediaController>?) {
        if (!config.enabled || !config.moduleMedia) return
        if (controllers.isNullOrEmpty()) {
            detachCurrentController()
            stateManager.remove(MEDIA_ID)
            return
        }
        val playing = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING ||
                it.playbackState?.state == PlaybackState.STATE_BUFFERING
        }
        val chosen = playing ?: controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PAUSED
        } ?: controllers.firstOrNull()

        if (chosen == null) {
            detachCurrentController()
            stateManager.remove(MEDIA_ID)
            return
        }
        if (currentController?.sessionToken != chosen.sessionToken) {
            detachCurrentController()
            currentController = chosen
            try {
                chosen.registerCallback(controllerCallback, mainHandler)
            } catch (_: Throwable) {
            }
        }
        pushFromController(chosen)
    }

    private fun detachCurrentController() {
        try {
            currentController?.unregisterCallback(controllerCallback)
        } catch (_: Throwable) {
        }
        currentController = null
    }

    private fun pushFromController(controller: MediaController?) {
        val ctx = appContext ?: return
        if (controller == null || !config.enabled || !config.moduleMedia) {
            stateManager.remove(MEDIA_ID)
            return
        }
        val state = controller.playbackState
        val stateCode = state?.state ?: PlaybackState.STATE_NONE
        if (stateCode == PlaybackState.STATE_NONE || stateCode == PlaybackState.STATE_STOPPED) {
            stateManager.remove(MEDIA_ID)
            return
        }

        val meta = controller.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
            .ifEmpty { BitmapUtils.resolveAppLabel(ctx, controller.packageName) }
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim().orEmpty()
            .ifEmpty { BitmapUtils.resolveAppLabel(ctx, controller.packageName) }
        if (title.isBlank()) return

        val artRaw = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val bmp = BitmapUtils.downscaleBitmap(artRaw, 96)
            ?: BitmapUtils.fromAppPackage(ctx, controller.packageName, 72)

        val accent = if (config.mediaDynamicColor) {
            BitmapUtils.extractAccentColor(bmp, 0xFFA78BFA.toInt())
        } else {
            0xFFA78BFA.toInt()
        }

        val isPlaying = stateCode == PlaybackState.STATE_PLAYING || stateCode == PlaybackState.STATE_BUFFERING
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val pos = state?.position ?: 0L
        val progress = if (config.mediaShowProgress && duration > 0L && pos >= 0L) {
            ((pos * 100L) / duration).toInt().coerceIn(0, 100)
        } else {
            -1
        }

        val launchPi = try {
            controller.sessionActivity ?: ctx.packageManager.getLaunchIntentForPackage(controller.packageName)?.let {
                PendingIntent.getActivity(ctx, controller.packageName.hashCode(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
        } catch (_: Throwable) {
            null
        }

        val now = System.currentTimeMillis()
        stateManager.upsert(
            IslandItem(
                id = MEDIA_ID,
                moduleType = ModuleType.MEDIA,
                priority = IslandItem.PRIORITY_MEDIA,
                title = title,
                subtitle = artist,
                accentColor = accent,
                icon = bmp,
                progress = progress,
                progressMax = 100,
                isPlaying = isPlaying,
                expiresAtMs = if (isPlaying) 0L else now + 15000L,
                contentIntent = launchPi,
                actions = listOf(
                    IslandAction(label = "上一首", actionTag = ACTION_PREV, iconType = IslandIconType.MEDIA_PREV),
                    IslandAction(
                        label = if (isPlaying) "暂停" else "播放",
                        actionTag = ACTION_PLAY_PAUSE,
                        iconType = if (isPlaying) IslandIconType.MEDIA_PAUSE else IslandIconType.MEDIA_PLAY,
                    ),
                    IslandAction(label = "下一首", actionTag = ACTION_NEXT, iconType = IslandIconType.MEDIA_NEXT),
                ),
                mediaController = controller,
                packageName = controller.packageName,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.MEDIA,
                iconType = IslandIconType.MUSIC_FALLBACK,
                expandedIconType = IslandIconType.MUSIC_FALLBACK,
            ),
            nowMs = now,
        )
    }

    companion object {
        const val MEDIA_ID = "media:active"
        const val ACTION_PREV = "media_prev"
        const val ACTION_PLAY_PAUSE = "media_play_pause"
        const val ACTION_NEXT = "media_next"
    }
}
