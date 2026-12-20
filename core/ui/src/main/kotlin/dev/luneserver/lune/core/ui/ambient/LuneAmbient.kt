package dev.luneserver.lune.core.ui.ambient

import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Ambient wash constants & pure-Kotlin CPU baker for "The Screen-Lit Room"
 * (`lune-brand` v3, matching `lune-apple` `LuneAmbient.swift`).
 *
 * Baking off-thread into a 256×144 ARGB bitmap avoids per-frame GPU blur and works identically
 * across `minSdk 26` through API 35 (no RenderEffect API-31 gating).
 */
object LuneAmbient {
    const val SATURATION = 1.6f
    const val OVERSCALE = 1.24f

    const val DARK_OPACITY = 0.85f
    const val LIGHT_OPACITY = 0.60f

    val DARK_VEIL = floatArrayOf(0.38f, 0.62f, 0.80f)
    val LIGHT_VEIL = floatArrayOf(0.55f, 0.78f, 0.90f)
    const val VEIL_MID_LOCATION = 0.55f

    /** Dark mode: max 95th-percentile gamma-encoded luma so white type keeps ≥7:1 contrast. */
    const val DARK_LUMA_CAP = 0.22f

    const val DECODE_LONG_EDGE = 64
    const val RENDER_WIDTH = 256
    const val RENDER_HEIGHT = 144
    const val BLUR_RADIUS = 16

    const val FOCUS_REST_MS = 200L
    const val PREPARE_REST_MS = 100L
    const val EMPTY_HOLD_MS = 900L
    const val MAX_LAYERS = 3

    val FOOT_FADE = 70.dp

    fun opacity(isDark: Boolean): Float = if (isDark) DARK_OPACITY else LIGHT_OPACITY
    fun veil(isDark: Boolean): FloatArray = if (isDark) DARK_VEIL else LIGHT_VEIL

    /**
     * Computes the 95th-percentile Rec. 709 gamma-encoded luma in `[0f, 1f]` across [pixels].
     */
    fun compute95thPercentileLuma(pixels: IntArray): Float {
        if (pixels.isEmpty()) return 0f
        val histogram = IntArray(256)
        for (px in pixels) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val y = (0.2126f * r + 0.7152f * g + 0.0722f * b).roundToInt().coerceIn(0, 255)
            histogram[y]++
        }
        val target = ((pixels.size * 0.95).toInt()).coerceIn(0, pixels.size - 1)
        var acc = 0
        for (i in 0..255) {
            acc += histogram[i]
            if (acc > target) return i / 255f
        }
        return 1f
    }

    /** Dimming multiplier so Dark mode's bright tail never exceeds [cap]. */
    fun lumaDimScale(p95Luma: Float, cap: Float = DARK_LUMA_CAP): Float =
        if (p95Luma > cap && p95Luma > 0f) (cap / p95Luma).coerceIn(0f, 1f) else 1f

    /**
     * In-place ambient bake on a [width]×[height] ARGB pixel buffer:
     * 1. Boost saturation by [SATURATION]
     * 2. 3-pass separable box blur approximating Gaussian blur of [blurRadius]
     * 3. Dark mode 95th-percentile luma cap ([DARK_LUMA_CAP])
     * 4. Blend onto [canvasArgb] at [opacity] and apply the 3-stop vertical canvas veil
     */
    fun applyAmbientBake(
        pixels: IntArray,
        width: Int,
        height: Int,
        isDark: Boolean,
        canvasArgb: Int,
        blurRadius: Int = BLUR_RADIUS,
    ) {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return

        // 1. Saturation boost (Rec. 709 luma weights)
        val sat = SATURATION
        val invSat = 1f - sat
        val rw = 0.2126f * invSat
        val gw = 0.7152f * invSat
        val bw = 0.0722f * invSat
        for (i in 0 until width * height) {
            val px = pixels[i]
            val r = ((px ushr 16) and 0xFF).toFloat()
            val g = ((px ushr 8) and 0xFF).toFloat()
            val b = (px and 0xFF).toFloat()
            val nr = ((rw + sat) * r + gw * g + bw * b).roundToInt().coerceIn(0, 255)
            val ng = (rw * r + (gw + sat) * g + bw * b).roundToInt().coerceIn(0, 255)
            val nb = (rw * r + gw * g + (bw + sat) * b).roundToInt().coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
        }

        // 2. Three-pass separable box blur (O(W*H), fast Gaussian approximation)
        val clampedRadius = blurRadius.coerceIn(0, minOf(width, height) / 2)
        if (clampedRadius > 0) {
            val scratch = IntArray(width * height)
            repeat(3) {
                boxBlurHorizontal(pixels, scratch, width, height, clampedRadius)
                boxBlurVertical(scratch, pixels, width, height, clampedRadius)
            }
        }

        // 3. Dark-only 95th-percentile luma cap
        val dim = if (isDark) lumaDimScale(compute95thPercentileLuma(pixels)) else 1f

        // 4. Composite over canvas with opacity + 3-stop vertical veil
        val cr = ((canvasArgb ushr 16) and 0xFF).toFloat()
        val cg = ((canvasArgb ushr 8) and 0xFF).toFloat()
        val cb = (canvasArgb and 0xFF).toFloat()
        val imgOpacity = opacity(isDark)
        val veilStops = veil(isDark)

        for (y in 0 until height) {
            val t = if (height > 1) y.toFloat() / (height - 1).toFloat() else 0f
            val veilAlpha = if (t <= VEIL_MID_LOCATION) {
                val f = t / VEIL_MID_LOCATION
                veilStops[0] + (veilStops[1] - veilStops[0]) * f
            } else {
                val f = (t - VEIL_MID_LOCATION) / (1f - VEIL_MID_LOCATION)
                veilStops[1] + (veilStops[2] - veilStops[1]) * f
            }
            // Effective image contribution after over-canvas opacity and top-to-bottom canvas veil
            val keepImg = imgOpacity * (1f - veilAlpha)
            val keepCanvas = 1f - keepImg
            val rowOffset = y * width
            for (x in 0 until width) {
                val px = pixels[rowOffset + x]
                val r = ((px ushr 16) and 0xFF) * dim
                val g = ((px ushr 8) and 0xFF) * dim
                val b = (px and 0xFF) * dim
                val outR = (r * keepImg + cr * keepCanvas).roundToInt().coerceIn(0, 255)
                val outG = (g * keepImg + cg * keepCanvas).roundToInt().coerceIn(0, 255)
                val outB = (b * keepImg + cb * keepCanvas).roundToInt().coerceIn(0, 255)
                pixels[rowOffset + x] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val span = 2 * r + 1
        for (y in 0 until h) {
            val row = y * w
            var sr = 0
            var sg = 0
            var sb = 0
            for (i in -r..r) {
                val px = src[row + i.coerceIn(0, w - 1)]
                sr += (px ushr 16) and 0xFF
                sg += (px ushr 8) and 0xFF
                sb += px and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] = (0xFF shl 24) or ((sr / span) shl 16) or ((sg / span) shl 8) or (sb / span)
                val outPx = src[row + (x - r).coerceIn(0, w - 1)]
                val inPx = src[row + (x + r + 1).coerceIn(0, w - 1)]
                sr += ((inPx ushr 16) and 0xFF) - ((outPx ushr 16) and 0xFF)
                sg += ((inPx ushr 8) and 0xFF) - ((outPx ushr 8) and 0xFF)
                sb += (inPx and 0xFF) - (outPx and 0xFF)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val span = 2 * r + 1
        for (x in 0 until w) {
            var sr = 0
            var sg = 0
            var sb = 0
            for (i in -r..r) {
                val px = src[i.coerceIn(0, h - 1) * w + x]
                sr += (px ushr 16) and 0xFF
                sg += (px ushr 8) and 0xFF
                sb += px and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = (0xFF shl 24) or ((sr / span) shl 16) or ((sg / span) shl 8) or (sb / span)
                val outPx = src[(y - r).coerceIn(0, h - 1) * w + x]
                val inPx = src[(y + r + 1).coerceIn(0, h - 1) * w + x]
                sr += ((inPx ushr 16) and 0xFF) - ((outPx ushr 16) and 0xFF)
                sg += ((inPx ushr 8) and 0xFF) - ((outPx ushr 8) and 0xFF)
                sb += (inPx and 0xFF) - (outPx and 0xFF)
            }
        }
    }
}
