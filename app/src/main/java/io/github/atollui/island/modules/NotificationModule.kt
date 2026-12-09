package io.github.atollui.island.modules

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import io.github.atollui.config.IslandConfig
import io.github.atollui.island.model.CompactStyle
import io.github.atollui.island.model.IslandAction
import io.github.atollui.island.model.IslandItem
import io.github.atollui.island.model.IslandStateManager
import io.github.atollui.island.model.ModuleType
import io.github.atollui.island.ui.IslandIconType
import io.github.atollui.island.util.BitmapUtils

class NotificationModule(
    private val stateManager: IslandStateManager,
    private val liveActivityModule: LiveActivityModule,
    private val mediaModule: MediaModule,
    private val isForegroundPackage: (String) -> Boolean = { false },
) : IslandFeatureModule {

    override val moduleName: String = "NotificationModule"

    private var appContext: Context? = null
    private var config: IslandConfig = IslandConfig()

    override fun start(context: Context, config: IslandConfig) {
        this.appContext = context.applicationContext
        this.config = config
    }

    override fun onConfigChanged(config: IslandConfig) {
        this.config = config
        if (!config.enabled || !config.moduleNotification) {
            stateManager.removeByModule(ModuleType.NOTIFICATION)
        }
    }

    override fun stop() {
        stateManager.removeByModule(ModuleType.NOTIFICATION)
        appContext = null
    }

    fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val ctx = appContext ?: return
        if (!config.enabled) return
        val n = sbn.notification ?: return

        // Always ignore group summary wrappers
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        // Delegate Call / Timer / Download to LiveActivityModule first
        if (liveActivityModule.tryConsumeNotification(sbn, config)) {
            stateManager.remove("notif:${sbn.key}")
            return
        }

        // If MediaSession is attached, let MediaModule render it without duplicating transient pill
        val extras = n.extras
        if (extras != null && extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) {
            mediaModule.onNotificationMediaHint()
            if (config.moduleMedia) return
        }

        if (!config.moduleNotification) return
        if (!config.isPackageAllowed(sbn.packageName)) return

        // Auto-hide: do not pop up notifications from the app currently in the foreground
        if (config.autoHideInForegroundApp && isForegroundPackage(sbn.packageName)) {
            return
        }

        // Ignore silent background ongoing notifications unless it's high-priority call/msg
        if ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        ) {
            return
        }

        val appLabel = BitmapUtils.resolveAppLabel(ctx, sbn.packageName)
        val rawTitle = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawText = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()

        val title = rawTitle.ifEmpty { appLabel }
        val subtitle = rawText.ifEmpty { if (rawTitle.isNotEmpty()) appLabel else "" }
        if (title.isBlank() && subtitle.isBlank()) return

        val icon = BitmapUtils.fromIcon(ctx, n.getLargeIcon() ?: n.smallIcon, sbn.packageName, 72)
        val accent = BitmapUtils.extractAccentColor(icon, 0xFF60A5FA.toInt())

        val actions = ArrayList<IslandAction>(2)
        n.actions?.forEach { act ->
            val label = act?.title?.toString()?.trim().orEmpty()
            if (label.isNotEmpty() && act.actionIntent != null && actions.size < 2) {
                actions.add(IslandAction(label = label, pendingIntent = act.actionIntent))
            }
        }

        val hasReplyHint = n.category == Notification.CATEGORY_MESSAGE ||
            (n.actions?.any { it?.remoteInputs?.isNotEmpty() == true } == true)
        val rightIcon = if (hasReplyHint) IslandIconType.REPLY_BUBBLE else IslandIconType.EXPAND_CHEVRON

        val sensitive = config.hideContentOnLockscreen || n.visibility == Notification.VISIBILITY_SECRET
        val shouldAutoExpand = !sensitive && config.shouldAutoExpand(sbn.packageName)
        val now = System.currentTimeMillis()
        stateManager.upsert(
            IslandItem(
                id = "notif:${sbn.key}",
                moduleType = ModuleType.NOTIFICATION,
                priority = IslandItem.PRIORITY_NOTIFICATION,
                title = title,
                subtitle = subtitle,
                badgeText = appLabel,
                accentColor = accent,
                icon = icon,
                expiresAtMs = now + config.notifTimeoutMs,
                contentIntent = n.contentIntent ?: n.fullScreenIntent,
                actions = actions,
                isSensitive = sensitive,
                packageName = sbn.packageName,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.STANDARD,
                iconType = IslandIconType.NOTIFICATION_DEFAULT,
                expandedIconType = IslandIconType.NOTIFICATION_DEFAULT,
                rightIconType = rightIcon,
                autoExpand = shouldAutoExpand,
            ),
            nowMs = now,
        )
    }

    fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        liveActivityModule.onNotificationRemoved(sbn.key)
        stateManager.remove("notif:${sbn.key}")
    }
}
