package dev.luneserver.lune.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.core.ui.tokens.luneStageShadow

/**
 * Opaque card on the canvas for onboarding, sign-in, pairing and setup screens
 * (`lune-apple` `LuneSurfaceCard.swift`, "The Glass Over Pictures Rule"):
 * opaque `surface`, `LuneRadius.card`, 1dp `tone@8%` hairline border, and soft stage shadow.
 */
@Composable
fun LuneSurfaceCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = LuneRadius.card,
    paddingHorizontal: Dp = 32.dp,
    paddingVertical: Dp = 28.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .luneStageShadow(shape)
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.tone.copy(alpha = 0.08f), shape)
            .padding(horizontal = paddingHorizontal, vertical = paddingVertical),
        content = content,
    )
}
