package dev.luneserver.lune.core.network.playback

import dev.luneserver.lune.core.network.models.ChapterInfo
import dev.luneserver.lune.core.network.models.UserPreferences
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
data class SkipSegment(
    val kind: String,
    @SerialName("start_ms") val startMs: Long,
    @SerialName("end_ms") val endMs: Long,
    val source: String = "chapter",
) {
    val id: String get() = "$kind-$startMs"

    val isSkippable: Boolean
        get() = (kind == "intro" || kind == "outro" || kind == "recap" || kind == "preview") && endMs > startMs

    val isCredits: Boolean get() = kind == "outro" || kind == "preview"

    val skipLabel: String
        get() = when (kind) {
            "intro" -> "Skip Intro"
            "outro" -> "Skip Credits"
            "recap" -> "Skip Recap"
            "preview" -> "Skip Preview"
            else -> "Skip"
        }

    fun countdownLabel(seconds: Int): String {
        val noun = when (kind) {
            "intro" -> "Intro"
            "outro" -> "Credits"
            "recap" -> "Recap"
            "preview" -> "Preview"
            else -> ""
        }
        return if (noun.isEmpty()) "Skipping in $seconds" else "Skipping $noun in $seconds"
    }

    fun reachesEnd(durationMs: Long): Boolean = durationMs > 0 && endMs >= durationMs - 3_000L

    fun contains(positionMs: Long): Boolean = positionMs >= startMs && positionMs < endMs

    companion object {
        fun fromChapters(chapters: List<ChapterInfo>): List<SkipSegment> {
            val out = mutableListOf<SkipSegment>()
            for (chapter in chapters) {
                if (!chapter.isSkippable || chapter.endMs <= chapter.startMs) continue
                val last = out.lastOrNull()
                if (last != null && last.kind == chapter.kind && chapter.startMs - last.endMs <= 1_000L) {
                    out[out.lastIndex] = SkipSegment(
                        kind = last.kind,
                        startMs = last.startMs,
                        endMs = maxOf(last.endMs, chapter.endMs),
                        source = "chapter",
                    )
                } else {
                    out.add(SkipSegment(chapter.kind, chapter.startMs, chapter.endMs, "chapter"))
                }
            }
            return out
        }
    }
}

@Serializable(with = AutoSkipModeSerializer::class)
enum class AutoSkipMode(val wireValue: String, val displayName: String) {
    OFF("off", "Off"),
    COUNTDOWN("countdown", "After ${SkipSegmentTracker.COUNTDOWN_SECONDS} Seconds"),
    INSTANT("instant", "Instantly");

    companion object {
        val DefaultIntro = COUNTDOWN
        val DefaultRecap = COUNTDOWN
        val DefaultCredits = OFF

        fun fromServer(value: String?, fallback: AutoSkipMode = OFF): AutoSkipMode =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: fallback
    }
}

private object AutoSkipModeSerializer : KSerializer<AutoSkipMode> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("AutoSkipMode", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: AutoSkipMode) = encoder.encodeString(value.wireValue)
    override fun deserialize(decoder: Decoder): AutoSkipMode = AutoSkipMode.fromServer(decoder.decodeString())
}

data class AutoSkipPolicy(
    val intro: AutoSkipMode = AutoSkipMode.DefaultIntro,
    val recap: AutoSkipMode = AutoSkipMode.DefaultRecap,
    val credits: AutoSkipMode = AutoSkipMode.DefaultCredits,
    val isEpisode: Boolean = false,
    val canAdvanceToNext: Boolean = false,
) {
    fun mode(forSegment: SkipSegment, durationMs: Long): AutoSkipMode = when (forSegment.kind) {
        "intro" -> intro
        "recap" -> recap
        "outro", "preview" -> {
            if (!isEpisode) AutoSkipMode.OFF
            else if (forSegment.reachesEnd(durationMs) && !canAdvanceToNext) AutoSkipMode.OFF
            else credits
        }
        else -> AutoSkipMode.OFF
    }

    companion object {
        fun from(preferences: UserPreferences?, isEpisode: Boolean, canAdvanceToNext: Boolean): AutoSkipPolicy {
            val prefs = preferences ?: UserPreferences()
            return AutoSkipPolicy(
                intro = prefs.autoSkipIntro,
                recap = prefs.autoSkipRecap,
                credits = prefs.autoSkipCredits,
                isEpisode = isEpisode,
                canAdvanceToNext = canAdvanceToNext,
            )
        }
    }
}

data class SkipState(
    val segment: SkipSegment? = null,
    val countdownRemaining: Int? = null,
    val shouldSkipNow: Boolean = false,
    val endsPlayback: Boolean = false,
) {
    companion object {
        val None = SkipState()
    }
}

class SkipSegmentTracker(segments: List<SkipSegment> = emptyList()) {
    companion object {
        const val COUNTDOWN_SECONDS = 5
        private const val MINIMUM_REMAINING_MS = 2_000L
    }

    private var segments: List<SkipSegment> = segments.filter { it.isSkippable }.sortedBy { it.startMs }
    private val handled = mutableSetOf<String>()
    private var countdownAnchorId: String? = null
    private var countdownAnchorPosMs: Long = 0L

    fun reset(segments: List<SkipSegment>) {
        this.segments = segments.filter { it.isSkippable }.sortedBy { it.startMs }
        handled.clear()
        countdownAnchorId = null
        countdownAnchorPosMs = 0L
    }

    fun segmentAt(positionMs: Long): SkipSegment? = segments.firstOrNull { it.contains(positionMs) }

    fun markHandled(segment: SkipSegment) {
        handled.add(segment.id)
        if (countdownAnchorId == segment.id) {
            countdownAnchorId = null
        }
    }

    fun isHandled(segment: SkipSegment): Boolean = segment.id in handled

    fun update(positionMs: Long, durationMs: Long, policy: AutoSkipPolicy): SkipState {
        val segment = segmentAt(positionMs) ?: run {
            countdownAnchorId = null
            return SkipState.None
        }
        val endsPlayback = segment.isCredits && segment.reachesEnd(durationMs)
        val buttonOnly = SkipState(segment = segment, endsPlayback = endsPlayback)
        if (segment.id in handled) return buttonOnly

        val mode = policy.mode(segment, durationMs)
        val effectiveEnd = if (durationMs > 0) minOf(segment.endMs, durationMs) else segment.endMs
        if (mode == AutoSkipMode.OFF || (!endsPlayback && effectiveEnd - positionMs < MINIMUM_REMAINING_MS)) {
            countdownAnchorId = null
            return buttonOnly
        }

        return when (mode) {
            AutoSkipMode.OFF -> buttonOnly
            AutoSkipMode.INSTANT -> SkipState(segment = segment, shouldSkipNow = true, endsPlayback = endsPlayback)
            AutoSkipMode.COUNTDOWN -> {
                if (countdownAnchorId != segment.id || positionMs < countdownAnchorPosMs) {
                    countdownAnchorId = segment.id
                    countdownAnchorPosMs = positionMs
                }
                val elapsed = positionMs - countdownAnchorPosMs
                val remainingMs = COUNTDOWN_SECONDS * 1_000L - elapsed
                if (remainingMs <= 0L) {
                    SkipState(segment = segment, countdownRemaining = 0, shouldSkipNow = true, endsPlayback = endsPlayback)
                } else {
                    val seconds = ((remainingMs + 999L) / 1_000L).toInt()
                    SkipState(segment = segment, countdownRemaining = seconds, shouldSkipNow = false, endsPlayback = endsPlayback)
                }
            }
        }
    }
}
