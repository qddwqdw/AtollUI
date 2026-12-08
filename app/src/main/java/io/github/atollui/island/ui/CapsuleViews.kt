package io.github.atollui.island.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import kotlin.math.sin

/**
 * Pure obsidian / Apple-inspired specular-rim rounded pill drawable.
 * Zero blur-layer cost on Android 11 low-RAM devices while retaining depth and contrast.
 */
class ObsidianCapsuleDrawable(
    private var cornerRadiusPx: Float,
    private var glassyStyle: Boolean = false,
    private var accentColor: Int = 0xFF60A5FA.toInt(),
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val rectF = RectF()
    private var lastHeight = -1f
    private var lastStyle = !glassyStyle
    private var lastAccent = accentColor

    fun update(cornerRadiusPx: Float, glassyStyle: Boolean, accentColor: Int, density: Float) {
        this.cornerRadiusPx = cornerRadiusPx
        this.glassyStyle = glassyStyle
        this.accentColor = accentColor
        this.rimPaint.strokeWidth = (if (glassyStyle) 1.25f else 0.9f) * density
        invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rebuildShaders(bounds.height().toFloat())
    }

    private fun rebuildShaders(h: Float) {
        if (h <= 0f) return
        if (h == lastHeight && glassyStyle == lastStyle && accentColor == lastAccent) return
        lastHeight = h
        lastStyle = glassyStyle
        lastAccent = accentColor

        if (glassyStyle) {
            val topBg = blendColor(0xEB0D1017.toInt(), accentColor, 0.08f)
            val botBg = 0xF005070B.toInt()
            fillPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                topBg, botBg, Shader.TileMode.CLAMP
            )
            val topRim = blendColor(0x52FFFFFF, accentColor, 0.25f)
            val botRim = 0x18FFFFFF
            rimPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                topRim, botRim, Shader.TileMode.CLAMP
            )
        } else {
            fillPaint.shader = null
            fillPaint.color = 0xFF000000.toInt()
            val topRim = blendColor(0x36FFFFFF, accentColor, 0.20f)
            val botRim = 0x10FFFFFF
            rimPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                topRim, botRim, Shader.TileMode.CLAMP
            )
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        rebuildShaders(b.height().toFloat())
        val inset = rimPaint.strokeWidth * 0.5f
        rectF.set(inset, inset, b.width() - inset, b.height() - inset)
        val r = cornerRadiusPx.coerceAtMost(minOf(rectF.width(), rectF.height()) * 0.5f)
        canvas.drawRoundRect(rectF, r, r, fillPaint)
        canvas.drawRoundRect(rectF, r, r, rimPaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        rimPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        rimPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private fun blendColor(base: Int, tint: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val a = Color.alpha(base)
        val r = (Color.red(base) * inv + Color.red(tint) * ratio).toInt().coerceIn(0, 255)
        val g = (Color.green(base) * inv + Color.green(tint) * ratio).toInt().coerceIn(0, 255)
        val b = (Color.blue(base) * inv + Color.blue(tint) * ratio).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }
}

/**
 * Lightweight 4-bar equalizer waveform. Only ticks when playing, visible, and screen is ON.
 */
class WaveformView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF60A5FA.toInt()
    }
    private val barRect = RectF()
    private val phases = floatArrayOf(0.2f, 1.4f, 2.5f, 0.9f)
    private val speeds = floatArrayOf(4.2f, 5.8f, 4.9f, 3.7f)
    private var playing = false
    private var screenOn = true
    private var startNs = System.nanoTime()

    fun setState(color: Int, isPlaying: Boolean, isScreenOn: Boolean) {
        paint.color = color
        val shouldRun = isPlaying && isScreenOn && visibility == VISIBLE
        val wasRunning = playing && screenOn
        playing = isPlaying
        screenOn = isScreenOn
        if (shouldRun && !wasRunning) {
            startNs = System.nanoTime()
            postInvalidateOnAnimation()
        } else if (!shouldRun) {
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val barCount = 4
        val gap = w / (barCount * 2f + 1f)
        val barW = gap
        val tSec = if (playing && screenOn) (System.nanoTime() - startNs) / 1_000_000_000f else 0f

        for (i in 0 until barCount) {
            val frac = if (playing && screenOn) {
                0.28f + 0.68f * ((sin(tSec * speeds[i] + phases[i]) + 1f) * 0.5f)
            } else {
                0.25f + (i % 2) * 0.14f
            }
            val bh = (h * frac).coerceAtLeast(barW)
            val left = gap + i * (barW + gap)
            val top = (h - bh) * 0.5f
            barRect.set(left, top, left + barW, top + bh)
            canvas.drawRoundRect(barRect, barW * 0.5f, barW * 0.5f, paint)
        }

        if (playing && screenOn && visibility == VISIBLE) {
            postInvalidateOnAnimation()
        }
    }
}

/**
 * Rounded image container clipping icon/album art cleanly without allocating extra offscreen bitmaps.
 */
class RoundedIconView(context: Context) : View(context) {
    private var bitmap: android.graphics.Bitmap? = null
    private var fallbackColor: Int = 0xFF60A5FA.toInt()
    private val clipPath = Path()
    private val rectF = RectF()
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cornerFraction = 0.5f

    fun setContent(bmp: android.graphics.Bitmap?, accentColor: Int, circle: Boolean = true) {
        bitmap = bmp
        fallbackColor = accentColor
        cornerFraction = if (circle) 0.5f else 0.28f
        dotPaint.color = accentColor
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            rectF.set(0f, 0f, w, h)
            val r = minOf(w, h) * cornerFraction
            clipPath.reset()
            clipPath.addRoundRect(rectF, r, r, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawBitmap(bmp, null, rectF, bmpPaint)
            canvas.restore()
        } else {
            val r = minOf(w, h) * 0.28f
            canvas.drawCircle(w * 0.5f, h * 0.5f, r, dotPaint)
        }
    }
}
