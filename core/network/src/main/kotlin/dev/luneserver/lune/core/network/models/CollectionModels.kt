package dev.luneserver.lune.core.network.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A collection reference on an item detail (`collections`). */
@Serializable
data class CollectionSummaryDTO(
    val id: String,
    val name: String,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("item_count") val itemCount: Int = 0,
)

@Serializable
data class CollectionDTO(
    val id: String,
    val name: String,
    @SerialName("sort_name") val sortName: String? = null,
    val overview: String? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("backdrop_url") val backdropUrl: String? = null,
    @SerialName("tmdb_collection_id") val tmdbCollectionId: Int? = null,
    val source: String = "manual",
    @SerialName("item_count") val itemCount: Int = 0,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class CollectionDetailDTO(
    val id: String,
    val name: String,
    @SerialName("sort_name") val sortName: String? = null,
    val overview: String? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("backdrop_url") val backdropUrl: String? = null,
    @SerialName("tmdb_collection_id") val tmdbCollectionId: Int? = null,
    val source: String = "manual",
    @SerialName("item_count") val itemCount: Int = 0,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val items: List<MediaItemSummaryDTO> = emptyList(),
)

@Serializable
data class ListCollectionsResponse(
    val collections: List<CollectionDTO> = emptyList(),
    val total: Int? = null,
    val limit: Int = 50,
    val offset: Int = 0,
) {
    val resolvedTotal: Int get() = total ?: collections.size
}
