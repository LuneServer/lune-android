package dev.luneserver.lune.core.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.luneserver.lune.core.network.artwork.ArtworkSizing
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.ui.brand.LuneHorizonMark
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import kotlinx.coroutines.runBlocking

/** Provides URL resolution + authenticated Coil ImageLoader to all UI components. */
data class LuneArtworkContext(
    val resolveUrl: (String?) -> String?,
    val imageLoader: ImageLoader,
    val resolveArtworkUrl: (String?, Int) -> String? = { pathOrUrl, widthBucket ->
        resolveUrl(pathOrUrl)?.let { ArtworkSizing.withWidth(it, widthBucket) }
    },
)

val LocalLuneArtworkContext = staticCompositionLocalOf<LuneArtworkContext?> { null }

fun buildLuneImageLoader(context: Context, client: LuneClient): ImageLoader {
    val authOkHttp = client.httpClient.newBuilder()
        .addInterceptor { chain ->
            val req = chain.request()
            val url = req.url.toString()
            if (client.isSameOrigin(url) && req.header("Authorization") == null) {
                val token = runCatching { runBlocking { client.validAccessToken() } }.getOrNull()
                if (token != null) {
                    return@addInterceptor chain.proceed(
                        req.newBuilder().header("Authorization", "Bearer $token").build()
                    )
                }
            }
            chain.proceed(req)
        }
        .build()

    return ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { authOkHttp }))
        }
        .crossfade(true)
        .build()
}

/**
 * Loads server or external artwork with bucketed `?w=` sizing for supported Lune endpoints.
 * [targetWidth] is the slot's rendered dp width, rounded up with screen density via [ArtworkSizing].
 */
@Composable
fun LuneArtworkImage(
    pathOrUrl: String?,
    contentDescription: String?,
    targetWidth: Dp,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.TopCenter,
    showWatermarkFallback: Boolean = true,
) {
    val colors = LuneThemeTokens.colors
    val artworkCtx = LocalLuneArtworkContext.current
    val widthBucket = ArtworkSizing.bucketForDisplayWidth(targetWidth.value, LocalDensity.current.density)
    val resolvedUrl = artworkCtx?.resolveArtworkUrl?.invoke(pathOrUrl, widthBucket)
        ?: pathOrUrl?.let { ArtworkSizing.withWidth(it, widthBucket) }

    Box(
        modifier = modifier.background(colors.surface),
        contentAlignment = Alignment.Center,
    ) {
        if (showWatermarkFallback) {
            LuneHorizonMark(
                size = 24.dp,
                includeClearspace = false,
                monochromeColor = colors.inkMuted.copy(alpha = 0.25f),
            )
        }
        if (!resolvedUrl.isNullOrBlank()) {
            val context = LocalContext.current
            // resolvedUrl includes `?w=<bucket>` for resizable endpoints, keeping Coil's memory and
            // disk cache entries isolated by width so card thumbnails never satisfy hero requests.
            val request = remember(context, resolvedUrl) {
                ImageRequest.Builder(context)
                    .data(resolvedUrl)
                    .diskCacheKey(resolvedUrl)
                    .crossfade(220)
                    .build()
            }
            if (artworkCtx != null) {
                AsyncImage(
                    model = request,
                    imageLoader = artworkCtx.imageLoader,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    alignment = alignment,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                AsyncImage(
                    model = request,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    alignment = alignment,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
