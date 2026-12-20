package dev.luneserver.lune.core.network.models

import dev.luneserver.lune.core.network.playback.SkipSegment
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ClientCapabilities(
    val containers: List<String> = listOf("mp4", "m4v", "mov", "mkv", "webm", "ts"),
    @SerialName("video_codecs") val videoCodecs: List<String> = listOf("h264", "hevc", "vp9", "av1"),
    @SerialName("audio_codecs") val audioCodecs: List<String> = listOf("aac", "ac3", "eac3", "flac", "mp3", "opus", "vorbis", "dts", "truehd"),
    @SerialName("supports_10bit_h264") val supports10BitH264: Boolean? = false,
    @SerialName("supports_10bit_hevc") val supports10BitHevc: Boolean? = true,
    @SerialName("supports_hdr") val supportsHdr: Boolean? = null,
    @SerialName("supports_dovi") val supportsDoVi: Boolean? = null,
    @SerialName("max_audio_channels") val maxAudioChannels: Int? = null,
    @SerialName("max_bitrate") val maxBitrate: Long? = null,
    @SerialName("max_width") val maxWidth: Int? = null,
    @SerialName("max_height") val maxHeight: Int? = null,
    @SerialName("audio_stream_index") val audioStreamIndex: Int? = null,
    @SerialName("burn_subtitle_stream_index") val burnSubtitleStreamIndex: Int? = null,
    @SerialName("start_position_ms") val startPositionMs: Long? = null,
    @SerialName("force_transcode") val forceTranscode: Boolean? = null,
    @SerialName("client_name") val clientName: String? = null,
    @SerialName("quality_reason") val qualityReason: String? = null,
)

@Serializable
data class AudioTrackDTO(
    val index: Int,
    val codec: String,
    val language: String? = null,
    val title: String? = null,
    val channels: Int? = null,
    @SerialName("channel_layout") val channelLayout: String? = null,
    @SerialName("default") val isDefault: Boolean? = null,
    @SerialName("is_atmos") val isAtmos: Boolean = false,
)

@Serializable
data class SubtitleStreamDTO(
    val index: Int,
    val language: String = "",
    val label: String = "",
    val format: String? = null,
    val source: String? = null,
    val forced: Boolean? = null,
    @SerialName("requires_burn_in") val requiresBurnIn: Boolean? = null,
    @SerialName("stream_index") val streamIndex: Int? = null,
    val url: String = "",
)

@Serializable
data class TrickplayInfo(
    val format: String = "jpeg",
    @SerialName("timestamps_ms") val timestampsMs: List<Long>? = null,
    @SerialName("interval_ms") val intervalMs: Long = 10_000,
    @SerialName("thumb_width") val thumbWidth: Int = 320,
    @SerialName("thumb_height") val thumbHeight: Int = 180,
    val columns: Int = 5,
    val rows: Int = 5,
    @SerialName("thumb_count") val thumbCount: Int = 0,
    @SerialName("sheet_urls") val sheetUrls: List<String> = emptyList(),
) {
    data class TileLocation(
        val sheetIndex: Int,
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
    )

    fun tileIndex(atMs: Long): Int {
        if (thumbCount <= 0) return 0
        val stamps = timestampsMs
        if (stamps != null && stamps.size == thumbCount) {
            var lo = 0
            var hi = stamps.size - 1
            while (lo < hi) {
                val mid = (lo + hi + 1) / 2
                if (stamps[mid] <= atMs) lo = mid else hi = mid - 1
            }
            return lo
        }
        if (intervalMs <= 0) return 0
        return (atMs / intervalMs).toInt().coerceIn(0, thumbCount - 1)
    }

    fun tileLocation(index: Int): TileLocation? {
        val perSheet = columns * rows
        if (perSheet <= 0 || index < 0 || index >= thumbCount) return null
        val sheet = index / perSheet
        if (sheet >= sheetUrls.size) return null
        val cell = index % perSheet
        return TileLocation(
            sheetIndex = sheet,
            x = (cell % columns) * thumbWidth,
            y = (cell / columns) * thumbHeight,
            width = thumbWidth,
            height = thumbHeight,
        )
    }
}

@Serializable
data class PlaybackPlan(
    @SerialName("session_id") val sessionId: String,
    @SerialName("item_id") val itemId: String,
    val mode: String,
    val reason: String = "",
    @SerialName("video_copy") val videoCopy: Boolean = false,
    @SerialName("audio_copy") val audioCopy: Boolean = false,
    @SerialName("hw_accel") val hwAccel: String? = null,
    @SerialName("target_video_codec") val targetVideoCodec: String? = null,
    @SerialName("hdr_preserved") val hdrPreserved: Boolean = false,
    @SerialName("hdr_tonemap") val hdrTonemap: String? = null,
    @SerialName("stream_url") val streamUrl: String,
    @SerialName("mime_type") val mimeType: String = "",
    @SerialName("audio_tracks") val audioTracks: List<AudioTrackDTO> = emptyList(),
    val subtitles: List<SubtitleStreamDTO> = emptyList(),
    @SerialName("selected_audio_index") val selectedAudioIndex: Int? = null,
    @SerialName("selected_subtitle_index") val selectedSubtitleIndex: Int? = null,
    @SerialName("burn_subtitle_stream_index") val burnSubtitleStreamIndex: Int? = null,
    val chapters: List<ChapterInfo> = emptyList(),
    val trickplay: TrickplayInfo? = null,
    @SerialName("segments") val rawSegments: List<SkipSegment>? = null,
    // Older servers that omit it still offer the quality ladder.
    @SerialName("transcode_enabled") val transcodeEnabled: Boolean = true,
    @SerialName("resume_position_ms") val resumePositionMs: Long = 0,
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("expires_at") val expiresAt: String = "",
    val remote: Boolean = false,
    @SerialName("can_transcode") val canTranscode: Boolean = false,
    @SerialName("limit_bitrate") val limitBitrate: Long? = null,
    @SerialName("limited_by") val limitedBy: String? = null,
) {
    /** Skippable spans (container chapters + TheIntroDB/IntroDB), falling back to chapters on older servers. */
    val segments: List<SkipSegment>
        get() = rawSegments?.filter { it.isSkippable } ?: SkipSegment.fromChapters(chapters)

    val modeLabel: String
        get() = when (mode) {
            "direct" -> "Direct Play"
            "remux" -> if (audioCopy) "Direct Stream" else "Direct Stream · Audio Transcode"
            else -> "Transcode"
        }
}

@Serializable
data class ProgressDTO(
    @SerialName("item_id") val itemId: String = "",
    @SerialName("position_ms") val positionMs: Long = 0,
    @SerialName("duration_ms") val durationMs: Long = 0,
    val completed: Boolean = false,
    @SerialName("play_count") val playCount: Int = 0,
    @SerialName("last_played_at") val lastPlayedAt: String? = null,
    @SerialName("session_stopped") val sessionStopped: Boolean? = null,
) {
    val fractionCompleted: Float
        get() = if (durationMs > 0) {
            (positionMs.toDouble() / durationMs.toDouble()).toFloat().coerceIn(0f, 1f)
        } else if (completed) {
            1f
        } else {
            0f
        }
}

@Serializable
data class UpdateProgressRequest(
    @SerialName("position_ms") val positionMs: Long,
    val completed: Boolean? = null,
    @SerialName("session_id") val sessionId: String? = null,
)

@Serializable
data class ContinueWatchingItemDTO(
    val item: MediaItemSummaryDTO,
    val progress: ProgressDTO,
)

@Serializable
data class ContinueWatchingResponse(
    val items: List<ContinueWatchingItemDTO> = emptyList(),
)

@Serializable
data class NextUpItemDTO(
    val item: MediaItemSummaryDTO,
    @SerialName("last_played_at") val lastPlayedAt: String = "",
    /** When the series was last active for the user (a new episode counts); older servers omit it. */
    @SerialName("activity_at") val activityAt: String? = null,
    @SerialName("new_episode") val newEpisode: Boolean = false,
) {
    /** `activity_at`, else `last_played_at` for older servers. */
    val sortDate: String get() = activityAt?.takeIf { it.isNotEmpty() } ?: lastPlayedAt
}

@Serializable
data class NextUpResponse(
    val items: List<NextUpItemDTO> = emptyList(),
)

data class HomeUpNextItem(
    val item: MediaItemSummaryDTO,
    val progress: ProgressDTO?,
    val lastPlayedAt: String,
    val isNextUp: Boolean,
    /** Sort key: Continue Watching by `last_played_at`, Next Up by `activity_at`. */
    val activityAt: String = lastPlayedAt,
) {
    val key: String get() = "${if (isNextUp) "next" else "cont"}::${item.id}"
}
