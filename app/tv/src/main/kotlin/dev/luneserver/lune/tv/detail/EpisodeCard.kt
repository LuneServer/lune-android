package dev.luneserver.lune.tv.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import dev.luneserver.lune.core.network.models.SeriesEpisodeDTO
import dev.luneserver.lune.core.ui.components.LuneArtworkImage
import dev.luneserver.lune.core.ui.components.LunePosterBadge
import dev.luneserver.lune.core.ui.components.LunePosterWatchedBadge
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

/**
 * 16:9 Episode card for Series and Item detail Episodes tabs (`lune` #120 & `lune-apple`
 * `DetailEpisodeNavCard`):
 * - Watched stills dim (`0.55f`) with top-right watched check badge.
 * - Top-left glass tag for `"Current"` or `"Up next"`.
 * - Episode overview description is cleanly clamped to **at most 3 lines** with ellipsis.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun EpisodeCard(
    episode: SeriesEpisodeDTO,
    fallbackBackdropUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 232.dp,
    tag: String? = null,
    isCurrent: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
) {
    val colors = LuneThemeTokens.colors
    var isFocused by remember { mutableStateOf(false) }

    val item = episode.item
    val isWatched = episode.progress?.completed == true
    val progressFraction = episode.progress
        ?.takeIf { !isWatched && it.fractionCompleted > 0f && it.fractionCompleted < 1f }
        ?.fractionCompleted

    val titleLine = LuneFormat.episodeSubtitle(item)
    val metaLine = buildList {
        LuneFormat.formatDuration(item.durationMs).takeIf { it.isNotEmpty() }?.let { add(it) }
        if (isWatched) {
            add("Watched")
        } else if (progressFraction != null) {
            LuneFormat.formatRemaining(episode.progress, item.durationMs).takeIf { it.isNotEmpty() }?.let { add(it) }
        }
    }.joinToString(" · ")

    val topLeftTag = if (isCurrent) "Current" else tag

    Column(
        modifier = modifier.width(width),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    onFocusChange?.invoke(state.isFocused)
                },
            shape = CardDefaults.shape(RoundedCornerShape(LuneRadius.lg)),
            scale = CardDefaults.scale(focusedScale = 1.05f),
            border = CardDefaults.border(
                border = if (isCurrent) {
                    Border(BorderStroke(1.5.dp, colors.tone.copy(alpha = 0.55f)))
                } else {
                    Border.None
                },
                focusedBorder = Border(
                    border = BorderStroke(2.dp, colors.tone),
                    inset = (-2).dp,
                ),
            ),
            colors = CardDefaults.colors(containerColor = colors.surface),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                LuneArtworkImage(
                    pathOrUrl = item.backdropUrl ?: fallbackBackdropUrl ?: item.posterUrl,
                    contentDescription = titleLine,
                    targetWidth = width,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (isWatched && !isFocused) 0.58f else 1f),
                )

                if (!topLeftTag.isNullOrBlank()) {
                    LunePosterBadge(
                        text = topLeftTag,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                    )
                }

                if (isWatched) {
                    LunePosterWatchedBadge(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                    )
                }

                if (progressFraction != null) {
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
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.28f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction.coerceIn(0.03f, 1f))
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White),
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = titleLine,
                color = if (isFocused) colors.inkStrong else colors.ink,
                style = LuneFont.cardTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (metaLine.isNotEmpty()) {
                Text(
                    text = metaLine,
                    color = colors.inkSecondary,
                    style = LuneFont.cardSubtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alpha(if (isFocused) 1f else 0.72f),
                )
            }
            if (!item.overview.isNullOrBlank()) {
                Text(
                    text = item.overview!!,
                    color = colors.inkSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.5.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alpha(if (isFocused) 0.92f else 0.72f),
                )
            }
        }
    }
}
