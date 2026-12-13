package dev.luneserver.lune.core.ui.brand

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

/**
 * Pure Jetpack Compose vector rendering of the canonical Lune Horizon mark
 * (`lune-brand/svg/lune-mark.svg`): a rising semi-circle moon above three
 * progressively tapering reflection bars in the Lunar Silver metallic gradient.
 *
 * Enforces >= 25% clearspace around the mark height by default per `BRAND.md`.
 */
@Composable
fun LuneHorizonMark(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    includeClearspace: Boolean = true,
    monochromeColor: Color? = null,
) {
    val colors = LuneThemeTokens.colors
    val startColor = monochromeColor ?: colors.horizonStart
    val midColor = monochromeColor ?: colors.horizonMid
    val endColor = monochromeColor ?: colors.horizonEnd

    Canvas(
        modifier = modifier
            .padding(if (includeClearspace) size * 0.25f else 0.dp)
            .size(size)
            .semantics { contentDescription = "Lune" },
    ) {
        val scale = minOf(this.size.width, this.size.height) / 64f
        val originX = (this.size.width - 64f * scale) / 2f
        val originY = (this.size.height - 64f * scale) / 2f

        withTransform({
            translate(originX, originY)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            // 1. Rising semi-circle moon: center (32, 31.45848), radius 19
            val moonRect = Rect(
                left = 32f - 19f,
                top = 31.45848f - 19f,
                right = 32f + 19f,
                bottom = 31.45848f + 19f,
            )
            val moonPath = Path().apply {
                arcTo(
                    rect = moonRect,
                    startAngleDegrees = 180f - 6.16815f,
                    sweepAngleDegrees = 180f + 2f * 6.16815f,
                    forceMoveTo = false,
                )
                close()
            }
            val moonBrush = Brush.verticalGradient(
                0f to startColor,
                0.65f to midColor,
                1f to endColor,
                startY = 12.45f,
                endY = 33.5f,
            )
            drawPath(path = moonPath, brush = moonBrush)

            // 2. Three progressively tapering reflection bars
            data class Bar(val x: Float, val y: Float, val w: Float, val h: Float, val r: Float, val alpha: Float)
            val bars = listOf(
                Bar(10f, 37.5f, 44f, 3.2f, 1.6f, 0.90f),
                Bar(17f, 43.7f, 30f, 2.8f, 1.4f, 0.55f),
                Bar(24f, 49.5f, 16f, 2.4f, 1.2f, 0.28f),
            )
            for (bar in bars) {
                val barBrush = Brush.verticalGradient(
                    0f to startColor.copy(alpha = bar.alpha),
                    0.65f to midColor.copy(alpha = bar.alpha),
                    1f to endColor.copy(alpha = bar.alpha),
                    startY = bar.y,
                    endY = bar.y + bar.h,
                )
                drawRoundRect(
                    brush = barBrush,
                    topLeft = Offset(bar.x, bar.y),
                    size = Size(bar.w, bar.h),
                    cornerRadius = CornerRadius(bar.r, bar.r),
                )
            }
        }
    }
}

@Composable
fun LuneLockup(
    modifier: Modifier = Modifier,
    markSize: Dp = 28.dp,
    showTagline: Boolean = false,
) {
    val colors = LuneThemeTokens.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LuneHorizonMark(size = markSize, includeClearspace = false)
        Text(
            text = "Lune",
            color = colors.ink,
            fontSize = (markSize.value * 0.78f).sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.5).sp,
        )
        if (showTagline) {
            Text(
                text = "Your universe. Your media.",
                color = colors.inkMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}
