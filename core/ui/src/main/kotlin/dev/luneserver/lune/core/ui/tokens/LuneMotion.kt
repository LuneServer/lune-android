package dev.luneserver.lune.core.ui.tokens

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Whether system animations are disabled (`Settings.Global.ANIMATOR_DURATION_SCALE == 0f`).
 * Android counterpart of Apple's `accessibilityReduceMotion` ("The Still Room Rule").
 */
val LocalReduceMotion = staticCompositionLocalOf { false }

/**
 * Motion tokens from `lune-brand` v3 (`tokens.json` › `motion`, matching `lune-apple` `LuneMotion.swift`).
 */
object LuneMotion {
    val stageEasing: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val settleEasing: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val artworkSwapEasing: Easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

    const val STAGE_MS = 620
    const val SETTLE_MS = 520
    const val ARTWORK_SWAP_MS = 450
    const val AMBIENT_MS = ARTWORK_SWAP_MS
    const val PREVIEW_CROSSFADE_MS = 650
    const val PREVIEW_HOLD_MS = 160L
    const val PREVIEW_SETTLE_MS = 380
    const val REDUCED_DISSOLVE_MS = 200
    const val UI_MS = 180
    const val UNDO_WINDOW_MS = 5_000L

    fun <T> stage(reduceMotion: Boolean): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else tween(STAGE_MS, easing = stageEasing)

    fun <T> settle(reduceMotion: Boolean): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else tween(SETTLE_MS, easing = settleEasing)

    fun <T> artworkSwap(reduceMotion: Boolean): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else tween(ARTWORK_SWAP_MS, easing = artworkSwapEasing)

    fun <T> previewCrossfade(reduceMotion: Boolean): FiniteAnimationSpec<T> =
        if (reduceMotion) tween(REDUCED_DISSOLVE_MS, easing = FastOutSlowInEasing)
        else tween(PREVIEW_CROSSFADE_MS, easing = artworkSwapEasing)

    fun <T> previewSettle(reduceMotion: Boolean): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else tween(PREVIEW_SETTLE_MS, easing = settleEasing)

    fun <T> ui(reduceMotion: Boolean): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else tween(UI_MS, easing = LinearOutSlowInEasing)
}
