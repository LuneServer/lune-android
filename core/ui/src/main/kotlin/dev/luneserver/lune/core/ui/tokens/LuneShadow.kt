package dev.luneserver.lune.core.ui.tokens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Elevation / shadow tokens from `lune-brand` v3 (`LuneShadow.swift` / `--lune-shadow-*`):
 * softer in Light mode so shadows don't pool as dirt.
 */
@Composable
fun Modifier.luneStageShadow(shape: Shape): Modifier {
    val isDark = LuneThemeTokens.colors.isDark
    val alpha = if (isDark) 0.55f else 0.14f
    return shadow(
        elevation = if (isDark) 24.dp else 12.dp,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = alpha),
        spotColor = Color.Black.copy(alpha = alpha),
    )
}

/** Subtle shadow lift for focused TV controls beside their scale. */
@Composable
fun Modifier.luneFocusLift(isLifted: Boolean, shape: Shape): Modifier {
    if (!isLifted) return this
    val isDark = LuneThemeTokens.colors.isDark
    val alpha = if (isDark) 0.36f else 0.18f
    return shadow(
        elevation = 10.dp,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = alpha),
        spotColor = Color.Black.copy(alpha = alpha),
    )
}
