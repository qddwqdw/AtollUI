package io.github.atollui.config

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

object IslandIPC {
    const val PACKAGE_NAME = "io.github.atollui"
    const val PREFS_NAME = "atoll_ui_prefs"
    const val KEY_CONFIG_JSON = "config_json"
    const val ACTION_CONFIG_UPDATED = "io.github.atollui.ACTION_CONFIG_UPDATED"
    const val ACTION_PING = "io.github.atollui.ACTION_PING"
    const val ACTION_PONG = "io.github.atollui.ACTION_PONG"
    const val ACTION_PREVIEW = "io.github.atollui.ACTION_PREVIEW"
    const val ACTION_ALIGN_MODE = "io.github.atollui.ACTION_ALIGN_MODE"

    const val EXTRA_CONFIG_JSON = "config_json"
    const val EXTRA_PREVIEW_TYPE = "preview_type"
    const val EXTRA_ALIGN_ACTIVE = "align_active"
    const val EXTRA_ALIGN_EXPANDED = "align_expanded"
    const val EXTRA_PID = "sysui_pid"
    const val EXTRA_VERSION = "mod_version"
    const val EXTRA_ACTIVE_MODULES = "active_modules"

    const val MOD_VERSION = "2.0.1"
}

data class IslandConfig(
    val enabled: Boolean = true,
    // Independent feature modules
    val moduleNotification: Boolean = true,
    val moduleMedia: Boolean = true,
    val moduleSystemState: Boolean = true,
    val sysCharging: Boolean = true,
    val sysBluetooth: Boolean = true,
    val sysRinger: Boolean = true,
    val moduleLiveActivity: Boolean = true,
    val liveTimer: Boolean = true,
    val liveCall: Boolean = true,
    val liveRecording: Boolean = true,
    val liveDownload: Boolean = true,
    // Notification settings
    val notifTimeoutMs: Long = 4500L,
    val hideContentOnLockscreen: Boolean = false,
    val filterMode: String = "blacklist", // "all", "blacklist", "whitelist"
    val filteredPackages: Set<String> = emptySet(),
    val autoExpandPackages: Set<String> = emptySet(),
    // Media settings
    val mediaDynamicColor: Boolean = true,
    val mediaShowProgress: Boolean = true,
    // Appearance & compact cutout geometry
    val cutoutPreset: Int = 1, // 0=Left, 1=Center, 2=Right
    val offsetXdp: Int = 0, // horizontal fine offset relative to cutoutPreset anchor (-150..150 dp)
    val offsetYdp: Int = 8,
    // Width (dp) reserved for the physical camera punch-hole (left/center/right)
    val cutoutAvoidDp: Int = 34,
    // Pill size deltas relative to base pillWidthDp x pillHeightDp
    val sizeAddXdp: Int = 0,
    val sizeAddYdp: Int = 0,
    val pillWidthDp: Int = 145,
    val pillHeightDp: Int = 40,
    // Expanded capsule geometry
    val expandedOffsetXdp: Int = 0, // horizontal fine offset when expanded (-120..120 dp)
    val expandedOffsetYdp: Int = 8, // distance from top edge when expanded (0..160 dp)
    val expandedWidthAddDp: Int = 0, // width delta relative to adaptive base width (-120..80 dp)
    val expandedHeightAddDp: Int = 0, // height delta relative to card content height (-40..120 dp)
    val expandedRadiusDp: Int = 32,
    val capsuleStyle: Int = 0, // 0=Obsidian, 1=Translucent Specular
    val springPreset: Int = 1, // 0=Snappy, 1=Apple Fluid, 2=Playful
    val hapticFeedback: Boolean = true,
    val showOnLockscreen: Boolean = false,
    val hideInLandscape: Boolean = true,
    val autoHideInForegroundApp: Boolean = true,
    val hideOnNotificationShade: Boolean = true,
    // App theme
    val themeMode: Int = 0, // 0=System, 1=Light, 2=Dark, 3=Monet
) {
    fun clamped(): IslandConfig {
        val normalizedFilter = when (filterMode) {
            "all", "blacklist", "whitelist" -> filterMode
            else -> "blacklist"
        }
        return copy(
            notifTimeoutMs = notifTimeoutMs.coerceIn(2000L, 10000L),
            filterMode = normalizedFilter,
            cutoutPreset = cutoutPreset.coerceIn(0, 2),
            offsetXdp = offsetXdp.coerceIn(-150, 150),
            offsetYdp = offsetYdp.coerceIn(0, 60),
            cutoutAvoidDp = cutoutAvoidDp.coerceIn(0, 60),
            sizeAddXdp = sizeAddXdp.coerceIn(-40, 80),
            sizeAddYdp = sizeAddYdp.coerceIn(-10, 40),
            pillWidthDp = pillWidthDp.coerceIn(100, 260),
            pillHeightDp = pillHeightDp.coerceIn(32, 90),
            expandedOffsetXdp = expandedOffsetXdp.coerceIn(-120, 120),
            expandedOffsetYdp = expandedOffsetYdp.coerceIn(0, 160),
            expandedWidthAddDp = expandedWidthAddDp.coerceIn(-120, 80),
            expandedHeightAddDp = expandedHeightAddDp.coerceIn(-40, 120),
            expandedRadiusDp = expandedRadiusDp.coerceIn(18, 46),
            capsuleStyle = capsuleStyle.coerceIn(0, 1),
            springPreset = springPreset.coerceIn(0, 2),
            themeMode = themeMode.coerceIn(0, 3),
        )
    }

    fun isPackageAllowed(pkg: String): Boolean {
        if (pkg.isBlank() || pkg == IslandIPC.PACKAGE_NAME || pkg == "com.android.systemui") {
            return false
        }
        return when (filterMode) {
            "all" -> true
            "whitelist" -> pkg in filteredPackages
            else -> pkg !in filteredPackages
        }
    }

    fun shouldAutoExpand(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        return pkg in autoExpandPackages
    }

    fun activeModuleSummary(): String {
        if (!enabled) return "已关闭"
        val list = ArrayList<String>(4)
        if (moduleNotification) list.add("通知")
        if (moduleMedia) list.add("媒体")
        if (moduleSystemState && (sysCharging || sysBluetooth || sysRinger)) list.add("状态")
        if (moduleLiveActivity && (liveTimer || liveCall || liveRecording || liveDownload)) list.add("实时活动")
        return if (list.isEmpty()) "无激活模块" else list.joinToString(" · ")
    }

    fun toJson(): String {
        val c = clamped()
        val obj = JSONObject()
        obj.put("enabled", c.enabled)
        obj.put("moduleNotification", c.moduleNotification)
        obj.put("moduleMedia", c.moduleMedia)
        obj.put("moduleSystemState", c.moduleSystemState)
        obj.put("sysCharging", c.sysCharging)
        obj.put("sysBluetooth", c.sysBluetooth)
        obj.put("sysRinger", c.sysRinger)
        obj.put("moduleLiveActivity", c.moduleLiveActivity)
        obj.put("liveTimer", c.liveTimer)
        obj.put("liveCall", c.liveCall)
        obj.put("liveRecording", c.liveRecording)
        obj.put("liveDownload", c.liveDownload)
        obj.put("notifTimeoutMs", c.notifTimeoutMs)
        obj.put("hideContentOnLockscreen", c.hideContentOnLockscreen)
        obj.put("filterMode", c.filterMode)
        val arr = JSONArray()
        c.filteredPackages.sorted().forEach { arr.put(it) }
        obj.put("filteredPackages", arr)
        val autoArr = JSONArray()
        c.autoExpandPackages.sorted().forEach { autoArr.put(it) }
        obj.put("autoExpandPackages", autoArr)
        obj.put("mediaDynamicColor", c.mediaDynamicColor)
        obj.put("mediaShowProgress", c.mediaShowProgress)
        obj.put("cutoutPreset", c.cutoutPreset)
        obj.put("offsetXdp", c.offsetXdp)
        obj.put("offsetYdp", c.offsetYdp)
        obj.put("cutoutAvoidDp", c.cutoutAvoidDp)
        obj.put("sizeAddXdp", c.sizeAddXdp)
        obj.put("sizeAddYdp", c.sizeAddYdp)
        obj.put("pillWidthDp", c.pillWidthDp)
        obj.put("pillHeightDp", c.pillHeightDp)
        obj.put("expandedOffsetXdp", c.expandedOffsetXdp)
        obj.put("expandedOffsetYdp", c.expandedOffsetYdp)
        obj.put("expandedWidthAddDp", c.expandedWidthAddDp)
        obj.put("expandedHeightAddDp", c.expandedHeightAddDp)
        obj.put("expandedRadiusDp", c.expandedRadiusDp)
        obj.put("capsuleStyle", c.capsuleStyle)
        obj.put("springPreset", c.springPreset)
        obj.put("hapticFeedback", c.hapticFeedback)
        obj.put("showOnLockscreen", c.showOnLockscreen)
        obj.put("hideInLandscape", c.hideInLandscape)
        obj.put("autoHideInForegroundApp", c.autoHideInForegroundApp)
        obj.put("hideOnNotificationShade", c.hideOnNotificationShade)
        obj.put("themeMode", c.themeMode)
        return obj.toString()
    }

    fun saveToPrefs(prefs: SharedPreferences) {
        val c = clamped()
        prefs.edit()
            .putString(IslandIPC.KEY_CONFIG_JSON, c.toJson())
            .putBoolean("enabled", c.enabled)
            .apply()
    }

    companion object {
        private fun parseStringSet(obj: JSONObject, key: String): Set<String> {
            val out = LinkedHashSet<String>()
            val arr = obj.optJSONArray(key)
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "").trim()
                    if (s.isNotEmpty()) out.add(s)
                }
            }
            return out
        }

        fun fromJson(raw: String?): IslandConfig {
            if (raw.isNullOrBlank()) return IslandConfig()
            return try {
                val obj = JSONObject(raw)
                val def = IslandConfig()
                val parsedOffsetY = obj.optInt("offsetYdp", def.offsetYdp)
                IslandConfig(
                    enabled = obj.optBoolean("enabled", def.enabled),
                    moduleNotification = obj.optBoolean("moduleNotification", def.moduleNotification),
                    moduleMedia = obj.optBoolean("moduleMedia", def.moduleMedia),
                    moduleSystemState = obj.optBoolean("moduleSystemState", def.moduleSystemState),
                    sysCharging = obj.optBoolean("sysCharging", def.sysCharging),
                    sysBluetooth = obj.optBoolean("sysBluetooth", def.sysBluetooth),
                    sysRinger = obj.optBoolean("sysRinger", def.sysRinger),
                    moduleLiveActivity = obj.optBoolean("moduleLiveActivity", def.moduleLiveActivity),
                    liveTimer = obj.optBoolean("liveTimer", def.liveTimer),
                    liveCall = obj.optBoolean("liveCall", def.liveCall),
                    liveRecording = obj.optBoolean("liveRecording", def.liveRecording),
                    liveDownload = obj.optBoolean("liveDownload", def.liveDownload),
                    notifTimeoutMs = obj.optLong("notifTimeoutMs", def.notifTimeoutMs),
                    hideContentOnLockscreen = obj.optBoolean("hideContentOnLockscreen", def.hideContentOnLockscreen),
                    filterMode = obj.optString("filterMode", def.filterMode),
                    filteredPackages = parseStringSet(obj, "filteredPackages"),
                    autoExpandPackages = parseStringSet(obj, "autoExpandPackages"),
                    mediaDynamicColor = obj.optBoolean("mediaDynamicColor", def.mediaDynamicColor),
                    mediaShowProgress = obj.optBoolean("mediaShowProgress", def.mediaShowProgress),
                    cutoutPreset = obj.optInt("cutoutPreset", def.cutoutPreset),
                    offsetXdp = obj.optInt("offsetXdp", def.offsetXdp),
                    offsetYdp = parsedOffsetY,
                    cutoutAvoidDp = obj.optInt("cutoutAvoidDp", def.cutoutAvoidDp),
                    sizeAddXdp = obj.optInt("sizeAddXdp", def.sizeAddXdp),
                    sizeAddYdp = obj.optInt("sizeAddYdp", def.sizeAddYdp),
                    pillWidthDp = obj.optInt("pillWidthDp", def.pillWidthDp),
                    pillHeightDp = obj.optInt("pillHeightDp", def.pillHeightDp),
                    expandedOffsetXdp = obj.optInt("expandedOffsetXdp", def.expandedOffsetXdp),
                    expandedOffsetYdp = if (obj.has("expandedOffsetYdp")) obj.optInt("expandedOffsetYdp", def.expandedOffsetYdp) else parsedOffsetY,
                    expandedWidthAddDp = obj.optInt("expandedWidthAddDp", def.expandedWidthAddDp),
                    expandedHeightAddDp = obj.optInt("expandedHeightAddDp", def.expandedHeightAddDp),
                    expandedRadiusDp = obj.optInt("expandedRadiusDp", def.expandedRadiusDp),
                    capsuleStyle = obj.optInt("capsuleStyle", def.capsuleStyle),
                    springPreset = obj.optInt("springPreset", def.springPreset),
                    hapticFeedback = obj.optBoolean("hapticFeedback", def.hapticFeedback),
                    showOnLockscreen = obj.optBoolean("showOnLockscreen", def.showOnLockscreen),
                    hideInLandscape = obj.optBoolean("hideInLandscape", def.hideInLandscape),
                    autoHideInForegroundApp = obj.optBoolean("autoHideInForegroundApp", def.autoHideInForegroundApp),
                    hideOnNotificationShade = obj.optBoolean("hideOnNotificationShade", def.hideOnNotificationShade),
                    themeMode = obj.optInt("themeMode", def.themeMode),
                ).clamped()
            } catch (_: Throwable) {
                IslandConfig()
            }
        }

        fun loadFromPrefs(prefs: SharedPreferences?): IslandConfig {
            if (prefs == null) return IslandConfig()
            val raw = prefs.getString(IslandIPC.KEY_CONFIG_JSON, null)
            return fromJson(raw)
        }
    }
}
