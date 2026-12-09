package io.github.atollui.ui

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import io.github.atollui.config.IslandConfig
import io.github.atollui.config.IslandIPC

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val icon: Drawable?,
)

data class SystemUiStatus(
    val active: Boolean = false,
    val sysuiPid: Int = -1,
    val version: String = "",
    val activeModules: String = "",
    val lastCheckedMs: Long = 0L,
)

class ConfigRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = openPrefs(appContext)

    fun loadConfig(): IslandConfig = IslandConfig.loadFromPrefs(prefs)

    fun saveAndPush(config: IslandConfig): IslandConfig {
        val clean = config.clamped()
        clean.saveToPrefs(prefs)
        pushConfigBroadcast(clean)
        return clean
    }

    fun pushConfigBroadcast(config: IslandConfig) {
        try {
            val intent = Intent(IslandIPC.ACTION_CONFIG_UPDATED).apply {
                setPackage(SYSTEM_UI_PKG)
                putExtra(IslandIPC.EXTRA_CONFIG_JSON, config.toJson())
            }
            appContext.sendBroadcast(intent)
        } catch (_: Throwable) {
        }
    }

    fun pingSystemUI() {
        try {
            val intent = Intent(IslandIPC.ACTION_PING).apply {
                setPackage(SYSTEM_UI_PKG)
            }
            appContext.sendBroadcast(intent)
        } catch (_: Throwable) {
        }
    }

    fun sendPreview(previewType: String) {
        try {
            val intent = Intent(IslandIPC.ACTION_PREVIEW).apply {
                setPackage(SYSTEM_UI_PKG)
                putExtra(IslandIPC.EXTRA_PREVIEW_TYPE, previewType)
            }
            appContext.sendBroadcast(intent)
        } catch (_: Throwable) {
        }
    }

    fun setAlignMode(active: Boolean, expanded: Boolean = false) {
        try {
            val intent = Intent(IslandIPC.ACTION_ALIGN_MODE).apply {
                setPackage(SYSTEM_UI_PKG)
                putExtra(IslandIPC.EXTRA_ALIGN_ACTIVE, active)
                putExtra(IslandIPC.EXTRA_ALIGN_EXPANDED, expanded)
            }
            appContext.sendBroadcast(intent)
        } catch (_: Throwable) {
        }
    }

    fun loadInstalledApps(): List<InstalledAppInfo> {
        val pm = appContext.packageManager
        val list = try {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
        } catch (_: Throwable) {
            emptyList()
        }
        return list.asSequence()
            .filter { it.packageName != appContext.packageName && it.packageName != SYSTEM_UI_PKG }
            .filter {
                val sys = (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                !sys || pm.getLaunchIntentForPackage(it.packageName) != null
            }
            .map { info ->
                val label = try {
                    pm.getApplicationLabel(info).toString()
                } catch (_: Throwable) {
                    info.packageName
                }
                val icon = try {
                    pm.getApplicationIcon(info)
                } catch (_: Throwable) {
                    null
                }
                InstalledAppInfo(
                    packageName = info.packageName,
                    label = label,
                    isSystemApp = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    icon = icon,
                )
            }
            .sortedWith(compareBy<InstalledAppInfo> { it.isSystemApp }.thenBy { it.label.lowercase() })
            .toList()
    }

    companion object {
        private const val SYSTEM_UI_PKG = "com.android.systemui"

        @Suppress("DEPRECATION", "WorldReadableFiles")
        private fun openPrefs(context: Context): SharedPreferences {
            return try {
                context.getSharedPreferences(IslandIPC.PREFS_NAME, Context.MODE_WORLD_READABLE)
            } catch (_: SecurityException) {
                context.getSharedPreferences(IslandIPC.PREFS_NAME, Context.MODE_PRIVATE)
            }
        }
    }
}
