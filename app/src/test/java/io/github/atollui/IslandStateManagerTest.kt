package io.github.atollui

import io.github.atollui.island.model.IslandItem
import io.github.atollui.island.model.IslandStateManager
import io.github.atollui.island.model.ModuleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IslandStateManagerTest {

    @Test
    fun ordersByPriorityAndSupportsCycling() {
        var latestPrimary: IslandItem? = null
        var latestCount = 0
        val mgr = IslandStateManager { primary, _, count ->
            latestPrimary = primary
            latestCount = count
        }

        val media = IslandItem("media:1", ModuleType.MEDIA, IslandItem.PRIORITY_MEDIA, "Song", updatedAtMs = 100L)
        val live = IslandItem("live:1", ModuleType.LIVE_ACTIVITY, IslandItem.PRIORITY_LIVE_ACTIVITY, "Timer", updatedAtMs = 200L)
        val call = IslandItem("call:1", ModuleType.LIVE_ACTIVITY, IslandItem.PRIORITY_CALL, "Call", updatedAtMs = 150L)

        mgr.upsert(media)
        assertEquals("media:1", latestPrimary?.id)

        mgr.upsert(live)
        assertEquals("live:1", latestPrimary?.id)

        mgr.upsert(call)
        assertEquals("call:1", latestPrimary?.id)
        assertEquals(3, latestCount)

        mgr.cycleNext(true)
        assertEquals("live:1", latestPrimary?.id)

        mgr.cycleNext(true)
        assertEquals("media:1", latestPrimary?.id)
    }

    @Test
    fun purgeExpiredAndRemoveByModule() {
        val mgr = IslandStateManager()
        mgr.upsert(IslandItem("notif:1", ModuleType.NOTIFICATION, IslandItem.PRIORITY_NOTIFICATION, "N1", expiresAtMs = 1000L, updatedAtMs = 500L))
        mgr.upsert(IslandItem("notif:2", ModuleType.NOTIFICATION, IslandItem.PRIORITY_NOTIFICATION, "N2", expiresAtMs = 5000L, updatedAtMs = 600L))
        mgr.upsert(IslandItem("media:1", ModuleType.MEDIA, IslandItem.PRIORITY_MEDIA, "Music", expiresAtMs = 0L, updatedAtMs = 400L))

        val nextExp = mgr.purgeExpired(nowMs = 2000L)
        assertEquals(5000L, nextExp)
        assertEquals(2, mgr.snapshot().size)

        mgr.removeByModule(ModuleType.NOTIFICATION)
        assertEquals(1, mgr.snapshot().size)
        assertEquals("media:1", mgr.snapshot().first().id)

        mgr.remove("media:1")
        assertNull(mgr.snapshot().firstOrNull())
    }
}
