package dev.luneserver.lune.core.network.artwork

import kotlin.math.ceil

/**
 * Maps a rendered display width to a server-supported artwork width bucket and appends `?w=` to
 * resizable Lune artwork URLs.
 *
 * Server buckets match `internal/library/artwork_thumb.go` (`NormalizeArtworkWidth`):
 * - Current `main`: `160, 360, 720, 1280` (widths above 1440 normalize to `0` and serve the stored
 *   file on disk, e.g. `w1280` for TMDB backdrops).
 * - HiDPI artwork server PR: adds `1920` and `2560`, lazily upgrading sharded TMDB backdrops to
 *   `original` before resizing down.
 * - Older servers without `?w=` support ignore unknown query parameters cleanly.
 *
 * Only item, series, and collection poster/backdrop routes accept `?w=`. Chapter stills
 * (`/artwork/chapters/`), person portraits (`/artwork/people/`), trickplay sheets, profile avatars,
 * and external URLs are returned unchanged.
 */
object ArtworkSizing {
    val BUCKETS: IntArray = intArrayOf(160, 360, 720, 1280, 1920, 2560)

    const val MIN_BUCKET: Int = 160
    const val MAX_BUCKET: Int = 2560

    /** Small bucket for heavily blurred ambient wash backgrounds (`LuneAmbientWash` decodes to 64px). */
    const val AMBIENT_BUCKET: Int = 160

    /** Logical card width in dp for Android TV launcher Watch Next cards (16:9). */
    const val WATCH_NEXT_WIDTH_DP: Float = 240f

    private val RESIZABLE_ARTWORK_PATH = Regex(
        "^/api/v1/(?:items/[^/]+/artwork|series/artwork/[^/]+|collections/[^/]+/artwork)/(?:poster|backdrop)$",
    )

    /**
     * Rounds [widthPx] up to the next server width bucket, capped at [maxBucket].
     * Always returns a concrete bucket (never `0` / raw original).
     */
    fun bucketForPixelWidth(widthPx: Float, maxBucket: Int = MAX_BUCKET): Int {
        val cap = largestBucketAtMost(maxBucket)
        if (!widthPx.isFinite() || widthPx <= 0f) return MIN_BUCKET
        val needed = ceil(widthPx.toDouble()).toInt()
        for (bucket in BUCKETS) {
            if (bucket > cap) break
            if (bucket >= needed) return bucket
        }
        return cap
    }

    /**
     * Converts a rendered width in `dp` and screen `density` scale into a server width bucket,
     * rounded up to the next bucket and capped at [maxBucket].
     */
    fun bucketForDisplayWidth(widthDp: Float, density: Float, maxBucket: Int = MAX_BUCKET): Int {
        if (!widthDp.isFinite() || !density.isFinite() || widthDp <= 0f || density <= 0f) {
            return MIN_BUCKET
        }
        return bucketForPixelWidth(widthDp * density, maxBucket)
    }

    /**
     * Returns true iff [pathOrUrl] targets one of the Lune server artwork endpoints that support
     * `?w=` resizing (`items/{id}/artwork/{kind}`, `series/artwork/{id}/{kind}`, or
     * `collections/{id}/artwork/{kind}` for `poster` or `backdrop`).
     */
    fun supportsWidthParam(pathOrUrl: String): Boolean {
        val trimmed = pathOrUrl.trim()
        if (trimmed.isEmpty()) return false
        val path = extractPath(trimmed) ?: return false
        return RESIZABLE_ARTWORK_PATH.matches(path)
    }

    /**
     * Appends (or replaces) the `w=<bucket>` query parameter on resizable Lune artwork URLs.
     * Non-resizable endpoints and external URLs are returned unchanged.
     */
    fun withWidth(pathOrUrl: String, widthPx: Int, maxBucket: Int = MAX_BUCKET): String {
        val trimmed = pathOrUrl.trim()
        if (trimmed.isEmpty() || !supportsWidthParam(trimmed)) return pathOrUrl

        val bucket = bucketForPixelWidth(widthPx.toFloat(), maxBucket)
        val hashIdx = trimmed.indexOf('#')
        val beforeHash = if (hashIdx >= 0) trimmed.substring(0, hashIdx) else trimmed
        val fragment = if (hashIdx >= 0) trimmed.substring(hashIdx) else ""

        val queryIdx = beforeHash.indexOf('?')
        if (queryIdx < 0) {
            return "$beforeHash?w=$bucket$fragment"
        }

        val base = beforeHash.substring(0, queryIdx)
        val rawQuery = beforeHash.substring(queryIdx + 1)
        val keptParams = rawQuery
            .split('&')
            .filter { part -> part.isNotEmpty() && part.substringBefore('=') != "w" }
        val newQuery = (keptParams + "w=$bucket").joinToString("&")
        return "$base?$newQuery$fragment"
    }

    /** Convenience helper combining [bucketForDisplayWidth] and [withWidth]. */
    fun forDisplayWidth(
        pathOrUrl: String,
        widthDp: Float,
        density: Float,
        maxBucket: Int = MAX_BUCKET,
    ): String = withWidth(pathOrUrl, bucketForDisplayWidth(widthDp, density, maxBucket), maxBucket)

    private fun largestBucketAtMost(maxBucket: Int): Int {
        var best = MIN_BUCKET
        for (bucket in BUCKETS) {
            if (bucket <= maxBucket) best = bucket else break
        }
        return best
    }

    private fun extractPath(urlOrPath: String): String? {
        val beforeHash = urlOrPath.substringBefore('#')
        val beforeQuery = beforeHash.substringBefore('?')
        val schemeIdx = beforeQuery.indexOf("://")
        return if (schemeIdx >= 0) {
            val scheme = beforeQuery.substring(0, schemeIdx).lowercase()
            if (scheme != "http" && scheme != "https") return null
            val pathStart = beforeQuery.indexOf('/', startIndex = schemeIdx + 3)
            if (pathStart < 0) null else beforeQuery.substring(pathStart)
        } else {
            if (beforeQuery.startsWith("/")) beforeQuery else "/$beforeQuery"
        }
    }
}
