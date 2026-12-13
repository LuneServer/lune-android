package dev.luneserver.lune.core.network.together

import dev.luneserver.lune.core.network.models.TogetherLocalStatus
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.core.network.models.TogetherRoom
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

// Pure Watch Together sync maths, ported from lune-apple's `TogetherSync.swift` (itself a port of
// lune-web's `TheaterPlayer` sync loop). Unit-tested in `:core:network`.

/**
 * NTP-style estimate of the offset between this device's wall clock and the server's. Each heartbeat
 * gives one sample, `offset = server_time_ms − (sendWall + rtt / 2)`; the last 8 are kept and the one
 * with the lowest round trip wins, since queueing only ever adds delay (and asymmetry).
 */
class TogetherClock(seedServerTimeMs: Long, localWallMs: Double) {
    data class Sample(val rttMs: Double, val offsetMs: Double)

    private val _samples = ArrayDeque<Sample>()
    val samples: List<Sample> get() = _samples.toList()

    var offsetMs: Double = seedServerTimeMs - localWallMs
        private set

    fun addSample(serverTimeMs: Long, sendWallMs: Double, rttMs: Double) {
        val rtt = max(0.0, rttMs)
        _samples.addLast(Sample(rtt, serverTimeMs - (sendWallMs + rtt / 2)))
        while (_samples.size > MAX_SAMPLES) _samples.removeFirst()
        _samples.minByOrNull { it.rttMs }?.let { offsetMs = it.offsetMs }
    }

    /** Server-clock "now" in Unix ms for a local wall-clock reading. */
    fun serverNow(localWallMs: Double): Double = localWallMs + offsetMs

    companion object {
        const val MAX_SAMPLES = 8
    }
}

object TogetherTimeline {
    /** `position_ms + max(0, now − anchor)` while playing, clamped to `[0, duration]`. */
    fun expectedPositionMs(room: TogetherRoom, serverNowMs: Double): Double {
        var position = room.positionMs.toDouble()
        if (room.state == TogetherPlaybackState.PLAYING && serverNowMs > room.anchorServerTimeMs) {
            position += serverNowMs - room.anchorServerTimeMs
        }
        val duration = room.durationMs
        if (duration != null && duration > 0) position = min(position, duration.toDouble())
        return max(0.0, position)
    }

    /** True during a synchronised start: the room is playing but its anchor is still ahead. */
    fun isCountingDown(room: TogetherRoom, serverNowMs: Double): Boolean =
        room.state == TogetherPlaybackState.PLAYING && serverNowMs < room.anchorServerTimeMs

    /** Whole seconds left on a synchronised start (rounded up), null when not counting down. */
    fun countdownSeconds(room: TogetherRoom, serverNowMs: Double): Int? {
        if (!isCountingDown(room, serverNowMs)) return null
        return ceil((room.anchorServerTimeMs - serverNowMs) / 1000.0).toInt()
    }
}

/**
 * Closes small drift by nudging the playback rate instead of seeking:
 * `rate = clamp(1 − drift × 0.5, 0.92, 1.08)`, starting past 25 ms of drift and continuing until it
 * is back within 8 ms (hysteresis).
 */
class TogetherRateController {
    var isCorrecting: Boolean = false
        private set

    /** [drift] is local − expected, in seconds (positive: this player is ahead). */
    fun rate(forDrift: Double): Double {
        val absDrift = abs(forDrift)
        isCorrecting = if (isCorrecting) absDrift > STOP_THRESHOLD else absDrift > START_THRESHOLD
        if (!isCorrecting) return 1.0
        return clampedRate(forDrift)
    }

    fun reset() {
        isCorrecting = false
    }

    companion object {
        const val START_THRESHOLD = 0.025
        const val STOP_THRESHOLD = 0.008
        const val GAIN = 0.5
        const val MIN_RATE = 0.92
        const val MAX_RATE = 1.08

        fun clampedRate(drift: Double): Double = min(MAX_RATE, max(MIN_RATE, 1 - drift * GAIN))
    }
}

/**
 * A precise playhead from a player clock that only publishes at a coarse interval. While playing, the
 * last sample is extrapolated by elapsed monotonic time × rate (at most 1 s ahead). While paused after
 * a seek, the commanded target stands for the position once the clock settles within 250 ms of it.
 */
class PlayheadEstimator {
    var sampleSeconds: Double = 0.0
        private set
    var sampledAt: Double = 0.0
        private set
    var isAdvancing: Boolean = false
        private set
    var rate: Double = 1.0
        private set
    var seekTarget: Double? = null
        private set

    fun sample(seconds: Double, at: Double) {
        if (!seconds.isFinite()) return
        sampleSeconds = seconds
        sampledAt = at
    }

    fun setAdvancing(advancing: Boolean, at: Double) {
        if (advancing == isAdvancing) return
        sampleSeconds = position(at)
        sampledAt = at
        isAdvancing = advancing
        if (advancing) seekTarget = null
    }

    fun setRate(newRate: Double, at: Double) {
        if (newRate == rate) return
        sampleSeconds = position(at)
        sampledAt = at
        rate = newRate
    }

    fun noteSeek(target: Double, at: Double) {
        seekTarget = target
        sampleSeconds = target
        sampledAt = at
    }

    fun position(now: Double): Double {
        if (!isAdvancing) {
            val target = seekTarget
            if (target != null && abs(sampleSeconds - target) <= SEEK_SNAP_TOLERANCE) return target
            return sampleSeconds
        }
        val elapsed = min(MAX_EXTRAPOLATION, max(0.0, now - sampledAt))
        return sampleSeconds + elapsed * rate
    }

    companion object {
        const val MAX_EXTRAPOLATION = 1.0
        const val SEEK_SNAP_TOLERANCE = 0.25
    }
}

/** One reading of the local player, for [TogetherSyncState.tick]. */
data class TogetherPlayerSnapshot(
    val itemId: String?,
    val isLoaded: Boolean,
    val positionSeconds: Double,
    val isPlaying: Boolean,
    val isSeeking: Boolean = false,
    val isBuffering: Boolean = false,
    val hasEnded: Boolean = false,
    val rate: Double = 1.0,
)

/** What the player should do after a tick. */
data class TogetherSyncDecision(
    val transport: Transport = Transport.None,
    /** A new playback rate to apply, null to leave it. */
    val rate: Double? = null,
    val status: TogetherLocalStatus,
    val positionMs: Long,
    val epoch: Long,
    /** The room is on another item, or one this member can't watch: the player holds still. */
    val isHoldingForItem: Boolean = false,
    /** A synchronised start is pending on this item. */
    val isCountingDown: Boolean = false,
) {
    sealed interface Transport {
        data object None : Transport
        data object Play : Transport
        data object Pause : Transport
        data class Seek(val toSeconds: Double) : Transport
    }
}

/**
 * Per-player state of the sync loop. Each [tick] (every 200 ms, at once when `room.seq` changes, and
 * exactly on a future anchor) compares the player with the shared timeline and decides whether to
 * seek, play, pause or nudge the rate, and what to report.
 */
class TogetherSyncState {
    var syncedEpoch: Long = -1
        private set
    var lastSeekAt: Double = -Double.MAX_VALUE
        private set
    var holdUntil: Double = -Double.MAX_VALUE
        private set
    var holdSeq: Long? = null
        private set
    val rateController = TogetherRateController()

    /** Stops corrections until `now + duration` while the room's seq is still [seq]. */
    fun hold(duration: Double, seq: Long, now: Double) {
        holdUntil = now + duration
        holdSeq = seq
    }

    fun resetEpoch() {
        syncedEpoch = -1
    }

    fun resetRate() = rateController.reset()

    val reportedEpoch: Long get() = max(0L, syncedEpoch)

    fun tick(
        room: TogetherRoom,
        serverNowMs: Double,
        canWatch: Boolean,
        player: TogetherPlayerSnapshot,
        isUserScrubbing: Boolean = false,
        seekInFlight: Boolean = false,
        now: Double,
    ): TogetherSyncDecision {
        val positionMs = (max(0.0, player.positionSeconds) * 1000).toLong()
        val countingDown = room.itemId == player.itemId && TogetherTimeline.isCountingDown(room, serverNowMs)

        if (room.itemId != player.itemId || !canWatch) {
            rateController.reset()
            return TogetherSyncDecision(
                transport = if (player.isPlaying) TogetherSyncDecision.Transport.Pause else TogetherSyncDecision.Transport.None,
                rate = if (player.rate != 1.0) 1.0 else null,
                status = TogetherLocalStatus.LOADING,
                positionMs = positionMs,
                epoch = reportedEpoch,
                isHoldingForItem = true,
                isCountingDown = false,
            )
        }
        if (!player.isLoaded) {
            return TogetherSyncDecision(
                status = TogetherLocalStatus.LOADING,
                positionMs = positionMs,
                epoch = reportedEpoch,
                isCountingDown = countingDown,
            )
        }

        val expected = TogetherTimeline.expectedPositionMs(room, serverNowMs) / 1000
        val drift = player.positionSeconds - expected
        val wantPlaying = room.state == TogetherPlaybackState.PLAYING && serverNowMs >= room.anchorServerTimeMs
        val held = now < holdUntil && room.seq == holdSeq
        val settling = player.isSeeking || seekInFlight || now - lastSeekAt < SEEK_COOLDOWN
        val tolerance = if (wantPlaying) PLAYING_SEEK_TOLERANCE else PAUSED_SEEK_TOLERANCE

        var transport: TogetherSyncDecision.Transport = TogetherSyncDecision.Transport.None
        var newRate: Double? = null

        if (!held && !isUserScrubbing) {
            if (abs(drift) > tolerance && !settling) {
                lastSeekAt = now
                transport = TogetherSyncDecision.Transport.Seek(expected)
            } else if (wantPlaying) {
                if (!player.isPlaying && !player.hasEnded && !settling) transport = TogetherSyncDecision.Transport.Play
                val rate = rateController.rate(drift)
                if (abs(player.rate - rate) > RATE_EPSILON) newRate = rate
            } else {
                if (player.isPlaying) transport = TogetherSyncDecision.Transport.Pause
                if (player.rate != 1.0) newRate = 1.0
                rateController.reset()
            }
        }

        val aligned = abs(drift) <= (if (wantPlaying) PLAYING_SEEK_TOLERANCE else PAUSED_READY_TOLERANCE)
        if (aligned && !settling) syncedEpoch = room.epoch
        val mediaReady = !player.isSeeking && !seekInFlight && !player.isBuffering
        val status = when {
            mediaReady && aligned && syncedEpoch == room.epoch -> TogetherLocalStatus.READY
            wantPlaying && player.isPlaying -> TogetherLocalStatus.BUFFERING
            else -> TogetherLocalStatus.LOADING
        }
        return TogetherSyncDecision(
            transport = transport,
            rate = newRate,
            status = status,
            positionMs = positionMs,
            epoch = reportedEpoch,
            isCountingDown = countingDown,
        )
    }

    companion object {
        /** Seek when drift exceeds this while playing (seconds); smaller drift is rate-nudged. */
        const val PLAYING_SEEK_TOLERANCE = 2.0
        /** Seek when drift exceeds this while paused: a paused seek is invisible and frame-accurate. */
        const val PAUSED_SEEK_TOLERANCE = 0.04
        /** Drift within which a paused player counts as aligned (ready). */
        const val PAUSED_READY_TOLERANCE = 1.0
        /** No new seek within this long of the last one. */
        const val SEEK_COOLDOWN = 1.0
        /** A local pause holds corrections this long (while `room.seq` is unchanged). */
        const val PAUSE_HOLD = 2.0
        /** A local seek holds corrections this long. */
        const val SEEK_HOLD = 2.5
        /** Rate changes smaller than this aren't applied. */
        const val RATE_EPSILON = 0.004
    }
}
