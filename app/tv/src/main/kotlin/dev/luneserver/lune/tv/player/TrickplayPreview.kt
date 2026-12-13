package dev.luneserver.lune.tv.player

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import dev.luneserver.lune.core.network.models.TrickplayInfo
import dev.luneserver.lune.core.ui.components.LuneArtworkContext
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Loads and slices Lune's trickplay sprite sheets for the scrub preview (port of Apple's
 * `TrickplayPreviewStore`).
 *
 * Sheets come through the authenticated Coil loader (Bearer auth + disk cache) at full size: a sheet
 * is a grid of small thumbnails, so it must not be downsampled. Only the few sheets around the scrub
 * position stay decoded, and tiles are drawn straight from the sheet (no copy).
 */
class TrickplayPreviewStore {
    var info: TrickplayInfo? = null
        private set

    /** Bumped whenever a sheet finishes decoding, so previews waiting on it redraw. */
    var revision by mutableIntStateOf(0)
        private set

    private var artwork: LuneArtworkContext? = null
    private var appContext: Context? = null
    private val decodedSheets = HashMap<Int, ImageBitmap>()
    private val recentSheets = ArrayList<Int>()
    private val loadingSheets = HashSet<Int>()
    private val failedSheets = HashSet<Int>()
    private var generation = 0

    fun configure(newInfo: TrickplayInfo?, context: Context, artwork: LuneArtworkContext?) {
        this.appContext = context.applicationContext
        this.artwork = artwork
        if (newInfo == info) return
        info = newInfo
        generation++
        decodedSheets.clear()
        recentSheets.clear()
        loadingSheets.clear()
        failedSheets.clear()
        revision++
    }

    val hasTrickplay: Boolean get() = (info?.thumbCount ?: 0) > 0 && info?.sheetUrls?.isNotEmpty() == true

    /** Width / height of one thumbnail, for laying out the preview before its sheet lands. */
    val aspectRatio: Float
        get() {
            val i = info ?: return 16f / 9f
            return if (i.thumbWidth > 0 && i.thumbHeight > 0) i.thumbWidth.toFloat() / i.thumbHeight else 16f / 9f
        }

    /** Sheet + source rect for [ms] if its sheet is decoded. Cheap: safe to call from composition. */
    fun tile(atMs: Long): Pair<ImageBitmap, TrickplayInfo.TileLocation>? {
        @Suppress("UNUSED_VARIABLE") val observe = revision
        val i = info ?: return null
        val loc = i.tileLocation(i.tileIndex(atMs.coerceAtLeast(0L))) ?: return null
        val sheet = decodedSheets[loc.sheetIndex] ?: return null
        return sheet to loc
    }

    /** Starts decoding the sheet for [ms] and its neighbours. Call when the scrub target moves. */
    fun prepare(aroundMs: Long, scope: CoroutineScope) {
        val i = info ?: return
        val loc = i.tileLocation(i.tileIndex(aroundMs.coerceAtLeast(0L))) ?: return
        touch(loc.sheetIndex)
        for (sheet in listOf(loc.sheetIndex, loc.sheetIndex + 1, loc.sheetIndex - 1)) {
            if (sheet >= 0 && sheet < i.sheetUrls.size) load(sheet, i.sheetUrls[sheet], scope)
        }
    }

    private fun touch(sheet: Int) {
        recentSheets.remove(sheet)
        recentSheets.add(0, sheet)
    }

    private fun load(sheet: Int, path: String, scope: CoroutineScope) {
        if (decodedSheets.containsKey(sheet) || sheet in loadingSheets || sheet in failedSheets) return
        val art = artwork ?: return
        val ctx = appContext ?: return
        val url = art.resolveUrl(path) ?: return
        loadingSheets.add(sheet)
        val requestGeneration = generation
        scope.launch {
            val request = ImageRequest.Builder(ctx)
                .data(url)
                .size(Size.ORIGINAL)
                .allowHardware(false)
                .build()
            val bitmap = (art.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
            if (requestGeneration != generation) return@launch
            loadingSheets.remove(sheet)
            if (bitmap == null) {
                failedSheets.add(sheet)
                return@launch
            }
            decodedSheets[sheet] = bitmap.asImageBitmap()
            if (sheet !in recentSheets) recentSheets.add(sheet)
            while (recentSheets.size > MAX_DECODED_SHEETS) {
                decodedSheets.remove(recentSheets.removeAt(recentSheets.lastIndex))
            }
            revision++
        }
    }

    private companion object {
        /** A 10×10 sheet of 320×180 tiles decodes to ~23 MB; three cover the position and both neighbours. */
        const val MAX_DECODED_SHEETS = 3
    }
}

/**
 * Trickplay thumbnail + target timecode floating above the scrubber playhead while scrubbing.
 * Without trickplay sheets it shows just the timecode bubble.
 */
@Composable
fun TrickplayScrubPreview(
    store: TrickplayPreviewStore,
    targetMs: Long,
    currentMs: Long,
    modifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (store.hasTrickplay) {
            val tile = store.tile(targetMs)
            Box(
                modifier = Modifier
                    .width(TRICKPLAY_THUMB_WIDTH)
                    .height(TRICKPLAY_THUMB_WIDTH / store.aspectRatio.coerceAtLeast(0.1f))
                    .shadow(10.dp, RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black),
            ) {
                if (tile != null) {
                    val (sheet, loc) = tile
                    Canvas(modifier = Modifier.matchParentSize()) {
                        drawImage(
                            image = sheet,
                            srcOffset = IntOffset(loc.x, loc.y),
                            srcSize = IntSize(loc.width, loc.height),
                            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(colors.surface.copy(alpha = 0.88f))
                .padding(horizontal = 10.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(LuneFormat.formatTimecode(targetMs.coerceAtLeast(0L)), color = colors.ink, style = LuneFont.cardTitle)
            val delta = targetMs - currentMs
            if (abs(delta) >= 1_000L) {
                Text(
                    "${if (delta < 0) "−" else "+"}${LuneFormat.formatTimecode(abs(delta))}",
                    color = colors.inkSecondary,
                    style = LuneFont.cardSubtitle,
                )
            }
        }
    }
}

val TRICKPLAY_THUMB_WIDTH: Dp = 192.dp
