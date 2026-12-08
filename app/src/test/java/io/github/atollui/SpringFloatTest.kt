package io.github.atollui

import io.github.atollui.island.physics.SpringFloat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpringFloatTest {

    @Test
    fun settlesToTarget() {
        val sp = SpringFloat(initialValue = 0f, stiffness = 260f, dampingRatio = 0.82f)
        sp.setTarget(100f)
        var steps = 0
        while (sp.step(0.016f) && steps < 300) {
            steps++
        }
        assertTrue("Spring should settle well within 5s", steps < 200)
        assertTrue(sp.isSettled)
        assertEquals(100f, sp.value, 0.5f)
        assertEquals(0f, sp.velocity, 0.1f)
    }

    @Test
    fun criticallyDampedNeverOvershootsFromRest() {
        val (k, z) = SpringFloat.springPresetParams(0)
        assertEquals(1.0f, z, 0.001f)
        val sp = SpringFloat(initialValue = 0f, stiffness = k, dampingRatio = z)
        sp.setTarget(200f)
        var maxVal = 0f
        for (i in 0 until 200) {
            sp.step(0.016f)
            if (sp.value > maxVal) maxVal = sp.value
        }
        assertTrue("Critically damped spring should not overshoot 200f: max=$maxVal", maxVal <= 200.5f)
    }

    @Test
    fun interruptibleRetargetPreservesVelocity() {
        val sp = SpringFloat(initialValue = 0f, stiffness = 260f, dampingRatio = 0.82f)
        sp.setTarget(300f)
        for (i in 0 until 5) {
            sp.step(0.016f)
        }
        val midValue = sp.value
        val midVelocity = sp.velocity
        assertTrue("Velocity should be strongly positive mid-flight", midVelocity > 50f)

        sp.setTarget(0f)
        assertEquals(midValue, sp.value, 0.001f)
        assertEquals(midVelocity, sp.velocity, 0.001f)

        var steps = 0
        while (sp.step(0.016f) && steps < 300) steps++
        assertEquals(0f, sp.value, 0.5f)
    }

    @Test
    fun reducedMotionSnapsImmediately() {
        val sp = SpringFloat(initialValue = 10f)
        sp.setTarget(250f, immediateIfReducedMotion = true)
        assertEquals(250f, sp.value, 0.001f)
        assertEquals(0f, sp.velocity, 0.001f)
        assertTrue(sp.isSettled)
        assertFalse(sp.step(0.016f))
    }

    @Test
    fun rubberbandCompressesOvershootAndPreservesSign() {
        val pos = SpringFloat.rubberband(100f, 100f, 0.55f)
        val neg = SpringFloat.rubberband(-100f, 100f, 0.55f)
        assertTrue(pos in 30f..60f)
        assertEquals(-pos, neg, 0.01f)
        assertTrue(SpringFloat.project(1000f) > 400f)
    }
}
