package dev.luneserver.lune.tv.library

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import dev.luneserver.lune.core.network.models.RatingBadgeItem
import dev.luneserver.lune.core.ui.ambient.LuneAmbientWashSlice
import dev.luneserver.lune.core.ui.components.LuneChip
import dev.luneserver.lune.core.ui.components.LuneMetaLine
import dev.luneserver.lune.core.ui.components.LuneRatingBadgesRow
import dev.luneserver.lune.core.ui.tokens.LocalReduceMotion
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneMotion
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

internal data class LibraryPreviewContent(
    val id: String,
    val title: String,
    val ratingBadges: List<RatingBadgeItem>,
    val contentRating: String?,
    val metaParts: List<String?>,
    val overview: String?,
    val artworkPath: String?,
)

/**
 * Sticky preview band above the library poster wall (`lune-apple` `LibraryPreviewBand.swift`,
 * PR #46 & `lune` #124):
 * - Backed by `LuneAmbientWashSlice` with a soft bottom fade so posters slide beneath it cleanly
 *   while preserving the room tint.
 * - Preview title clamps to at most 2 lines with generous `1.19×` line-height and no bottom-padding
 *   clipping trap (`lune` #124).
 * - Filter pills sit pinned directly beneath the copy.
 */
@Composable
internal fun LibraryPreviewBand(
    content: LibraryPreviewContent?,
    restingTitle: String,
    restingMeta: List<String?>,
    isStartingPlayback: Boolean,
    modifier: Modifier = Modifier,
    footer: @Composable () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val reduceMotion = LocalReduceMotion.current

    Box(modifier = modifier.fillMaxWidth()) {
        // Ambient wash slice behind the band + 22dp fade into the scrolling poster wall
        Column(modifier = Modifier.matchParentSize()) {
            LuneAmbientWashSlice(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
            LuneAmbientWashSlice(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(listOf(Color.Black, Color.Transparent)),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .padding(horizontal = LuneSpacing.screenHorizontal),
                contentAlignment = Alignment.TopStart,
            ) {
                Crossfade(
                    targetState = content,
                    animationSpec = LuneMotion.previewCrossfade(reduceMotion),
                    label = "libraryPreview",
                ) { active ->
                    if (active != null) {
                        Column(
                            modifier = Modifier.widthIn(max = 680.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = active.title,
                                color = colors.inkStrong,
                                fontSize = 26.sp,
                                lineHeight = 31.sp, // 1.19x leading: never clips a 3rd line at high DPI (lune #124)
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.8).sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (active.ratingBadges.isNotEmpty()) {
                                    LuneRatingBadgesRow(items = active.ratingBadges)
                                }
                                active.contentRating?.takeIf { it.isNotBlank() }?.let { LuneChip(it) }
                                LuneMetaLine(parts = active.metaParts)
                            }

                            Text(
                                text = active.overview?.takeIf { it.isNotBlank() } ?: " ",
                                color = colors.inkSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                maxLines = 3,
                                minLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                if (isStartingPlayback) {
                                    Text("Starting…", color = colors.inkSecondary, style = LuneFont.cardSubtitle)
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = colors.inkSecondary,
                                        modifier = Modifier.height(13.dp),
                                    )
                                    Text(
                                        text = "Press Play/Pause to play, or Select for details",
                                        color = colors.inkSecondary,
                                        style = LuneFont.cardSubtitle,
                                    )
                                }
                            }
                        }
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = restingTitle,
                                color = colors.inkStrong,
                                style = LuneFont.heroTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            LuneMetaLine(parts = restingMeta)
                        }
                    }
                }
            }

            footer()
        }
    }
}
