package dev.luneserver.lune.core.network.playback

import dev.luneserver.lune.core.network.models.PlaybackPlan
import kotlinx.coroutines.CancellationException

/** Quality limits sent with one playback negotiation. */
data class QualityRequest(
    val maxBitrate: Long? = null,
    val maxWidth: Int = 3840,
    val maxHeight: Int = 2160,
    val forceTranscode: Boolean? = null,
    val reason: String? = null,
) {
    companion object {
        val ORIGINAL = QualityRequest()

        fun auto(preset: QualityPreset, reason: String): QualityRequest = QualityRequest(
            maxBitrate = preset.maxBitrate,
            maxWidth = preset.width ?: 3840,
            maxHeight = preset.height ?: 2160,
            reason = reason,
        )
    }
}

/**
 * Auto quality for one title: the rung Auto plays at ([preset], null = Original), why it was
 * chosen, and whether the next load still needs the start-up throughput probe.
 */
data class AutoQualityState(
    val preset: QualityPreset? = null,
    val reason: String = "auto",
    val needsStartProbe: Boolean = true,
)

/** Quality request for one load, and the Auto state to keep afterwards. */
data class LoadQuality(val request: QualityRequest, val auto: AutoQualityState)

/**
 * Quality for one load (`web` TheaterPlayer start and `handleAutoQuality`): Auto probes at most
 * once, only while [AutoQualityState.needsStartProbe] is set (a new title, or the viewer picked
 * Auto again), and the result is returned rather than written back so callers can store it
 * without restarting the load that asked for it.
 */
suspend fun resolveLoadQuality(
    selection: QualitySelection,
    auto: AutoQualityState,
    available: List<QualityPreset>,
    sourceBitrate: Long?,
    sourceHeight: Int,
    probe: suspend () -> NetworkProbe?,
): LoadQuality = when (selection) {
    is QualitySelection.Manual -> {
        val p = selection.preset
        val request = if (AutoQuality.presetMeansOriginal(p, sourceBitrate, sourceHeight)) {
            QualityRequest.ORIGINAL
        } else {
            QualityRequest(p.maxBitrate, p.width ?: 3840, p.height ?: 2160, forceTranscode = true)
        }
        LoadQuality(request, auto)
    }
    QualitySelection.Auto -> {
        var next = auto
        if (auto.needsStartProbe) {
            val measured = runCatching { probe() }.getOrNull()
            val pick = if (measured?.remote == true) {
                AutoQuality.pickStartPreset(available, measured.throughputBps, sourceBitrate)
            } else {
                null
            }
            next = AutoQualityState(preset = pick, reason = "auto", needsStartProbe = false)
        }
        val preset = next.preset
        val request = if (preset?.maxBitrate != null) QualityRequest.auto(preset, next.reason) else QualityRequest.ORIGINAL
        LoadQuality(request, next)
    }
}

/** What the step-down gate needs to know about this moment. */
data class StepDownContext(
    val autoMode: Boolean,
    val plan: PlaybackPlan,
    val inWatchTogether: Boolean,
    val paused: Boolean,
)

/** How an auto step-down ended. */
sealed interface StepDownResult {
    /** Switch to [plan] at [startMs] (null = the current position). [lowered] is false when the server kept the quality. */
    data class Adopt(val plan: PlaybackPlan, val lowered: Boolean, val startMs: Long?) : StepDownResult

    /** Keep the current stream playing (the negotiation failed, or the server could not lower Direct Play). */
    data object KeepCurrent : StepDownResult
}

/**
 * Smart remote quality step-down for one title, matching `web` TheaterPlayer (`lune` #123):
 * feeds player events into [StallTracker], gates step-downs (Auto, remote, server can transcode,
 * not in Watch Together, playing, not already refused for this session, not already in flight),
 * and negotiates the lower rung before switching so a failure keeps the current stream.
 *
 * Call everything from one thread (the main thread).
 */
class AutoStepDownController {
    private val tracker = StallTracker()

    /** A stall-count step-down that has not been acted on yet. */
    var pendingStepDown: Boolean = false
        private set

    var inFlight: Boolean = false
        private set

    /** Bumped on every seek, so a step-down can tell the viewer moved while it negotiated. */
    var seekGeneration: Int = 0
        private set

    private var blockedSessionId: String? = null

    val stalling: Boolean
        get() = tracker.stalling

    /** The player entered buffering. */
    fun onBuffering(nowMs: Long, paused: Boolean) {
        if (tracker.onStall(nowMs, paused)) pendingStepDown = true
    }

    /** The player is ready again: the stall is over. */
    fun onReady() = tracker.endStall()

    /**
     * Playing state changed. Entering buffering also reports "not playing", so only a real pause
     * (play-when-ready off) ends the stall; otherwise a long stall could never be detected.
     */
    fun onIsPlayingChanged(playing: Boolean, playWhenReady: Boolean) {
        if (!playing && !playWhenReady) tracker.endStall()
    }

    /** Any seek (viewer, auto-skip, Watch Together sync): rebuffering is expected, start over. */
    fun onSeek(nowMs: Long) {
        seekGeneration++
        tracker.reset(nowMs)
        pendingStepDown = false
    }

    /** A new plan was loaded: fresh grace period, nothing pending from the old stream. */
    fun onPlanAdopted(nowMs: Long) {
        tracker.reset(nowMs)
        pendingStepDown = false
    }

    fun gateOpen(ctx: StepDownContext): Boolean =
        ctx.autoMode &&
            !inFlight &&
            ctx.plan.remote &&
            ctx.plan.transcodeEnabled &&
            ctx.plan.canTranscode &&
            !ctx.inWatchTogether &&
            !ctx.paused &&
            blockedSessionId != ctx.plan.sessionId

    /**
     * Whether a step-down should start now. A stall seen while the gate is closed is dropped, so
     * it can't fire later (after a manual-to-Auto switch, a resume, or right after a step-down).
     */
    fun checkDue(nowMs: Long, ctx: StepDownContext): Boolean {
        if (!gateOpen(ctx)) {
            pendingStepDown = false
            return false
        }
        val due = pendingStepDown || tracker.longStallDue(nowMs, ctx.paused)
        pendingStepDown = false
        return due
    }

    /**
     * Negotiates [next] for [current] and says what to do. [negotiate] gets the request and the
     * start position; [isStillCurrent] is false when another load replaced [current] meanwhile.
     */
    suspend fun stepDown(
        current: PlaybackPlan,
        next: QualityPreset,
        sourceBitrate: Long?,
        positionMs: () -> Long,
        isStillCurrent: () -> Boolean,
        negotiate: suspend (QualityRequest, Long) -> PlaybackPlan,
        stopSession: suspend (String) -> Unit,
    ): StepDownResult {
        inFlight = true
        pendingStepDown = false
        val request = QualityRequest.auto(next, "auto_step_down")
        val seekGenAtStart = seekGeneration
        try {
            var plan = negotiate(request, positionMs().coerceAtLeast(0L))
            if (!isStillCurrent()) {
                // A seek, quality or item change got there first: drop this one.
                runCatching { stopSession(plan.sessionId) }
                return StepDownResult.KeepCurrent
            }
            val lowered = AutoQuality.planIsLower(
                nextLimitBitrate = plan.limitBitrate,
                nextLimitedBy = plan.limitedBy,
                currentLimitBitrate = current.limitBitrate,
                sourceBitrate = sourceBitrate,
            )
            if (!lowered) {
                blockedSessionId = current.sessionId
                if (current.mode == "direct") {
                    // The server could not lower it: keep the current Direct Play stream.
                    runCatching { stopSession(plan.sessionId) }
                    return StepDownResult.KeepCurrent
                }
                // The server already replaced the HLS session: switch to the returned plan quietly.
            }
            val restartMs = AutoQuality.stepDownRestartMs(seekGenAtStart, seekGeneration, positionMs())
            if (restartMs != null) {
                // The viewer sought meanwhile: renegotiate the same quality where they are now.
                plan = negotiate(request, restartMs)
            }
            return StepDownResult.Adopt(plan, lowered, restartMs)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return StepDownResult.KeepCurrent
        } finally {
            inFlight = false
        }
    }
}
