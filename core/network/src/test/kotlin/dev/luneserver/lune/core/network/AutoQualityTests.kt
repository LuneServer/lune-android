package dev.luneserver.lune.core.network

import dev.luneserver.lune.core.network.models.PlaybackPlan
import dev.luneserver.lune.core.network.playback.AutoQuality
import dev.luneserver.lune.core.network.playback.NetworkProbe
import dev.luneserver.lune.core.network.playback.NetworkProbeCache
import dev.luneserver.lune.core.network.playback.StallTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mirrors `web/test/autoQuality.test.ts` (`LuneServer/lune` PR #123) plus quality ladder and
 * probe cache checks.
 */
class AutoQualityTests {
    private val t0 = 1_000_000L
    private val afterGrace = t0 + AutoQuality.STALL_GRACE_MS + 1L

    private fun plan(limitBitrate: Long? = null, limitedBy: String? = null) = PlaybackPlan(
        sessionId = "s",
        itemId = "i",
        mode = "transcode",
        streamUrl = "/stream/s/master.m3u8",
        limitBitrate = limitBitrate,
        limitedBy = limitedBy,
    )

    @Test
    fun twoStallsWithinWindowCallForStepDown() {
        val t = StallTracker()
        t.reset(t0)
        assertFalse(t.onStall(afterGrace, paused = false))
        t.endStall()
        assertTrue(t.onStall(afterGrace + 10_000L, paused = false))
    }

    @Test
    fun stallsInsideGracePeriodAreIgnored() {
        val t = StallTracker()
        t.reset(t0)
        assertFalse(t.onStall(t0 + 100L, paused = false))
        t.endStall()
        assertFalse(t.onStall(t0 + 200L, paused = false))
    }

    @Test
    fun longStallWhilePlayingCallsForStepDown() {
        val t = StallTracker()
        t.reset(t0)
        t.onStall(afterGrace, paused = false)
        assertFalse(t.longStallDue(afterGrace + AutoQuality.LONG_STALL_MS - 1L, paused = false))
        assertTrue(t.longStallDue(afterGrace + AutoQuality.LONG_STALL_MS, paused = false))
        assertFalse("a step-down ends the stall", t.stalling)
    }

    @Test
    fun pausingDuringStallNeverCountsAsLongStall() {
        val t = StallTracker()
        t.reset(t0)
        t.onStall(afterGrace, paused = false)
        assertFalse(t.longStallDue(afterGrace + AutoQuality.LONG_STALL_MS * 3L, paused = true))
        assertFalse(t.stalling)
        assertFalse(t.longStallDue(afterGrace + AutoQuality.LONG_STALL_MS * 4L, paused = false))
    }

    @Test
    fun pauseEventEndingStallStopsLongStallCheck() {
        val t = StallTracker()
        t.reset(t0)
        t.onStall(afterGrace, paused = false)
        t.endStall()
        assertFalse(t.longStallDue(afterGrace + AutoQuality.LONG_STALL_MS * 2L, paused = false))
    }

    @Test
    fun waitingEventsWhilePausedAreNotCounted() {
        val t = StallTracker()
        t.reset(t0)
        assertFalse(t.onStall(afterGrace, paused = true))
        assertFalse(t.onStall(afterGrace + 1_000L, paused = true))
        assertFalse(t.stalling)
        assertFalse(t.onStall(afterGrace + 2_000L, paused = false))
    }

    @Test
    fun planIsLowerMatchesWebContract() {
        val mbps = 1_000_000L
        assertTrue(AutoQuality.planIsLower((1.5 * mbps).toLong(), "auto_step_down", 4 * mbps))
        assertFalse(AutoQuality.planIsLower(0L, null, 4 * mbps))
        assertFalse(AutoQuality.planIsLower(10 * mbps, null, 0L, 8 * mbps))
        assertFalse(AutoQuality.planIsLower(4 * mbps, "user_cap", 4 * mbps))
        assertTrue(AutoQuality.planIsLower(10 * mbps, "auto_step_down", 0L, 20 * mbps))
    }

    @Test
    fun seekDuringStepDownRestartsAtCurrentPosition() {
        assertNull(AutoQuality.stepDownRestartMs(4, 4, 95_500L))
        assertEquals(312_250L, AutoQuality.stepDownRestartMs(4, 5, 312_250L))
        assertEquals(0L, AutoQuality.stepDownRestartMs(4, 7, 0L))
    }

    @Test
    fun unifiedLadderFilteringAndStartSelection() {
        assertEquals(
            listOf("4k-40", "1080p-20", "1080p-10", "720p", "480p", "360p"),
            AutoQuality.QUALITY_LADDER.map { it.id },
        )
        // 1920×800 scope movie still offers 1080p but not 4K
        val scope = AutoQuality.presetsForSource(1920, 800).map { it.id }
        assertEquals(listOf("original", "1080p-20", "1080p-10", "720p", "480p", "360p"), scope)

        // 720p source hides 4K and 1080p rungs
        val hd = AutoQuality.presetsForSource(1280, 720).map { it.id }
        assertEquals(listOf("original", "720p", "480p", "360p"), hd)

        // 6 Mbps measured throughput → 4.8 Mbps budget → picks 720p · 4 Mbps for 20 Mbps 1080p source
        val avail = AutoQuality.presetsForSource(1920, 1080)
        val picked = AutoQuality.pickStartPreset(avail, throughputBps = 6_000_000.0, sourceBitrate = 20_000_000L)
        assertEquals("720p", picked?.id)

        // Next lower rung from 4 Mbps is 480p · 1.5 Mbps
        val lower = AutoQuality.nextLowerPreset(avail, plan(4_000_000L, "auto"), 20_000_000L)
        assertEquals("480p", lower?.id)

        assertEquals("720p · 4 Mbps", AutoQuality.describeCurrentQuality(plan(4_000_000L, "auto"), 1080))
        assertEquals("Original", AutoQuality.describeCurrentQuality(plan(null, null), 1080))
        assertEquals("Limited to 4 Mbps by your server", AutoQuality.serverLimitNote(plan(4_000_000L, "user_cap")))
    }

    @Test
    fun probeCacheRespectsOriginTtlAndClear() {
        NetworkProbeCache.clear()
        NetworkProbeCache.put("https://a.example", NetworkProbe(remote = true, throughputBps = 12_000_000.0), nowMs = 1_000L)
        assertEquals(12_000_000.0, NetworkProbeCache.get("https://a.example", nowMs = 60_000L)?.throughputBps)
        assertNull(NetworkProbeCache.get("https://b.example", nowMs = 60_000L))
        assertNull(NetworkProbeCache.get("https://a.example", nowMs = 1_000L + AutoQuality.PROBE_CACHE_MS + 1L))
        NetworkProbeCache.clear()
        assertNull(NetworkProbeCache.get("https://a.example", nowMs = 2_000L))
    }
}
