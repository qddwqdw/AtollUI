package io.github.atollui.island.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.view.View

/**
 * Unified v2.1 borderless OLED vector icon identifiers for AtollUI.
 * On the black Dynamic Island capsule, all icons render as pure background-free, borderless
 * luminous glyphs; charging & battery states use circular progress rings matching download progress.
 */
enum class IslandIconType {
    NONE,
    BATTERY_CHARGING,
    BATTERY_FULL,
    BATTERY_LOW,
    BATTERY_DISCHARGING,
    CHARGING_BOLT_CIRCLE,
    BATTERY_CIRCLE,
    BLUETOOTH_PILL,
    HEADPHONES,
    RINGER_SILENT,
    RINGER_VIBRATE,
    RINGER_SOUND,
    DND_MOON,
    MUSIC_FALLBACK,
    WAVEFORM_STATIC,
    MEDIA_PREV,
    MEDIA_PLAY,
    MEDIA_PAUSE,
    MEDIA_NEXT,
    CONTACT_DUMMY,
    CALL_HANDSET,
    CALL_ANSWER_CIRCLE,
    CALL_HANGUP_CIRCLE,
    CALL_MUTE_CIRCLE,
    CALL_SPEAKER_CIRCLE,
    NOTIFICATION_DEFAULT,
    REPLY_BUBBLE,
    EXPAND_CHEVRON,
    TIMER_COUNTDOWN,
    STOPWATCH,
    RECORDING_PILL,
    RECORDING_CIRCLE,
    DOWNLOAD_PROGRESS,
    GEOMETRY_ALIGN;

    /**
     * All v2.1 borderless glyphs use a clean 1:1 optical square ratio.
     */
    fun isWideBadge(): Boolean = false
}

object IslandIconRenderer {
    // Unified v2.1 OLED luminous semantic palette
    private const val COLOR_GREEN = 0xFF34D399.toInt()
    private const val COLOR_BLUE = 0xFF38BDF8.toInt()
    private const val COLOR_RED = 0xFFFB7185.toInt()
    private const val COLOR_AMBER = 0xFFFBBF24.toInt()
    private const val COLOR_PURPLE = 0xFFA78BFA.toInt()
    private const val COLOR_TEAL = 0xFF2DD4BF.toInt()
    private const val COLOR_WHITE = 0xFFF8FAFC.toInt()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val clearFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val clearStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val rect = RectF()
    private val path = Path()

    fun draw(
        canvas: Canvas,
        w: Float,
        h: Float,
        type: IslandIconType,
        tintColor: Int = Color.WHITE,
        progress: Int = -1,
        glyphOnly: Boolean = false,
    ) {
        if (w <= 0f || h <= 0f || type == IslandIconType.NONE) return
        val cx = w * 0.5f
        val cy = h * 0.5f
        val s = minOf(w, h)

        fun semantic(color: Int): Int = if (glyphOnly) tintColor else color
        val trackAlpha = if (glyphOnly) 0.35f else 0.22f

        when (type) {
            IslandIconType.NONE -> Unit
            IslandIconType.BATTERY_CHARGING,
            IslandIconType.CHARGING_BOLT_CIRCLE -> {
                val pct = (if (progress in 0..100) progress else 74).coerceIn(8, 100) / 100f
                drawBatteryRing(canvas, cx, cy, s, pct, semantic(COLOR_GREEN), trackAlpha, inner = RingInner.BOLT)
            }
            IslandIconType.BATTERY_FULL -> {
                drawBatteryRing(canvas, cx, cy, s, 1f, semantic(COLOR_GREEN), trackAlpha, inner = RingInner.CHECK)
            }
            IslandIconType.BATTERY_LOW -> {
                val pct = (if (progress in 0..100) progress else 18).coerceIn(8, 30) / 100f
                drawBatteryRing(canvas, cx, cy, s, pct, semantic(COLOR_RED), trackAlpha, inner = RingInner.LOW)
            }
            IslandIconType.BATTERY_DISCHARGING,
            IslandIconType.BATTERY_CIRCLE -> {
                val pct = (if (progress in 0..100) progress else 78).coerceIn(8, 100) / 100f
                drawBatteryRing(canvas, cx, cy, s, pct, semantic(COLOR_WHITE), trackAlpha, inner = RingInner.BOLT)
            }
            IslandIconType.BLUETOOTH_PILL -> drawBluetoothGlyph(canvas, cx, cy, s, semantic(COLOR_BLUE))
            IslandIconType.HEADPHONES -> drawHeadphonesGlyph(canvas, cx, cy, s, semantic(COLOR_BLUE))
            IslandIconType.RINGER_SILENT -> drawSilentBellGlyph(canvas, cx, cy, s, semantic(COLOR_RED))
            IslandIconType.RINGER_VIBRATE -> drawVibrateGlyph(canvas, cx, cy, s, semantic(COLOR_AMBER))
            IslandIconType.RINGER_SOUND -> drawBellGlyph(canvas, cx, cy, s * 0.86f, semantic(COLOR_WHITE))
            IslandIconType.DND_MOON -> drawMoonGlyph(canvas, cx, cy, s, semantic(COLOR_PURPLE))
            IslandIconType.MUSIC_FALLBACK -> drawMusicNoteGlyph(canvas, cx, cy, s, semantic(COLOR_PURPLE))
            IslandIconType.WAVEFORM_STATIC -> drawWaveformStatic(canvas, w, h, glyphOnly, tintColor)
            IslandIconType.MEDIA_PREV -> drawDoubleSkip(canvas, cx, cy, s, forward = false, tint = tintColor)
            IslandIconType.MEDIA_PLAY -> drawPlayTriangle(canvas, cx, cy, s, tintColor)
            IslandIconType.MEDIA_PAUSE -> drawPauseBars(canvas, cx, cy, s, tintColor)
            IslandIconType.MEDIA_NEXT -> drawDoubleSkip(canvas, cx, cy, s, forward = true, tint = tintColor)
            IslandIconType.CONTACT_DUMMY -> drawContactGlyph(canvas, cx, cy, s, semantic(COLOR_TEAL))
            IslandIconType.CALL_HANDSET -> drawHandsetGlyph(canvas, cx, cy, s * 0.88f, tintColor, hangup = false)
            IslandIconType.CALL_ANSWER_CIRCLE -> drawHandsetGlyph(canvas, cx, cy, s * 0.88f, semantic(COLOR_GREEN), hangup = false)
            IslandIconType.CALL_HANGUP_CIRCLE -> drawHandsetGlyph(canvas, cx, cy, s * 0.88f, semantic(COLOR_RED), hangup = true)
            IslandIconType.CALL_MUTE_CIRCLE -> drawMuteGlyph(canvas, cx, cy, s, tintColor)
            IslandIconType.CALL_SPEAKER_CIRCLE -> drawSpeakerGlyph(canvas, cx, cy, s, tintColor)
            IslandIconType.NOTIFICATION_DEFAULT -> drawBellGlyph(canvas, cx, cy, s * 0.86f, semantic(COLOR_WHITE))
            IslandIconType.REPLY_BUBBLE -> drawReplyBubbleGlyph(canvas, cx, cy, s, semantic(COLOR_WHITE))
            IslandIconType.EXPAND_CHEVRON -> drawExpandChevron(canvas, cx, cy, s, semantic(COLOR_WHITE))
            IslandIconType.TIMER_COUNTDOWN -> drawTimerGlyph(canvas, cx, cy, s, semantic(COLOR_AMBER), stopwatch = false)
            IslandIconType.STOPWATCH -> drawTimerGlyph(canvas, cx, cy, s, semantic(COLOR_AMBER), stopwatch = true)
            IslandIconType.RECORDING_PILL,
            IslandIconType.RECORDING_CIRCLE -> drawMicGlyph(canvas, cx, cy, s * 0.88f, semantic(COLOR_RED))
            IslandIconType.DOWNLOAD_PROGRESS -> drawDownloadRing(canvas, cx, cy, s, progress, semantic(COLOR_BLUE), trackAlpha, glyphOnly, tintColor)
            IslandIconType.GEOMETRY_ALIGN -> drawGeometryAlignGlyph(canvas, cx, cy, s, semantic(COLOR_TEAL))
        }
    }

    private enum class RingInner { BOLT, CHECK, LOW }

    private fun withAlpha(color: Int, alphaFrac: Float): Int {
        val a = (255f * alphaFrac.coerceIn(0f, 1f)).toInt()
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    private fun drawBatteryRing(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        s: Float,
        fraction: Float,
        color: Int,
        trackAlpha: Float,
        inner: RingInner,
    ) {
        val stroke = (s * 0.115f).coerceAtLeast(2.0f)
        val r = s * 0.44f - stroke * 0.5f
        rect.set(cx - r, cy - r, cx + r, cy + r)

        // Subtle track ring
        strokePaint.color = withAlpha(color, trackAlpha)
        strokePaint.strokeWidth = stroke
        canvas.drawArc(rect, 0f, 360f, false, strokePaint)

        // Active sweep arc from 12 o'clock
        strokePaint.color = color
        val sweep = (360f * fraction.coerceIn(0.06f, 1f))
        canvas.drawArc(rect, -90f, sweep, false, strokePaint)

        when (inner) {
            RingInner.BOLT -> drawBoltGlyph(canvas, cx, cy, s * 0.48f, color)
            RingInner.CHECK -> {
                strokePaint.color = color
                strokePaint.strokeWidth = (s * 0.095f).coerceAtLeast(1.8f)
                path.reset()
                path.moveTo(cx - s * 0.16f, cy + s * 0.01f)
                path.lineTo(cx - s * 0.04f, cy + s * 0.13f)
                path.lineTo(cx + s * 0.17f, cy - s * 0.11f)
                canvas.drawPath(path, strokePaint)
            }
            RingInner.LOW -> {
                strokePaint.color = color
                strokePaint.strokeWidth = (s * 0.095f).coerceAtLeast(1.8f)
                canvas.drawLine(cx, cy - s * 0.16f, cx, cy + s * 0.04f, strokePaint)
                fillPaint.color = color
                canvas.drawCircle(cx, cy + s * 0.155f, (s * 0.052f).coerceAtLeast(1.4f), fillPaint)
            }
        }
    }

    private fun drawBoltGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        fillPaint.color = color
        path.reset()
        path.moveTo(cx + s * 0.08f, cy - s * 0.44f)
        path.lineTo(cx - s * 0.27f, cy + s * 0.04f)
        path.lineTo(cx - s * 0.01f, cy + s * 0.04f)
        path.lineTo(cx - s * 0.09f, cy + s * 0.44f)
        path.lineTo(cx + s * 0.27f, cy - s * 0.05f)
        path.lineTo(cx + s * 0.01f, cy - s * 0.05f)
        path.close()
        canvas.drawPath(path, fillPaint)
    }

    private fun drawBluetoothGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        val r = s * 0.36f
        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.095f).coerceAtLeast(1.8f)
        path.reset()
        path.moveTo(cx - r * 0.52f, cy - r * 0.50f)
        path.lineTo(cx + r * 0.52f, cy + r * 0.50f)
        path.lineTo(cx, cy + r)
        path.lineTo(cx, cy - r)
        path.lineTo(cx + r * 0.52f, cy - r * 0.50f)
        path.lineTo(cx - r * 0.52f, cy + r * 0.50f)
        canvas.drawPath(path, strokePaint)
    }

    private fun drawHeadphonesGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.105f).coerceAtLeast(2.0f)
        val bandR = s * 0.36f
        rect.set(cx - bandR, cy - s * 0.34f, cx + bandR, cy + s * 0.38f)
        canvas.drawArc(rect, 185f, 170f, false, strokePaint)

        fillPaint.color = color
        val cupW = s * 0.18f
        val cupH = s * 0.35f
        val cupTop = cy - s * 0.01f
        rect.set(cx - bandR - cupW * 0.42f, cupTop, cx - bandR + cupW * 0.58f, cupTop + cupH)
        canvas.drawRoundRect(rect, cupW * 0.48f, cupW * 0.48f, fillPaint)
        rect.set(cx + bandR - cupW * 0.58f, cupTop, cx + bandR + cupW * 0.42f, cupTop + cupH)
        canvas.drawRoundRect(rect, cupW * 0.48f, cupW * 0.48f, fillPaint)
    }

    private fun drawBellGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        fillPaint.color = color
        path.reset()
        path.moveTo(cx, cy - s * 0.42f)
        path.cubicTo(
            cx - s * 0.26f, cy - s * 0.42f,
            cx - s * 0.30f, cy - s * 0.16f,
            cx - s * 0.30f, cy + s * 0.06f,
        )
        path.cubicTo(
            cx - s * 0.30f, cy + s * 0.16f,
            cx - s * 0.38f, cy + s * 0.22f,
            cx - s * 0.42f, cy + s * 0.25f,
        )
        path.lineTo(cx + s * 0.42f, cy + s * 0.25f)
        path.cubicTo(
            cx + s * 0.38f, cy + s * 0.22f,
            cx + s * 0.30f, cy + s * 0.16f,
            cx + s * 0.30f, cy + s * 0.06f,
        )
        path.cubicTo(
            cx + s * 0.30f, cy - s * 0.16f,
            cx + s * 0.26f, cy - s * 0.42f,
            cx, cy - s * 0.42f,
        )
        path.close()
        canvas.drawPath(path, fillPaint)
        canvas.drawCircle(cx, cy - s * 0.45f, s * 0.06f, fillPaint)
        rect.set(cx - s * 0.11f, cy + s * 0.26f, cx + s * 0.11f, cy + s * 0.40f)
        canvas.drawArc(rect, 0f, 180f, true, fillPaint)
    }

    private fun drawSilentBellGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        val save = canvas.saveLayer(cx - s * 0.55f, cy - s * 0.55f, cx + s * 0.55f, cy + s * 0.55f, null)
        drawBellGlyph(canvas, cx, cy, s * 0.86f, color)

        val d = s * 0.34f
        clearStrokePaint.strokeWidth = (s * 0.18f).coerceAtLeast(3.0f)
        canvas.drawLine(cx - d, cy - d, cx + d, cy + d, clearStrokePaint)

        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.095f).coerceAtLeast(1.8f)
        canvas.drawLine(cx - d, cy - d, cx + d, cy + d, strokePaint)
        canvas.restoreToCount(save)
    }

    private fun drawVibrateGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.088f).coerceAtLeast(1.7f)
        val pw = s * 0.34f
        val ph = s * 0.58f
        rect.set(cx - pw * 0.5f, cy - ph * 0.5f, cx + pw * 0.5f, cy + ph * 0.5f)
        canvas.drawRoundRect(rect, s * 0.09f, s * 0.09f, strokePaint)

        val x1 = s * 0.31f
        val x2 = s * 0.43f
        canvas.drawLine(cx - x1, cy - ph * 0.32f, cx - x1, cy + ph * 0.32f, strokePaint)
        canvas.drawLine(cx + x1, cy - ph * 0.32f, cx + x1, cy + ph * 0.32f, strokePaint)
        canvas.drawLine(cx - x2, cy - ph * 0.18f, cx - x2, cy + ph * 0.18f, strokePaint)
        canvas.drawLine(cx + x2, cy - ph * 0.18f, cx + x2, cy + ph * 0.18f, strokePaint)
    }

    private fun drawMoonGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        val r = s * 0.38f
        val save = canvas.saveLayer(cx - s * 0.55f, cy - s * 0.55f, cx + s * 0.55f, cy + s * 0.55f, null)
        fillPaint.color = color
        canvas.drawCircle(cx, cy, r, fillPaint)
        canvas.drawCircle(cx + r * 0.46f, cy - r * 0.34f, r * 0.80f, clearFillPaint)
        canvas.restoreToCount(save)
    }

    private fun drawMusicNoteGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.092f).coerceAtLeast(1.8f)
        path.reset()
        path.moveTo(cx - s * 0.10f, cy + s * 0.22f)
        path.lineTo(cx - s * 0.10f, cy - s * 0.24f)
        path.lineTo(cx + s * 0.26f, cy - s * 0.33f)
        path.lineTo(cx + s * 0.26f, cy + s * 0.13f)
        canvas.drawPath(path, strokePaint)

        fillPaint.color = color
        val nr = s * 0.12f
        canvas.drawCircle(cx - s * 0.20f, cy + s * 0.23f, nr, fillPaint)
        canvas.drawCircle(cx + s * 0.16f, cy + s * 0.14f, nr, fillPaint)
    }

    private fun drawWaveformStatic(canvas: Canvas, w: Float, h: Float, glyphOnly: Boolean, tint: Int) {
        val fracs = floatArrayOf(0.32f, 0.64f, 0.88f, 0.58f, 0.28f)
        val colors = intArrayOf(COLOR_PURPLE, 0xFFC4B5FD.toInt(), COLOR_WHITE, 0xFFC4B5FD.toInt(), COLOR_PURPLE)
        val gap = w / (fracs.size * 2f + 1f)
        val bw = gap.coerceAtLeast(1.8f)
        for (i in fracs.indices) {
            fillPaint.color = if (glyphOnly) tint else colors[i]
            val bh = (h * fracs[i]).coerceAtLeast(bw)
            val l = gap + i * (bw + gap)
            val t = (h - bh) * 0.5f
            rect.set(l, t, l + bw, t + bh)
            canvas.drawRoundRect(rect, bw * 0.5f, bw * 0.5f, fillPaint)
        }
    }

    private fun drawDoubleSkip(canvas: Canvas, cx: Float, cy: Float, s: Float, forward: Boolean, tint: Int) {
        fillPaint.color = tint
        val triH = s * 0.24f
        val triW = s * 0.24f
        val dir = if (forward) 1f else -1f
        for (shift in floatArrayOf(-triW * 0.55f, triW * 0.45f)) {
            val tipX = cx + dir * (shift + triW * 0.45f)
            val baseX = cx + dir * (shift - triW * 0.55f)
            path.reset()
            path.moveTo(baseX, cy - triH)
            path.lineTo(tipX, cy)
            path.lineTo(baseX, cy + triH)
            path.close()
            canvas.drawPath(path, fillPaint)
        }
    }

    private fun drawPlayTriangle(canvas: Canvas, cx: Float, cy: Float, s: Float, tint: Int) {
        val ox = cx + s * 0.03f
        fillPaint.color = tint
        path.reset()
        path.moveTo(ox - s * 0.20f, cy - s * 0.26f)
        path.lineTo(ox + s * 0.24f, cy)
        path.lineTo(ox - s * 0.20f, cy + s * 0.26f)
        path.close()
        canvas.drawPath(path, fillPaint)
    }

    private fun drawPauseBars(canvas: Canvas, cx: Float, cy: Float, s: Float, tint: Int) {
        val barW = s * 0.14f
        val barH = s * 0.48f
        val offset = s * 0.14f
        fillPaint.color = tint
        rect.set(cx - offset - barW * 0.5f, cy - barH * 0.5f, cx - offset + barW * 0.5f, cy + barH * 0.5f)
        canvas.drawRoundRect(rect, barW * 0.38f, barW * 0.38f, fillPaint)
        rect.set(cx + offset - barW * 0.5f, cy - barH * 0.5f, cx + offset + barW * 0.5f, cy + barH * 0.5f)
        canvas.drawRoundRect(rect, barW * 0.38f, barW * 0.38f, fillPaint)
    }

    private fun drawContactGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        fillPaint.color = color
        canvas.drawCircle(cx, cy - s * 0.16f, s * 0.17f, fillPaint)
        rect.set(cx - s * 0.32f, cy + s * 0.08f, cx + s * 0.32f, cy + s * 0.44f)
        canvas.drawRoundRect(rect, s * 0.18f, s * 0.18f, fillPaint)
    }

    private fun drawHandsetGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int, hangup: Boolean) {
        canvas.save()
        canvas.translate(cx, cy)
        if (hangup) canvas.rotate(135f)
        fillPaint.color = color
        path.reset()
        path.moveTo(-s * 0.24f, -s * 0.28f)
        path.cubicTo(-s * 0.34f, -s * 0.18f, -s * 0.32f, -s * 0.02f, -s * 0.16f, s * 0.14f)
        path.cubicTo(0f, s * 0.30f, s * 0.18f, s * 0.34f, s * 0.28f, s * 0.24f)
        path.lineTo(s * 0.32f, s * 0.16f)
        path.cubicTo(s * 0.34f, s * 0.10f, s * 0.22f, s * 0.02f, s * 0.14f, s * 0.08f)
        path.lineTo(s * 0.10f, s * 0.11f)
        path.cubicTo(s * 0.04f, s * 0.14f, -s * 0.02f, s * 0.08f, -s * 0.08f, s * 0.02f)
        path.cubicTo(-s * 0.14f, -s * 0.04f, -s * 0.14f, -s * 0.08f, -s * 0.10f, -s * 0.14f)
        path.lineTo(-s * 0.07f, -s * 0.18f)
        path.cubicTo(-s * 0.01f, -s * 0.26f, -s * 0.10f, -s * 0.36f, -s * 0.16f, -s * 0.34f)
        path.close()
        canvas.drawPath(path, fillPaint)
        canvas.restore()
    }

    private fun drawMuteGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        val save = canvas.saveLayer(cx - s * 0.55f, cy - s * 0.55f, cx + s * 0.55f, cy + s * 0.55f, null)
        drawMicGlyph(canvas, cx, cy, s * 0.80f, color)
        val d = s * 0.32f
        clearStrokePaint.strokeWidth = (s * 0.16f).coerceAtLeast(2.8f)
        canvas.drawLine(cx - d, cy - d, cx + d, cy + d, clearStrokePaint)
        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.085f).coerceAtLeast(1.8f)
        canvas.drawLine(cx - d, cy - d, cx + d, cy + d, strokePaint)
        canvas.restoreToCount(save)
    }

    private fun drawSpeakerGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        fillPaint.color = color
        path.reset()
        path.moveTo(cx - s * 0.34f, cy - s * 0.11f)
        path.lineTo(cx - s * 0.16f, cy - s * 0.11f)
        path.lineTo(cx + s * 0.04f, cy - s * 0.28f)
        path.lineTo(cx + s * 0.04f, cy + s * 0.28f)
        path.lineTo(cx - s * 0.16f, cy + s * 0.11f)
        path.lineTo(cx - s * 0.34f, cy + s * 0.11f)
        path.close()
        canvas.drawPath(path, fillPaint)

        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.075f).coerceAtLeast(1.6f)
        rect.set(cx - s * 0.02f, cy - s * 0.17f, cx + s * 0.20f, cy + s * 0.17f)
        canvas.drawArc(rect, -48f, 96f, false, strokePaint)
        rect.set(cx - s * 0.02f, cy - s * 0.30f, cx + s * 0.34f, cy + s * 0.30f)
        canvas.drawArc(rect, -48f, 96f, false, strokePaint)
    }

    private fun drawReplyBubbleGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        val save = canvas.saveLayer(cx - s * 0.55f, cy - s * 0.55f, cx + s * 0.55f, cy + s * 0.55f, null)
        val by = cy - s * 0.04f
        val bw = s * 0.78f
        val bh = s * 0.56f
        fillPaint.color = color
        rect.set(cx - bw * 0.5f, by - bh * 0.5f, cx + bw * 0.5f, by + bh * 0.5f)
        canvas.drawRoundRect(rect, s * 0.16f, s * 0.16f, fillPaint)

        path.reset()
        path.moveTo(cx - bw * 0.26f, by + bh * 0.44f)
        path.lineTo(cx - bw * 0.40f, by + bh * 0.78f)
        path.lineTo(cx - bw * 0.04f, by + bh * 0.44f)
        path.close()
        canvas.drawPath(path, fillPaint)

        // Three crisp transparent cutout dots inside bubble
        val dotR = (s * 0.058f).coerceAtLeast(1.3f)
        val dotGap = s * 0.155f
        canvas.drawCircle(cx - dotGap, by, dotR, clearFillPaint)
        canvas.drawCircle(cx, by, dotR, clearFillPaint)
        canvas.drawCircle(cx + dotGap, by, dotR, clearFillPaint)
        canvas.restoreToCount(save)
    }

    private fun drawExpandChevron(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.11f).coerceAtLeast(1.8f)
        path.reset()
        path.moveTo(cx - s * 0.25f, cy - s * 0.10f)
        path.lineTo(cx, cy + s * 0.14f)
        path.lineTo(cx + s * 0.25f, cy - s * 0.10f)
        canvas.drawPath(path, strokePaint)
    }

    private fun drawTimerGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int, stopwatch: Boolean) {
        val ty = cy + s * 0.05f
        val r = s * 0.35f
        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.095f).coerceAtLeast(2.0f)
        canvas.drawCircle(cx, ty, r, strokePaint)

        // Top crown bar
        canvas.drawLine(cx - s * 0.13f, ty - r - s * 0.10f, cx + s * 0.13f, ty - r - s * 0.10f, strokePaint)
        if (stopwatch) {
            canvas.save()
            canvas.translate(cx, ty)
            canvas.rotate(42f)
            canvas.drawLine(-s * 0.05f, -r - s * 0.08f, s * 0.05f, -r - s * 0.08f, strokePaint)
            canvas.restore()
        }

        // Hands
        strokePaint.strokeWidth = (s * 0.088f).coerceAtLeast(1.8f)
        canvas.drawLine(cx, ty - r * 0.52f, cx, ty, strokePaint)
        if (stopwatch) {
            canvas.drawLine(cx, ty, cx + r * 0.44f, ty - r * 0.28f, strokePaint)
        } else {
            canvas.drawLine(cx, ty, cx + r * 0.42f, ty + r * 0.24f, strokePaint)
        }
    }

    private fun drawMicGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        fillPaint.color = color
        val mw = s * 0.28f
        val mh = s * 0.48f
        rect.set(cx - mw * 0.5f, cy - mh * 0.72f, cx + mw * 0.5f, cy + mh * 0.28f)
        canvas.drawRoundRect(rect, mw * 0.5f, mw * 0.5f, fillPaint)

        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.092f).coerceAtLeast(1.7f)
        val arcR = s * 0.29f
        rect.set(cx - arcR, cy - s * 0.04f - arcR, cx + arcR, cy - s * 0.04f + arcR)
        canvas.drawArc(rect, 15f, 150f, false, strokePaint)
        canvas.drawLine(cx, cy - s * 0.04f + arcR, cx, cy + s * 0.42f, strokePaint)
        canvas.drawLine(cx - s * 0.15f, cy + s * 0.42f, cx + s * 0.15f, cy + s * 0.42f, strokePaint)
    }

    private fun drawDownloadRing(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        s: Float,
        progress: Int,
        ringColor: Int,
        trackAlpha: Float,
        glyphOnly: Boolean,
        tintColor: Int,
    ) {
        val stroke = (s * 0.115f).coerceAtLeast(2.0f)
        val r = s * 0.44f - stroke * 0.5f
        rect.set(cx - r, cy - r, cx + r, cy + r)

        strokePaint.color = withAlpha(ringColor, trackAlpha)
        strokePaint.strokeWidth = stroke
        canvas.drawArc(rect, 0f, 360f, false, strokePaint)

        val pct = (if (progress in 0..100) progress else 72).coerceIn(4, 100)
        strokePaint.color = ringColor
        canvas.drawArc(rect, -90f, 360f * (pct / 100f), false, strokePaint)

        strokePaint.color = if (glyphOnly) tintColor else COLOR_WHITE
        strokePaint.strokeWidth = (s * 0.088f).coerceAtLeast(1.8f)
        val ah = s * 0.18f
        canvas.drawLine(cx, cy - ah, cx, cy + ah, strokePaint)
        path.reset()
        path.moveTo(cx - ah * 0.82f, cy + ah * 0.22f)
        path.lineTo(cx, cy + ah)
        path.lineTo(cx + ah * 0.82f, cy + ah * 0.22f)
        canvas.drawPath(path, strokePaint)
    }

    private fun drawGeometryAlignGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.085f).coerceAtLeast(1.8f)
        val r = s * 0.27f
        canvas.drawCircle(cx, cy, r, strokePaint)
        val outer = s * 0.42f
        val inner = s * 0.16f
        canvas.drawLine(cx - outer, cy, cx - inner, cy, strokePaint)
        canvas.drawLine(cx + inner, cy, cx + outer, cy, strokePaint)
        canvas.drawLine(cx, cy - outer, cx, cy - inner, strokePaint)
        canvas.drawLine(cx, cy + inner, cx, cy + outer, strokePaint)
        fillPaint.color = color
        canvas.drawCircle(cx, cy, (s * 0.07f).coerceAtLeast(1.5f), fillPaint)
    }
}

/**
 * Pure Android View rendering either an app/album/avatar bitmap clipped cleanly,
 * or a unified v2.1 borderless OLED vector icon via [IslandIconRenderer].
 */
class IslandIconView(context: Context) : View(context) {
    private var bitmap: Bitmap? = null
    private var iconType: IslandIconType = IslandIconType.NOTIFICATION_DEFAULT
    private var tintColor: Int = Color.WHITE
    private var cornerFraction: Float = 0.5f
    private var progress: Int = -1
    private var glyphOnly: Boolean = false
    private val clipPath = Path()
    private val rectF = RectF()
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun setIcon(
        bmp: Bitmap?,
        type: IslandIconType,
        tintColor: Int = Color.WHITE,
        circle: Boolean = true,
        progress: Int = -1,
        glyphOnly: Boolean = false,
    ) {
        this.bitmap = bmp
        this.iconType = type
        this.tintColor = tintColor
        this.cornerFraction = if (circle) 0.5f else 0.26f
        this.progress = progress
        this.glyphOnly = glyphOnly
        invalidate()
    }

    fun setCornerFraction(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 0.5f)
        if (kotlin.math.abs(this.cornerFraction - clamped) > 0.005f) {
            this.cornerFraction = clamped
            invalidate()
        }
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
            IslandIconRenderer.draw(canvas, w, h, iconType, tintColor, progress, glyphOnly)
        }
    }
}
