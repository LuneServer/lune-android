package dev.luneserver.lune.core.network.models

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** External rating providers, in the server's canonical display order. */
enum class RatingSource(val wireValue: String, val displayName: String, val exampleText: String) {
    IMDB("imdb", "IMDb", "IMDb 8.4"),
    RT_CRITIC("rt_critic", "Rotten Tomatoes (Critics)", "RT 92%"),
    RT_AUDIENCE("rt_audience", "Rotten Tomatoes (Audience)", "Audience 88%"),
    METACRITIC("metacritic", "Metacritic", "MC 78"),
    TMDB("tmdb", "TMDB", "TMDB 7.9");

    /** A title's score from this source on a 0–10 scale, as the server's filter and sort read it. */
    fun score(rating: Double?, externalRatings: ExternalRatingsDTO?): Double? {
        val value: Double? = when (this) {
            IMDB -> externalRatings?.imdb
            RT_CRITIC -> externalRatings?.rtCritic?.let { it / 10.0 }
            RT_AUDIENCE -> externalRatings?.rtAudience?.let { it / 10.0 }
            METACRITIC -> externalRatings?.metacritic?.let { it / 10.0 }
            TMDB -> rating
        }
        return value?.takeIf { it > 0 }
    }

    /** A minimum-score choice (0–10) worded in this source's own scale. */
    fun minimumScoreLabel(minimum: Int): String = when (this) {
        IMDB -> "IMDb $minimum.0+"
        RT_CRITIC -> "RT ${minimum * 10}%+"
        RT_AUDIENCE -> "Audience ${minimum * 10}%+"
        METACRITIC -> "Metacritic ${minimum * 10}+"
        TMDB -> "TMDB $minimum.0+"
    }

    companion object {
        /** Shown when the user has not customised `rating_sources`. */
        val DefaultSources: List<RatingSource> = listOf(IMDB)

        /** Server availability assumed for older servers without `available_rating_sources`. */
        val DefaultAvailableSources: List<RatingSource> = listOf(IMDB, TMDB)

        /** Fewest TMDB votes a movie, series or Discover result needs for its TMDB score to stand in. */
        const val TMDB_FALLBACK_MINIMUM_VOTES = 50

        /** Fewest TMDB votes an episode needs for its TMDB score to stand in. */
        const val TMDB_FALLBACK_MINIMUM_EPISODE_VOTES = 10

        fun fromWire(value: String?): RatingSource? {
            val v = value?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { it.wireValue == v }
        }

        fun tmdbFallbackMinimumVotes(isEpisode: Boolean): Int =
            if (isEpisode) TMDB_FALLBACK_MINIMUM_EPISODE_VOTES else TMDB_FALLBACK_MINIMUM_VOTES

        /**
         * Sources both enabled by the user and offered by the server, in display order. When the
         * user picked sources but the server offers none of them, TMDB stands in (as it does for the
         * server's filters). An empty selection ("hide all") stays empty. Same rule as lune-web.
         */
        fun active(enabled: List<RatingSource>, available: List<RatingSource>): List<RatingSource> {
            val availableSet = available.toSet()
            val enabledSet = enabled.toSet()
            val active = entries.filter { it in availableSet && it in enabledSet }
            if (active.isEmpty() && enabled.isNotEmpty() && TMDB in availableSet) return listOf(TMDB)
            return active
        }

        /**
         * The effective rating rule shared with the server, lune-web and lune-apple: every selected
         * source the title has a value for, in the user's order; when none has one, TMDB stands in
         * (even when unselected) if its vote count is unknown or meets the threshold. A selected
         * TMDB is never a fallback. An empty selection means no rating at all.
         */
        fun effectiveSources(
            selected: List<RatingSource>,
            rating: Double?,
            ratingVotes: Int?,
            externalRatings: ExternalRatingsDTO?,
            isEpisode: Boolean,
        ): List<RatingSource> {
            if (selected.isEmpty()) return emptyList()
            val withValue = selected.filter { it.score(rating, externalRatings) != null }
            if (withValue.isNotEmpty()) return withValue
            if (TMDB in selected || TMDB.score(rating, externalRatings) == null) return emptyList()
            if (ratingVotes != null && ratingVotes < tmdbFallbackMinimumVotes(isEpisode)) return emptyList()
            return listOf(TMDB)
        }
    }
}

/** Decodes a list of rating-source strings, dropping unknown values instead of failing. */
object RatingSourceListSerializer : KSerializer<List<RatingSource>> {
    private val delegate = ListSerializer(String.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor
    override fun serialize(encoder: Encoder, value: List<RatingSource>) =
        delegate.serialize(encoder, value.map { it.wireValue })
    override fun deserialize(decoder: Decoder): List<RatingSource> =
        delegate.deserialize(decoder).mapNotNull { RatingSource.fromWire(it) }
}

/** Cached third-party ratings returned on movies, series, Continue Watching and Next Up DTOs. */
@Serializable
data class ExternalRatingsDTO(
    val imdb: Double? = null,
    @SerialName("imdb_votes") val imdbVotes: Int? = null,
    @SerialName("rt_critic") val rtCritic: Int? = null,
    @SerialName("rt_critic_certified") val rtCriticCertified: Boolean? = null,
    @SerialName("rt_audience") val rtAudience: Int? = null,
    val metacritic: Int? = null,
)

/** One rendered rating badge: its source and the score text in that source's own scale. */
data class RatingBadgeItem(
    val source: RatingSource,
    val scoreText: String,
    val rtFresh: Boolean = true,
    val rtCertified: Boolean = false,
) {
    /** Text-only rendering (accessibility, plain labels): `TMDB 7.4`, `IMDb 5.1`, `RT 85%`, `Aud 85%`, `MC 70`. */
    val plainText: String
        get() = when (source) {
            RatingSource.IMDB -> "IMDb $scoreText"
            RatingSource.TMDB -> "TMDB $scoreText"
            RatingSource.RT_CRITIC -> "RT $scoreText"
            RatingSource.RT_AUDIENCE -> "Aud $scoreText"
            RatingSource.METACRITIC -> "MC $scoreText"
        }

    companion object {
        /** Badges for a title under the effective rating rule. */
        fun build(
            selected: List<RatingSource>,
            rating: Double?,
            ratingVotes: Int?,
            externalRatings: ExternalRatingsDTO?,
            isEpisode: Boolean,
        ): List<RatingBadgeItem> =
            RatingSource.effectiveSources(selected, rating, ratingVotes, externalRatings, isEpisode)
                .mapNotNull { source -> badge(source, rating, externalRatings) }

        fun badge(source: RatingSource, rating: Double?, external: ExternalRatingsDTO?): RatingBadgeItem? =
            when (source) {
                RatingSource.IMDB -> external?.imdb?.takeIf { it > 0 }?.let { RatingBadgeItem(source, String.format(java.util.Locale.US, "%.1f", it)) }
                RatingSource.TMDB -> rating?.takeIf { it > 0 }?.let { RatingBadgeItem(source, String.format(java.util.Locale.US, "%.1f", it)) }
                RatingSource.RT_CRITIC -> external?.rtCritic?.takeIf { it > 0 }?.let {
                    RatingBadgeItem(source, "$it%", rtFresh = it >= 60, rtCertified = external.rtCriticCertified == true)
                }
                RatingSource.RT_AUDIENCE -> external?.rtAudience?.takeIf { it > 0 }?.let {
                    RatingBadgeItem(source, "$it%", rtFresh = it >= 60)
                }
                RatingSource.METACRITIC -> external?.metacritic?.takeIf { it > 0 }?.let { RatingBadgeItem(source, "$it") }
            }
    }
}
