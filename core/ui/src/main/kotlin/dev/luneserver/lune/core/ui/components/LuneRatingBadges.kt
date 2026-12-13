package dev.luneserver.lune.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.network.models.ExternalRatingsDTO
import dev.luneserver.lune.core.network.models.RatingBadgeItem
import dev.luneserver.lune.core.network.models.RatingSource
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

/**
 * The signed-in user's active rating sources (`AuthSession.activeRatingSources`), provided by the
 * shell so every card and metadata row applies the same effective rating rule.
 */
val LocalActiveRatingSources = staticCompositionLocalOf { RatingSource.DefaultSources }

/** Badges for a title under the effective rating rule, using [LocalActiveRatingSources]. */
@Composable
fun ratingBadges(
    rating: Double?,
    ratingVotes: Int?,
    externalRatings: ExternalRatingsDTO?,
    isEpisode: Boolean = false,
): List<RatingBadgeItem> =
    RatingBadgeItem.build(LocalActiveRatingSources.current, rating, ratingVotes, externalRatings, isEpisode)

private val Obsidian = Color(0xFF09090B)
private val ImdbYellow = Color(0xFFF5C518)
private val TmdbNavy = Color(0xFF0D253F)
private val TmdbGradient = Brush.horizontalGradient(listOf(Color(0xFF90CEA1), Color(0xFF01B4E4)))
private val RtRotten = Color(0xFF6CC24A)
private val RtFresh = Color(0xFFFA320A)

/**
 * One rating badge: the source's logo chip (yellow IMDb, TMDB gradient, RT dot, Metacritic score box)
 * followed by the score. [compact] fits a poster overlay badge; pass [scoreColor] over artwork.
 */
@Composable
fun LuneRatingBadge(
    item: RatingBadgeItem,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    scoreColor: Color? = null,
    labelColor: Color? = null,
) {
    val colors = LuneThemeTokens.colors
    val chipStyle = TextStyle(fontSize = if (compact) 6.sp else 7.5.sp, fontWeight = FontWeight.Black)
    val scoreStyle = TextStyle(fontSize = if (compact) 7.5.sp else 11.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    val labelStyle = TextStyle(fontSize = if (compact) 6.5.sp else 8.5.sp, fontWeight = FontWeight.Medium)
    val chipH = if (compact) 2.dp else 3.dp
    val chipV = if (compact) 0.5.dp else 1.dp
    val chipShape = RoundedCornerShape(if (compact) 2.dp else 2.5.dp)
    val spacing = if (compact) 2.5.dp else 3.5.dp
    val score = scoreColor ?: colors.inkStrong
    val label = labelColor ?: colors.inkSecondary

    Row(
        modifier = modifier.semantics { contentDescription = item.plainText },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
        when (item.source) {
            RatingSource.IMDB -> {
                Text(
                    "IMDb",
                    style = chipStyle,
                    color = Obsidian,
                    modifier = Modifier.clip(chipShape).background(ImdbYellow).padding(horizontal = chipH, vertical = chipV),
                )
                Text(item.scoreText, style = scoreStyle, color = score)
            }
            RatingSource.TMDB -> {
                Text(
                    "TMDB",
                    style = chipStyle,
                    color = TmdbNavy,
                    modifier = Modifier.clip(chipShape).background(TmdbGradient).padding(horizontal = chipH, vertical = chipV),
                )
                Text(item.scoreText, style = scoreStyle, color = score)
            }
            RatingSource.RT_CRITIC -> {
                Box(Modifier.size(if (compact) 4.dp else 5.dp).clip(CircleShape).background(if (item.rtFresh) RtFresh else RtRotten))
                Text("RT", style = labelStyle, color = label)
                Text(item.scoreText, style = scoreStyle, color = score)
            }
            RatingSource.RT_AUDIENCE -> {
                Box(Modifier.size(if (compact) 4.dp else 5.dp).clip(CircleShape).background(if (item.rtFresh) colors.warning else colors.inkMuted))
                Text(if (compact) "Aud" else "Audience", style = labelStyle, color = label)
                Text(item.scoreText, style = scoreStyle, color = score)
            }
            RatingSource.METACRITIC -> {
                val value = item.scoreText.toIntOrNull() ?: 0
                val bg = when {
                    value >= 61 -> Color(0xFF66CC33)
                    value >= 40 -> Color(0xFFFFCC33)
                    else -> Color(0xFFFF0000)
                }
                Text(
                    item.scoreText,
                    style = scoreStyle.copy(fontWeight = FontWeight.Bold, fontSize = if (compact) 6.sp else 7.5.sp),
                    color = if (value >= 40) Obsidian else Color.White,
                    modifier = Modifier.clip(chipShape).background(bg).padding(horizontal = chipH, vertical = chipV),
                )
                Text("MC", style = labelStyle, color = label)
            }
        }
    }
}

/** A row of rating badges for hero banners and detail pages (nothing when empty). */
@Composable
fun LuneRatingBadgesRow(items: List<RatingBadgeItem>, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        items.forEach { LuneRatingBadge(it) }
    }
}
