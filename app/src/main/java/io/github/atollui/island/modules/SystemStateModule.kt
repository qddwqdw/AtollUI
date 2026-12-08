package io.github.atollui.island.modules

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import io.github.atollui.config.IslandConfig
import io.github.atollui.island.model.IslandItem
import io.github.atollui.island.model.IslandStateManager
import io.github.atollui.island.model.ModuleType

class SystemStateModule(
    private val stateManager: IslandStateManager,
) : IslandFeatureModule {

    override val moduleName: String = "SystemStateModule"

    private var appContext: Context? = null
    private var config: IslandConfig = IslandConfig()
    private var receiverRegistered = false
    private var lastPlugged = -1
    private var lastRingerMode = -1
    private var lastFullShown = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val act = intent?.action ?: return
            if (!config.enabled || !config.moduleSystemState) return
            when (act) {
                Intent.ACTION_POWER_CONNECTED -> if (config.sysCharging) emitCharging(context, true)
                Intent.ACTION_POWER_DISCONNECTED -> if (config.sysCharging) emitCharging(context, false)
                Intent.ACTION_BATTERY_CHANGED -> if (config.sysCharging) handleBatteryChanged(intent)
                BluetoothDevice.ACTION_ACL_CONNECTED,
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> if (config.sysBluetooth) handleBluetooth(intent)
                AudioManager.RINGER_MODE_CHANGED_ACTION -> if (config.sysRinger) handleRingerMode(intent)
            }
        }
    }

    override fun start(context: Context, config: IslandConfig) {
        this.appContext = context.applicationContext
        this.config = config
        syncReceiver()
    }

    override fun onConfigChanged(config: IslandConfig) {
        this.config = config
        unregister()
        if (!config.enabled || !config.moduleSystemState) {
            stateManager.removeByModule(ModuleType.SYSTEM_STATE)
            return
        }
        syncReceiver()
    }

    override fun stop() {
        unregister()
        stateManager.removeByModule(ModuleType.SYSTEM_STATE)
        appContext = null
    }

    private fun syncReceiver() {
        val ctx = appContext ?: return
        if (!config.enabled || !config.moduleSystemState) return
        if (!config.sysCharging && !config.sysBluetooth && !config.sysRinger) return

        val filter = IntentFilter()
        if (config.sysCharging) {
            filter.addAction(Intent.ACTION_POWER_CONNECTED)
            filter.addAction(Intent.ACTION_POWER_DISCONNECTED)
            filter.addAction(Intent.ACTION_BATTERY_CHANGED)
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            lastPlugged = if (bm?.isCharging == true) 1 else 0
        }
        if (config.sysBluetooth) {
            filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            filter.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            filter.addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
        }
        if (config.sysRinger) {
            filter.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            lastRingerMode = am?.ringerMode ?: -1
        }
        try {
            ctx.registerReceiver(receiver, filter)
            receiverRegistered = true
        } catch (_: Throwable) {
        }
    }

    private fun unregister() {
        if (receiverRegistered) {
            try {
                appContext?.unregisterReceiver(receiver)
            } catch (_: Throwable) {
            }
            receiverRegistered = false
        }
    }

    private fun handleBatteryChanged(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val pct = if (level >= 0) (level * 100) / scale else -1

        val isPlugged = plugged != 0
        if (lastPlugged != -1 && (lastPlugged == 1) != isPlugged) {
            lastPlugged = if (isPlugged) 1 else 0
            emitChargingStats(pct, plugged, status)
        } else if (status == BatteryManager.BATTERY_STATUS_FULL && !lastFullShown) {
            lastFullShown = true
            emitChargingStats(100, plugged, status)
        } else if (status != BatteryManager.BATTERY_STATUS_FULL) {
            lastFullShown = false
        }
        if (lastPlugged == -1) lastPlugged = if (isPlugged) 1 else 0
    }

    private fun emitCharging(context: Context?, connected: Boolean) {
        val bm = context?.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 } ?: -1
        if (connected) {
            lastPlugged = 1
            emitChargingStats(pct, BatteryManager.BATTERY_PLUGGED_AC, BatteryManager.BATTERY_STATUS_CHARGING)
        } else {
            lastPlugged = 0
            emitChargingStats(pct, 0, BatteryManager.BATTERY_STATUS_DISCHARGING)
        }
    }

    private fun emitChargingStats(pct: Int, plugged: Int, status: Int) {
        val now = System.currentTimeMillis()
        val isCharging = plugged != 0
        val title = when {
            status == BatteryManager.BATTERY_STATUS_FULL -> "已充满"
            isCharging && plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS -> "无线充电中"
            isCharging -> "正在充电"
            else -> "已断开充电器"
        }
        val sub = if (pct >= 0) "当前电量 $pct%" else ""
        val accent = when {
            status == BatteryManager.BATTERY_STATUS_FULL || isCharging -> 0xFF34D399.toInt()
            pct in 0..20 -> 0xFFFF9F0A.toInt()
            else -> 0xFF9CA3AF.toInt()
        }
        stateManager.upsert(
            IslandItem(
                id = "sys:charging",
                moduleType = ModuleType.SYSTEM_STATE,
                priority = IslandItem.PRIORITY_SYSTEM_ALERT,
                title = title,
                subtitle = sub,
                badgeText = if (pct >= 0) "$pct%" else "",
                accentColor = accent,
                progress = if (pct >= 0) pct else -1,
                expiresAtMs = now + 3200L,
                updatedAtMs = now,
            ),
            nowMs = now,
        )
    }

    private fun handleBluetooth(intent: Intent) {
        val act = intent.action
        if (act == BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED ||
            act == BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED
        ) {
            val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
            if (state != BluetoothProfile.STATE_CONNECTED) return
        }
        @Suppress("DEPRECATION")
        val device: BluetoothDevice? = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        val name = try {
            device?.name?.trim().orEmpty().ifEmpty { "蓝牙音频设备" }
        } catch (_: Throwable) {
            "蓝牙音频设备"
        }
        val bat = try {
            val m = device?.javaClass?.getMethod("getBatteryLevel")
            (m?.invoke(device) as? Int)?.takeIf { it in 0..100 } ?: -1
        } catch (_: Throwable) {
            -1
        }
        val now = System.currentTimeMillis()
        stateManager.upsert(
            IslandItem(
                id = "sys:bluetooth",
                moduleType = ModuleType.SYSTEM_STATE,
                priority = IslandItem.PRIORITY_SYSTEM_ALERT,
                title = name,
                subtitle = if (bat >= 0) "设备已连接 · 电量 $bat%" else "设备已连接",
                badgeText = if (bat >= 0) "$bat%" else "BT",
                accentColor = 0xFF3B82F6.toInt(),
                progress = if (bat >= 0) bat else -1,
                expiresAtMs = now + 3500L,
                updatedAtMs = now,
            ),
            nowMs = now,
        )
    }

    private fun handleRingerMode(intent: Intent) {
        val mode = intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1)
        if (mode == -1 || mode == lastRingerMode) return
        lastRingerMode = mode
        val (title, badge, color) = when (mode) {
            AudioManager.RINGER_MODE_SILENT -> Triple("静音模式", "静音", 0xFFEF4444.toInt())
            AudioManager.RINGER_MODE_VIBRATE -> Triple("仅振动", "振动", 0xFFF59E0B.toInt())
            else -> Triple("响铃模式", "响铃", 0xFF34D399.toInt())
        }
        val now = System.currentTimeMillis()
        stateManager.upsert(
            IslandItem(
                id = "sys:ringer",
                moduleType = ModuleType.SYSTEM_STATE,
                priority = IslandItem.PRIORITY_SYSTEM_ALERT,
                title = title,
                subtitle = "声音模式已切换",
                badgeText = badge,
                accentColor = color,
                expiresAtMs = now + 2600L,
                updatedAtMs = now,
            ),
            nowMs = now,
        )
    }
}
