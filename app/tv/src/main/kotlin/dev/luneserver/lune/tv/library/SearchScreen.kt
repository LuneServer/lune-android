package dev.luneserver.lune.tv.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.LibraryDTO
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.SeriesSummaryDTO
import dev.luneserver.lune.core.network.models.PosterBadge
import dev.luneserver.lune.core.ui.ambient.LocalLuneAmbientFocus
import dev.luneserver.lune.core.ui.ambient.LuneAmbient
import dev.luneserver.lune.core.ui.components.PosterBadgeData
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePosterCard
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.tvTextFieldDpadEscape
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(
    authSession: AuthSession,
    router: AppRouter,
    libraries: List<LibraryDTO>,
) {
    val colors = LuneThemeTokens.colors
    val ambientFocus = LocalLuneAmbientFocus.current
    val enabledBadges: Set<PosterBadge> = remember(authSession.currentUser?.preferences?.posterBadges) {
        authSession.currentUser?.preferences?.posterBadges?.toSet() ?: emptySet()
    }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var seriesResults by remember { mutableStateOf<List<SeriesSummaryDTO>>(emptyList()) }
    var itemResults by remember { mutableStateOf<List<MediaItemSummaryDTO>>(emptyList()) }
    var genres by remember { mutableStateOf<List<String>>(emptyList()) }
    var focusedArtwork by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(focusedArtwork) {
        val target = focusedArtwork ?: return@LaunchedEffect
        ambientFocus?.prepareArtwork(target)
        delay(LuneAmbient.FOCUS_REST_MS)
        ambientFocus?.setArtwork("search", target)
    }
    DisposableEffect(Unit) {
        onDispose { ambientFocus?.clear("search") }
    }

    LaunchedEffect(libraries) {
        val allGenres = linkedSetOf<String>()
        for (lib in libraries) {
            runCatching { authSession.client.libraryFacets(lib.id).genres }
                .getOrDefault(emptyList())
                .forEach { allGenres.add(it) }
        }
        genres = allGenres.sorted()
    }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            seriesResults = emptyList()
            itemResults = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(240)
        runCatching {
            val (s, i) = authSession.client.search(trimmed)
            seriesResults = s
            itemResults = i
        }
        searching = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Search Input Bar
        var searchFocused by remember { mutableStateOf(false) }
        val barShape = RoundedCornerShape(LuneRadius.pill)
        Row(
            modifier = Modifier
                .padding(horizontal = LuneSpacing.screenHorizontal)
                .fillMaxWidth()
                .clip(barShape)
                .background(if (searchFocused) colors.elevated else colors.surface)
                .border(
                    width = if (searchFocused) 2.dp else 1.dp,
                    color = if (searchFocused) colors.tone else colors.hairline,
                    shape = barShape,
                )
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Icons.Filled.Search,
                contentDescription = null,
                tint = if (searchFocused) colors.inkStrong else colors.inkSecondary,
            )
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text("Search movies, series, episodes, cast…", color = colors.inkMuted, fontSize = 15.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = colors.ink, fontSize = 15.sp),
                    cursorBrush = SolidColor(colors.tone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvTextFieldDpadEscape()
                        .onFocusChanged { searchFocused = it.isFocused },
                )
            }
            if (query.isNotEmpty()) {
                LuneGlassButton(text = "Clear", onClick = { query = "" })
            }
        }

        if (query.isBlank()) {
            // Genre discovery grid
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = LuneSpacing.screenHorizontal),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Browse by genre", color = colors.ink, style = LuneFont.sectionTitle)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = LuneSpacing.bottomSafePadding),
                ) {
                    items(genres, key = { it }) { genre ->
                        LuneGlassButton(
                            text = genre,
                            onClick = {
                                router.navigate(AppDestination.Discover(LuneClient.LocalDiscoverKind.GENRE, genre))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        } else if (searching) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.ink)
            }
        } else if (seriesResults.isEmpty() && itemResults.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No results for \"$query\"", color = colors.inkSecondary, style = LuneFont.body)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = LuneSpacing.bottomSafePadding),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                if (seriesResults.isNotEmpty()) {
                    item(key = "series_results") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Series",
                                color = colors.ink,
                                style = LuneFont.sectionTitle,
                                modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                            ) {
                                items(seriesResults, key = { it.stableId }) { s ->
                                    LunePosterCard(
                                        title = s.title,
                                        subtitle = LuneFormat.cardSubtitle(s),
                                        posterUrl = s.posterUrl,
                                        enabledBadges = enabledBadges,
                                        badgeData = PosterBadgeData.of(s),
                                        onFocusChange = { focused ->
                                            if (focused) focusedArtwork = s.backdropUrl ?: s.posterUrl
                                        },
                                        onClick = { router.navigate(AppDestination.SeriesDetail(s.libraryId, s.title)) },
                                    )
                                }
                            }
                        }
                    }
                }
                if (itemResults.isNotEmpty()) {
                    item(key = "item_results") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Movies & episodes",
                                color = colors.ink,
                                style = LuneFont.sectionTitle,
                                modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                            ) {
                                items(itemResults, key = { it.id }) { item ->
                                    LunePosterCard(
                                        title = LuneFormat.cardTitle(item),
                                        subtitle = LuneFormat.cardSubtitle(item),
                                        posterUrl = item.posterUrl,
                                        enabledBadges = enabledBadges,
                                        badgeData = PosterBadgeData.of(item),
                                        onFocusChange = { focused ->
                                            if (focused) focusedArtwork = item.backdropUrl ?: item.posterUrl
                                        },
                                        onClick = { router.navigate(AppDestination.ItemDetail(item.id)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
