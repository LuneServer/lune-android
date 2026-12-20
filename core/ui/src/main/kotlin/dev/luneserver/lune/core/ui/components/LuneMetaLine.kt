package dev.luneserver.lune.core.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

/**
 * Dot-separated metadata line (`2026 · 1 season · 7 episodes`, `Continue watching · S01E07 · 23m`),
 * matching `lune-apple` `LuneMetaLine.swift` and `lune` web `MetaLine.tsx`.
 *
 * When [reason] is non-blank, it leads the line in semibold primary ink (replacing the old
 * uppercase eyebrows removed in `lune-brand` v3). Empty parts are dropped so there are never
 * leading, trailing, or doubled separators.
 */
@Composable
fun LuneMetaLine(
    parts: List<String?>,
    modifier: Modifier = Modifier,
    reason: String? = null,
    onArtwork: Boolean = false,
    maxLines: Int = 1,
) {
    val cleanReason = reason?.trim()?.takeIf { it.isNotEmpty() }
    val cleanParts = parts.mapNotNull { it?.trim()?.takeIf { s -> s.isNotEmpty() } }
    if (cleanReason == null && cleanParts.isEmpty()) return

    val colors = LuneThemeTokens.colors
    val primaryInk = if (onArtwork) colors.onMedia else colors.ink
    val secondaryInk = if (onArtwork) colors.onMedia.copy(alpha = 0.76f) else colors.inkSecondary

    val text = buildAnnotatedString {
        if (cleanReason != null) {
            withStyle(SpanStyle(color = primaryInk, fontWeight = FontWeight.SemiBold)) {
                append(cleanReason)
            }
            if (cleanParts.isNotEmpty()) {
                withStyle(SpanStyle(color = secondaryInk)) {
                    append(" · ")
                }
            }
        }
        if (cleanParts.isNotEmpty()) {
            withStyle(SpanStyle(color = secondaryInk)) {
                append(cleanParts.joinToString(" · "))
            }
        }
    }

    Text(
        text = text,
        style = LuneFont.meta,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}
