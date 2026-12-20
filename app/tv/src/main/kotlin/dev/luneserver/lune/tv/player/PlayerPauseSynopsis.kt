package dev.luneserver.lune.tv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import dev.luneserver.lune.core.network.models.MediaItemDetailDTO
import dev.luneserver.lune.core.ui.components.LuneChip
import dev.luneserver.lune.core.ui.components.LuneMetaLine
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

/**
 * Quiet pause synopsis shown over a Scrim Ink fade when playback is paused and the transport HUD
 * has gone idle (`lune-apple` PR #46 `PlayerPauseSynopsis.swift`). Any remote press restores the
 * HUD; Play/Pause resumes playback.
 */
@Composable
internal fun PlayerPauseSynopsisOverlay(
    detail: MediaItemDetailDTO,
    modifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    val ink = colors.scrimInk

    Box(modifier = modifier.fillMaxSize()) {
        // Left + bottom Scrim Ink wash over the paused frame
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to ink.copy(alpha = 0.86f),
                        0.48f to ink.copy(alpha = 0.56f),
                        0.85f to ink.copy(alpha = 0.14f),
                        1.0f to Color.Transparent,
                    )
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.55f to ink.copy(alpha = 0.28f),
                        1.0f to ink.copy(alpha = 0.80f),
                    )
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 48.dp, end = 48.dp, bottom = 44.dp)
                .widthIn(max = 540.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val isEpisode = detail.kind == "episode" && !detail.seriesTitle.isNullOrBlank()
            val reason = if (isEpisode) {
                listOfNotNull(
                    detail.seriesTitle,
                    LuneFormat.episodeCode(detail.seasonNumber, detail.episodeNumber, detail.absoluteEpisodeNumber),
                ).joinToString(" · ")
            } else {
                null
            }

            Text(
                text = detail.title,
                color = colors.onMedia,
                style = LuneFont.heroTitle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                detail.contentRating?.takeIf { it.isNotBlank() }?.let { LuneChip(it, onArtwork = true) }
                LuneMetaLine(
                    reason = reason,
                    parts = listOf(
                        detail.year?.toString(),
                        LuneFormat.formatDuration(detail.durationMs).takeIf { it.isNotEmpty() },
                    ),
                    onArtwork = true,
                )
            }

            detail.overview?.trim()?.takeIf { it.isNotEmpty() }?.let { overview ->
                Text(
                    text = overview,
                    color = colors.onMedia.copy(alpha = 0.80f),
                    style = LuneFont.body,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Pause,
                    contentDescription = null,
                    tint = colors.onMedia.copy(alpha = 0.72f),
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "Paused",
                    color = colors.onMedia.copy(alpha = 0.72f),
                    style = LuneFont.cardSubtitle,
                )
            }
        }
    }
}
