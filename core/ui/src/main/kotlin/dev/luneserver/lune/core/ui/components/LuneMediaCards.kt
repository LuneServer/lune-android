package dev.luneserver.lune.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import dev.luneserver.lune.core.network.models.ExternalRatingsDTO
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.PosterBadge
import dev.luneserver.lune.core.network.models.SeriesSummaryDTO
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

data class PosterBadgeData(
    val videoWidth: Int? = null,
    val videoHeight: Int? = null,
    val videoHdr: String? = null,
    val dualAudio: Boolean? = null,
    val seasonCount: Int? = null,
    val rating: Double? = null,
    val ratingVotes: Int? = null,
    val externalRatings: ExternalRatingsDTO? = null,
    val isEpisode: Boolean = false,
) {
    companion object {
        fun of(item: MediaItemSummaryDTO) = PosterBadgeData(
            videoWidth = item.videoWidth,
            videoHeight = item.videoHeight,
            videoHdr = item.videoHdr,
            dualAudio = item.dualAudio,
            rating = item.rating,
            ratingVotes = item.ratingVotes,
            externalRatings = item.externalRatings,
            isEpisode = item.kind == "episode",
        )

        fun of(series: SeriesSummaryDTO) = PosterBadgeData(
            videoWidth = series.videoWidth,
            videoHeight = series.videoHeight,
            videoHdr = series.videoHdr,
            dualAudio = series.dualAudio,
            seasonCount = series.seasonCount,
            rating = series.rating,
            ratingVotes = series.ratingVotes,
            externalRatings = series.externalRatings,
        )
    }
}

/** An always-on text badge (e.g. a request's type or live downloading status). */
data class PosterLabelBadge(val text: String, val telemetry: Boolean = false)

private val POSTER_OVERLAY_HEIGHT = 18.dp
private val POSTER_OVERLAY_INSET = 6.dp

/**
 * 2:3 Poster Card with opt-in poster badges (default none, honoring `UserPreferences.poster_badges`),
 * focus scale lift, and crisp focus border ring. Captions never include ratings (`lune` #125).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LunePosterCard(
    title: String,
    subtitle: String?,
    posterUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardModifier: Modifier = Modifier,
    width: Dp = 132.dp,
    progressFraction: Float? = null,
    enabledBadges: Set<PosterBadge> = emptySet(),
    badgeData: PosterBadgeData? = null,
    watched: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
    labelBadges: List<PosterLabelBadge> = emptyList(),
    /** Always shows the effective rating chip top-right (Requests cards), whatever the badge prefs. */
    trailingRating: PosterBadgeData? = null,
) {
    val colors = LuneThemeTokens.colors
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.width(width),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = cardModifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    onFocusChange?.invoke(state.isFocused)
                },
            shape = CardDefaults.shape(RoundedCornerShape(LuneRadius.md)),
            scale = CardDefaults.scale(focusedScale = 1.06f),
            border = CardDefaults.border(
                focusedBorder = Border(
                    border = BorderStroke(2.dp, colors.tone),
                    inset = (-2).dp,
                ),
            ),
            colors = CardDefaults.colors(containerColor = colors.surface),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                LuneArtworkImage(
                    pathOrUrl = posterUrl,
                    contentDescription = title,
                    targetWidth = width,
                    modifier = Modifier.fillMaxSize(),
                )
                if (enabledBadges.isNotEmpty() && badgeData != null) {
                    PosterBadgeOverlay(
                        enabledBadges = enabledBadges,
                        data = badgeData,
                        modifier = Modifier
                            .align(if (watched) Alignment.TopStart else Alignment.TopEnd)
                            .padding(POSTER_OVERLAY_INSET),
                    )
                }
                if (labelBadges.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(POSTER_OVERLAY_INSET),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        labelBadges.forEach { LunePosterBadge(text = it.text, live = it.telemetry) }
                    }
                }
                if (watched || trailingRating != null) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(POSTER_OVERLAY_INSET),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        trailingRating?.let { PosterRatingChip(it) }
                        if (watched) LunePosterWatchedBadge()
                    }
                }
                if (progressFraction != null && progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(28.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, colors.scrimInk.copy(alpha = 0.58f)),
                                )
                            ),
                    )
                    ProgressBarOverlay(
                        fraction = progressFraction,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = if (isFocused) colors.inkStrong else colors.ink,
                style = LuneFont.cardTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = colors.inkSecondary,
                    style = LuneFont.cardSubtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alpha(if (isFocused) 1f else 0.68f),
                )
            }
        }
    }
}

/**
 * 16:9 Continue Watching / Next Up card (Android TV twin of `LuneBackdropCard`, using `LuneRadius.lg`).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LuneBackdropCard(
    title: String,
    subtitle: String?,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardModifier: Modifier = Modifier,
    width: Dp = 232.dp,
    badgeText: String? = null,
    progressFraction: Float? = null,
    onLongClick: (() -> Unit)? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
) {
    val colors = LuneThemeTokens.colors
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.width(width),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = cardModifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    onFocusChange?.invoke(state.isFocused)
                },
            shape = CardDefaults.shape(RoundedCornerShape(LuneRadius.lg)),
            scale = CardDefaults.scale(focusedScale = 1.05f),
            border = CardDefaults.border(
                focusedBorder = Border(
                    border = BorderStroke(2.dp, colors.tone),
                    inset = (-2).dp,
                ),
            ),
            colors = CardDefaults.colors(containerColor = colors.surface),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                LuneArtworkImage(
                    pathOrUrl = imageUrl,
                    contentDescription = title,
                    targetWidth = width,
                    modifier = Modifier.fillMaxSize(),
                )
                if (!badgeText.isNullOrBlank()) {
                    LunePosterBadge(
                        text = badgeText,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                    )
                }
                if (progressFraction != null && progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(34.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, colors.scrimInk.copy(alpha = 0.58f)),
                                )
                            ),
                    )
                    ProgressBarOverlay(
                        fraction = progressFraction,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = if (isFocused) colors.inkStrong else colors.ink,
                style = LuneFont.cardTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = colors.inkSecondary,
                    style = LuneFont.cardSubtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alpha(if (isFocused) 1f else 0.68f),
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LunePersonPortrait(
    name: String,
    role: String?,
    photoUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.width(104.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Card(
            onClick = onClick,
            modifier = Modifier
                .size(88.dp)
                .onFocusChanged { isFocused = it.isFocused },
            shape = CardDefaults.shape(CircleShape),
            scale = CardDefaults.scale(focusedScale = 1.07f),
            border = CardDefaults.border(
                focusedBorder = Border(
                    border = BorderStroke(2.dp, colors.tone),
                    inset = (-2).dp,
                ),
            ),
            colors = CardDefaults.colors(containerColor = colors.elevated),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (!photoUrl.isNullOrBlank()) {
                    LuneArtworkImage(
                        pathOrUrl = photoUrl,
                        contentDescription = name,
                        targetWidth = 88.dp,
                        showWatermarkFallback = false,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape),
                    )
                } else {
                    val initials = name.split(" ")
                        .filter { it.isNotBlank() }
                        .take(2)
                        .joinToString("") { it.first().uppercase() }
                    Text(
                        text = initials,
                        color = colors.inkSecondary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = name,
                color = if (isFocused) colors.inkStrong else colors.ink,
                style = LuneFont.cardSubtitle.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!role.isNullOrBlank()) {
                Text(
                    text = role,
                    color = colors.inkMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Uniform capsule poster overlay badge (`4K`, `HDR`, `DV`, `DUAL`, `2S`, live request status),
 * matching `lune-apple` `LunePosterBadge.swift`.
 */
@Composable
fun LunePosterBadge(
    text: String,
    modifier: Modifier = Modifier,
    live: Boolean = false,
) {
    val colors = LuneThemeTokens.colors
    val shape = RoundedCornerShape(LuneRadius.pill)
    val fg = if (live) colors.onMediaLive else colors.onMedia
    val borderColor = if (live) colors.onMediaLive.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.18f)

    Box(
        modifier = modifier
            .height(POSTER_OVERLAY_HEIGHT)
            .clip(shape)
            .background(colors.scrimInk.copy(alpha = 0.62f))
            .border(0.75.dp, borderColor, shape)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            style = LuneFont.pill,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PosterBadgeOverlay(
    enabledBadges: Set<PosterBadge>,
    data: PosterBadgeData,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (PosterBadge.RESOLUTION in enabledBadges) {
            LuneFormat.formatResolution(data.videoWidth, data.videoHeight)?.let {
                LunePosterBadge(text = it)
            }
        }
        if (PosterBadge.HDR in enabledBadges) {
            LuneFormat.formatHdr(data.videoHdr)?.let {
                LunePosterBadge(text = it)
            }
        }
        if (PosterBadge.DUAL_AUDIO in enabledBadges && data.dualAudio == true) {
            // Live Blue Rule: DUAL is a static technical fact, never Lunar Blue.
            LunePosterBadge(text = "DUAL")
        }
        if (PosterBadge.SEASONS in enabledBadges && (data.seasonCount ?: 0) > 0) {
            LunePosterBadge(text = "${data.seasonCount}S")
        }
        if (PosterBadge.RATING in enabledBadges) PosterRatingChip(data)
    }
}

/** The first badge of the effective rating rule, drawn as the source's logo chip + score. */
@Composable
fun PosterRatingChip(data: PosterBadgeData, modifier: Modifier = Modifier) {
    val colors = LuneThemeTokens.colors
    val shape = RoundedCornerShape(LuneRadius.pill)
    ratingBadges(data.rating, data.ratingVotes, data.externalRatings, data.isEpisode).firstOrNull()?.let {
        Box(
            modifier = modifier
                .height(POSTER_OVERLAY_HEIGHT)
                .clip(shape)
                .background(colors.scrimInk.copy(alpha = 0.62f))
                .border(0.75.dp, Color.White.copy(alpha = 0.18f), shape)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            LuneRatingBadge(it, compact = true, onArtwork = true)
        }
    }
}

@Composable
private fun ProgressBarOverlay(
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val clamped = fraction.coerceIn(0.02f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.5.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.28f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(3.5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White),
        )
    }
}

/** Top-right watched checkmark on a poster (Recently Added, collections), sharing uniform overlay height. */
@Composable
fun LunePosterWatchedBadge(modifier: Modifier = Modifier) {
    val colors = LuneThemeTokens.colors
    Box(
        modifier = modifier
            .size(POSTER_OVERLAY_HEIGHT)
            .clip(CircleShape)
            .background(colors.scrimInk.copy(alpha = 0.62f))
            .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        androidx.tv.material3.Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = "Watched",
            tint = colors.onMedia,
            modifier = Modifier.size(11.dp),
        )
    }
}
