package dev.luneserver.lune.tv.detail

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.CollectionSummaryDTO
import dev.luneserver.lune.core.network.models.MediaItemDetailDTO
import dev.luneserver.lune.core.ui.ambient.LuneAmbient
import dev.luneserver.lune.core.ui.components.LuneArtworkImage
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LuneHeroScrim
import dev.luneserver.lune.core.ui.components.LuneLeftScrim
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LocalReduceMotion
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneMotion
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter

/** Tabs below a title page's hero (`lune-apple` `DetailTabStrip.swift`). Empty tabs are omitted. */
internal enum class DetailTab(val label: String) {
    EPISODES("Episodes"),
    CHAPTERS("Chapters"),
    CAST("Cast & crew"),
    SIMILAR("More like this"),
    DETAILS("Details");

    companion object {
        fun available(
            episodes: Boolean = false,
            chapters: Boolean = false,
            cast: Boolean = false,
            similar: Boolean = false,
            details: Boolean = true,
        ): List<DetailTab> = buildList {
            if (episodes) add(EPISODES)
            if (chapters) add(CHAPTERS)
            if (cast) add(CAST)
            if (similar) add(SIMILAR)
            if (details) add(DETAILS)
        }
    }
}

/**
 * Full-bleed cross-fading backdrop with Scrim Ink `SOFT` scrim and Dark-mode foot dissolve into
 * the ambient wash (`lune-apple` `luneCinemaBand(opensIntoRoom:)`).
 */
@Composable
internal fun DetailHeroBackdrop(
    backdropUrl: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    val reduceMotion = LocalReduceMotion.current
    val heroWidth = LocalConfiguration.current.screenWidthDp.dp

    val footFadeModifier = if (colors.isDark) {
        Modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val fadePx = LuneAmbient.FOOT_FADE.toPx().coerceAtMost(size.height * 0.38f)
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black,
                        1f to Color.Transparent,
                        startY = size.height - fadePx,
                        endY = size.height,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
    } else {
        Modifier
    }

    Box(modifier = modifier.then(footFadeModifier)) {
        Crossfade(
            targetState = backdropUrl,
            animationSpec = LuneMotion.artworkSwap(reduceMotion),
            label = "detailBackdrop",
            modifier = Modifier.fillMaxSize(),
        ) { url ->
            LuneArtworkImage(
                pathOrUrl = url,
                contentDescription = contentDescription,
                targetWidth = heroWidth,
                showWatermarkFallback = false,
                modifier = Modifier.fillMaxSize(),
            )
        }
        LuneHeroScrim(
            modifier = Modifier.fillMaxSize(),
            leftScrim = LuneLeftScrim.SOFT,
            opensIntoRoom = colors.isDark,
        )
    }
}

/** Tab strip beneath the hero: focusing or selecting a tab switches the panel immediately. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DetailTabStrip(
    tabs: List<DetailTab>,
    selectedTab: DetailTab,
    onSelectTab: (DetailTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    // At most five short tabs: a plain Row keeps every tab composed, so the enter redirect below
    // always has an attached FocusRequester.
    val requesters = remember(tabs) { tabs.associateWith { FocusRequester() } }
    val currentSelected by rememberUpdatedState(selectedTab)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = LuneSpacing.screenHorizontal, vertical = 4.dp)
            .focusProperties {
                // Up from the panel or Down from the action bar returns to the selected tab instead
                // of the nearest one, which would switch the panel under the viewer.
                @Suppress("DEPRECATION")
                enter = { requesters[currentSelected] ?: FocusRequester.Default }
            }
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        tabs.forEach { tab ->
            LuneGlassButton(
                text = tab.label,
                active = tab == selectedTab,
                onClick = { onSelectTab(tab) },
                modifier = Modifier
                    .focusRequester(requesters.getValue(tab))
                    .onFocusChanged { if (it.isFocused) onSelectTab(tab) },
            )
        }
    }
}

/** Structured Details tab content: genres, studios, collections, and optional file specs. */
@Composable
internal fun DetailMetadataTabContent(
    genres: List<String>,
    studios: List<String>,
    collections: List<CollectionSummaryDTO>,
    router: AppRouter,
    item: MediaItemDetailDTO? = null,
) {
    val colors = LuneThemeTokens.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LuneSpacing.screenHorizontal),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (item != null) {
            val specs = buildList {
                val res = LuneFormat.formatResolution(item.videoWidth, item.videoHeight)
                val dims = if ((item.videoWidth ?: 0) > 0 && (item.videoHeight ?: 0) > 0) "${item.videoWidth}×${item.videoHeight}" else null
                val videoValue = listOfNotNull(
                    res,
                    dims,
                    item.videoCodec?.uppercase(),
                    LuneFormat.formatHdr(item.videoHdr),
                ).joinToString(" · ")
                if (videoValue.isNotEmpty()) add("Video" to videoValue)

                val audioValue = listOfNotNull(
                    item.audioCodec?.uppercase(),
                    LuneFormat.formatChannels(item.audioChannels),
                    if (item.audioTracks.size > 1) "${item.audioTracks.size} tracks" else null,
                ).joinToString(" · ")
                if (audioValue.isNotEmpty()) add("Audio" to audioValue)

                if (item.subtitles.isNotEmpty()) {
                    add("Subtitles" to if (item.subtitles.size == 1) "1 track" else "${item.subtitles.size} tracks")
                }
                item.container?.takeIf { it.isNotBlank() }?.let { add("Container" to it.uppercase()) }
                LuneFormat.formatBitrate(item.bitrate).takeIf { it.isNotEmpty() }?.let { add("Bitrate" to it) }
                LuneFormat.formatFileSize(item.fileSize).takeIf { it.isNotEmpty() }?.let { add("File size" to it) }
                item.edition?.trim()?.takeIf { it.isNotEmpty() }?.let { add("Edition" to it) }
                item.releaseGroup?.trim()?.takeIf { it.isNotEmpty() }?.let { add("Release" to it) }
            }
            if (specs.isNotEmpty()) {
                val shape = RoundedCornerShape(LuneRadius.md)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(colors.surface.copy(alpha = if (colors.isDark) 0.72f else 0.90f))
                        .border(1.dp, colors.tone.copy(alpha = 0.08f), shape)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Media details", color = colors.ink, style = LuneFont.cardTitle)
                    specs.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            pair.forEach { (label, value) ->
                                Row(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = label,
                                        color = colors.inkMuted,
                                        style = LuneFont.cardSubtitle,
                                        modifier = Modifier.width(74.dp),
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = value,
                                        color = colors.ink,
                                        style = LuneFont.cardSubtitle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (pair.size == 1) Box(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (collections.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Collections", color = colors.inkSecondary, style = LuneFont.meta)
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    items(collections, key = { it.id }) { collection ->
                        LuneGlassButton(
                            text = collection.name,
                            icon = Icons.Filled.GridView,
                            onClick = { router.navigate(AppDestination.CollectionDetail(collection.id)) },
                        )
                    }
                }
            }
        }

        if (genres.isNotEmpty() || studios.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Genres & studios", color = colors.inkSecondary, style = LuneFont.meta)
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    items(genres) { genre ->
                        LuneGlassButton(
                            text = genre,
                            onClick = { router.navigate(AppDestination.Discover(LuneClient.LocalDiscoverKind.GENRE, genre)) },
                        )
                    }
                    items(studios) { studio ->
                        LuneGlassButton(
                            text = studio,
                            onClick = { router.navigate(AppDestination.Discover(LuneClient.LocalDiscoverKind.STUDIO, studio)) },
                        )
                    }
                }
            }
        }
    }
}
