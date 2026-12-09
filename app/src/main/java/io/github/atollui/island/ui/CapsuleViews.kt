package io.github.atollui.island.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure obsidian / Apple-inspired specular-rim rounded pill drawable.
 * Style 0 (Obsidian): pure solid #FF000000 fill with zero visible border.
 * Style 1 (Translucent Specular): subtle dark gradient + specular top/bottom rim highlights.
 * Align Mode: adds a high-contrast border, slate tint, and subtle camera cutout guide so the
 * island remains clearly distinguishable even against a pure black dark-mode background.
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
    private val alignBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFF38BDF8.toInt()
        strokeWidth = 3f
    }
    private val cutoutGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x9938BDF8.toInt()
        strokeWidth = 2f
    }
    private val rectF = RectF()
    private var lastHeight = -1f
    private var lastStyle = !glassyStyle
    private var lastAccent = accentColor
    private var alignHighlight = false
    private var cutoutPreset = 1
    private var cutoutAvoidPx = 0f
    private var currentDensity = 3f

    fun update(
        cornerRadiusPx: Float,
        glassyStyle: Boolean,
        accentColor: Int,
        density: Float,
        alignHighlight: Boolean = false,
        cutoutPreset: Int = 1,
        cutoutAvoidPx: Float = 0f,
    ) {
        this.cornerRadiusPx = cornerRadiusPx
        this.glassyStyle = glassyStyle
        this.accentColor = accentColor
        this.currentDensity = density
        this.alignHighlight = alignHighlight
        this.cutoutPreset = cutoutPreset
        this.cutoutAvoidPx = cutoutAvoidPx
        this.rimPaint.strokeWidth = 1.2f * density
        this.alignBorderPaint.strokeWidth = 1.8f * density
        this.cutoutGuidePaint.strokeWidth = 1.2f * density
        this.cutoutGuidePaint.pathEffect = DashPathEffect(floatArrayOf(3.5f * density, 3f * density), 0f)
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
                topBg, botBg, Shader.TileMode.CLAMP,
            )
            val topRim = blendColor(0x52FFFFFF, accentColor, 0.25f)
            val botRim = 0x18FFFFFF
            rimPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                topRim, botRim, Shader.TileMode.CLAMP,
            )
        } else {
            fillPaint.shader = null
            fillPaint.color = 0xFF000000.toInt()
            rimPaint.shader = null
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        rebuildShaders(b.height().toFloat())

        if (alignHighlight) {
            // High-contrast slate fill + bright cyan border so the island stands out on pure black
            val inset = alignBorderPaint.strokeWidth * 0.5f
            rectF.set(inset, inset, b.width() - inset, b.height() - inset)
            val r = cornerRadiusPx.coerceAtMost(minOf(rectF.width(), rectF.height()) * 0.5f)
            val prevShader = fillPaint.shader
            val prevColor = fillPaint.color
            fillPaint.shader = null
            fillPaint.color = 0xF21A202E.toInt()
            canvas.drawRoundRect(rectF, r, r, fillPaint)
            fillPaint.shader = prevShader
            fillPaint.color = prevColor
            canvas.drawRoundRect(rectF, r, r, alignBorderPaint)

            // Draw subtle dashed camera-cutout avoidance indicator
            if (cutoutAvoidPx > 4f * currentDensity) {
                val holeDia = cutoutAvoidPx.coerceAtMost(b.height() * 0.72f)
                val radius = holeDia * 0.5f
                val cy = b.height() * 0.5f
                val cx = when (cutoutPreset) {
                    0 -> (6f * currentDensity + radius).coerceAtMost(b.width() * 0.5f)
                    2 -> (b.width() - 6f * currentDensity - radius).coerceAtLeast(b.width() * 0.5f)
                    else -> b.width() * 0.5f
                }
                canvas.drawCircle(cx, cy, radius, cutoutGuidePaint)
            }
            return
        }

        if (glassyStyle) {
            val inset = rimPaint.strokeWidth * 0.5f
            rectF.set(inset, inset, b.width() - inset, b.height() - inset)
            val r = cornerRadiusPx.coerceAtMost(minOf(rectF.width(), rectF.height()) * 0.5f)
            canvas.drawRoundRect(rectF, r, r, fillPaint)
            canvas.drawRoundRect(rectF, r, r, rimPaint)
        } else {
            rectF.set(0f, 0f, b.width().toFloat(), b.height().toFloat())
            val r = cornerRadiusPx.coerceAtMost(minOf(rectF.width(), rectF.height()) * 0.5f)
            canvas.drawRoundRect(rectF, r, r, fillPaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        rimPaint.alpha = alpha
        alignBorderPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        rimPaint.colorFilter = colorFilter
        alignBorderPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        fun blendColor(base: Int, tint: Int, ratio: Float): Int {
            val inv = 1f - ratio
            val a = Color.alpha(base)
            val r = (Color.red(base) * inv + Color.red(tint) * ratio).toInt().coerceIn(0, 255)
            val g = (Color.green(base) * inv + Color.green(tint) * ratio).toInt().coerceIn(0, 255)
            val b = (Color.blue(base) * inv + Color.blue(tint) * ratio).toInt().coerceIn(0, 255)
            return Color.argb(a, r, g, b)
        }
    }
}

/**
 * 6-bar rounded-cap equalizer visualizer with 3-stop horizontal gradient.
 * Ticks smoothly only when playing, visible, and screen is ON.
 */
class WaveformView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF60A5FA.toInt()
    }
    private val barRect = RectF()
    private val phases = floatArrayOf(0.2f, 1.3f, 2.6f, 0.8f, 2.0f, 3.1f)
    private val speeds = floatArrayOf(4.2f, 5.9f, 6.7f, 5.3f, 6.2f, 4.5f)
    private var playing = false
    private var screenOn = true
    private var startNs = System.nanoTime()
    private var accent = 0xFF60A5FA.toInt()
    private var lastWidth = 0

    fun setState(color: Int, isPlaying: Boolean, isScreenOn: Boolean) {
        val colorChanged = accent != color
        accent = color
        if (colorChanged || lastWidth != width) {
            updateShader()
        }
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

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateShader()
    }

    private fun updateShader() {
        val w = width.toFloat()
        lastWidth = width
        if (w <= 0f) {
            paint.shader = null
            paint.color = accent
            return
        }
        val dimEdge = ObsidianCapsuleDrawable.blendColor(accent and 0x00FFFFFF or 0xFF000000.toInt(), 0xFF1F2937.toInt(), 0.35f)
        paint.shader = LinearGradient(
            0f, 0f, w, 0f,
            intArrayOf(dimEdge, accent, dimEdge),
            floatArrayOf(0.1f, 0.5f, 0.9f),
            Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (paint.shader == null) updateShader()

        val barCount = 6
        val cellW = w / barCount
        val barW = (cellW * 0.62f).coerceAtLeast(1.8f)
        val tSec = if (playing && screenOn) (System.nanoTime() - startNs) / 1_000_000_000f else 0f

        for (i in 0 until barCount) {
            val frac = if (playing && screenOn) {
                val harmonic = (sin(tSec * speeds[i] + phases[i]) * 0.5f + 0.5f)
                val envelope = 0.72f + 0.28f * sin(tSec * 2.3f + i * 0.9f)
                (0.24f + 0.72f * harmonic * envelope).coerceIn(0.22f, 0.96f)
            } else {
                when (i) {
                    2, 3 -> 0.58f
                    1, 4 -> 0.40f
                    else -> 0.24f
                }
            }
            val bh = (h * frac).coerceAtLeast(barW)
            val left = i * cellW + (cellW - barW) * 0.5f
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
 * Clean pill progress bar with optional interactive touch scrubbing.
 */
class CapsuleProgressView(context: Context) : View(context) {
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x33FFFFFF
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val rectF = RectF()
    private var maxVal: Int = 100
    private var progressVal: Int = 0

    var seekable: Boolean = false
    var barHeightPx: Float = 0f
    var isScrubbing: Boolean = false
        private set
    var onSeekChanged: ((progress: Int, fromUser: Boolean) -> Unit)? = null
    var onSeekCommitted: ((progress: Int) -> Unit)? = null

    fun setProgressState(progress: Int, max: Int = 100, color: Int = Color.WHITE) {
        val clampedMax = max.coerceAtLeast(1)
        val clampedProg = progress.coerceIn(0, clampedMax)
        if (isScrubbing) {
            maxVal = clampedMax
            fillPaint.color = color
            return
        }
        if (maxVal == clampedMax && progressVal == clampedProg && fillPaint.color == color) return
        maxVal = clampedMax
        progressVal = clampedProg
        fillPaint.color = color
        invalidate()
    }

    private fun updateFromTouchX(x: Float) {
        val w = width.toFloat().coerceAtLeast(1f)
        val frac = (x / w).coerceIn(0f, 1f)
        val next = (frac * maxVal).roundToInt().coerceIn(0, maxVal)
        if (next != progressVal) {
            progressVal = next
            invalidate()
            onSeekChanged?.invoke(progressVal, true)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!seekable || !isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                isScrubbing = true
                updateFromTouchX(event.x)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromTouchX(event.x)
                return true
            }
            MotionEvent.ACTION_UP -> {
                updateFromTouchX(event.x)
                isScrubbing = false
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
                onSeekCommitted?.invoke(progressVal)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                isScrubbing = false
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val baseBarH = if (barHeightPx > 0f) barHeightPx.coerceAtMost(h) else h
        val drawBarH = if (isScrubbing) (baseBarH * 1.55f).coerceAtMost(h) else baseBarH
        val top = (h - drawBarH) * 0.5f
        val bottom = top + drawBarH
        val r = drawBarH * 0.5f
        rectF.set(0f, top, w, bottom)
        canvas.drawRoundRect(rectF, r, r, trackPaint)

        val frac = progressVal.toFloat() / maxVal.toFloat()
        if (frac > 0f) {
            val fillW = (w * frac).coerceAtLeast(drawBarH).coerceAtMost(w)
            rectF.set(0f, top, fillW, bottom)
            canvas.drawRoundRect(rectF, r, r, fillPaint)
        }
        if (isScrubbing) {
            val thumbR = (drawBarH * 0.85f).coerceAtMost(h * 0.45f)
            val cx = (w * frac).coerceIn(thumbR, (w - thumbR).coerceAtLeast(thumbR))
            canvas.drawCircle(cx, h * 0.5f, thumbR, thumbPaint)
        }
    }
}
