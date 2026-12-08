package io.github.atollui.island.util

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon

object BitmapUtils {

    fun fromIcon(context: Context, icon: Icon?, targetPackage: String?, maxSizePx: Int = 72): Bitmap? {
        if (icon != null) {
            try {
                val resCtx = if (!targetPackage.isNullOrBlank()) {
                    try {
                        context.createPackageContext(targetPackage, Context.CONTEXT_IGNORE_SECURITY)
                    } catch (_: Throwable) {
                        context
                    }
                } else {
                    context
                }
                val d = icon.loadDrawable(resCtx) ?: icon.loadDrawable(context)
                if (d != null) return toCappedBitmap(d, maxSizePx)
            } catch (_: Throwable) {
            }
        }
        return fromAppPackage(context, targetPackage, maxSizePx)
    }

    fun fromAppPackage(context: Context, packageName: String?, maxSizePx: Int = 72): Bitmap? {
        if (packageName.isNullOrBlank()) return null
        return try {
            val d = context.packageManager.getApplicationIcon(packageName)
            toCappedBitmap(d, maxSizePx)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Throwable) {
            null
        }
    }

    fun downscaleBitmap(src: Bitmap?, maxSizePx: Int = 96): Bitmap? {
        if (src == null || src.isRecycled) return null
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return null
        if (w <= maxSizePx && h <= maxSizePx) {
            return if (src.config == Bitmap.Config.ARGB_8888) src else src.copy(Bitmap.Config.ARGB_8888, false)
        }
        val ratio = maxSizePx.toFloat() / maxOf(w, h).toFloat()
        val nw = (w * ratio).toInt().coerceAtLeast(1)
        val nh = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, nw, nh, true)
    }

    fun toCappedBitmap(drawable: Drawable, maxSizePx: Int = 72): Bitmap? {
        return try {
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                return downscaleBitmap(drawable.bitmap, maxSizePx)
            }
            val iw = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxSizePx
            val ih = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxSizePx
            val scale = minOf(1f, maxSizePx.toFloat() / maxOf(iw, ih).toFloat())
            val w = (iw * scale).toInt().coerceAtLeast(1)
            val h = (ih * scale).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    fun extractAccentColor(bitmap: Bitmap?, fallback: Int = 0xFF60A5FA.toInt()): Int {
        if (bitmap == null || bitmap.isRecycled) return fallback
        return try {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return fallback
            val stepX = maxOf(1, w / 8)
            val stepY = maxOf(1, h / 8)
            var bestColor = fallback
            var bestScore = -1f
            val hsv = FloatArray(3)
            var y = 0
            while (y < h) {
                var x = 0
                while (x < w) {
                    val px = bitmap.getPixel(x, y)
                    if (Color.alpha(px) > 180) {
                        Color.colorToHSV(px, hsv)
                        val sat = hsv[1]
                        val valB = hsv[2]
                        if (valB in 0.25f..0.95f) {
                            val score = sat * 1.6f + valB * 0.4f
                            if (score > bestScore) {
                                bestScore = score
                                // Boost readability on dark obsidian surface
                                hsv[1] = hsv[1].coerceAtLeast(0.45f)
                                hsv[2] = hsv[2].coerceAtLeast(0.68f)
                                bestColor = Color.HSVToColor(hsv)
                            }
                        }
                    }
                    x += stepX
                }
                y += stepY
            }
            bestColor
        } catch (_: Throwable) {
            fallback
        }
    }

    fun resolveAppLabel(context: Context, packageName: String?): String {
        if (packageName.isNullOrBlank()) return ""
        return try {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        } catch (_: Throwable) {
            packageName
        }
    }
}
