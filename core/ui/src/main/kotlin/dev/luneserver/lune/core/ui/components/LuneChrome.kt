package dev.luneserver.lune.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

/**
 * Primary CTA button: solid high-contrast Pure White fill with Obsidian ink (or Obsidian with
 * white ink in Light mode), with a subtle scale lift on focus.
 *
 * Uses `androidx.tv.material3.Text` and `Icon` + explicit focus-aware colors so labels never
 * inherit the wrong Material3 `LocalContentColor`.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LunePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val colors = LuneThemeTokens.colors
    var isFocused by remember { mutableStateOf(false) }

    val baseBg = if (colors.isDark) colors.accent else colors.inkStrong
    val baseFg = if (colors.isDark) colors.onAccent else colors.surface

    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.onFocusChanged { isFocused = it.isFocused },
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(LuneRadius.pill)),
        scale = ButtonDefaults.scale(focusedScale = 1.06f),
        border = ButtonDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(2.dp, colors.accent),
                inset = (-3).dp,
            ),
        ),
        colors = ButtonDefaults.colors(
            containerColor = baseBg.copy(alpha = 0.92f),
            contentColor = baseFg,
            focusedContainerColor = baseBg,
            focusedContentColor = baseFg,
            pressedContainerColor = baseBg.copy(alpha = 0.80f),
            pressedContentColor = baseFg,
            disabledContainerColor = colors.elevated,
            disabledContentColor = colors.inkMuted,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
    ) {
        val fg = if (!enabled) colors.inkMuted else baseFg
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            }
            Text(
                text = text,
                color = fg,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * Secondary TV action pill: solid elevated charcoal surface with high-contrast Lunar Silver ink
 * when unfocused, flipping cleanly to a bright Pure White platter with Obsidian ink when focused.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LuneGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    active: Boolean = false,
    tintOverride: Color? = null,
    enabled: Boolean = true,
) {
    val colors = LuneThemeTokens.colors
    var isFocused by remember { mutableStateOf(false) }

    val idleContainer = when {
        tintOverride != null -> tintOverride.copy(alpha = 0.22f)
        active -> if (colors.isDark) Color(0xFF2C2C34) else Color(0xFFDCDCE2)
        else -> if (colors.isDark) Color(0xE01C1C22) else Color(0xFFE6E6EC)
    }
    val idleContent = when {
        !enabled -> colors.inkMuted
        tintOverride != null -> tintOverride
        active -> colors.inkStrong
        else -> colors.ink
    }
    val focusedContainer = if (colors.isDark) colors.accent else colors.inkStrong
    val focusedContent = when {
        tintOverride == colors.danger -> if (colors.isDark) colors.dangerOnLight else Color(0xFFFFB4AB)
        else -> if (colors.isDark) colors.onAccent else colors.surface
    }

    val fgColor = if (isFocused) focusedContent else idleContent

    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.onFocusChanged { isFocused = it.isFocused },
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(LuneRadius.pill)),
        scale = ButtonDefaults.scale(focusedScale = 1.05f),
        border = ButtonDefaults.border(
            border = Border(
                BorderStroke(
                    width = 1.dp,
                    color = when {
                        tintOverride != null -> tintOverride.copy(alpha = 0.45f)
                        active -> colors.tone.copy(alpha = 0.32f)
                        else -> colors.tone.copy(alpha = 0.10f)
                    },
                )
            ),
            focusedBorder = Border(BorderStroke(1.5.dp, focusedContainer)),
        ),
        colors = ButtonDefaults.colors(
            containerColor = idleContainer,
            contentColor = idleContent,
            focusedContainerColor = focusedContainer,
            focusedContentColor = focusedContent,
            pressedContainerColor = focusedContainer.copy(alpha = 0.86f),
            pressedContentColor = focusedContent,
            disabledContainerColor = colors.surface,
            disabledContentColor = colors.inkMuted,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(17.dp))
            }
            Text(
                text = text,
                color = fgColor,
                fontSize = 13.sp,
                fontWeight = if (active || isFocused) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
    }
}

/**
 * Compact circular icon-only TV action button (matching `lune-apple`'s `LuneIconGlassButton`
 * for Watchlist, Favorite, Watched, and Media Info in detail action bars).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LuneIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    tintOverride: Color? = null,
    enabled: Boolean = true,
) {
    val colors = LuneThemeTokens.colors
    var isFocused by remember { mutableStateOf(false) }

    val idleContainer = when {
        tintOverride != null -> tintOverride.copy(alpha = 0.22f)
        active -> if (colors.isDark) Color(0xFF2C2C34) else Color(0xFFDCDCE2)
        else -> if (colors.isDark) Color(0xE01C1C22) else Color(0xFFE6E6EC)
    }
    val idleContent = when {
        !enabled -> colors.inkMuted
        tintOverride != null -> tintOverride
        active -> colors.inkStrong
        else -> colors.ink
    }
    val focusedContainer = if (colors.isDark) colors.accent else colors.inkStrong
    val focusedContent = when {
        tintOverride == colors.danger -> if (colors.isDark) colors.dangerOnLight else Color(0xFFFFB4AB)
        else -> if (colors.isDark) colors.onAccent else colors.surface
    }

    val fgColor = if (isFocused) focusedContent else idleContent

    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .size(42.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(LuneRadius.pill)),
        scale = ButtonDefaults.scale(focusedScale = 1.08f),
        border = ButtonDefaults.border(
            border = Border(
                BorderStroke(
                    width = 1.dp,
                    color = when {
                        tintOverride != null -> tintOverride.copy(alpha = 0.45f)
                        active -> colors.tone.copy(alpha = 0.32f)
                        else -> colors.tone.copy(alpha = 0.10f)
                    },
                )
            ),
            focusedBorder = Border(BorderStroke(1.5.dp, focusedContainer)),
        ),
        colors = ButtonDefaults.colors(
            containerColor = idleContainer,
            contentColor = idleContent,
            focusedContainerColor = focusedContainer,
            focusedContentColor = focusedContent,
            pressedContainerColor = focusedContainer.copy(alpha = 0.86f),
            pressedContentColor = focusedContent,
        ),
        contentPadding = PaddingValues(0.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = fgColor,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/**
 * Compact neutral or telemetry pill badge (e.g. `4K`, `HDR`, `DUAL`, `Watched`).
 */
@Composable
fun LunePillBadge(
    text: String,
    modifier: Modifier = Modifier,
    telemetry: Boolean = false,
    onArtwork: Boolean = false,
) {
    val colors = LuneThemeTokens.colors
    val bg = when {
        telemetry -> colors.telemetry.copy(alpha = 0.20f)
        onArtwork -> Color(0xFF09090B).copy(alpha = 0.78f)
        else -> colors.tone.copy(alpha = 0.12f)
    }
    val fg = when {
        telemetry -> colors.telemetry
        onArtwork -> colors.accent
        else -> colors.inkSecondary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = fg,
            style = LuneFont.pill,
            maxLines = 1,
        )
    }
}

/** The left-to-right fade behind a hero's title lockup (lune-apple `LuneHeroScrim.LeftScrim`). */
enum class LuneLeftScrim {
    /** No left fade. */
    NONE,

    /** Heavy fade for the Home hero, whose title, overview and buttons sit over the artwork. */
    STANDARD,

    /**
     * Lighter fade for item, series and collection pages, matching lune-web's
     * `.lune-scrim-left-soft`: no solid band at the edge and clear by 60%, since their text overlaps
     * only the lower part of the backdrop, which the bottom fade already covers.
     */
    SOFT,
}

/**
 * Cinema-first scrim over full-bleed hero backdrops (port of lune-apple's `LuneHeroScrim`): a light
 * base dim, a bottom fade into the canvas, the left fade behind the title lockup, and a soft top
 * vignette.
 */
@Composable
fun LuneHeroScrim(
    modifier: Modifier = Modifier,
    leftScrim: LuneLeftScrim = LuneLeftScrim.STANDARD,
    includeTopVignette: Boolean = true,
) {
    val canvas = LuneThemeTokens.colors.canvas
    Box(modifier = modifier.fillMaxSize()) {
        // Subtle base dim over bright frames
        Box(modifier = Modifier.fillMaxSize().background(canvas.copy(alpha = 0.18f)))

        // Bottom-up fade that merges seamlessly into the canvas
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color.Transparent,
                        0.30f to canvas.copy(alpha = 0.14f),
                        0.54f to canvas.copy(alpha = 0.46f),
                        0.74f to canvas.copy(alpha = 0.78f),
                        0.90f to canvas.copy(alpha = 0.96f),
                        0.96f to canvas,
                        1.00f to canvas,
                    )
                ),
        )

        // Left-to-right fade for title & metadata legibility
        val leftStops: Array<Pair<Float, Color>>? = when (leftScrim) {
            LuneLeftScrim.NONE -> null
            LuneLeftScrim.STANDARD -> arrayOf(
                0.00f to canvas.copy(alpha = 0.92f),
                0.22f to canvas.copy(alpha = 0.76f),
                0.42f to canvas.copy(alpha = 0.44f),
                0.62f to canvas.copy(alpha = 0.14f),
                0.82f to Color.Transparent,
            )
            LuneLeftScrim.SOFT -> SOFT_LEFT_STOPS.map { (opacity, location) -> location to canvas.copy(alpha = opacity) }
                .toTypedArray()
        }
        if (leftStops != null) {
            Box(modifier = Modifier.fillMaxSize().background(Brush.horizontalGradient(*leftStops)))
        }

        // Soft top vignette
        if (includeTopVignette) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.00f to canvas.copy(alpha = 0.56f),
                            0.12f to canvas.copy(alpha = 0.24f),
                            0.26f to Color.Transparent,
                        )
                    ),
            )
        }
    }
}

/** (opacity, location) pairs for [LuneLeftScrim.SOFT]: lune-web's eased `.lune-scrim-left-soft` stops. */
private val SOFT_LEFT_STOPS: List<Pair<Float, Float>> = listOf(
    0.850f to 0.000f, 0.839f to 0.048f, 0.808f to 0.093f, 0.762f to 0.135f,
    0.701f to 0.174f, 0.630f to 0.212f, 0.551f to 0.247f, 0.468f to 0.283f,
    0.382f to 0.317f, 0.299f to 0.353f, 0.220f to 0.388f, 0.149f to 0.426f,
    0.088f to 0.465f, 0.042f to 0.507f, 0.011f to 0.552f, 0.000f to 0.600f,
)

@Composable
fun LuneInlineRow(
    modifier: Modifier = Modifier,
    spacing: Int = 8,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.dp),
        content = content,
    )
}
