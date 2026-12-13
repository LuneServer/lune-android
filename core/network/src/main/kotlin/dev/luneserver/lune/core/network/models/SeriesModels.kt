package dev.luneserver.lune.core.network.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SeriesSummaryDTO(
    @SerialName("library_id") val libraryId: String,
    @SerialName("library_kind") val libraryKind: String? = null,
    val title: String,
    @SerialName("original_title") val originalTitle: String? = null,
    val year: Int? = null,
    val rating: Double? = null,
    /** TMDB vote count behind `rating`; null when unknown or from older servers. */
    @SerialName("rating_votes") val ratingVotes: Int? = null,
    @SerialName("external_ratings") val externalRatings: ExternalRatingsDTO? = null,
    @SerialName("content_rating") val contentRating: String? = null,
    val genres: List<String>? = null,
    val overview: String? = null,
    @SerialName("video_width") val videoWidth: Int? = null,
    @SerialName("video_height") val videoHeight: Int? = null,
    @SerialName("video_hdr") val videoHdr: String? = null,
    @SerialName("season_count") val seasonCount: Int = 0,
    @SerialName("episode_count") val episodeCount: Int = 0,
    @SerialName("dual_audio") val dualAudio: Boolean? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("backdrop_url") val backdropUrl: String? = null,
    @SerialName("latest_added_at") val latestAddedAt: String = "",
) {
    val stableId: String get() = "$libraryId::$title"
}

@Serializable
data class ListSeriesResponse(
    val series: List<SeriesSummaryDTO> = emptyList(),
)

@Serializable
data class SeriesEpisodeDTO(
    val item: MediaItemSummaryDTO,
    val progress: ProgressDTO? = null,
)

@Serializable
data class SeriesSeasonDTO(
    @SerialName("season_number") val seasonNumber: Int,
    val episodes: List<SeriesEpisodeDTO> = emptyList(),
) {
    val isSpecials: Boolean get() = seasonNumber == 0
}

@Serializable
data class SeriesDetailDTO(
    @SerialName("library_id") val libraryId: String,
    @SerialName("library_kind") val libraryKind: String? = null,
    @SerialName("representative_item_id") val representativeItemId: String? = null,
    val title: String,
    @SerialName("original_title") val originalTitle: String? = null,
    val overview: String? = null,
    val tagline: String? = null,
    val year: Int? = null,
    val rating: Double? = null,
    /** TMDB vote count behind `rating`; null when unknown or from older servers. */
    @SerialName("rating_votes") val ratingVotes: Int? = null,
    @SerialName("external_ratings") val externalRatings: ExternalRatingsDTO? = null,
    @SerialName("content_rating") val contentRating: String? = null,
    val genres: List<String> = emptyList(),
    val studios: List<String> = emptyList(),
    val cast: List<CreditPersonDTO> = emptyList(),
    @SerialName("tmdb_id") val tmdbId: String? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
    @SerialName("dual_audio") val dualAudio: Boolean? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("backdrop_url") val backdropUrl: String? = null,
    @SerialName("season_count") val seasonCount: Int = 0,
    @SerialName("episode_count") val episodeCount: Int = 0,
    @SerialName("watched_count") val watchedCount: Int = 0,
    @SerialName("in_watchlist") val inWatchlist: Boolean = false,
    @SerialName("is_favorite") val isFavorite: Boolean = false,
    @SerialName("next_up") val nextUp: MediaItemSummaryDTO? = null,
    val seasons: List<SeriesSeasonDTO> = emptyList(),
) {
    val stableId: String get() = "$libraryId::$title"
}

data class SeriesListQuery(
    val libraryId: String? = null,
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
) {
    fun toQueryParams(): List<Pair<String, String>> = buildList {
        libraryId?.takeIf { it.isNotEmpty() }?.let { add("library_id" to it) }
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
    }
}

@Serializable
data class SeriesWatchedRequest(
    @SerialName("library_id") val libraryId: String,
    val title: String,
    @SerialName("season_number") val seasonNumber: Int? = null,
    val completed: Boolean,
)

@Serializable
data class SeriesBulkResponse(
    val updated: Int = 0,
    val title: String? = null,
)

@Serializable
data class NextEpisodeResponse(
    @SerialName("next_item") val nextItem: MediaItemSummaryDTO? = null,
)

/** One Recently Added card (`GET /api/v1/libraries/{id}/recent`). */
@Serializable
data class RecentlyAddedEntryDTO(
    /** `item` (a movie, other video, or a lone new episode) or `series` (2+ episodes within 24 h). */
    val type: String = "item",
    @SerialName("added_at") val addedAt: String = "",
    val watched: Boolean = false,
    val item: MediaItemSummaryDTO? = null,
    val series: SeriesSummaryDTO? = null,
    @SerialName("new_episode_count") val newEpisodeCount: Int = 0,
    @SerialName("latest_episode") val latestEpisode: MediaItemSummaryDTO? = null,
) {
    val isSeries: Boolean get() = type == "series" && series != null

    val id: String
        get() = if (isSeries) "series:${series!!.stableId}" else "item:${item?.id.orEmpty()}"
}

@Serializable
data class RecentlyAddedResponse(val items: List<RecentlyAddedEntryDTO> = emptyList())
