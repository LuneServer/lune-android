package dev.luneserver.lune.core.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.luneserver.lune.core.ui.tokens.LocalReduceMotion
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

/**
 * Status shown as a coloured dot beside words (`lune-brand` v3, "The Dot Plus Words Rule",
 * matching `lune-apple` `LuneStatusDot.swift`). Only [Tone.LIVE] is Lunar Blue and pulses
 * (static under Reduce Motion).
 */
enum class LuneStatusTone {
    HEALTHY,
    WARNING,
    DANGER,
    LIVE,
    IDLE,
}

@Composable
fun LuneStatusDot(
    label: String,
    tone: LuneStatusTone,
    modifier: Modifier = Modifier,
    dotSize: Dp = 7.dp,
    onArtwork: Boolean = false,
    textColor: Color? = null,
) {
    val colors = LuneThemeTokens.colors
    val reduceMotion = LocalReduceMotion.current
    val dotColor = when (tone) {
        LuneStatusTone.HEALTHY -> colors.healthy
        LuneStatusTone.WARNING -> if (onArtwork) colors.onMediaWarning else colors.warning
        LuneStatusTone.DANGER -> colors.danger
        LuneStatusTone.LIVE -> if (onArtwork) colors.onMediaLive else colors.telemetry
        LuneStatusTone.IDLE -> (if (onArtwork) colors.onMedia else colors.tone).copy(alpha = 0.30f)
    }

    val pulseAlpha = if (tone == LuneStatusTone.LIVE && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "luneLiveDot")
        val a by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "luneLiveDotAlpha",
        )
        a
    } else {
        1f
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(dotSize)
                .alpha(pulseAlpha)
                .clip(CircleShape)
                .background(dotColor),
        )
        if (label.isNotEmpty()) {
            Text(
                text = label,
                color = textColor ?: if (onArtwork) colors.onMedia else colors.ink,
                style = LuneFont.meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
