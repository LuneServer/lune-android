package dev.luneserver.lune.core.network.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ScanErrorSample(
    val path: String,
    val message: String,
)

@Serializable
data class ScanStatus(
    @SerialName("library_id") val libraryId: String = "",
    val running: Boolean = false,
    val scanned: Int = 0,
    val total: Int = 0,
    val added: Int = 0,
    val updated: Int = 0,
    val removed: Int = 0,
    val skipped: Int = 0,
    val errors: Int = 0,
    @SerialName("last_error") val lastError: String? = null,
    @SerialName("error_samples") val errorSamples: List<ScanErrorSample>? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("finished_at") val finishedAt: String? = null,
)

@Serializable
data class LibraryDTO(
    val id: String,
    val name: String,
    val kind: String,
    @SerialName("root_path") val rootPath: String? = null,
    @SerialName("item_count") val itemCount: Int = 0,
    val scan: ScanStatus = ScanStatus(),
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class LibrariesListResponse(
    val libraries: List<LibraryDTO> = emptyList(),
)

@Serializable
data class LibraryFacets(
    val genres: List<String> = emptyList(),
    @SerialName("content_ratings") val contentRatings: List<String> = emptyList(),
    val years: List<Int> = emptyList(),
    @SerialName("has_4k") val has4K: Boolean = false,
    @SerialName("has_hdr") val hasHdr: Boolean = false,
    @SerialName("has_dual_audio") val hasDualAudio: Boolean = false,
)

@Serializable
data class MediaItemSummaryDTO(
    val id: String,
    @SerialName("library_id") val libraryId: String = "",
    val kind: String = "",
    val title: String,
    @SerialName("original_title") val originalTitle: String? = null,
    val year: Int? = null,
    @SerialName("series_title") val seriesTitle: String? = null,
    @SerialName("season_number") val seasonNumber: Int? = null,
    @SerialName("episode_number") val episodeNumber: Int? = null,
    @SerialName("absolute_episode_number") val absoluteEpisodeNumber: Int? = null,
    @SerialName("release_group") val releaseGroup: String? = null,
    val edition: String? = null,
    @SerialName("version_label") val versionLabel: String? = null,
    @SerialName("version_count") val versionCount: Int? = null,
    val container: String? = null,
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("video_codec") val videoCodec: String? = null,
    @SerialName("video_width") val videoWidth: Int? = null,
    @SerialName("video_height") val videoHeight: Int? = null,
    @SerialName("video_hdr") val videoHdr: String? = null,
    @SerialName("audio_codec") val audioCodec: String? = null,
    @SerialName("audio_channels") val audioChannels: Int? = null,
    @SerialName("audio_languages") val audioLanguages: List<String>? = null,
    @SerialName("dual_audio") val dualAudio: Boolean? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("backdrop_url") val backdropUrl: String? = null,
    val overview: String? = null,
    val rating: Double? = null,
    /** TMDB vote count behind `rating`; null when unknown or from older servers. */
    @SerialName("rating_votes") val ratingVotes: Int? = null,
    @SerialName("external_ratings") val externalRatings: ExternalRatingsDTO? = null,
    @SerialName("content_rating") val contentRating: String? = null,
    val genres: List<String>? = null,
    @SerialName("created_at") val createdAt: String = "",
)

/** One file version of a multi-version title (`versions` on item detail). */
@Serializable
data class MediaVersionDTO(
    val id: String,
    val edition: String? = null,
    @SerialName("version_label") val versionLabel: String = "",
    val container: String? = null,
    @SerialName("video_codec") val videoCodec: String? = null,
    @SerialName("video_width") val videoWidth: Int? = null,
    @SerialName("video_height") val videoHeight: Int? = null,
    @SerialName("video_hdr") val videoHdr: String? = null,
    @SerialName("audio_codec") val audioCodec: String? = null,
    @SerialName("audio_channels") val audioChannels: Int? = null,
    val bitrate: Long? = null,
    @SerialName("file_size") val fileSize: Long? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
)

@Serializable
data class CreditPersonDTO(
    val name: String,
    val role: String? = null,
    val department: String? = null,
    @SerialName("photo_url") val photoUrl: String? = null,
)

@Serializable
data class ChapterInfo(
    val index: Int,
    val title: String? = null,
    @SerialName("start_ms") val startMs: Long,
    @SerialName("end_ms") val endMs: Long,
    val kind: String = "chapter",
    @SerialName("thumbnail_url") val thumbnailUrl: String? = null,
) {
    val isSkippable: Boolean
        get() = kind == "intro" || kind == "outro" || kind == "recap" || kind == "preview"

    val skipLabel: String
        get() = when (kind) {
            "intro" -> "Skip Intro"
            "outro" -> "Skip Credits"
            "recap" -> "Skip Recap"
            "preview" -> "Skip Preview"
            else -> "Skip"
        }
}

@Serializable
data class StreamInfo(
    val index: Int,
    val type: String,
    val codec: String,
    val profile: String? = null,
    @SerialName("pix_fmt") val pixFmt: String? = null,
    @SerialName("codec_tag") val codecTag: String? = null,
    @SerialName("color_space") val colorSpace: String? = null,
    @SerialName("color_transfer") val colorTransfer: String? = null,
    @SerialName("color_primaries") val colorPrimaries: String? = null,
    @SerialName("dv_profile") val dvProfile: Int? = null,
    @SerialName("dv_compat_id") val dvCompatId: Int? = null,
    val language: String? = null,
    val title: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val hdr: String? = null,
    val channels: Int? = null,
    @SerialName("channel_layout") val channelLayout: String? = null,
    @SerialName("default") val isDefault: Boolean? = null,
    val forced: Boolean? = null,
)

@Serializable
data class MediaItemDetailDTO(
    val id: String,
    @SerialName("library_id") val libraryId: String = "",
    val kind: String = "",
    val title: String,
    @SerialName("original_title") val originalTitle: String? = null,
    val year: Int? = null,
    @SerialName("series_title") val seriesTitle: String? = null,
    @SerialName("season_number") val seasonNumber: Int? = null,
    @SerialName("episode_number") val episodeNumber: Int? = null,
    @SerialName("absolute_episode_number") val absoluteEpisodeNumber: Int? = null,
    @SerialName("release_group") val releaseGroup: String? = null,
    val edition: String? = null,
    @SerialName("version_label") val versionLabel: String? = null,
    @SerialName("version_count") val versionCount: Int? = null,
    val container: String? = null,
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("video_codec") val videoCodec: String? = null,
    @SerialName("video_width") val videoWidth: Int? = null,
    @SerialName("video_height") val videoHeight: Int? = null,
    @SerialName("video_hdr") val videoHdr: String? = null,
    @SerialName("audio_codec") val audioCodec: String? = null,
    @SerialName("audio_channels") val audioChannels: Int? = null,
    @SerialName("audio_languages") val audioLanguages: List<String>? = null,
    @SerialName("dual_audio") val dualAudio: Boolean? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("backdrop_url") val backdropUrl: String? = null,
    val overview: String? = null,
    val rating: Double? = null,
    /** TMDB vote count behind `rating`; null when unknown or from older servers. */
    @SerialName("rating_votes") val ratingVotes: Int? = null,
    @SerialName("external_ratings") val externalRatings: ExternalRatingsDTO? = null,
    @SerialName("content_rating") val contentRating: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    val tagline: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    val genres: List<String> = emptyList(),
    val directors: List<String> = emptyList(),
    val writers: List<String> = emptyList(),
    val studios: List<String> = emptyList(),
    val cast: List<CreditPersonDTO> = emptyList(),
    @SerialName("tmdb_id") val tmdbId: String? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
    @SerialName("file_path") val filePath: String? = null,
    @SerialName("file_size") val fileSize: Long = 0,
    val bitrate: Long = 0,
    val streams: List<StreamInfo> = emptyList(),
    val chapters: List<ChapterInfo> = emptyList(),
    @SerialName("audio_tracks") val audioTracks: List<AudioTrackDTO> = emptyList(),
    val subtitles: List<SubtitleStreamDTO> = emptyList(),
    @SerialName("selected_audio_index") val selectedAudioIndex: Int? = null,
    @SerialName("selected_subtitle_index") val selectedSubtitleIndex: Int? = null,
    val progress: ProgressDTO? = null,
    @SerialName("in_watchlist") val inWatchlist: Boolean = false,
    @SerialName("is_favorite") val isFavorite: Boolean = false,
    val versions: List<MediaVersionDTO> = emptyList(),
    val collections: List<CollectionSummaryDTO> = emptyList(),
) {
    fun toSummary(): MediaItemSummaryDTO = MediaItemSummaryDTO(
        id = id,
        libraryId = libraryId,
        kind = kind,
        title = title,
        originalTitle = originalTitle,
        year = year,
        seriesTitle = seriesTitle,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        absoluteEpisodeNumber = absoluteEpisodeNumber,
        releaseGroup = releaseGroup,
        edition = edition,
        versionLabel = versionLabel,
        versionCount = versionCount,
        container = container,
        durationMs = durationMs,
        videoCodec = videoCodec,
        videoWidth = videoWidth,
        videoHeight = videoHeight,
        videoHdr = videoHdr,
        audioCodec = audioCodec,
        audioChannels = audioChannels,
        audioLanguages = audioLanguages,
        dualAudio = dualAudio,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        overview = overview,
        rating = rating,
        ratingVotes = ratingVotes,
        externalRatings = externalRatings,
        contentRating = contentRating,
        genres = genres,
        createdAt = createdAt,
    )
}

@Serializable
data class ListItemsResponse(
    val items: List<MediaItemSummaryDTO> = emptyList(),
    val total: Int = 0,
    val limit: Int = 0,
    val offset: Int = 0,
)

@Serializable
data class SimilarItemsResponse(
    val items: List<MediaItemSummaryDTO> = emptyList(),
    val series: List<SeriesSummaryDTO> = emptyList(),
)

@Serializable
data class UserMarkResponse(
    @SerialName("item_id") val itemId: String,
    @SerialName("in_watchlist") val inWatchlist: Boolean? = null,
    @SerialName("is_favorite") val isFavorite: Boolean? = null,
)

@Serializable
data class DirectLinkDTO(
    @SerialName("stream_url") val streamUrl: String,
    @SerialName("download_url") val downloadUrl: String,
    val filename: String,
    @SerialName("expires_at") val expiresAt: String,
)

data class MediaListQuery(
    val libraryId: String? = null,
    val kind: String? = null,
    val query: String? = null,
    val genre: String? = null,
    val person: String? = null,
    val studio: String? = null,
    val contentRating: String? = null,
    val minRating: Double? = null,
    val year: Int? = null,
    val decade: Int? = null,
    val resolution: String? = null,
    val hdr: Boolean? = null,
    val dualAudio: Boolean? = null,
    val watched: String? = null,
    val sort: String? = null,
    val limit: Int? = null,
    val offset: Int? = null,
) {
    fun toQueryParams(): List<Pair<String, String>> = buildList {
        libraryId?.takeIf { it.isNotEmpty() }?.let { add("library_id" to it) }
        kind?.takeIf { it.isNotEmpty() }?.let { add("kind" to it) }
        query?.takeIf { it.isNotEmpty() }?.let { add("q" to it) }
        genre?.takeIf { it.isNotEmpty() }?.let { add("genre" to it) }
        person?.takeIf { it.isNotEmpty() }?.let { add("person" to it) }
        studio?.takeIf { it.isNotEmpty() }?.let { add("studio" to it) }
        contentRating?.takeIf { it.isNotEmpty() }?.let { add("content_rating" to it) }
        minRating?.takeIf { it > 0 }?.let { add("min_rating" to it.toString()) }
        year?.takeIf { it > 0 }?.let { add("year" to it.toString()) }
        decade?.takeIf { it > 0 }?.let { add("decade" to it.toString()) }
        resolution?.takeIf { it.isNotEmpty() }?.let { add("resolution" to it) }
        if (hdr == true) add("hdr" to "true")
        if (dualAudio == true) add("dual_audio" to "true")
        watched?.takeIf { it.isNotEmpty() }?.let { add("watched" to it) }
        sort?.takeIf { it.isNotEmpty() }?.let { add("sort" to it) }
        limit?.let { add("limit" to it.toString()) }
        offset?.takeIf { it > 0 }?.let { add("offset" to it.toString()) }
    }
}
