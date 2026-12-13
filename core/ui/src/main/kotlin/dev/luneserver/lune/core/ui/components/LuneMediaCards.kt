package dev.luneserver.lune.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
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
import dev.luneserver.lune.core.network.models.PosterBadge
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import java.util.Locale

data class PosterBadgeData(
    val videoWidth: Int? = null,
    val videoHeight: Int? = null,
    val videoHdr: String? = null,
    val dualAudio: Boolean? = null,
    val seasonCount: Int? = null,
    val rating: Double? = null,
)

/**
 * 2:3 Poster Card with opt-in poster badges (default none, honoring `UserPreferences.poster_badges`),
 * focus scale lift, and crisp focus border ring.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LunePosterCard(
    title: String,
    subtitle: String?,
    posterUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 132.dp,
    progressFraction: Float? = null,
    enabledBadges: Set<PosterBadge> = emptySet(),
    badgeData: PosterBadgeData? = null,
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
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    onFocusChange?.invoke(state.isFocused)
                },
            shape = CardDefaults.shape(RoundedCornerShape(LuneRadius.md)),
            scale = CardDefaults.scale(focusedScale = 1.06f),
            border = CardDefaults.border(
                focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
            ),
            colors = CardDefaults.colors(containerColor = colors.surface),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                LuneArtworkImage(
                    pathOrUrl = posterUrl,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                )
                if (enabledBadges.isNotEmpty() && badgeData != null) {
                    PosterBadgeOverlay(
                        enabledBadges = enabledBadges,
                        data = badgeData,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                    )
                }
                if (progressFraction != null && progressFraction > 0f) {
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
                )
            }
        }
    }
}

/**
 * 16:9 Continue Watching / Next Up card (Android TV twin of `LuneBackdropCard`).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LuneBackdropCard(
    title: String,
    subtitle: String?,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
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
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    onFocusChange?.invoke(state.isFocused)
                },
            shape = CardDefaults.shape(RoundedCornerShape(LuneRadius.md)),
            scale = CardDefaults.scale(focusedScale = 1.05f),
            border = CardDefaults.border(
                focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
            ),
            colors = CardDefaults.colors(containerColor = colors.surface),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                LuneArtworkImage(
                    pathOrUrl = imageUrl,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                )
                if (!badgeText.isNullOrBlank()) {
                    LunePillBadge(
                        text = badgeText,
                        onArtwork = true,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                    )
                }
                if (progressFraction != null && progressFraction > 0f) {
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
                focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
            ),
            colors = CardDefaults.colors(containerColor = colors.elevated),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (!photoUrl.isNullOrBlank()) {
                    LuneArtworkImage(
                        pathOrUrl = photoUrl,
                        contentDescription = name,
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

@Composable
private fun PosterBadgeOverlay(
    enabledBadges: Set<PosterBadge>,
    data: PosterBadgeData,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (PosterBadge.RESOLUTION in enabledBadges) {
            LuneFormat.formatResolution(data.videoWidth, data.videoHeight)?.let {
                LunePillBadge(text = it, onArtwork = true)
            }
        }
        if (PosterBadge.HDR in enabledBadges) {
            LuneFormat.formatHdr(data.videoHdr)?.let {
                LunePillBadge(text = it, onArtwork = true)
            }
        }
        if (PosterBadge.DUAL_AUDIO in enabledBadges && data.dualAudio == true) {
            LunePillBadge(text = "DUAL", telemetry = true)
        }
        if (PosterBadge.SEASONS in enabledBadges && (data.seasonCount ?: 0) > 0) {
            LunePillBadge(text = "${data.seasonCount}S", onArtwork = true)
        }
        if (PosterBadge.RATING in enabledBadges && (data.rating ?: 0.0) > 0.0) {
            LunePillBadge(text = String.format(Locale.US, "★ %.1f", data.rating), onArtwork = true)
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
