package io.github.atollui

import io.github.atollui.island.physics.CurveType
import io.github.atollui.island.physics.DynamicSpotInterpolators
import io.github.atollui.island.physics.MorphTrack
import io.github.atollui.island.ui.IslandIconType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicSpotInterpolatorsTest {

    @Test
    fun dampedHarmonicHitsEndpointsAndOvershoots() {
        assertEquals(0f, DynamicSpotInterpolators.dampedHarmonic(0f), 0.0001f)
        assertEquals(1f, DynamicSpotInterpolators.dampedHarmonic(1f), 0.0001f)
        assertEquals(0f, DynamicSpotInterpolators.dampedHarmonic(-0.1f), 0.0001f)
        assertEquals(1f, DynamicSpotInterpolators.dampedHarmonic(1.2f), 0.0001f)

        val peak = (0..100).maxOf { i ->
            DynamicSpotInterpolators.dampedHarmonic(i / 100f, amplitude = 0.68f, frequency = 0.38f)
        }
        assertTrue("dampedHarmonic(0.68, 0.38) should overshoot slightly above 1.0, peak=$peak", peak > 1.005f)
    }

    @Test
    fun overshootCurveMatchesAndroidSemantics() {
        assertEquals(0f, DynamicSpotInterpolators.overshoot(0f, 1.2f), 0.0001f)
        assertEquals(1f, DynamicSpotInterpolators.overshoot(1f, 1.2f), 0.0001f)
        val peak = (0..100).maxOf { i ->
            DynamicSpotInterpolators.overshoot(i / 100f, tension = 1.2f)
        }
        assertTrue("Overshoot with tension 1.2 should peak > 1.05, peak=$peak", peak > 1.05f)
    }

    @Test
    fun cubicBezierCollapseMatchesDynamicSpotCurve() {
        assertEquals(0f, DynamicSpotInterpolators.cubicBezierCollapse(0f), 0.0001f)
        assertEquals(1f, DynamicSpotInterpolators.cubicBezierCollapse(1f), 0.0001f)
        val mid = (0..100).maxOf { i ->
            DynamicSpotInterpolators.cubicBezierCollapse(i / 100f)
        }
        assertTrue("cubicBezier(0.28, 1.18, 0.45, 1.0) should subtly overshoot > 1.0, max=$mid", mid > 1.005f)
    }

    @Test
    fun accelerateDecelerateAndCycleMatchExpectedValues() {
        assertEquals(0f, DynamicSpotInterpolators.accelerateDecelerate(0f), 0.0001f)
        assertEquals(0.5f, DynamicSpotInterpolators.accelerateDecelerate(0.5f), 0.001f)
        assertEquals(1f, DynamicSpotInterpolators.accelerateDecelerate(1f), 0.0001f)
        assertTrue(DynamicSpotInterpolators.accelerateDecelerate(0.75f) > DynamicSpotInterpolators.accelerateDecelerate(0.25f))

        assertEquals(0f, DynamicSpotInterpolators.cycle(0f, 1f), 0.001f)
        assertEquals(1f, DynamicSpotInterpolators.cycle(0.25f, 1f), 0.001f)
        assertEquals(0f, DynamicSpotInterpolators.cycle(0.5f, 1f), 0.001f)
        assertEquals(-1f, DynamicSpotInterpolators.cycle(0.75f, 1f), 0.001f)
        assertEquals(0f, DynamicSpotInterpolators.cycle(1f, 1f), 0.001f)
    }

    @Test
    fun morphTrackPreservesValueWhenRetargetedMidFlight() {
        val track = MorphTrack(initialValue = 20f)
        track.animateTo(220f, durationSec = 0.50f, curve = CurveType.OVERSHOOT_ENTER, param1 = 1.2f)
        assertTrue(track.isActive)

        for (i in 0 until 8) {
            track.step(0.016f)
        }
        val midValue = track.value
        assertTrue("Expected track mid-flight above 40, got $midValue", midValue > 40f)

        track.animateTo(20f, durationSec = 0.40f, curve = CurveType.BEZIER_COLLAPSE)
        assertEquals(midValue, track.value, 0.0001f)

        var steps = 0
        while (track.step(0.016f) && steps < 100) {
            steps++
        }
        assertFalse(track.isActive)
        assertEquals(20f, track.value, 0.001f)
    }

    @Test
    fun wideBadgeMetadataCoversDynamicSpotPillIcons() {
        assertTrue(IslandIconType.BATTERY_CHARGING.isWideBadge())
        assertTrue(IslandIconType.BATTERY_FULL.isWideBadge())
        assertTrue(IslandIconType.BATTERY_LOW.isWideBadge())
        assertTrue(IslandIconType.BLUETOOTH_PILL.isWideBadge())
        assertTrue(IslandIconType.RINGER_SILENT.isWideBadge())
        assertTrue(IslandIconType.RINGER_VIBRATE.isWideBadge())
        assertTrue(IslandIconType.RECORDING_PILL.isWideBadge())

        assertFalse(IslandIconType.TIMER_COUNTDOWN.isWideBadge())
        assertFalse(IslandIconType.DOWNLOAD_PROGRESS.isWideBadge())
        assertFalse(IslandIconType.NOTIFICATION_DEFAULT.isWideBadge())
    }
}
