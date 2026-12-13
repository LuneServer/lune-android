package dev.luneserver.lune.core.network.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AnnotatedDiscoverItem(
    @SerialName("media_type") val mediaType: String,
    @SerialName("tmdb_id") val tmdbId: Int,
    val title: String,
    @SerialName("original_title") val originalTitle: String? = null,
    val year: Int? = null,
    val overview: String? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("backdrop_url") val backdropUrl: String? = null,
    val rating: Double? = null,
    @SerialName("is_anime") val isAnime: Boolean = false,
    @SerialName("in_library") val inLibrary: Boolean = false,
    @SerialName("library_item_id") val libraryItemId: String? = null,
    @SerialName("library_id") val libraryId: String? = null,
    @SerialName("library_series_title") val librarySeriesTitle: String? = null,
    @SerialName("request_id") val requestId: String? = null,
    @SerialName("request_status") val requestStatus: String? = null,
) {
    val stableId: String get() = "$mediaType-$tmdbId"
}

@Serializable
data class DiscoverResult(
    val results: List<AnnotatedDiscoverItem> = emptyList(),
    val page: Int = 1,
    @SerialName("total_pages") val totalPages: Int = 1,
)

data class DiscoverQuery(
    val tab: String = "trending",
    val query: String? = null,
    val page: Int = 1,
    val sort: String? = null,
    val genre: Int? = null,
    val year: Int? = null,
    val dateFrom: String? = null,
    val dateTo: String? = null,
    val minRating: Double? = null,
    val language: String? = null,
) {
    fun toQueryParams(): List<Pair<String, String>> = buildList {
        add("tab" to tab)
        add("page" to maxOf(1, page).toString())
        query?.takeIf { it.isNotEmpty() }?.let { add("q" to it) }
        sort?.takeIf { it.isNotEmpty() }?.let { add("sort" to it) }
        genre?.takeIf { it > 0 }?.let { add("genre" to it.toString()) }
        year?.takeIf { it > 0 }?.let { add("year" to it.toString()) }
        dateFrom?.takeIf { it.isNotEmpty() }?.let { add("date_from" to it) }
        dateTo?.takeIf { it.isNotEmpty() }?.let { add("date_to" to it) }
        minRating?.takeIf { it > 0 }?.let { add("min_rating" to it.toString()) }
        language?.takeIf { it.isNotEmpty() }?.let { add("language" to it) }
    }
}

@Serializable
data class MediaRequestDTO(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("media_type") val mediaType: String = "",
    @SerialName("is_anime") val isAnime: Boolean = false,
    @SerialName("tmdb_id") val tmdbId: Int = 0,
    @SerialName("tvdb_id") val tvdbId: Int? = null,
    val title: String,
    @SerialName("original_title") val originalTitle: String? = null,
    val year: Int? = null,
    val overview: String? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("backdrop_url") val backdropUrl: String? = null,
    val status: String = "pending",
    @SerialName("status_note") val statusNote: String? = null,
    @SerialName("external_service") val externalService: String? = null,
    @SerialName("external_id") val externalId: Int? = null,
    @SerialName("reviewed_by") val reviewedBy: String? = null,
    @SerialName("reviewed_at") val reviewedAt: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class ListRequestsResponse(
    val requests: List<MediaRequestDTO> = emptyList(),
    @SerialName("pending_count") val pendingCount: Int = 0,
)

@Serializable
data class CreateRequestPayload(
    @SerialName("media_type") val mediaType: String,
    @SerialName("tmdb_id") val tmdbId: Int,
    @SerialName("is_anime") val isAnime: Boolean? = null,
)
