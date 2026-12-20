package dev.luneserver.lune.core.ui.tokens

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Length-banded title-page hero display typography (`lune-brand` v3 Detail archetype,
 * matching `lune-apple` `LuneDetailTitle.swift` and `lune` web `heroTitleClass`):
 * short titles sit large and cinematic; long titles step down so they wrap cleanly to ≤2 lines.
 *
 * Scaled at 0.5× of tvOS 1920×1080 pt (96 / 76 / 60 pt → 48 / 38 / 30 sp) with −0.035em tracking.
 */
object LuneDetailTitle {
    enum class LengthBand {
        /** Up to 16 characters ("Dune", "The Bear"). */
        SHORT,
        /** 17 to 30 characters. */
        MEDIUM,
        /** Over 30 characters. */
        LONG;

        companion object {
            fun of(title: String): LengthBand = when {
                title.length <= 16 -> SHORT
                title.length <= 30 -> MEDIUM
                else -> LONG
            }
        }
    }

    const val TRACKING_EM = -0.035f

    fun fontSizeSp(band: LengthBand): Float = when (band) {
        LengthBand.SHORT -> 46f
        LengthBand.MEDIUM -> 36f
        LengthBand.LONG -> 28f
    }

    fun style(title: String): TextStyle {
        val size = fontSizeSp(LengthBand.of(title))
        return TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = size.sp,
            lineHeight = (size * 1.12f).sp,
            letterSpacing = (size * TRACKING_EM).sp,
        )
    }
}
