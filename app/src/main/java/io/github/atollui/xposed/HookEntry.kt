package io.github.atollui.xposed

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.concurrent.atomic.AtomicBoolean

class HookEntry : IXposedHookLoadPackage {

    private val hookInstalled = AtomicBoolean(false)

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam?) {
        if (lpparam == null) return
        if (lpparam.packageName != SYSTEM_UI_PKG || lpparam.processName != SYSTEM_UI_PKG) {
            return
        }
        if (!hookInstalled.compareAndSet(false, true)) return

        XposedBridge.log("$TAG Hooking SystemUI process (${lpparam.appInfo?.sourceDir})")
        hookApplicationCreate()
        hookNotificationListener(lpparam.classLoader)
        hookNotificationEntryManager(lpparam.classLoader)
        hookNotificationShade(lpparam.classLoader)
        hookTaskStackChanges(lpparam.classLoader)
    }

    private fun hookApplicationCreate() {
        try {
            XposedHelpers.findAndHookMethod(
                Application::class.java,
                "onCreate",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val app = param.thisObject as? Application ?: return
                        if (app.packageName != SYSTEM_UI_PKG) return
                        Handler(Looper.getMainLooper()).postDelayed({
                            IslandEngine.init(app)
                        }, 2200L)
                    }
                },
            )
        } catch (t: Throwable) {
            XposedBridge.log("$TAG hookApplicationCreate failed: ${t.message}")
        }
    }

    private fun hookNotificationListener(cl: ClassLoader) {
        val cls = XposedHelpers.findClassIfExists(
            "com.android.systemui.statusbar.NotificationListener",
            cl,
        ) ?: return

        try {
            XposedBridge.hookAllMethods(
                cls,
                "onNotificationPosted",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val sbn = extractSbn(param.args) ?: return
                        IslandEngine.onNotificationPosted(sbn)
                    }
                },
            )
            XposedBridge.hookAllMethods(
                cls,
                "onNotificationRemoved",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val sbn = extractSbn(param.args) ?: return
                        IslandEngine.onNotificationRemoved(sbn)
                    }
                },
            )
            XposedBridge.log("$TAG Hooked NotificationListener in SystemUI")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG hookNotificationListener error: ${t.message}")
        }
    }

    private fun hookNotificationEntryManager(cl: ClassLoader) {
        val cls = XposedHelpers.findClassIfExists(
            "com.android.systemui.statusbar.notification.NotificationEntryManager",
            cl,
        ) ?: return

        try {
            XposedBridge.hookAllMethods(
                cls,
                "addNotification",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val sbn = extractSbn(param.args) ?: return
                        IslandEngine.onNotificationPosted(sbn)
                    }
                },
            )
            XposedBridge.hookAllMethods(
                cls,
                "updateNotification",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val sbn = extractSbn(param.args) ?: return
                        IslandEngine.onNotificationPosted(sbn)
                    }
                },
            )
            XposedBridge.hookAllMethods(
                cls,
                "removeNotification",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val sbn = extractSbn(param.args) ?: return
                        IslandEngine.onNotificationRemoved(sbn)
                    }
                },
            )
            XposedBridge.log("$TAG Hooked NotificationEntryManager fallback in SystemUI")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG hookNotificationEntryManager error: ${t.message}")
        }
    }

    /**
     * Hooks SystemUI notification shade expansion/collapse across Android 9-15 (including ColorOS/HyperOS).
     */
    private fun hookNotificationShade(cl: ClassLoader) {
        // 1. NotificationShadeWindowControllerImpl / StatusBarWindowController: setPanelExpanded(boolean)
        val shadeWinClasses = arrayOf(
            "com.android.systemui.shade.NotificationShadeWindowControllerImpl",
            "com.android.systemui.statusbar.phone.NotificationShadeWindowControllerImpl",
            "com.android.systemui.statusbar.phone.NotificationShadeWindowController",
            "com.android.systemui.statusbar.phone.StatusBarWindowController",
        )
        for (name in shadeWinClasses) {
            val cls = XposedHelpers.findClassIfExists(name, cl) ?: continue
            try {
                XposedBridge.hookAllMethods(
                    cls,
                    "setPanelExpanded",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val expanded = param.args?.firstOrNull() as? Boolean ?: return
                            IslandEngine.onNotificationShadeChanged(expanded)
                        }
                    },
                )
                XposedBridge.log("$TAG Hooked shade setPanelExpanded on $name")
            } catch (_: Throwable) {
            }
        }

        // 2. StatusBar / CentralSurfacesImpl: makeExpandedVisible / makeExpandedInvisible
        val sbClasses = arrayOf(
            "com.android.systemui.statusbar.phone.CentralSurfacesImpl",
            "com.android.systemui.statusbar.phone.StatusBar",
        )
        for (name in sbClasses) {
            val cls = XposedHelpers.findClassIfExists(name, cl) ?: continue
            try {
                XposedBridge.hookAllMethods(
                    cls,
                    "makeExpandedVisible",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            IslandEngine.onNotificationShadeChanged(true)
                        }
                    },
                )
                XposedBridge.hookAllMethods(
                    cls,
                    "makeExpandedInvisible",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            IslandEngine.onNotificationShadeChanged(false)
                        }
                    },
                )
                XposedBridge.log("$TAG Hooked shade makeExpanded on $name")
            } catch (_: Throwable) {
            }
        }

        // 3. ShadeExpansionStateManager (Android 13-15): updateStateInternal(int)
        val expMgrClasses = arrayOf(
            "com.android.systemui.shade.ShadeExpansionStateManager",
            "com.android.systemui.statusbar.phone.panelstate.PanelExpansionStateManager",
        )
        for (name in expMgrClasses) {
            val cls = XposedHelpers.findClassIfExists(name, cl) ?: continue
            try {
                XposedBridge.hookAllMethods(
                    cls,
                    "updateStateInternal",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val state = param.args?.firstOrNull() as? Int ?: return
                            // STATE_CLOSED = 0, STATE_OPENING = 1, STATE_OPEN = 2
                            IslandEngine.onNotificationShadeChanged(state != 0)
                        }
                    },
                )
                XposedBridge.log("$TAG Hooked shade updateStateInternal on $name")
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Hooks SystemUI's TaskStackChangeListeners so foreground app switches are detected immediately
     * without polling or requiring Accessibility / UsageStats permissions.
     */
    private fun hookTaskStackChanges(cl: ClassLoader) {
        val candidates = arrayOf(
            "com.android.systemui.shared.system.TaskStackChangeListeners\$Impl",
            "com.android.systemui.shared.system.TaskStackChangeListeners",
        )
        val methods = arrayOf("onTaskStackChanged", "onTaskMovedToFront", "onActivityPinned")
        for (name in candidates) {
            val cls = XposedHelpers.findClassIfExists(name, cl) ?: continue
            var hookedAny = false
            for (m in methods) {
                try {
                    XposedBridge.hookAllMethods(
                        cls,
                        m,
                        object : XC_MethodHook() {
                            override fun afterHookedMethod(param: MethodHookParam) {
                                IslandEngine.onTaskStackChanged()
                            }
                        },
                    )
                    hookedAny = true
                } catch (_: Throwable) {
                }
            }
            if (hookedAny) {
                XposedBridge.log("$TAG Hooked task stack listener on $name")
            }
        }
    }

    private fun extractSbn(args: Array<Any?>?): StatusBarNotification? {
        if (args == null) return null
        for (arg in args) {
            if (arg is StatusBarNotification) return arg
        }
        // Fallback: NotificationEntry wrapper in newer AOSP/ColorOS versions
        for (arg in args) {
            if (arg == null) continue
            try {
                val m = arg.javaClass.getMethod("getSbn")
                val res = m.invoke(arg)
                if (res is StatusBarNotification) return res
            } catch (_: Throwable) {
            }
            try {
                val f = arg.javaClass.getDeclaredField("notification")
                f.isAccessible = true
                val res = f.get(arg)
                if (res is StatusBarNotification) return res
            } catch (_: Throwable) {
            }
        }
        return null
    }

    companion object {
        private const val TAG = "[AtollUI]"
        private const val SYSTEM_UI_PKG = "com.android.systemui"
    }
}
