package dev.luneserver.lune.core.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.ui.brand.LuneHorizonMark
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient

/** Provides URL resolution + authenticated Coil ImageLoader to all UI components. */
data class LuneArtworkContext(
    val resolveUrl: (String?) -> String?,
    val imageLoader: ImageLoader,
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

@Composable
fun LuneArtworkImage(
    pathOrUrl: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.TopCenter,
    showWatermarkFallback: Boolean = true,
) {
    val colors = LuneThemeTokens.colors
    val artworkCtx = LocalLuneArtworkContext.current
    val resolvedUrl = artworkCtx?.resolveUrl?.invoke(pathOrUrl) ?: pathOrUrl

    Box(
        modifier = modifier.background(colors.surface),
        contentAlignment = Alignment.Center,
    ) {
        if (showWatermarkFallback) {
            LuneHorizonMark(
                size = 24.dpValue(),
                includeClearspace = false,
                monochromeColor = colors.inkMuted.copy(alpha = 0.25f),
            )
        }
        if (!resolvedUrl.isNullOrBlank()) {
            val context = LocalContext.current
            val request = ImageRequest.Builder(context)
                .data(resolvedUrl)
                .crossfade(220)
                .build()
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

private fun Int.dpValue() = androidx.compose.ui.unit.Dp(this.toFloat())
