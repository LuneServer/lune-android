package dev.luneserver.lune.core.network

import dev.luneserver.lune.core.network.models.PlaybackPlan
import dev.luneserver.lune.core.network.playback.AutoQuality
import dev.luneserver.lune.core.network.playback.AutoQualityState
import dev.luneserver.lune.core.network.playback.AutoStepDownController
import dev.luneserver.lune.core.network.playback.NetworkProbe
import dev.luneserver.lune.core.network.playback.QualityRequest
import dev.luneserver.lune.core.network.playback.QualitySelection
import dev.luneserver.lune.core.network.playback.StepDownContext
import dev.luneserver.lune.core.network.playback.StepDownResult
import dev.luneserver.lune.core.network.playback.resolveLoadQuality
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Step-down gates, stall wiring, single negotiation per load and failure recovery (`lune` #123). */
class AutoStepDownTests {
    private val t0 = 1_000_000L
    private val lenientJson = Json { ignoreUnknownKeys = true }
    private val afterGrace = t0 + AutoQuality.STALL_GRACE_MS + 1L
    private val rung720 = AutoQuality.QUALITY_LADDER.first { it.id == "720p" }

    private fun plan(
        sessionId: String = "s1",
        mode: String = "transcode",
        remote: Boolean = true,
        canTranscode: Boolean = true,
        transcodeEnabled: Boolean = true,
        limitBitrate: Long? = null,
        limitedBy: String? = null,
    ) = PlaybackPlan(
        sessionId = sessionId,
        itemId = "i",
        mode = mode,
        streamUrl = "/stream/$sessionId/master.m3u8",
        transcodeEnabled = transcodeEnabled,
        remote = remote,
        canTranscode = canTranscode,
        limitBitrate = limitBitrate,
        limitedBy = limitedBy,
    )

    private fun ctx(
        plan: PlaybackPlan = plan(),
        autoMode: Boolean = true,
        inWatchTogether: Boolean = false,
        paused: Boolean = false,
    ) = StepDownContext(autoMode = autoMode, plan = plan, inWatchTogether = inWatchTogether, paused = paused)

    /** Two stalls past the grace period: a count-rule step-down is pending. */
    private fun controllerWithPendingStall(): AutoStepDownController {
        val c = AutoStepDownController()
        c.onPlanAdopted(t0)
        c.onBuffering(afterGrace, paused = false)
        c.onReady()
        c.onBuffering(afterGrace + 1_000L, paused = false)
        assertTrue(c.pendingStepDown)
        return c
    }

    // ── Gates ──────────────────────────────────────────────────────────────

    @Test
    fun gateOpensOnlyForRemoteAutoSessionsThatCanTranscode() {
        val c = AutoStepDownController()
        assertTrue(c.gateOpen(ctx()))
        assertFalse("LAN sessions never step down", c.gateOpen(ctx(plan(remote = false))))
        assertFalse("manual quality", c.gateOpen(ctx(autoMode = false)))
        assertFalse("no transcode slot", c.gateOpen(ctx(plan(canTranscode = false))))
        assertFalse("transcoding off", c.gateOpen(ctx(plan(transcodeEnabled = false))))
        assertFalse("Watch Together", c.gateOpen(ctx(inWatchTogether = true)))
        assertFalse("paused", c.gateOpen(ctx(paused = true)))
    }

    @Test
    fun stallsInWatchTogetherOrOnLanNeverStepDown() {
        assertFalse(controllerWithPendingStall().checkDue(afterGrace + 2_000L, ctx(inWatchTogether = true)))
        assertFalse(controllerWithPendingStall().checkDue(afterGrace + 2_000L, ctx(plan(remote = false))))
        assertTrue(controllerWithPendingStall().checkDue(afterGrace + 2_000L, ctx()))
    }

    @Test
    fun serverRefusalBlocksFurtherStepDownsForThatSession() = runTest {
        val c = AutoStepDownController()
        val direct = plan(sessionId = "d1", mode = "direct")
        var stopped: String? = null
        val result = c.stepDown(
            current = direct,
            next = rung720,
            sourceBitrate = 8_000_000L,
            positionMs = { 60_000L },
            isStillCurrent = { true },
            negotiate = { _, _ -> plan(sessionId = "d2", mode = "direct") }, // not limited: not lower
            stopSession = { stopped = it },
        )
        assertSame(StepDownResult.KeepCurrent, result)
        assertEquals("the unused replacement session is stopped", "d2", stopped)
        assertFalse(c.inFlight)
        assertFalse("refused once: no restart loop for this session", c.gateOpen(ctx(direct)))
        assertTrue(c.gateOpen(ctx(plan(sessionId = "d3"))))
    }

    // ── Finding 2: entering buffering also reports "not playing" ───────────

    @Test
    fun longStallSurvivesTheIsPlayingFalseThatFollowsBuffering() {
        val c = AutoStepDownController()
        c.onPlanAdopted(t0)
        // Media3 order: onPlaybackStateChanged(BUFFERING), then onIsPlayingChanged(false).
        c.onBuffering(afterGrace, paused = false)
        c.onIsPlayingChanged(playing = false, playWhenReady = true)
        assertTrue(c.stalling)
        assertFalse(c.checkDue(afterGrace + AutoQuality.LONG_STALL_MS - 1L, ctx()))
        assertTrue(c.checkDue(afterGrace + AutoQuality.LONG_STALL_MS, ctx()))
    }

    @Test
    fun pausingEndsTheStall() {
        val c = AutoStepDownController()
        c.onPlanAdopted(t0)
        c.onBuffering(afterGrace, paused = false)
        c.onIsPlayingChanged(playing = false, playWhenReady = false)
        assertFalse(c.stalling)
        assertFalse(c.checkDue(afterGrace + 60_000L, ctx()))
    }

    @Test
    fun everySeekResetsTheStallCountAndBumpsTheGeneration() {
        val c = AutoStepDownController()
        c.onPlanAdopted(t0)
        c.onBuffering(afterGrace, paused = false)
        c.onReady()
        c.onSeek(afterGrace + 500L) // e.g. an intro auto-skip
        assertEquals(1, c.seekGeneration)
        c.onBuffering(afterGrace + 1_000L, paused = false)
        assertFalse("buffering after a seek is inside the new grace period", c.pendingStepDown)
    }

    // ── Finding 8: a pending stall must not fire later ─────────────────────

    @Test
    fun pendingStallIsDroppedWhileTheGateIsClosed() {
        val c = controllerWithPendingStall()
        assertFalse(c.checkDue(afterGrace + 2_000L, ctx(autoMode = false)))
        assertFalse(c.pendingStepDown)
        assertFalse("switching to Auto later does not step down at once", c.checkDue(afterGrace + 3_000L, ctx()))
    }

    @Test
    fun pendingStallIsDroppedWhenANewPlanIsAdopted() {
        val c = controllerWithPendingStall()
        c.onPlanAdopted(afterGrace + 2_000L)
        assertFalse(c.pendingStepDown)
        assertFalse(c.checkDue(afterGrace + 2_500L, ctx(plan(sessionId = "s2"))))
    }

    @Test
    fun stallsWhileAStepDownIsInFlightDoNotTriggerASecondOne() = runTest {
        val c = controllerWithPendingStall()
        assertTrue(c.checkDue(afterGrace + 2_000L, ctx()))
        val lowered = plan(sessionId = "s2", limitBitrate = 4_000_000L, limitedBy = "auto_step_down")
        c.stepDown(
            current = plan(),
            next = rung720,
            sourceBitrate = 8_000_000L,
            positionMs = { 60_000L },
            isStillCurrent = { true },
            negotiate = { _, _ ->
                // The old stream keeps stalling while the lower rung negotiates.
                assertTrue(c.inFlight)
                c.onBuffering(afterGrace + 3_000L, paused = false)
                c.onReady()
                c.onBuffering(afterGrace + 4_000L, paused = false)
                assertFalse(c.checkDue(afterGrace + 4_100L, ctx()))
                lowered
            },
            stopSession = {},
        )
        c.onPlanAdopted(afterGrace + 5_000L)
        assertFalse(c.checkDue(afterGrace + 5_500L, ctx(lowered)))
    }

    // ── Finding 5: a failed step-down keeps playing ────────────────────────

    @Test
    fun failedStepDownKeepsTheCurrentStreamAndAllowsALaterOne() = runTest {
        val c = AutoStepDownController()
        val result = c.stepDown(
            current = plan(),
            next = rung720,
            sourceBitrate = 8_000_000L,
            positionMs = { 60_000L },
            isStillCurrent = { true },
            negotiate = { _, _ -> throw IOException("offline") },
            stopSession = {},
        )
        assertSame(StepDownResult.KeepCurrent, result)
        assertFalse("not stuck in flight", c.inFlight)
        assertTrue("Auto keeps working for this title", c.gateOpen(ctx()))
    }

    @Test
    fun successfulStepDownAdoptsTheLowerPlanWithTheStepDownReason() = runTest {
        val c = AutoStepDownController()
        val requests = mutableListOf<Pair<QualityRequest, Long>>()
        val lowered = plan(sessionId = "s2", limitBitrate = 4_000_000L, limitedBy = "auto_step_down")
        val result = c.stepDown(
            current = plan(),
            next = rung720,
            sourceBitrate = 8_000_000L,
            positionMs = { 60_000L },
            isStillCurrent = { true },
            negotiate = { r, start -> requests += r to start; lowered },
            stopSession = {},
        )
        assertEquals(StepDownResult.Adopt(lowered, lowered = true, startMs = null), result)
        assertEquals(listOf(QualityRequest.auto(rung720, "auto_step_down") to 60_000L), requests)
    }

    @Test
    fun seekDuringStepDownRenegotiatesAtTheNewPosition() = runTest {
        val c = AutoStepDownController()
        var pos = 60_000L
        val starts = mutableListOf<Long>()
        val lowered = plan(sessionId = "s2", limitBitrate = 4_000_000L, limitedBy = "auto_step_down")
        val result = c.stepDown(
            current = plan(),
            next = rung720,
            sourceBitrate = 8_000_000L,
            positionMs = { pos },
            isStillCurrent = { true },
            negotiate = { _, start ->
                starts += start
                if (starts.size == 1) {
                    pos = 300_000L
                    c.onSeek(t0)
                }
                lowered
            },
            stopSession = {},
        )
        assertEquals(listOf(60_000L, 300_000L), starts)
        assertEquals(300_000L, (result as StepDownResult.Adopt).startMs)
    }

    @Test
    fun stepDownOvertakenByAnotherLoadIsDropped() = runTest {
        val c = AutoStepDownController()
        var stopped: String? = null
        val result = c.stepDown(
            current = plan(),
            next = rung720,
            sourceBitrate = 8_000_000L,
            positionMs = { 0L },
            isStillCurrent = { false },
            negotiate = { _, _ -> plan(sessionId = "s9", limitBitrate = 4_000_000L, limitedBy = "auto_step_down") },
            stopSession = { stopped = it },
        )
        assertSame(StepDownResult.KeepCurrent, result)
        assertEquals("s9", stopped)
    }

    // ── Finding 4 / 9: one probe and one negotiation per load ──────────────

    @Test
    fun autoStartProbesOnceAndReturnsThePickWithoutAnotherLoad() = runTest {
        var probes = 0
        val available = AutoQuality.presetsForSource(1920, 1080)
        val first = resolveLoadQuality(
            selection = QualitySelection.Auto,
            auto = AutoQualityState(),
            available = available,
            sourceBitrate = 12_000_000L,
            sourceHeight = 1080,
            probe = { probes++; NetworkProbe(remote = true, throughputBps = 6_000_000.0) },
        )
        assertEquals(1, probes)
        assertEquals("720p", first.auto.preset?.id)
        assertFalse(first.auto.needsStartProbe)
        assertEquals(4_000_000L, first.request.maxBitrate)
        assertEquals("auto", first.request.reason)

        // Reloading with the stored state (audio change, step-down adoption) never probes again.
        val again = resolveLoadQuality(QualitySelection.Auto, first.auto, available, 12_000_000L, 1080) {
            probes++
            null
        }
        assertEquals(1, probes)
        assertEquals(first.request, again.request)
    }

    @Test
    fun pickingAutoAgainProbesAgain() = runTest {
        var probes = 0
        val manual = resolveLoadQuality(
            QualitySelection.Manual(rung720),
            AutoQualityState(needsStartProbe = false),
            AutoQuality.QUALITY_PRESETS,
            12_000_000L,
            1080,
        ) { probes++; null }
        assertEquals(0, probes)
        assertEquals(true, manual.request.forceTranscode)

        // The picker resets the state to AutoQualityState() when the viewer chooses Auto.
        val auto = resolveLoadQuality(QualitySelection.Auto, AutoQualityState(), AutoQuality.QUALITY_PRESETS, 50_000_000L, 2160) {
            probes++
            NetworkProbe(remote = true, throughputBps = 30_000_000.0)
        }
        assertEquals(1, probes)
        assertEquals("1080p-20", auto.auto.preset?.id)
    }

    @Test
    fun lanOrFailedProbePlaysOriginal() = runTest {
        val lan = resolveLoadQuality(QualitySelection.Auto, AutoQualityState(), AutoQuality.QUALITY_PRESETS, 12_000_000L, 1080) {
            NetworkProbe(remote = false)
        }
        assertEquals(QualityRequest.ORIGINAL, lan.request)
        assertNull(lan.auto.preset)
        val failed = resolveLoadQuality(QualitySelection.Auto, AutoQualityState(), AutoQuality.QUALITY_PRESETS, 12_000_000L, 1080) {
            throw IOException("timeout")
        }
        assertEquals(QualityRequest.ORIGINAL, failed.request)
        assertFalse(failed.auto.needsStartProbe)
    }

    @Test
    fun steppedDownRungIsKeptOnLaterLoads() = runTest {
        val state = AutoQualityState(preset = rung720, reason = "auto_step_down", needsStartProbe = false)
        val load = resolveLoadQuality(QualitySelection.Auto, state, AutoQuality.QUALITY_PRESETS, 12_000_000L, 1080) { null }
        assertEquals(QualityRequest.auto(rung720, "auto_step_down"), load.request)
    }

    @Test
    fun olderServersWithoutTranscodeEnabledStillGetTheLadder() {
        val json = """{"session_id":"s","item_id":"i","mode":"direct","stream_url":"/x"}"""
        val parsed = lenientJson.decodeFromString(PlaybackPlan.serializer(), json)
        assertTrue(parsed.transcodeEnabled)
        assertFalse(parsed.remote)
        assertFalse(parsed.canTranscode)
    }
}
