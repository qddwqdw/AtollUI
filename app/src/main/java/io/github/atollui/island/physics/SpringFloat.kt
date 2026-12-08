package io.github.atollui.island.physics

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Interruptible damped spring oscillator (mass = 1f) preserving value and velocity
 * across target retargeting and gesture velocity handoffs.
 */
class SpringFloat(
    initialValue: Float = 0f,
    var stiffness: Float = 260f,
    var dampingRatio: Float = 0.82f,
    private val valueThreshold: Float = 0.25f,
    private val velocityThreshold: Float = 2.0f,
) {
    var value: Float = initialValue
    var velocity: Float = 0f
    var target: Float = initialValue
        private set

    val isSettled: Boolean
        get() = abs(target - value) <= valueThreshold && abs(velocity) <= velocityThreshold

    fun configure(stiffness: Float, dampingRatio: Float) {
        this.stiffness = stiffness.coerceAtLeast(20f)
        this.dampingRatio = dampingRatio.coerceIn(0.35f, 1.5f)
    }

    fun setTarget(newTarget: Float, immediateIfReducedMotion: Boolean = false) {
        target = newTarget
        if (immediateIfReducedMotion) {
            snapTo(newTarget)
        }
    }

    fun snapTo(v: Float) {
        value = v
        target = v
        velocity = 0f
    }

    fun step(dtSec: Float): Boolean {
        if (isSettled) {
            value = target
            velocity = 0f
            return false
        }
        var remaining = dtSec.coerceIn(0.0005f, 0.032f)
        val c = 2f * dampingRatio * sqrt(stiffness)
        while (remaining > 0f) {
            val h = if (remaining > 0.004f) 0.004f else remaining
            val displacement = value - target
            val accel = -stiffness * displacement - c * velocity
            velocity += accel * h
            value += velocity * h
            remaining -= h
        }
        if (isSettled) {
            value = target
            velocity = 0f
            return false
        }
        return true
    }

    companion object {
        fun springPresetParams(preset: Int): Pair<Float, Float> = when (preset) {
            0 -> 360f to 1.0f  // Snappy critically damped
            2 -> 220f to 0.68f // Playful spring bounce
            else -> 260f to 0.82f // Apple fluid
        }

        fun rubberband(overshoot: Float, dimension: Float, constant: Float = 0.55f): Float {
            if (dimension <= 0f || overshoot == 0f) return 0f
            val absOver = abs(overshoot)
            val result = (overshoot * dimension * constant) / (dimension + constant * absOver)
            return result
        }

        fun project(velocityPxPerSec: Float, decayPerMs: Float = 0.998f): Float {
            if (decayPerMs <= 0f || decayPerMs >= 1f) return 0f
            return (velocityPxPerSec / 1000f) * decayPerMs / (1f - decayPerMs)
        }
    }
}
