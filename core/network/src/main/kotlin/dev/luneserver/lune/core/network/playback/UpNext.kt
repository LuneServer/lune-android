package dev.luneserver.lune.core.network.playback

enum class UpNextPhase {
    CREDITS,
    ENDED;

    val countdownSeconds: Int
        get() = when (this) {
            CREDITS -> UpNextTiming.CREDITS_COUNTDOWN_SECONDS
            ENDED -> UpNextTiming.END_OF_FILE_COUNTDOWN_SECONDS
        }
}

object UpNextTiming {
    const val CREDITS_COUNTDOWN_SECONDS = 10
    const val END_OF_FILE_COUNTDOWN_SECONDS = 5
    const val CREDITS_END_WINDOW_MS = 20_000L
    private const val END_GUARD_MS = 1_000L

    fun creditsStartMs(segments: List<SkipSegment>, durationMs: Long): Long? {
        if (durationMs <= 0) return null
        return segments
            .filter { it.kind == "outro" && it.endMs >= durationMs - CREDITS_END_WINDOW_MS && it.startMs < durationMs }
            .maxOfOrNull { it.startMs }
    }

    fun phase(
        positionMs: Long,
        durationMs: Long,
        segments: List<SkipSegment>,
        hasEnded: Boolean,
    ): UpNextPhase? {
        if (hasEnded) return UpNextPhase.ENDED
        val start = creditsStartMs(segments, durationMs) ?: return null
        return if (positionMs >= start && positionMs < durationMs - END_GUARD_MS) UpNextPhase.CREDITS else null
    }

    fun startingCountdown(phase: UpNextPhase, current: Int?): Int = when (phase) {
        UpNextPhase.CREDITS -> CREDITS_COUNTDOWN_SECONDS
        UpNextPhase.ENDED -> minOf(current ?: END_OF_FILE_COUNTDOWN_SECONDS, END_OF_FILE_COUNTDOWN_SECONDS)
    }
}
