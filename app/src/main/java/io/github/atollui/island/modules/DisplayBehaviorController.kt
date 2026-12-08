package io.github.atollui.island.modules

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import io.github.atollui.config.IslandConfig

class DisplayBehaviorController(
    private val onStateChanged: (screenOn: Boolean, landscapeHidden: Boolean, locked: Boolean) -> Unit,
) : IslandFeatureModule {

    override val moduleName: String = "DisplayBehaviorController"

    private var appContext: Context? = null
    private var config: IslandConfig = IslandConfig()
    private var keyguardManager: KeyguardManager? = null
    private var registered = false

    @Volatile
    var isScreenOn: Boolean = true
        private set

    @Volatile
    var isLandscape: Boolean = false
        private set

    @Volatile
    var isLocked: Boolean = false
        private set

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    refreshLockAndNotify()
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    isScreenOn = true
                    refreshLockAndNotify()
                }
                Intent.ACTION_CONFIGURATION_CHANGED -> {
                    val orient = appContext?.resources?.configuration?.orientation
                    isLandscape = orient == Configuration.ORIENTATION_LANDSCAPE
                    refreshLockAndNotify()
                }
            }
        }
    }

    override fun start(context: Context, config: IslandConfig) {
        this.appContext = context.applicationContext
        this.config = config
        this.keyguardManager = this.appContext?.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        isLandscape = this.appContext?.resources?.configuration?.orientation == Configuration.ORIENTATION_LANDSCAPE
        isLocked = keyguardManager?.isKeyguardLocked == true
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_CONFIGURATION_CHANGED)
            }
            try {
                this.appContext?.registerReceiver(receiver, filter)
                registered = true
            } catch (_: Throwable) {
            }
        }
        onStateChanged(isScreenOn, config.hideInLandscape && isLandscape, isLocked)
    }

    override fun onConfigChanged(config: IslandConfig) {
        this.config = config
        refreshLockAndNotify()
    }

    override fun stop() {
        if (registered) {
            try {
                appContext?.unregisterReceiver(receiver)
            } catch (_: Throwable) {
            }
            registered = false
        }
        appContext = null
    }

    fun isLockscreenCurrentlyLocked(): Boolean {
        return try {
            val locked = keyguardManager?.isKeyguardLocked ?: isLocked
            isLocked = locked
            locked
        } catch (_: Throwable) {
            isLocked
        }
    }

    private fun refreshLockAndNotify() {
        isLocked = try {
            keyguardManager?.isKeyguardLocked == true
        } catch (_: Throwable) {
            isLocked
        }
        onStateChanged(isScreenOn, config.hideInLandscape && isLandscape, isLocked)
    }
}
