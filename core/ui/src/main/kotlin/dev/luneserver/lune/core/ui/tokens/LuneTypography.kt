package dev.luneserver.lune.core.ui.tokens

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 10-foot living-room typography scale for Android TV (960×540 dp logical canvas, ≈0.5× tvOS pt),
 * following `lune-brand` v3 ("The Tight Display Rule"): display sizes are Bold with tight negative
 * tracking (−0.025em to −0.035em); one sans family throughout; no uppercase kickers or eyebrows.
 */
object LuneFont {
    /** Full-bleed Home hero & top-level screen titles (tvOS 64pt Bold −2.2 → 32sp Bold −1.1). */
    val heroTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-1.1).sp,
    )

    /** Player & overlay titles over video (tvOS 38pt Bold −1.1 → 20sp Bold −0.6). */
    val overlayTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.6).sp,
    )

    /** Sign-in, pairing & setup card headlines (tvOS 40pt Bold −1.2 → 22sp Bold −0.65). */
    val onboardingTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.65).sp,
    )

    /** Shelf headers such as "Continue watching" and "Recently added" (tvOS 32pt SemiBold −0.6). */
    val sectionTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.3).sp,
    )

    /** Poster and series card primary label (tvOS 23pt Medium −0.2). */
    val cardTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.5.sp,
        lineHeight = 17.5.sp,
        letterSpacing = (-0.1).sp,
    )

    /** Dot-joined metadata lines (`LuneMetaLine`) and context copy on artwork (tvOS 22pt Medium). */
    val meta = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    )

    /** Card metadata (`S01E04 · 48m`, `2024 · 12 episodes`; tvOS 19pt Regular). */
    val cardSubtitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 15.5.sp,
        fontFeatureSettings = "tnum",
    )

    /** Detail overview, synopses, and explanatory copy (tvOS 27pt Regular → 14sp). */
    val body = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )

    /** Technical & metadata chips (`4K`, `HDR`, `5.1`, ratings; tvOS 18pt SemiBold +0.4). */
    val pill = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.25.sp,
        fontFeatureSettings = "tnum",
    )

    /** RFC 8628 / Airlock pairing code (`ABCD-1234`; tvOS 76pt Bold +12). */
    val pairingCode = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 46.sp,
        letterSpacing = 6.sp,
        fontFeatureSettings = "tnum",
    )

    val tabular = TextStyle(fontFeatureSettings = "tnum")
}

object LuneSpacing {
    val screenHorizontal = 48.dp
    val screenVertical = 28.dp
    val shelfSpacing = 24.dp
    val cardSpacing = 18.dp
    val fieldHeaderToControl = 8.dp
    val fieldGap = 14.dp
    val sectionGap = 28.dp
    val bottomSafePadding = 20.dp
}

/**
 * Corner radius ladder from `lune-brand` v3 (`tokens.json` / `LuneRadius.swift`),
 * scaled for the 960×540 dp Android TV canvas.
 */
object LuneRadius {
    /** Rating & technical spec chips (`4K`, `HDR`, `TV-14`). */
    val chip = 4.dp
    /** Small controls & compact inline tags. */
    val sm = 8.dp
    /** 2:3 poster cards and medium containers. */
    val md = 12.dp
    /** 16:9 backdrop cards, episode stills, and sheets. */
    val lg = 16.dp
    /** Opaque onboarding / sign-in cards (`LuneSurfaceCard`). */
    val card = 20.dp
    /** Capsule pills and circular icon buttons. */
    val pill = 999.dp
}
