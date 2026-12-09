package io.github.atollui

import io.github.atollui.config.IslandConfig
import io.github.atollui.config.IslandIPC
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandConfigTest {

    @Test
    fun jsonRoundTripPreservesAllFields() {
        val orig = IslandConfig(
            enabled = true,
            moduleNotification = true,
            moduleMedia = false,
            moduleSystemState = true,
            sysCharging = false,
            sysBluetooth = true,
            sysRinger = true,
            moduleLiveActivity = true,
            liveTimer = false,
            liveCall = true,
            liveRecording = false,
            liveDownload = true,
            notifTimeoutMs = 6000L,
            hideContentOnLockscreen = true,
            filterMode = "whitelist",
            filteredPackages = setOf("com.tencent.mm", "com.eg.android.AlipayGphone"),
            autoExpandPackages = setOf("com.tencent.mm", "com.tencent.mobileqq"),
            mediaDynamicColor = false,
            mediaShowProgress = false,
            cutoutPreset = 0,
            offsetXdp = -24,
            offsetYdp = 14,
            pillWidthDp = 166,
            pillHeightDp = 38,
            expandedOffsetXdp = 18,
            expandedOffsetYdp = 42,
            expandedWidthAddDp = -20,
            expandedHeightAddDp = 24,
            expandedRadiusDp = 28,
            capsuleStyle = 1,
            springPreset = 2,
            hapticFeedback = false,
            hideInLandscape = false,
            autoHideInForegroundApp = false,
            hideOnNotificationShade = false,
            themeMode = 2,
        )
        val parsed = IslandConfig.fromJson(orig.toJson())
        assertEquals(orig, parsed)
    }

    @Test
    fun clampingRestrictsOutOfRangeValues() {
        val extreme = IslandConfig(
            notifTimeoutMs = 999999L,
            filterMode = "invalid",
            cutoutPreset = 99,
            offsetXdp = -900,
            offsetYdp = 500,
            pillWidthDp = 10,
            pillHeightDp = 200,
            expandedOffsetXdp = 500,
            expandedOffsetYdp = 999,
            expandedWidthAddDp = -999,
            expandedHeightAddDp = 999,
            expandedRadiusDp = 5,
            capsuleStyle = 7,
            springPreset = -3,
            themeMode = 9,
        ).clamped()

        assertEquals(10000L, extreme.notifTimeoutMs)
        assertEquals("blacklist", extreme.filterMode)
        assertEquals(2, extreme.cutoutPreset)
        assertEquals(-150, extreme.offsetXdp)
        assertEquals(60, extreme.offsetYdp)
        assertEquals(100, extreme.pillWidthDp)
        assertEquals(90, extreme.pillHeightDp)
        assertEquals(120, extreme.expandedOffsetXdp)
        assertEquals(160, extreme.expandedOffsetYdp)
        assertEquals(-120, extreme.expandedWidthAddDp)
        assertEquals(120, extreme.expandedHeightAddDp)
        assertEquals(18, extreme.expandedRadiusDp)
        assertEquals(1, extreme.capsuleStyle)
        assertEquals(0, extreme.springPreset)
        assertEquals(3, extreme.themeMode)
    }

    @Test
    fun packageFilteringAppliesBlacklistWhitelistAndSelfExclusion() {
        val black = IslandConfig(filterMode = "blacklist", filteredPackages = setOf("com.spam.app"))
        assertFalse(black.isPackageAllowed(IslandIPC.PACKAGE_NAME))
        assertFalse(black.isPackageAllowed("com.android.systemui"))
        assertFalse(black.isPackageAllowed("com.spam.app"))
        assertTrue(black.isPackageAllowed("com.tencent.mm"))

        val white = IslandConfig(filterMode = "whitelist", filteredPackages = setOf("com.tencent.mm"))
        assertTrue(white.isPackageAllowed("com.tencent.mm"))
        assertFalse(white.isPackageAllowed("com.other.app"))
        assertFalse(white.isPackageAllowed(IslandIPC.PACKAGE_NAME))

        val all = IslandConfig(filterMode = "all", filteredPackages = setOf("com.spam.app"))
        assertTrue(all.isPackageAllowed("com.spam.app"))
        assertFalse(all.isPackageAllowed(IslandIPC.PACKAGE_NAME))
    }

    @Test
    fun autoExpandMatchesSelectedPackagesOnly() {
        val cfg = IslandConfig(autoExpandPackages = setOf("com.tencent.mm"))
        assertTrue(cfg.shouldAutoExpand("com.tencent.mm"))
        assertFalse(cfg.shouldAutoExpand("com.tencent.mobileqq"))
        assertFalse(cfg.shouldAutoExpand(""))
    }
}
