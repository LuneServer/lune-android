package dev.luneserver.lune.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

/**
 * Quiet tinted static-fact chip (`TV-14`, `4K`, `HDR`, `5.1`, edition, `3/6 watched`),
 * matching `lune-apple`'s `LuneChip.swift` ("The Glass Over Pictures Rule": never glass,
 * flat `tone` at 10% with `LuneRadius.chip`).
 */
@Composable
fun LuneChip(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    foregroundColor: Color? = null,
    onArtwork: Boolean = false,
) {
    val colors = LuneThemeTokens.colors
    val fg = foregroundColor ?: if (onArtwork) colors.onMedia else colors.ink
    val bg = if (onArtwork) Color.White.copy(alpha = 0.14f) else colors.tone.copy(alpha = 0.10f)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(LuneRadius.chip))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(11.dp),
            )
        }
        Text(
            text = text,
            color = fg,
            style = LuneFont.pill,
            maxLines = 1,
        )
    }
}
