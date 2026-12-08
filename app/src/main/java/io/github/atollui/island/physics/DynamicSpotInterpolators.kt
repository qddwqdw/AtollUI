package io.github.atollui.island.physics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Interpolators & interruptible morph tracks aligned with dynamicSpot 2.01 motion curves.
 * Pure Kotlin math (zero Android dependencies) so all curves are unit-testable on the JVM.
 */
object DynamicSpotInterpolators {

    /**
     * Exact formula matching dynamicSpot's custom bounce interpolator (`1 - exp(-a*t*10) * cos(b*t*10)`).
     * Endpoint-normalized at t=0 -> 0f and t>=1 -> 1f.
     */
    fun dampedHarmonic(t: Float, amplitude: Float = 0.68f, frequency: Float = 0.38f): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        val endDecay = exp((-amplitude * 10f).toDouble()) * cos((frequency * 10f).toDouble())
        val raw = 1.0 - exp((-amplitude * t * 10f).toDouble()) * cos((frequency * t * 10f).toDouble())
        val denom = 1.0 - endDecay
        return if (abs(denom) > 1e-6) (raw / denom).toFloat() else raw.toFloat()
    }

    /**
     * Standard Android OvershootInterpolator: `(t-1)^2 * ((tension + 1)*(t-1) + tension) + 1`.
     */
    fun overshoot(t: Float, tension: Float = 1.2f): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        val s = t - 1f
        return s * s * ((tension + 1f) * s + tension) + 1f
    }

    /**
     * Solves cubic Bezier Y for a given X progress t in [0, 1] via Newton + binary search fallback.
     */
    fun cubicBezier(t: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f

        var u = t
        for (i in 0 until 8) {
            val inv = 1f - u
            val cx = 3f * inv * inv * u * x1 + 3f * inv * u * u * x2 + u * u * u
            val err = cx - t
            if (abs(err) < 1e-5f) break
            val dx = 3f * inv * inv * x1 + 6f * inv * u * (x2 - x1) + 3f * u * u * (1f - x2)
            if (abs(dx) < 1e-5f) break
            u = (u - err / dx).coerceIn(0f, 1f)
        }

        // Refinement bracket in case slope was flat
        var lo = 0f
        var hi = 1f
        var checkX = sampleCubic(u, x1, x2)
        if (abs(checkX - t) > 5e-4f) {
            u = t
            for (i in 0 until 12) {
                checkX = sampleCubic(u, x1, x2)
                if (abs(checkX - t) < 1e-5f) break
                if (t > checkX) lo = u else hi = u
                u = 0.5f * (lo + hi)
            }
        }
        return sampleCubic(u, y1, y2)
    }

    private fun sampleCubic(u: Float, p1: Float, p2: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * p1 + 3f * inv * u * u * p2 + u * u * u
    }

    /** Exact dynamicSpot collapse cubic bezier (0.28, 1.18, 0.45, 1.0). */
    fun cubicBezierCollapse(t: Float): Float = cubicBezier(t, 0.28f, 1.18f, 0.45f, 1.0f)

    /** Standard Material / Android FastOutSlowIn cubic bezier (0.4, 0.0, 0.2, 1.0). */
    fun fastOutSlowIn(t: Float): Float = cubicBezier(t, 0.4f, 0.0f, 0.2f, 1.0f)

    /** Standard Android AccelerateDecelerateInterpolator. */
    fun accelerateDecelerate(t: Float): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        return (cos((t + 1.0) * PI) * 0.5 + 0.5).toFloat()
    }

    /** Standard Android CycleInterpolator. */
    fun cycle(t: Float, cycles: Float = 1f): Float {
        return sin(2.0 * PI * cycles * t).toFloat()
    }
}

enum class CurveType {
    OVERSHOOT_ENTER,
    DAMPED_EXPAND,
    DAMPED_EXPAND_X,
    BEZIER_COLLAPSE,
    ACCEL_DECEL_HIDE,
    FAST_OUT_SLOW_IN,
    LINEAR,
}

/**
 * Interruptible animation value track: re-targeting mid-flight preserves current live [value]
 * seamlessly and runs the chosen dynamicSpot curve over [durationSec].
 */
class MorphTrack(initialValue: Float = 0f) {
    var from: Float = initialValue
        private set
    var to: Float = initialValue
        private set
    var value: Float = initialValue
        private set
    var elapsedSec: Float = 0f
        private set
    var durationSec: Float = 0f
        private set
    var delaySec: Float = 0f
        private set
    var curve: CurveType = CurveType.LINEAR
        private set
    var param1: Float = 0f
        private set
    var param2: Float = 0f
        private set
    var isActive: Boolean = false
        private set

    fun snapTo(v: Float) {
        from = v
        to = v
        value = v
        elapsedSec = 0f
        durationSec = 0f
        delaySec = 0f
        isActive = false
    }

    fun animateTo(
        target: Float,
        durationSec: Float,
        curve: CurveType,
        param1: Float = 0f,
        param2: Float = 0f,
        delaySec: Float = 0f,
        immediate: Boolean = false,
    ) {
        if (immediate || durationSec <= 0.001f) {
            snapTo(target)
            return
        }
        if (!isActive && abs(value - target) <= 0.0005f) {
            snapTo(target)
            return
        }
        if (isActive && abs(to - target) <= 0.0005f && curve == this.curve) {
            return
        }
        this.from = this.value
        this.to = target
        this.elapsedSec = 0f
        this.durationSec = durationSec
        this.delaySec = delaySec.coerceAtLeast(0f)
        this.curve = curve
        this.param1 = param1
        this.param2 = param2
        this.isActive = true
    }

    fun step(dtSec: Float): Boolean {
        if (!isActive) return false
        val dt = dtSec.coerceIn(0.0005f, 0.05f)
        elapsedSec += dt
        if (elapsedSec < delaySec) {
            return true
        }
        val activeElapsed = elapsedSec - delaySec
        if (activeElapsed >= durationSec) {
            value = to
            from = to
            isActive = false
            return false
        }
        val t = (activeElapsed / durationSec).coerceIn(0f, 1f)
        val eased = when (curve) {
            CurveType.OVERSHOOT_ENTER -> DynamicSpotInterpolators.overshoot(t, param1.takeIf { it > 0f } ?: 1.2f)
            CurveType.DAMPED_EXPAND -> DynamicSpotInterpolators.dampedHarmonic(
                t,
                amplitude = if (param1 > 0f) param1 else 0.68f,
                frequency = if (param2 > 0f) param2 else 0.38f,
            )
            CurveType.DAMPED_EXPAND_X -> DynamicSpotInterpolators.dampedHarmonic(
                t,
                amplitude = if (param1 > 0f) param1 else 0.60f,
                frequency = if (param2 > 0f) param2 else 0.40f,
            )
            CurveType.BEZIER_COLLAPSE -> DynamicSpotInterpolators.cubicBezierCollapse(t)
            CurveType.ACCEL_DECEL_HIDE -> DynamicSpotInterpolators.accelerateDecelerate(t)
            CurveType.FAST_OUT_SLOW_IN -> DynamicSpotInterpolators.fastOutSlowIn(t)
            CurveType.LINEAR -> t
        }
        value = from + (to - from) * eased
        return true
    }
}
