package io.github.atollui.island.model

import android.app.PendingIntent
import android.graphics.Bitmap
import android.media.session.MediaController

enum class ModuleType {
    NOTIFICATION,
    MEDIA,
    SYSTEM_STATE,
    LIVE_ACTIVITY,
    PREVIEW,
}

data class IslandAction(
    val label: String,
    val pendingIntent: PendingIntent? = null,
    val actionTag: String = "",
)

data class IslandItem(
    val id: String,
    val moduleType: ModuleType,
    val priority: Int,
    val title: String,
    val subtitle: String = "",
    val badgeText: String = "",
    val accentColor: Int = 0xFF60A5FA.toInt(),
    val icon: Bitmap? = null,
    val progress: Int = -1,
    val progressMax: Int = 100,
    val chronometerBaseElapsedMs: Long = 0L,
    val isCountDown: Boolean = false,
    val isPlaying: Boolean = false,
    val expiresAtMs: Long = 0L,
    val contentIntent: PendingIntent? = null,
    val actions: List<IslandAction> = emptyList(),
    val isSensitive: Boolean = false,
    val mediaController: MediaController? = null,
    val packageName: String? = null,
    val updatedAtMs: Long = 0L,
) {
    companion object {
        const val PRIORITY_PREVIEW = 110
        const val PRIORITY_CALL = 100
        const val PRIORITY_SYSTEM_ALERT = 90
        const val PRIORITY_NOTIFICATION = 80
        const val PRIORITY_LIVE_ACTIVITY = 60
        const val PRIORITY_MEDIA = 40
    }
}
