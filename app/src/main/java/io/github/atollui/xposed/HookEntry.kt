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
