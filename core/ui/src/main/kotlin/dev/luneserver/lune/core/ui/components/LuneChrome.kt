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

/**
 * Eased multi-stop scrim fading backdrop artwork smoothly into the canvas on the left and bottom.
 */
@Composable
fun LuneHeroScrim(modifier: Modifier = Modifier) {
    val canvas = LuneThemeTokens.colors.canvas
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.00f to canvas.copy(alpha = 0.96f),
                        0.28f to canvas.copy(alpha = 0.80f),
                        0.52f to canvas.copy(alpha = 0.42f),
                        0.76f to canvas.copy(alpha = 0.12f),
                        1.00f to Color.Transparent,
                    )
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to canvas.copy(alpha = 0.18f),
                        0.45f to Color.Transparent,
                        0.72f to canvas.copy(alpha = 0.55f),
                        0.90f to canvas.copy(alpha = 0.90f),
                        1.00f to canvas,
                    )
                ),
        )
    }
}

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
