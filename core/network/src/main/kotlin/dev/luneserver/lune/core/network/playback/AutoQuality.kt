package dev.luneserver.lune.core.network.playback

import dev.luneserver.lune.core.network.models.PlaybackPlan
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Unified quality ladder & smart remote quality logic, matching `LuneServer/lune` PR #123
 * (`internal/stream/quality_ladder.go` and `web/src/lib/autoQuality.ts`).
 *
 * - Default mode is **Auto**: probes `GET /api/v1/playback/probe` (LAN → no limit; remote → pick
 *   highest rung under `0.8×` measured throughput), steps down on repeated/long stalls while
 *   playing (never while paused), clears the probe cache on step-down so the **next** play
 *   re-probes (no mid-play step-up).
 * - Manual mode lets the user pick **Original** or any rung at or below the source resolution.
 * - When `plan.transcodeEnabled == false`, only Original / direct play is offered.
 */
data class QualityPreset(
    val id: String,
    val label: String,
    val width: Int? = null,
    val height: Int? = null,
    val maxBitrate: Long? = null,
)

sealed interface QualitySelection {
    data object Auto : QualitySelection
    data class Manual(val preset: QualityPreset) : QualitySelection
}

data class NetworkProbe(
    val remote: Boolean,
    val throughputBps: Double? = null,
)

object AutoQuality {
    val ORIGINAL_PRESET = QualityPreset(id = "original", label = "Original")

    /** Highest-first unified ladder matching `internal/stream/quality_ladder.go` exactly. */
    val QUALITY_LADDER: List<QualityPreset> = listOf(
        QualityPreset("4k-40", "4K · 40 Mbps", width = 3840, height = 2160, maxBitrate = 40_000_000L),
        QualityPreset("1080p-20", "1080p · 20 Mbps", width = 1920, height = 1080, maxBitrate = 20_000_000L),
        QualityPreset("1080p-10", "1080p · 10 Mbps", width = 1920, height = 1080, maxBitrate = 10_000_000L),
        QualityPreset("720p", "720p · 4 Mbps", width = 1280, height = 720, maxBitrate = 4_000_000L),
        QualityPreset("480p", "480p · 1.5 Mbps", width = 854, height = 480, maxBitrate = 1_500_000L),
        QualityPreset("360p", "360p · 0.7 Mbps", width = 640, height = 360, maxBitrate = 700_000L),
    )

    val QUALITY_PRESETS: List<QualityPreset> = listOf(ORIGINAL_PRESET) + QUALITY_LADDER

    const val THROUGHPUT_HEADROOM = 0.8
    const val PROBE_TIMEOUT_MS = 1_500L
    const val PROBE_CACHE_MS = 10L * 60L * 1_000L
    const val STALL_COUNT = 2
    const val STALL_WINDOW_MS = 60_000L
    const val LONG_STALL_MS = 5_000L
    const val STALL_GRACE_MS = 8_000L

    /** Original plus rungs at or below the source resolution (width counts for scope films). */
    fun presetsForSource(srcW: Int, srcH: Int): List<QualityPreset> {
        if (srcW <= 0 && srcH <= 0) return QUALITY_PRESETS
        return QUALITY_PRESETS.filter { p ->
            p.height == null ||
                (p.width != null && srcW >= p.width * 0.9) ||
                srcH >= p.height * 0.9
        }
    }

    /** A rung at or above the source's bitrate and resolution means Original. */
    fun presetMeansOriginal(preset: QualityPreset, sourceBitrate: Long?, sourceHeight: Int?): Boolean {
        val cap = preset.maxBitrate ?: return true
        if (sourceBitrate == null || sourceBitrate <= 0 || sourceBitrate > cap) return false
        return sourceHeight == null || sourceHeight <= 0 || preset.height == null || sourceHeight <= preset.height
    }

    private fun transcodePresets(available: List<QualityPreset>): List<QualityPreset> =
        available.filter { it.maxBitrate != null }.sortedByDescending { it.maxBitrate ?: 0L }

    /** Start preset for a remote session, or null (Original) when source fits under budget. */
    fun pickStartPreset(
        available: List<QualityPreset>,
        throughputBps: Double?,
        sourceBitrate: Long?,
    ): QualityPreset? {
        if (throughputBps == null || throughputBps <= 0.0) return null
        val budget = throughputBps * THROUGHPUT_HEADROOM
        if (sourceBitrate != null && sourceBitrate > 0 && sourceBitrate <= budget) return null
        val presets = transcodePresets(available)
        if (presets.isEmpty()) return null
        return presets.firstOrNull { (it.maxBitrate ?: 0L) <= budget } ?: presets.last()
    }

    /** Preset one step below what the session plays now, or null if already at the floor. */
    fun nextLowerPreset(
        available: List<QualityPreset>,
        plan: PlaybackPlan,
        sourceBitrate: Long?,
    ): QualityPreset? {
        val current = if (!plan.limitedBy.isNullOrEmpty() && (plan.limitBitrate ?: 0L) > 0L) {
            plan.limitBitrate
        } else {
            sourceBitrate
        }
        if (current == null || current <= 0L) return null
        return transcodePresets(available).firstOrNull { (it.maxBitrate ?: 0L) < current }
    }

    private fun heightForBitrate(bps: Long): Int {
        val rung = QUALITY_LADDER.firstOrNull { (it.maxBitrate ?: 0L) <= bps } ?: QUALITY_LADDER.last()
        return rung.height ?: 0
    }

    fun formatMbps(bps: Long): String {
        val mbps = bps / 1_000_000.0
        return if (mbps >= 10.0 || mbps == floor(mbps)) {
            "${mbps.roundToInt()} Mbps"
        } else {
            String.format(Locale.US, "%.1f Mbps", mbps)
        }
    }

    private fun heightLabel(h: Int): String = if (h >= 2000) "4K" else "${h}p"

    /** `"1080p · 8 Mbps"`, or `"Original"` when nothing lowered quality. */
    fun describeCurrentQuality(plan: PlaybackPlan?, sourceHeight: Int): String {
        val limit = plan?.limitBitrate ?: 0L
        if (plan?.limitedBy.isNullOrEmpty() || limit <= 0L) return "Original"
        var h = heightForBitrate(limit)
        if (sourceHeight > 0) h = minOf(h, sourceHeight)
        return "${heightLabel(h)} · ${formatMbps(limit)}"
    }

    /** Non-null when the server's remote cap or upload budget lowered the stream. */
    fun serverLimitNote(plan: PlaybackPlan?): String? {
        val limit = plan?.limitBitrate ?: 0L
        if (plan == null || limit <= 0L) return null
        return if (plan.limitedBy == "user_cap" || plan.limitedBy == "budget") {
            "Limited to ${formatMbps(limit)} by your server"
        } else {
            null
        }
    }

    /** True only when the server really limited [next] below [current] (or below [sourceBitrate]). */
    fun planIsLower(
        nextLimitBitrate: Long?,
        nextLimitedBy: String?,
        currentLimitBitrate: Long?,
        sourceBitrate: Long? = null,
    ): Boolean {
        val currentLimit = when {
            currentLimitBitrate != null && currentLimitBitrate > 0L -> currentLimitBitrate
            sourceBitrate != null && sourceBitrate > 0L -> sourceBitrate
            else -> Long.MAX_VALUE
        }
        return !nextLimitedBy.isNullOrEmpty() &&
            nextLimitBitrate != null &&
            nextLimitBitrate > 0L &&
            nextLimitBitrate < currentLimit
    }

    /** Returns null if no seek happened while stepping down, else the position (ms) to renegotiate at. */
    fun stepDownRestartMs(seekGenAtStart: Int, seekGenNow: Int, currentMs: Long): Long? =
        if (seekGenNow == seekGenAtStart) null else currentMs.coerceAtLeast(0L)
}

/**
 * Counts rebuffering stalls and signals when Auto should step down one rung:
 * [AutoQuality.STALL_COUNT] stalls within [AutoQuality.STALL_WINDOW_MS], or one stall lasting
 * [AutoQuality.LONG_STALL_MS]. Ignores stalls inside [AutoQuality.STALL_GRACE_MS] or while paused.
 */
class StallTracker {
    private val stalls = ArrayList<Long>()
    private var graceUntil: Long = 0L
    private var since: Long? = null

    val stalling: Boolean
        get() = since != null

    fun reset(nowMs: Long) {
        stalls.clear()
        graceUntil = nowMs + AutoQuality.STALL_GRACE_MS
        since = null
    }

    fun endStall() {
        since = null
    }

    fun onStall(nowMs: Long, paused: Boolean): Boolean {
        if (paused) {
            since = null
            return false
        }
        if (since == null) since = nowMs
        if (nowMs < graceUntil) return false
        stalls.removeAll { nowMs - it >= AutoQuality.STALL_WINDOW_MS }
        stalls.add(nowMs)
        if (stalls.size < AutoQuality.STALL_COUNT) return false
        since = null
        return true
    }

    fun longStallDue(nowMs: Long, paused: Boolean): Boolean {
        if (paused) {
            since = null
            return false
        }
        val started = since ?: return false
        val effectiveStart = maxOf(started, graceUntil)
        if (nowMs - effectiveStart < AutoQuality.LONG_STALL_MS) return false
        since = null
        return true
    }
}

/** Process-scoped 10-minute cache for `GET /api/v1/playback/probe`, cleared on auto step-down. */
object NetworkProbeCache {
    @Volatile
    private var cachedAtMs: Long = 0L

    @Volatile
    private var cachedOrigin: String? = null

    @Volatile
    private var cachedProbe: NetworkProbe? = null

    fun get(origin: String, nowMs: Long = System.currentTimeMillis()): NetworkProbe? {
        val probe = cachedProbe ?: return null
        if (cachedOrigin != origin) return null
        if (nowMs < cachedAtMs || nowMs - cachedAtMs > AutoQuality.PROBE_CACHE_MS) return null
        return probe
    }

    fun put(origin: String, probe: NetworkProbe, nowMs: Long = System.currentTimeMillis()) {
        cachedOrigin = origin
        cachedProbe = probe
        cachedAtMs = nowMs
    }

    fun clear() {
        cachedProbe = null
        cachedOrigin = null
        cachedAtMs = 0L
    }
}
