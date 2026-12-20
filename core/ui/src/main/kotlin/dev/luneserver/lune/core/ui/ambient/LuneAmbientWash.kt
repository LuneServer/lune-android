package dev.luneserver.lune.core.ui.ambient

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Scale
import coil3.toBitmap
import dev.luneserver.lune.core.network.artwork.ArtworkSizing
import dev.luneserver.lune.core.ui.components.LocalLuneArtworkContext
import dev.luneserver.lune.core.ui.components.LuneArtworkContext
import dev.luneserver.lune.core.ui.tokens.LocalReduceMotion
import dev.luneserver.lune.core.ui.tokens.LuneMotion
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private data class AmbientCacheKey(val resolvedUrl: String, val isDark: Boolean)

private data class AmbientLayer(
    val id: Long,
    val bitmap: ImageBitmap?,
)

private class AmbientBitmapCache(private val maxEntries: Int = 24) {
    private val mutex = Mutex()
    private val map = LinkedHashMap<AmbientCacheKey, ImageBitmap>(maxEntries, 0.75f, true)

    suspend fun get(key: AmbientCacheKey): ImageBitmap? = mutex.withLock { map[key] }

    suspend fun put(key: AmbientCacheKey, bitmap: ImageBitmap) = mutex.withLock {
        map[key] = bitmap
        while (map.size > maxEntries) {
            val eldest = map.entries.firstOrNull()?.key ?: break
            map.remove(eldest)
        }
    }
}

/**
 * "The Screen-Lit Room" (`lune-apple` `LuneAmbientWash.swift`):
 * Mount one behind `SignedInShell` so every screen and the floating sidebar inherit the colour of
 * the active artwork. Decodes tiny (64px), bakes saturation + blur + dark luma cap + canvas veil
 * once off the main thread into a 256×144 bitmap, and cross-fades up to 3 layers over 450ms
 * (swapping immediately under Reduce Motion).
 */
@Composable
fun LuneAmbientWash(
    focus: LuneAmbientFocus,
    modifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    val reduceMotion = LocalReduceMotion.current
    val context = LocalContext.current
    val artworkContext = LocalLuneArtworkContext.current
    val cache = remember { AmbientBitmapCache() }
    val layers = remember { mutableStateListOf<AmbientLayer>() }
    val nextId = remember { longArrayOf(1L) }

    fun pushLayer(bitmap: ImageBitmap?) {
        focus.currentBitmap = bitmap
        val id = nextId[0]++
        if (reduceMotion) {
            layers.clear()
            layers.add(AmbientLayer(id, bitmap))
        } else {
            layers.add(AmbientLayer(id, bitmap))
            while (layers.size > LuneAmbient.MAX_LAYERS) {
                layers.removeAt(0)
            }
        }
    }

    // Main committed artwork effect
    LaunchedEffect(focus.committedPath, colors.isDark, artworkContext) {
        val rawPath = focus.committedPath
        if (rawPath.isNullOrBlank()) {
            // Brief loading gaps hold the previous wash instead of dipping to plain canvas.
            delay(LuneAmbient.EMPTY_HOLD_MS)
            pushLayer(null)
            return@LaunchedEffect
        }
        val rendered = renderAmbientBitmap(
            context = context,
            artworkContext = artworkContext,
            cache = cache,
            pathOrUrl = rawPath,
            isDark = colors.isDark,
            canvasArgb = colors.canvas.toArgb(),
        )
        pushLayer(rendered)
    }

    // Prepare-ahead effect: pre-bakes upcoming artwork into cache before it commits.
    LaunchedEffect(focus.upcomingPath, colors.isDark, artworkContext) {
        val rawPath = focus.upcomingPath ?: return@LaunchedEffect
        delay(LuneAmbient.PREPARE_REST_MS)
        renderAmbientBitmap(
            context = context,
            artworkContext = artworkContext,
            cache = cache,
            pathOrUrl = rawPath,
            isDark = colors.isDark,
            canvasArgb = colors.canvas.toArgb(),
        )
    }

    Box(modifier = modifier.fillMaxSize().background(colors.canvas)) {
        layers.forEachIndexed { idx, layer ->
            key(layer.id) {
                val isTop = idx == layers.lastIndex
                val alphaAnim = remember(layer.id) {
                    Animatable(if (reduceMotion || idx == 0) 1f else 0f)
                }
                LaunchedEffect(layer.id, reduceMotion) {
                    if (alphaAnim.value < 1f) {
                        alphaAnim.animateTo(1f, LuneMotion.artworkSwap(reduceMotion))
                    }
                    // Drop settled layers underneath once this layer is opaque
                    if (isTop && layers.size > 1) {
                        val currentIdx = layers.indexOfFirst { it.id == layer.id }
                        if (currentIdx > 0) {
                            layers.removeRange(0, currentIdx)
                        }
                    }
                }
                val bmp = layer.bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(alphaAnim.value),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(alphaAnim.value)
                            .background(colors.canvas),
                    )
                }
            }
        }
    }
}

/**
 * Draws the top slice of the live ambient wash aligned with the top of the screen, so sticky bands
 * (such as `LibraryPreviewBand`) cover scrolling posters cleanly without breaking the room colour.
 */
@Composable
fun LuneAmbientWashSlice(
    modifier: Modifier = Modifier,
    fallbackColor: Color = LuneThemeTokens.colors.canvas,
) {
    val bmp = LocalLuneAmbientFocus.current?.currentBitmap
    if (bmp == null) {
        Box(modifier = modifier.background(fallbackColor))
    } else {
        ComposeCanvas(modifier = modifier) {
            // Map the top fraction of the baked 16:9 bitmap matching this slice's height ratio on a 540dp canvas
            val screenHeightPx = (540f * density).coerceAtLeast(size.height)
            val fracY = (size.height / screenHeightPx).coerceIn(0.01f, 1f)
            val srcHeight = (bmp.height * fracY).roundToInt().coerceIn(1, bmp.height)
            drawImage(
                image = bmp,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(bmp.width, srcHeight),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
            )
        }
    }
}

private suspend fun renderAmbientBitmap(
    context: Context,
    artworkContext: LuneArtworkContext?,
    cache: AmbientBitmapCache,
    pathOrUrl: String,
    isDark: Boolean,
    canvasArgb: Int,
): ImageBitmap? {
    val resolvedUrl = artworkContext?.resolveArtworkUrl?.invoke(pathOrUrl, ArtworkSizing.AMBIENT_BUCKET)
        ?: ArtworkSizing.withWidth(pathOrUrl, ArtworkSizing.AMBIENT_BUCKET)
    if (resolvedUrl.isBlank()) return null
    val key = AmbientCacheKey(resolvedUrl, isDark)
    cache.get(key)?.let { return it }

    val loader = artworkContext?.imageLoader ?: return null
    val request = ImageRequest.Builder(context)
        .data(resolvedUrl)
        .diskCacheKey(resolvedUrl)
        .size(LuneAmbient.DECODE_LONG_EDGE, LuneAmbient.DECODE_LONG_EDGE)
        .scale(Scale.FIT)
        .allowHardware(false)
        .build()

    val result = runCatching { loader.execute(request) }.getOrNull() as? SuccessResult ?: return null
    val sourceBitmap = runCatching { result.image.toBitmap() }.getOrNull() ?: return null

    val baked = withContext(Dispatchers.Default) {
        bakeOverscaledAmbientBitmap(sourceBitmap, isDark, canvasArgb)
    } ?: return null

    val imageBitmap = baked.asImageBitmap()
    cache.put(key, imageBitmap)
    return imageBitmap
}

private fun bakeOverscaledAmbientBitmap(
    source: Bitmap,
    isDark: Boolean,
    canvasArgb: Int,
): Bitmap? {
    val sw = source.width
    val sh = source.height
    if (sw <= 0 || sh <= 0) return null

    val outW = LuneAmbient.RENDER_WIDTH
    val outH = LuneAmbient.RENDER_HEIGHT
    val target = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(target)

    // Center-crop with 124% overscale so blurred edges never bleed inward
    val scale = maxOf(outW.toFloat() / sw, outH.toFloat() / sh) * LuneAmbient.OVERSCALE
    val drawW = (sw * scale).roundToInt()
    val drawH = (sh * scale).roundToInt()
    val left = (outW - drawW) / 2
    val top = (outH - drawH) / 2
    canvas.drawBitmap(source, null, Rect(left, top, left + drawW, top + drawH), null)

    val pixels = IntArray(outW * outH)
    target.getPixels(pixels, 0, outW, 0, 0, outW, outH)
    LuneAmbient.applyAmbientBake(pixels, outW, outH, isDark = isDark, canvasArgb = canvasArgb)
    target.setPixels(pixels, 0, outW, 0, 0, outW, outH)
    return target
}
