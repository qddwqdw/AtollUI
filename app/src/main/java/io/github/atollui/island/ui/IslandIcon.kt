package io.github.atollui.island.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/**
 * Pure Android Canvas icon identifiers faithful to dynamicSpot 2.01, plus cohesive vector icons
 * for countdown/stopwatch, recording, download progress, and geometry alignment preview.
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

    fun isWideBadge(): Boolean = when (this) {
        BATTERY_CHARGING,
        BATTERY_FULL,
        BATTERY_LOW,
        BATTERY_DISCHARGING,
        BLUETOOTH_PILL,
        RINGER_SILENT,
        RINGER_VIBRATE,
        RECORDING_PILL -> true
        else -> false
    }
}

object IslandIconRenderer {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val rect = RectF()
    private val clipRect = RectF()
    private val path = Path()
    private val clipPath = Path()

    fun draw(
        canvas: Canvas,
        w: Float,
        h: Float,
        type: IslandIconType,
        tintColor: Int = Color.WHITE,
        progress: Int = -1,
    ) {
        if (w <= 0f || h <= 0f || type == IslandIconType.NONE) return
        when (type) {
            IslandIconType.NONE -> Unit
            IslandIconType.BATTERY_CHARGING -> {
                val pct = (if (progress in 0..100) progress else 65).coerceIn(18, 100) / 100f
                drawBatteryPill(canvas, w, h, 0xFF64FD47.toInt(), 0xFF7BFF65.toInt(), 0xFF275B1E.toInt(), pct)
            }
            IslandIconType.BATTERY_FULL -> {
                drawBatteryPill(canvas, w, h, 0xFF64FD47.toInt(), 0xFF7BFF65.toInt(), 0xFF275B1E.toInt(), 1f)
            }
            IslandIconType.BATTERY_LOW -> {
                val pct = (if (progress in 0..100) progress else 18).coerceIn(14, 30) / 100f
                drawBatteryPill(canvas, w, h, 0xFFFF3D33.toInt(), 0xFFFF5950.toInt(), 0xFF6E1E1A.toInt(), pct)
            }
            IslandIconType.BATTERY_DISCHARGING -> {
                val pct = (if (progress in 0..100) progress else 75).coerceIn(15, 100) / 100f
                drawBatteryPill(canvas, w, h, Color.WHITE, Color.WHITE, 0xFF42444A.toInt(), pct)
            }
            IslandIconType.CHARGING_BOLT_CIRCLE -> drawChargingBoltCircle(canvas, w, h)
            IslandIconType.BATTERY_CIRCLE -> drawBatteryCircle(canvas, w, h, progress)
            IslandIconType.BLUETOOTH_PILL -> drawBluetoothPill(canvas, w, h)
            IslandIconType.HEADPHONES -> drawHeadphones(canvas, w, h)
            IslandIconType.RINGER_SILENT -> drawRingerSilentPill(canvas, w, h)
            IslandIconType.RINGER_VIBRATE -> drawRingerVibratePill(canvas, w, h)
            IslandIconType.RINGER_SOUND -> drawBell(canvas, w * 0.5f, h * 0.5f, minOf(w, h) * 0.72f, Color.WHITE)
            IslandIconType.MUSIC_FALLBACK -> drawMusicFallback(canvas, w, h)
            IslandIconType.WAVEFORM_STATIC -> drawWaveformStatic(canvas, w, h)
            IslandIconType.MEDIA_PREV -> drawDoubleSkip(canvas, w, h, forward = false, tint = tintColor)
            IslandIconType.MEDIA_PLAY -> drawPlayTriangle(canvas, w, h, tintColor)
            IslandIconType.MEDIA_PAUSE -> drawPauseBars(canvas, w, h, tintColor)
            IslandIconType.MEDIA_NEXT -> drawDoubleSkip(canvas, w, h, forward = true, tint = tintColor)
            IslandIconType.CONTACT_DUMMY -> drawContactDummy(canvas, w, h)
            IslandIconType.CALL_HANDSET -> drawHandset(canvas, w * 0.5f, h * 0.5f, minOf(w, h) * 0.78f, tintColor, hangup = false)
            IslandIconType.CALL_ANSWER_CIRCLE -> drawCircleHandset(canvas, w, h, 0xFF15B965.toInt(), hangup = false)
            IslandIconType.CALL_HANGUP_CIRCLE -> drawCircleHandset(canvas, w, h, 0xFFDF3127.toInt(), hangup = true)
            IslandIconType.CALL_MUTE_CIRCLE -> drawMuteCircle(canvas, w, h)
            IslandIconType.CALL_SPEAKER_CIRCLE -> drawSpeakerCircle(canvas, w, h)
            IslandIconType.NOTIFICATION_DEFAULT -> drawNotificationCircle(canvas, w, h)
            IslandIconType.REPLY_BUBBLE -> drawReplyBubble(canvas, w, h)
            IslandIconType.EXPAND_CHEVRON -> drawExpandChevron(canvas, w, h)
            IslandIconType.TIMER_COUNTDOWN -> drawTimerIcon(canvas, w, h, stopwatch = false)
            IslandIconType.STOPWATCH -> drawTimerIcon(canvas, w, h, stopwatch = true)
            IslandIconType.RECORDING_PILL -> drawRecordingPill(canvas, w, h)
            IslandIconType.RECORDING_CIRCLE -> drawRecordingCircle(canvas, w, h)
            IslandIconType.DOWNLOAD_PROGRESS -> drawDownloadProgress(canvas, w, h, progress)
            IslandIconType.GEOMETRY_ALIGN -> drawGeometryAlign(canvas, w, h)
        }
    }

    private fun drawBatteryPill(
        canvas: Canvas,
        w: Float,
        h: Float,
        fillEnd: Int,
        fillStart: Int,
        bgColor: Int,
        fraction: Float,
    ) {
        val bodyH = minOf(h * 0.86f, w * 0.58f)
        val nubW = w * 0.08f
        val gapNub = w * 0.03f
        val bodyW = (w - nubW - gapNub).coerceAtLeast(w * 0.72f)
        val left = (w - (bodyW + gapNub + nubW)) * 0.5f
        val top = (h - bodyH) * 0.5f
        val corner = bodyH * 0.34f

        // Right positive terminal nub
        fillPaint.shader = null
        fillPaint.color = if (fraction >= 0.99f) fillEnd else bgColor
        val nubH = bodyH * 0.42f
        val nubTop = top + (bodyH - nubH) * 0.5f
        rect.set(left + bodyW + gapNub, nubTop, left + bodyW + gapNub + nubW, nubTop + nubH)
        canvas.drawRoundRect(rect, nubW * 0.5f, nubW * 0.5f, fillPaint)

        // Pill body background
        clipRect.set(left, top, left + bodyW, top + bodyH)
        clipPath.reset()
        clipPath.addRoundRect(clipRect, corner, corner, Path.Direction.CW)
        fillPaint.color = bgColor
        canvas.drawPath(clipPath, fillPaint)

        // Proportional active fill clipped smoothly inside the rounded pill
        val fillW = (bodyW * fraction.coerceIn(0.05f, 1f))
        canvas.save()
        canvas.clipPath(clipPath)
        fillPaint.shader = LinearGradient(left, top, left + fillW, top, fillStart, fillEnd, Shader.TileMode.CLAMP)
        canvas.drawRect(left, top, left + fillW, top + bodyH, fillPaint)
        fillPaint.shader = null
        canvas.restore()
    }

    private fun drawChargingBoltCircle(canvas: Canvas, w: Float, h: Float) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        fillPaint.shader = null
        fillPaint.color = 0xFF0B6FE2.toInt()
        canvas.drawCircle(cx, cy, s * 0.48f, fillPaint)

        // Crisp lightning bolt
        fillPaint.color = Color.WHITE
        path.reset()
        path.moveTo(cx + s * 0.05f, cy - s * 0.30f)
        path.lineTo(cx - s * 0.17f, cy + s * 0.03f)
        path.lineTo(cx - s * 0.01f, cy + s * 0.03f)
        path.lineTo(cx - s * 0.07f, cy + s * 0.30f)
        path.lineTo(cx + s * 0.18f, cy - s * 0.04f)
        path.lineTo(cx + s * 0.02f, cy - s * 0.04f)
        path.close()
        canvas.drawPath(path, fillPaint)
    }

    private fun drawBatteryCircle(canvas: Canvas, w: Float, h: Float, progress: Int) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        fillPaint.shader = null
        fillPaint.color = 0xFF0B6FE2.toInt()
        canvas.drawCircle(cx, cy, s * 0.48f, fillPaint)

        val bw = s * 0.34f
        val bh = s * 0.52f
        val bl = cx - bw * 0.5f
        val bt = cy - bh * 0.5f + s * 0.03f

        // Top terminal cap
        fillPaint.color = Color.WHITE
        rect.set(cx - bw * 0.24f, bt - s * 0.065f, cx + bw * 0.24f, bt)
        canvas.drawRoundRect(rect, s * 0.02f, s * 0.02f, fillPaint)

        // Outer battery stroke
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = (s * 0.06f).coerceAtLeast(1.6f)
        rect.set(bl, bt, bl + bw, bt + bh)
        canvas.drawRoundRect(rect, s * 0.06f, s * 0.06f, strokePaint)

        // Bottom level fill
        val pct = (if (progress in 0..100) progress else 80).coerceIn(12, 100) / 100f
        val pad = strokePaint.strokeWidth * 0.9f
        val innerH = (bh - pad * 2f) * pct
        rect.set(bl + pad, bt + bh - pad - innerH, bl + bw - pad, bt + bh - pad)
        canvas.drawRoundRect(rect, s * 0.02f, s * 0.02f, fillPaint)
    }

    private fun drawBluetoothPill(canvas: Canvas, w: Float, h: Float) {
        val pw = w * 0.96f
        val ph = minOf(h * 0.90f, pw * 0.72f)
        val pl = (w - pw) * 0.5f
        val pt = (h - ph) * 0.5f
        fillPaint.shader = null
        fillPaint.color = 0xFF3AE60C.toInt()
        rect.set(pl, pt, pl + pw, pt + ph)
        canvas.drawRoundRect(rect, ph * 0.5f, ph * 0.5f, fillPaint)

        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = ph * 0.30f
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = (ph * 0.11f).coerceAtLeast(1.8f)
        path.reset()
        path.moveTo(cx - r * 0.45f, cy - r * 0.45f)
        path.lineTo(cx + r * 0.48f, cy + r * 0.48f)
        path.lineTo(cx, cy + r)
        path.lineTo(cx, cy - r)
        path.lineTo(cx + r * 0.48f, cy - r * 0.48f)
        path.lineTo(cx - r * 0.45f, cy + r * 0.45f)
        canvas.drawPath(path, strokePaint)
    }

    private fun drawHeadphones(canvas: Canvas, w: Float, h: Float) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        // Headband arch
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = (s * 0.11f).coerceAtLeast(2.2f)
        val bandR = s * 0.36f
        rect.set(cx - bandR, cy - s * 0.35f, cx + bandR, cy + s * 0.37f)
        canvas.drawArc(rect, 185f, 170f, false, strokePaint)

        // Earcups
        fillPaint.shader = null
        fillPaint.color = Color.WHITE
        val cupW = s * 0.19f
        val cupH = s * 0.36f
        val cupTop = cy - s * 0.01f
        rect.set(cx - bandR - cupW * 0.42f, cupTop, cx - bandR + cupW * 0.58f, cupTop + cupH)
        canvas.drawRoundRect(rect, cupW * 0.45f, cupW * 0.45f, fillPaint)
        rect.set(cx + bandR - cupW * 0.58f, cupTop, cx + bandR + cupW * 0.42f, cupTop + cupH)
        canvas.drawRoundRect(rect, cupW * 0.45f, cupW * 0.45f, fillPaint)
    }

    private fun drawRingerSilentPill(canvas: Canvas, w: Float, h: Float) {
        val pw = w * 0.96f
        val ph = minOf(h * 0.90f, pw * 0.72f)
        val pl = (w - pw) * 0.5f
        val pt = (h - ph) * 0.5f
        fillPaint.shader = null
        fillPaint.color = 0xFFF2352C.toInt()
        rect.set(pl, pt, pl + pw, pt + ph)
        canvas.drawRoundRect(rect, ph * 0.5f, ph * 0.5f, fillPaint)

        drawBell(canvas, w * 0.5f, h * 0.5f, ph * 0.62f, Color.WHITE)

        // Dark gap under diagonal slash + crisp white slash
        val slash = ph * 0.25f
        strokePaint.color = 0xFFF2352C.toInt()
        strokePaint.strokeWidth = (ph * 0.18f).coerceAtLeast(2.4f)
        canvas.drawLine(w * 0.5f - slash, h * 0.5f - slash, w * 0.5f + slash, h * 0.5f + slash, strokePaint)
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = (ph * 0.105f).coerceAtLeast(1.8f)
        canvas.drawLine(w * 0.5f - slash, h * 0.5f - slash, w * 0.5f + slash, h * 0.5f + slash, strokePaint)
    }

    private fun drawRingerVibratePill(canvas: Canvas, w: Float, h: Float) {
        val pw = w * 0.96f
        val ph = minOf(h * 0.90f, pw * 0.72f)
        val pl = (w - pw) * 0.5f
        val pt = (h - ph) * 0.5f
        fillPaint.shader = null
        fillPaint.color = 0xFFF2352C.toInt()
        rect.set(pl, pt, pl + pw, pt + ph)
        canvas.drawRoundRect(rect, ph * 0.5f, ph * 0.5f, fillPaint)

        val cx = w * 0.5f
        val cy = h * 0.5f
        val phoneW = ph * 0.34f
        val phoneH = ph * 0.56f
        fillPaint.color = Color.WHITE
        rect.set(cx - phoneW * 0.5f, cy - phoneH * 0.5f, cx + phoneW * 0.5f, cy + phoneH * 0.5f)
        canvas.drawRoundRect(rect, phoneW * 0.26f, phoneW * 0.26f, fillPaint)

        // Screen cutout inside phone
        fillPaint.color = 0xFFF2352C.toInt()
        val inset = phoneW * 0.20f
        rect.set(cx - phoneW * 0.5f + inset, cy - phoneH * 0.32f, cx + phoneW * 0.5f - inset, cy + phoneH * 0.32f)
        canvas.drawRoundRect(rect, inset * 0.4f, inset * 0.4f, fillPaint)

        // Side vibration bars
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = (ph * 0.085f).coerceAtLeast(1.4f)
        val x1 = phoneW * 0.78f
        val x2 = phoneW * 1.10f
        canvas.drawLine(cx - x1, cy - phoneH * 0.26f, cx - x1, cy + phoneH * 0.26f, strokePaint)
        canvas.drawLine(cx + x1, cy - phoneH * 0.26f, cx + x1, cy + phoneH * 0.26f, strokePaint)
        canvas.drawLine(cx - x2, cy - phoneH * 0.16f, cx - x2, cy + phoneH * 0.16f, strokePaint)
        canvas.drawLine(cx + x2, cy - phoneH * 0.16f, cx + x2, cy + phoneH * 0.16f, strokePaint)
    }

    private fun drawBell(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        fillPaint.shader = null
        fillPaint.color = color
        path.reset()
        // Dome
        path.moveTo(cx, cy - s * 0.44f)
        path.cubicTo(
            cx - s * 0.30f, cy - s * 0.44f,
            cx - s * 0.33f, cy - s * 0.14f,
            cx - s * 0.34f, cy + s * 0.08f,
        )
        path.lineTo(cx - s * 0.44f, cy + s * 0.24f)
        path.lineTo(cx + s * 0.44f, cy + s * 0.24f)
        path.lineTo(cx + s * 0.34f, cy + s * 0.08f)
        path.cubicTo(
            cx + s * 0.33f, cy - s * 0.14f,
            cx + s * 0.30f, cy - s * 0.44f,
            cx, cy - s * 0.44f,
        )
        path.close()
        canvas.drawPath(path, fillPaint)
        // Clapper + top finial
        canvas.drawCircle(cx, cy - s * 0.47f, s * 0.07f, fillPaint)
        rect.set(cx - s * 0.13f, cy + s * 0.26f, cx + s * 0.13f, cy + s * 0.40f)
        canvas.drawArc(rect, 0f, 180f, true, fillPaint)
    }

    private fun drawMusicFallback(canvas: Canvas, w: Float, h: Float) {
        val s = minOf(w, h)
        val left = (w - s) * 0.5f
        val top = (h - s) * 0.5f
        fillPaint.shader = null
        fillPaint.color = 0xFF0088C2.toInt()
        rect.set(left, top, left + s, top + s)
        canvas.drawRoundRect(rect, s * 0.24f, s * 0.24f, fillPaint)

        // Crisp eighth note
        val cx = w * 0.5f
        val cy = h * 0.5f
        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx - s * 0.08f, cy + s * 0.18f, s * 0.13f, fillPaint)
        rect.set(cx - s * 0.01f, cy - s * 0.25f, cx + s * 0.075f, cy + s * 0.19f)
        canvas.drawRect(rect, fillPaint)
        path.reset()
        path.moveTo(cx + s * 0.01f, cy - s * 0.25f)
        path.lineTo(cx + s * 0.24f, cy - s * 0.16f)
        path.lineTo(cx + s * 0.24f, cy - s * 0.04f)
        path.lineTo(cx + s * 0.01f, cy - s * 0.12f)
        path.close()
        canvas.drawPath(path, fillPaint)
    }

    private fun drawWaveformStatic(canvas: Canvas, w: Float, h: Float) {
        val fracs = floatArrayOf(0.32f, 0.64f, 0.88f, 0.64f, 0.32f)
        val gap = w / (fracs.size * 2f + 1f)
        val bw = gap.coerceAtLeast(1.8f)
        fillPaint.shader = null
        fillPaint.color = 0xFFD1D5DB.toInt()
        for (i in fracs.indices) {
            val bh = (h * fracs[i]).coerceAtLeast(bw)
            val l = gap + i * (bw + gap)
            val t = (h - bh) * 0.5f
            rect.set(l, t, l + bw, t + bh)
            canvas.drawRoundRect(rect, bw * 0.5f, bw * 0.5f, fillPaint)
        }
    }

    private fun drawDoubleSkip(canvas: Canvas, w: Float, h: Float, forward: Boolean, tint: Int) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        fillPaint.shader = null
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

    private fun drawPlayTriangle(canvas: Canvas, w: Float, h: Float, tint: Int) {
        val s = minOf(w, h)
        val cx = w * 0.5f + s * 0.03f
        val cy = h * 0.5f
        fillPaint.shader = null
        fillPaint.color = tint
        path.reset()
        path.moveTo(cx - s * 0.20f, cy - s * 0.26f)
        path.lineTo(cx + s * 0.24f, cy)
        path.lineTo(cx - s * 0.20f, cy + s * 0.26f)
        path.close()
        canvas.drawPath(path, fillPaint)
    }

    private fun drawPauseBars(canvas: Canvas, w: Float, h: Float, tint: Int) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val barW = s * 0.13f
        val barH = s * 0.46f
        val offset = s * 0.14f
        fillPaint.shader = null
        fillPaint.color = tint
        rect.set(cx - offset - barW * 0.5f, cy - barH * 0.5f, cx - offset + barW * 0.5f, cy + barH * 0.5f)
        canvas.drawRoundRect(rect, barW * 0.35f, barW * 0.35f, fillPaint)
        rect.set(cx + offset - barW * 0.5f, cy - barH * 0.5f, cx + offset + barW * 0.5f, cy + barH * 0.5f)
        canvas.drawRoundRect(rect, barW * 0.35f, barW * 0.35f, fillPaint)
    }

    private fun drawContactDummy(canvas: Canvas, w: Float, h: Float) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = s * 0.48f
        clipPath.reset()
        clipPath.addCircle(cx, cy, r, Path.Direction.CW)
        fillPaint.shader = null
        fillPaint.color = 0xFF0097A7.toInt()
        canvas.drawCircle(cx, cy, r, fillPaint)

        canvas.save()
        canvas.clipPath(clipPath)
        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy - s * 0.11f, s * 0.17f, fillPaint)
        rect.set(cx - s * 0.33f, cy + s * 0.12f, cx + s * 0.33f, cy + s * 0.60f)
        canvas.drawOval(rect, fillPaint)
        canvas.restore()
    }

    private fun drawHandset(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int, hangup: Boolean) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(if (hangup) 135f else 0f)
        fillPaint.shader = null
        fillPaint.color = color
        path.reset()
        // Classic receiver silhouette angled diagonally (~-45° top-left to bottom-right before rotation)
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

    private fun drawCircleHandset(canvas: Canvas, w: Float, h: Float, bg: Int, hangup: Boolean) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        fillPaint.shader = null
        fillPaint.color = bg
        canvas.drawCircle(cx, cy, s * 0.48f, fillPaint)
        drawHandset(canvas, cx, cy, s * 0.62f, Color.WHITE, hangup = hangup)
    }

    private fun drawMuteCircle(canvas: Canvas, w: Float, h: Float) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        fillPaint.shader = null
        fillPaint.color = 0x2EFFFFFF
        canvas.drawCircle(cx, cy, s * 0.48f, fillPaint)
        drawMicGlyph(canvas, cx, cy, s * 0.56f, Color.WHITE)
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = (s * 0.065f).coerceAtLeast(1.8f)
        canvas.drawLine(cx - s * 0.22f, cy - s * 0.22f, cx + s * 0.22f, cy + s * 0.22f, strokePaint)
    }

    private fun drawSpeakerCircle(canvas: Canvas, w: Float, h: Float) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        fillPaint.shader = null
        fillPaint.color = 0x2EFFFFFF
        canvas.drawCircle(cx, cy, s * 0.48f, fillPaint)

        // Speaker cone
        fillPaint.color = Color.WHITE
        path.reset()
        path.moveTo(cx - s * 0.23f, cy - s * 0.08f)
        path.lineTo(cx - s * 0.11f, cy - s * 0.08f)
        path.lineTo(cx + s * 0.03f, cy - s * 0.20f)
        path.lineTo(cx + s * 0.03f, cy + s * 0.20f)
        path.lineTo(cx - s * 0.11f, cy + s * 0.08f)
        path.lineTo(cx - s * 0.23f, cy + s * 0.08f)
        path.close()
        canvas.drawPath(path, fillPaint)

        // Sound arcs
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = (s * 0.055f).coerceAtLeast(1.5f)
        rect.set(cx - s * 0.02f, cy - s * 0.13f, cx + s * 0.14f, cy + s * 0.13f)
        canvas.drawArc(rect, -48f, 96f, false, strokePaint)
        rect.set(cx - s * 0.02f, cy - s * 0.23f, cx + s * 0.24f, cy + s * 0.23f)
        canvas.drawArc(rect, -48f, 96f, false, strokePaint)
    }

    private fun drawNotificationCircle(canvas: Canvas, w: Float, h: Float) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        fillPaint.shader = null
        fillPaint.color = 0xFF0B84C6.toInt()
        canvas.drawCircle(cx, cy, s * 0.48f, fillPaint)
        drawBell(canvas, cx, cy, s * 0.56f, Color.WHITE)
    }

    private fun drawReplyBubble(canvas: Canvas, w: Float, h: Float) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.47f
        val bw = s * 0.72f
        val bh = s * 0.54f
        fillPaint.shader = null
        fillPaint.color = Color.WHITE
        rect.set(cx - bw * 0.5f, cy - bh * 0.5f, cx + bw * 0.5f, cy + bh * 0.5f)
        canvas.drawRoundRect(rect, s * 0.12f, s * 0.12f, fillPaint)

        path.reset()
        path.moveTo(cx - bw * 0.28f, cy + bh * 0.46f)
        path.lineTo(cx - bw * 0.42f, cy + bh * 0.78f)
        path.lineTo(cx - bw * 0.04f, cy + bh * 0.46f)
        path.close()
        canvas.drawPath(path, fillPaint)

        strokePaint.color = 0xFF1F2430.toInt()
        strokePaint.strokeWidth = (s * 0.07f).coerceAtLeast(1.4f)
        canvas.drawLine(cx - bw * 0.26f, cy - bh * 0.14f, cx + bw * 0.26f, cy - bh * 0.14f, strokePaint)
        canvas.drawLine(cx - bw * 0.26f, cy + bh * 0.14f, cx + bw * 0.14f, cy + bh * 0.14f, strokePaint)
    }

    private fun drawExpandChevron(canvas: Canvas, w: Float, h: Float) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.52f
        strokePaint.color = 0x99FFFFFF.toInt()
        strokePaint.strokeWidth = (s * 0.12f).coerceAtLeast(1.8f)
        path.reset()
        path.moveTo(cx - s * 0.25f, cy - s * 0.12f)
        path.lineTo(cx, cy + s * 0.14f)
        path.lineTo(cx + s * 0.25f, cy - s * 0.12f)
        canvas.drawPath(path, strokePaint)
    }

    private fun drawTimerIcon(canvas: Canvas, w: Float, h: Float, stopwatch: Boolean) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.53f
        val r = s * 0.36f
        val color = 0xFFF79C00.toInt()
        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.115f).coerceAtLeast(2.2f)
        canvas.drawCircle(cx, cy, r, strokePaint)

        // Top stopwatch crown + neck
        fillPaint.shader = null
        fillPaint.color = color
        rect.set(cx - s * 0.12f, cy - r - s * 0.14f, cx + s * 0.12f, cy - r - s * 0.04f)
        canvas.drawRoundRect(rect, s * 0.04f, s * 0.04f, fillPaint)
        if (stopwatch) {
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(42f)
            rect.set(-s * 0.055f, -r - s * 0.11f, s * 0.055f, -r - s * 0.02f)
            canvas.drawRoundRect(rect, s * 0.03f, s * 0.03f, fillPaint)
            canvas.restore()
        }

        // Clock hands
        strokePaint.strokeWidth = (s * 0.095f).coerceAtLeast(2.0f)
        canvas.drawLine(cx, cy - r * 0.56f, cx, cy, strokePaint)
        if (stopwatch) {
            canvas.drawLine(cx, cy, cx + r * 0.44f, cy - r * 0.28f, strokePaint)
        } else {
            canvas.drawLine(cx, cy, cx + r * 0.42f, cy + r * 0.24f, strokePaint)
        }
    }

    private fun drawMicGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        fillPaint.shader = null
        fillPaint.color = color
        val mw = s * 0.30f
        val mh = s * 0.50f
        rect.set(cx - mw * 0.5f, cy - mh * 0.68f, cx + mw * 0.5f, cy + mh * 0.32f)
        canvas.drawRoundRect(rect, mw * 0.5f, mw * 0.5f, fillPaint)

        strokePaint.color = color
        strokePaint.strokeWidth = (s * 0.09f).coerceAtLeast(1.5f)
        val arcW = s * 0.54f
        val arcH = s * 0.48f
        rect.set(cx - arcW * 0.5f, cy - arcH * 0.22f, cx + arcW * 0.5f, cy + arcH * 0.72f)
        canvas.drawArc(rect, 15f, 150f, false, strokePaint)
        canvas.drawLine(cx, cy + arcH * 0.72f, cx, cy + s * 0.46f, strokePaint)
        canvas.drawLine(cx - s * 0.16f, cy + s * 0.46f, cx + s * 0.16f, cy + s * 0.46f, strokePaint)
    }

    private fun drawRecordingPill(canvas: Canvas, w: Float, h: Float) {
        val pw = w * 0.96f
        val ph = minOf(h * 0.90f, pw * 0.72f)
        val pl = (w - pw) * 0.5f
        val pt = (h - ph) * 0.5f
        fillPaint.shader = null
        fillPaint.color = 0xFFF2352C.toInt()
        rect.set(pl, pt, pl + pw, pt + ph)
        canvas.drawRoundRect(rect, ph * 0.5f, ph * 0.5f, fillPaint)
        drawMicGlyph(canvas, w * 0.5f, h * 0.5f, ph * 0.62f, Color.WHITE)
    }

    private fun drawRecordingCircle(canvas: Canvas, w: Float, h: Float) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        fillPaint.shader = null
        fillPaint.color = 0xFFF2352C.toInt()
        canvas.drawCircle(cx, cy, s * 0.48f, fillPaint)
        drawMicGlyph(canvas, cx, cy, s * 0.56f, Color.WHITE)
    }

    private fun drawDownloadProgress(canvas: Canvas, w: Float, h: Float, progress: Int) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val stroke = (s * 0.125f).coerceAtLeast(2.2f)
        val r = s * 0.42f - stroke * 0.5f
        rect.set(cx - r, cy - r, cx + r, cy + r)

        // Track ring
        strokePaint.color = 0x3D0A84FF
        strokePaint.strokeWidth = stroke
        canvas.drawArc(rect, 0f, 360f, false, strokePaint)

        // Active sweep arc
        val pct = (if (progress in 0..100) progress else 68).coerceIn(2, 100)
        strokePaint.color = 0xFF0A84FF.toInt()
        canvas.drawArc(rect, -90f, 360f * (pct / 100f), false, strokePaint)

        // Crisp downward arrow inside
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = (s * 0.095f).coerceAtLeast(1.8f)
        val ah = s * 0.18f
        canvas.drawLine(cx, cy - ah, cx, cy + ah, strokePaint)
        path.reset()
        path.moveTo(cx - ah * 0.85f, cy + ah * 0.25f)
        path.lineTo(cx, cy + ah)
        path.lineTo(cx + ah * 0.85f, cy + ah * 0.25f)
        canvas.drawPath(path, strokePaint)
    }

    private fun drawGeometryAlign(canvas: Canvas, w: Float, h: Float) {
        val s = minOf(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        fillPaint.shader = null
        fillPaint.color = 0xFF3B82F6.toInt()
        canvas.drawCircle(cx, cy, s * 0.48f, fillPaint)

        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = (s * 0.075f).coerceAtLeast(1.5f)
        val r = s * 0.22f
        canvas.drawCircle(cx, cy, r, strokePaint)
        val outer = s * 0.34f
        val inner = s * 0.13f
        canvas.drawLine(cx - outer, cy, cx - inner, cy, strokePaint)
        canvas.drawLine(cx + inner, cy, cx + outer, cy, strokePaint)
        canvas.drawLine(cx, cy - outer, cx, cy - inner, strokePaint)
        canvas.drawLine(cx, cy + inner, cx, cy + outer, strokePaint)
        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, s * 0.055f, fillPaint)
    }
}

/**
 * Pure Android View rendering either an app/album/avatar bitmap clipped cleanly,
 * or an exact crisp dynamicSpot vector icon via [IslandIconRenderer].
 */
class IslandIconView(context: Context) : View(context) {
    private var bitmap: Bitmap? = null
    private var iconType: IslandIconType = IslandIconType.NOTIFICATION_DEFAULT
    private var tintColor: Int = Color.WHITE
    private var cornerFraction: Float = 0.5f
    private var progress: Int = -1
    private val clipPath = Path()
    private val rectF = RectF()
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun setIcon(
        bmp: Bitmap?,
        type: IslandIconType,
        tintColor: Int = Color.WHITE,
        circle: Boolean = true,
        progress: Int = -1,
    ) {
        this.bitmap = bmp
        this.iconType = type
        this.tintColor = tintColor
        this.cornerFraction = if (circle) 0.5f else 0.26f
        this.progress = progress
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
            IslandIconRenderer.draw(canvas, w, h, iconType, tintColor, progress)
        }
    }
}
