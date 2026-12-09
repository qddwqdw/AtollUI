package io.github.atollui.island.modules

import android.app.NotificationManager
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
import java.io.File
import kotlin.math.abs
import io.github.atollui.config.IslandConfig
import io.github.atollui.island.model.CompactStyle
import io.github.atollui.island.model.IslandItem
import io.github.atollui.island.model.IslandStateManager
import io.github.atollui.island.model.ModuleType
import io.github.atollui.island.ui.IslandIconType

class SystemStateModule(
    private val stateManager: IslandStateManager,
) : IslandFeatureModule {

    override val moduleName: String = "SystemStateModule"

    private var appContext: Context? = null
    private var config: IslandConfig = IslandConfig()
    private var receiverRegistered = false
    private var lastPlugged = -1
    private var lastRingerMode = -1
    private var lastInterruptionFilter = -1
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
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> if (config.sysRinger) handleDndChanged(context)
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
            filter.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            lastRingerMode = am?.ringerMode ?: -1
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            lastInterruptionFilter = nm?.currentInterruptionFilter ?: -1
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
        val isFull = status == BatteryManager.BATTERY_STATUS_FULL
        val isLow = !isCharging && pct in 0..20

        val title = when {
            isFull -> "已充满"
            isCharging && plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS -> "无线充电中"
            isCharging -> "正在充电"
            isLow -> "电量低"
            else -> "已断开充电"
        }
        val powerInfo = if (isCharging) appContext?.let { ChargingPowerReader.read(it) } else null
        val sub = when {
            powerInfo != null && powerInfo.watts > 0.1f ->
                String.format("实时功率 %.1fW · %.2fV · %.2fA", powerInfo.watts, powerInfo.volts, powerInfo.amps)
            isCharging && pct >= 0 -> "当前电量 $pct% · 正在监测充电功率..."
            pct >= 0 -> "当前电量 $pct%"
            else -> ""
        }
        val accent = when {
            isFull || isCharging -> 0xFF34D399.toInt()
            isLow -> 0xFFFB7185.toInt()
            else -> 0xFFF8FAFC.toInt()
        }
        val ringIcon = when {
            isFull -> IslandIconType.BATTERY_FULL
            isCharging -> IslandIconType.BATTERY_CHARGING
            isLow -> IslandIconType.BATTERY_LOW
            else -> IslandIconType.BATTERY_DISCHARGING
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
                expiresAtMs = now + if (isCharging) 4200L else 3000L,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.SYSTEM_TEXT_LEFT,
                iconType = ringIcon,
                expandedIconType = ringIcon,
                rightIconType = IslandIconType.NONE,
                expandable = isCharging || isFull,
                liveChargingPower = isCharging,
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
        val rawName = try {
            device?.name?.trim().orEmpty().ifEmpty { "蓝牙音频设备" }
        } catch (_: Throwable) {
            "蓝牙音频设备"
        }
        val shortName = if (rawName.length > 12) rawName.substring(0, 12) + "..." else rawName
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
                title = shortName,
                subtitle = if (bat >= 0) "$rawName · 电量 $bat%" else "$rawName · 设备已连接",
                badgeText = if (bat >= 0) "$bat%" else "",
                accentColor = 0xFF38BDF8.toInt(),
                progress = if (bat >= 0) bat else -1,
                expiresAtMs = now + 3500L,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.SYSTEM_TEXT_LEFT,
                iconType = IslandIconType.HEADPHONES,
                expandedIconType = IslandIconType.HEADPHONES,
                rightIconType = IslandIconType.BLUETOOTH_PILL,
            ),
            nowMs = now,
        )
    }

    private fun handleRingerMode(intent: Intent) {
        val mode = intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1)
        if (mode == -1 || mode == lastRingerMode) return
        lastRingerMode = mode
        val (title, color, iconType, shake) = when (mode) {
            AudioManager.RINGER_MODE_SILENT -> RingerMeta("静音", 0xFFFB7185.toInt(), IslandIconType.RINGER_SILENT, true)
            AudioManager.RINGER_MODE_VIBRATE -> RingerMeta("振动", 0xFFFBBF24.toInt(), IslandIconType.RINGER_VIBRATE, true)
            else -> RingerMeta("响铃", 0xFFF8FAFC.toInt(), IslandIconType.RINGER_SOUND, false)
        }
        val now = System.currentTimeMillis()
        stateManager.upsert(
            IslandItem(
                id = "sys:ringer",
                moduleType = ModuleType.SYSTEM_STATE,
                priority = IslandItem.PRIORITY_SYSTEM_ALERT,
                title = title,
                subtitle = "声音模式已切换",
                badgeText = title,
                accentColor = color,
                expiresAtMs = now + 2600L,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.RINGER,
                iconType = iconType,
                expandedIconType = iconType,
                shakeOnShow = shake,
                expandable = false,
            ),
            nowMs = now,
        )
    }

    private fun handleDndChanged(context: Context?) {
        val nm = (context ?: appContext)?.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val filter = nm.currentInterruptionFilter
        if (filter == lastInterruptionFilter) return
        lastInterruptionFilter = filter

        val dndOn = filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        val title = if (dndOn) "勿扰已开启" else "勿扰已关闭"
        val color = if (dndOn) 0xFFA78BFA.toInt() else 0xFFF8FAFC.toInt()
        val iconType = if (dndOn) IslandIconType.DND_MOON else IslandIconType.RINGER_SOUND
        val now = System.currentTimeMillis()
        stateManager.upsert(
            IslandItem(
                id = "sys:dnd",
                moduleType = ModuleType.SYSTEM_STATE,
                priority = IslandItem.PRIORITY_SYSTEM_ALERT,
                title = title,
                subtitle = if (dndOn) "通知与来电已静音" else "恢复正常通知提醒",
                badgeText = if (dndOn) "勿扰" else "关闭",
                accentColor = color,
                expiresAtMs = now + 2600L,
                updatedAtMs = now,
                compactLayoutStyle = CompactStyle.RINGER,
                iconType = iconType,
                expandedIconType = iconType,
                shakeOnShow = dndOn,
                expandable = false,
            ),
            nowMs = now,
        )
    }

    private data class RingerMeta(
        val title: String,
        val color: Int,
        val iconType: IslandIconType,
        val shake: Boolean,
    )
}

data class ChargingPowerInfo(
    val watts: Float,
    val volts: Float,
    val amps: Float,
    val batteryPct: Int,
)

object ChargingPowerReader {
    fun read(context: Context): ChargingPowerInfo? {
        return try {
            val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = (sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
            val pct = if (level >= 0) (level * 100) / scale else -1

            val rawMv = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
            var volts = when {
                rawMv > 100 -> rawMv / 1000f
                rawMv in 1..20 -> rawMv.toFloat()
                else -> readSysfsFloat("/sys/class/power_supply/battery/voltage_now", 1_000_000f)
            }
            if (volts <= 0f) volts = 4.2f

            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val rawCur = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
            var amps = when {
                rawCur == Int.MIN_VALUE || rawCur == 0 ->
                    readSysfsFloat("/sys/class/power_supply/battery/current_now", 1_000_000f)
                abs(rawCur) > 20_000 -> abs(rawCur) / 1_000_000f
                else -> abs(rawCur) / 1_000f
            }
            if (amps < 0f) amps = abs(amps)
            val watts = volts * amps
            if (watts in 0.1f..260f) {
                ChargingPowerInfo(watts = watts, volts = volts, amps = amps, batteryPct = pct)
            } else {
                ChargingPowerInfo(watts = 0f, volts = volts, amps = amps, batteryPct = pct)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readSysfsFloat(path: String, divisorIfMicro: Float): Float {
        return try {
            val raw = File(path).takeIf { it.exists() && it.canRead() }?.readText()?.trim()?.toFloatOrNull() ?: return 0f
            val v = abs(raw)
            if (v > 20_000f) v / divisorIfMicro else if (v > 100f) v / 1000f else v
        } catch (_: Throwable) {
            0f
        }
    }
}
