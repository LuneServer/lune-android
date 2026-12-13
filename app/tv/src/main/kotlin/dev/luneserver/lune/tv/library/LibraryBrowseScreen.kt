package dev.luneserver.lune.tv.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.models.LibraryFacets
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.MediaListQuery
import dev.luneserver.lune.core.network.models.PosterBadge
import dev.luneserver.lune.core.network.models.SeriesListQuery
import dev.luneserver.lune.core.network.models.SeriesSummaryDTO
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePosterCard
import dev.luneserver.lune.core.ui.components.PosterBadgeData
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.LunePickerDialog
import dev.luneserver.lune.tv.common.PickerOption
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private sealed interface BrowseCard {
    val stableKey: String
    data class Series(val dto: SeriesSummaryDTO) : BrowseCard {
        override val stableKey: String = "s::${dto.stableId}"
    }
    data class Item(val dto: MediaItemSummaryDTO) : BrowseCard {
        override val stableKey: String = "i::${dto.id}"
    }
}

private val SORT_OPTIONS = listOf(
    "title" to "Title",
    "recent" to "Recently Added",
    "year" to "Year",
    "rating" to "Rating",
)

private enum class LibraryFilterPicker { SORT, GENRE, YEAR }

@Composable
fun LibraryBrowseScreen(
    authSession: AuthSession,
    router: AppRouter,
    libraryId: String,
    libraryName: String,
    libraryKind: String,
) {
    val colors = LuneThemeTokens.colors
    val epoch by router.libraryRefreshEpoch.collectAsState()
    val enabledBadges: Set<PosterBadge> = remember(authSession.currentUser?.preferences?.posterBadges) {
        authSession.currentUser?.preferences?.posterBadges?.toSet() ?: emptySet()
    }

    var facets by remember(libraryId) { mutableStateOf(LibraryFacets()) }
    var sortIndex by remember(libraryId) { mutableIntStateOf(0) }
    var selectedGenre by remember(libraryId) { mutableStateOf<String?>(null) }
    var selectedYear by remember(libraryId) { mutableStateOf<Int?>(null) }
    var watchedFilter by remember(libraryId) { mutableStateOf<String?>(null) } // null, "unwatched", "watched"
    var favoritesOnly by remember(libraryId) { mutableStateOf(false) }
    var activePicker by remember(libraryId) { mutableStateOf<LibraryFilterPicker?>(null) }

    var cards by remember(libraryId) { mutableStateOf<List<BrowseCard>>(emptyList()) }
    var loading by remember(libraryId) { mutableStateOf(true) }
    var loadingMore by remember(libraryId) { mutableStateOf(false) }
    var hasMore by remember(libraryId) { mutableStateOf(true) }
    var nextOffset by remember(libraryId) { mutableIntStateOf(0) }

    val sortKey = SORT_OPTIONS[sortIndex].first
    val isSeriesLibrary = libraryKind == "shows" || libraryKind == "anime"

    LaunchedEffect(libraryId) {
        runCatching { facets = authSession.client.libraryFacets(libraryId) }
    }

    // Initial / filter reload (soft on epoch bump)
    LaunchedEffect(libraryId, sortKey, selectedGenre, selectedYear, watchedFilter, favoritesOnly, epoch) {
        if (cards.isEmpty()) loading = true
        runCatching {
            coroutineScope {
                val favIdsDef: kotlinx.coroutines.Deferred<Set<String>>? = if (favoritesOnly) {
                    async<Set<String>> { runCatching { authSession.client.favorites(limit = 200).items.map { it.id }.toSet() }.getOrDefault(emptySet()) }
                } else null

                if (isSeriesLibrary) {
                    val seriesList = authSession.client.series(
                        SeriesListQuery(
                            libraryId = libraryId,
                            genre = selectedGenre,
                            year = selectedYear,
                            watched = watchedFilter,
                            sort = sortKey,
                        )
                    )
                    val extraItems = if (libraryKind == "anime") {
                        authSession.client.items(
                            MediaListQuery(
                                libraryId = libraryId,
                                kind = "movie",
                                genre = selectedGenre,
                                year = selectedYear,
                                watched = watchedFilter,
                                sort = sortKey,
                                limit = 100,
                            )
                        ).items
                    } else emptyList()
                    val favIds = favIdsDef?.await()
                    val combined = buildList {
                        seriesList.forEach { add(BrowseCard.Series(it)) }
                        extraItems.filter { favIds == null || it.id in favIds }.forEach { add(BrowseCard.Item(it)) }
                    }
                    cards = combined
                    hasMore = false
                } else {
                    val pageSize = maxOf(60, cards.size.coerceAtMost(200))
                    val res = authSession.client.items(
                        MediaListQuery(
                            libraryId = libraryId,
                            genre = selectedGenre,
                            year = selectedYear,
                            watched = watchedFilter,
                            sort = sortKey,
                            limit = pageSize,
                            offset = 0,
                        )
                    )
                    val favIds = favIdsDef?.await()
                    val filtered = res.items.filter { it.kind != "episode" && (favIds == null || it.id in favIds) }
                    cards = filtered.map { BrowseCard.Item(it) }
                    nextOffset = res.items.size
                    hasMore = res.offset + res.items.size < res.total && !favoritesOnly
                }
            }
        }
        loading = false
    }

    LaunchedEffect(loadingMore) {
        if (!loadingMore || !hasMore || isSeriesLibrary) return@LaunchedEffect
        runCatching {
            val res = authSession.client.items(
                MediaListQuery(
                    libraryId = libraryId,
                    genre = selectedGenre,
                    year = selectedYear,
                    watched = watchedFilter,
                    sort = sortKey,
                    limit = 60,
                    offset = nextOffset,
                )
            )
            val added = res.items.filter { it.kind != "episode" }.map { BrowseCard.Item(it) }
            cards = cards + added
            nextOffset += res.items.size
            hasMore = res.offset + res.items.size < res.total && res.items.isNotEmpty()
        }
        loadingMore = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header + Filter Bar (LazyRow spans full width with contentPadding so focused 1.05x pills never clip)
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = libraryName,
                color = colors.inkStrong,
                style = LuneFont.heroTitle,
                modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    LuneGlassButton(
                        text = "Sort: ${SORT_OPTIONS[sortIndex].second}",
                        icon = Icons.AutoMirrored.Filled.Sort,
                        active = sortIndex != 0,
                        onClick = { activePicker = LibraryFilterPicker.SORT },
                    )
                }
                item {
                    val label = when (watchedFilter) {
                        "unwatched" -> "Unwatched"
                        "watched" -> "Watched"
                        else -> "All Watched"
                    }
                    LuneGlassButton(
                        text = label,
                        active = watchedFilter != null,
                        onClick = {
                            watchedFilter = when (watchedFilter) {
                                null -> "unwatched"
                                "unwatched" -> "watched"
                                else -> null
                            }
                        },
                    )
                }
                if (!isSeriesLibrary) {
                    item {
                        LuneGlassButton(
                            text = "Favorites",
                            active = favoritesOnly,
                            onClick = { favoritesOnly = !favoritesOnly },
                        )
                    }
                }
                if (facets.genres.isNotEmpty()) {
                    item {
                        LuneGlassButton(
                            text = selectedGenre ?: "Genre",
                            icon = Icons.Filled.Sell,
                            active = selectedGenre != null,
                            onClick = { activePicker = LibraryFilterPicker.GENRE },
                        )
                    }
                }
                if (facets.years.isNotEmpty()) {
                    item {
                        LuneGlassButton(
                            text = selectedYear?.toString() ?: "Year",
                            icon = Icons.Filled.CalendarMonth,
                            active = selectedYear != null,
                            onClick = { activePicker = LibraryFilterPicker.YEAR },
                        )
                    }
                }
                if (selectedGenre != null || selectedYear != null || watchedFilter != null || favoritesOnly) {
                    item {
                        LuneGlassButton(
                            text = "Clear",
                            icon = Icons.Filled.Close,
                            onClick = {
                                selectedGenre = null
                                selectedYear = null
                                watchedFilter = null
                                favoritesOnly = false
                            },
                        )
                    }
                }
            }
        }

        if (loading && cards.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.ink)
            }
        } else if (cards.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No items match these filters.", color = colors.inkSecondary, style = LuneFont.body)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                contentPadding = PaddingValues(
                    start = LuneSpacing.screenHorizontal,
                    end = LuneSpacing.screenHorizontal,
                    top = 4.dp,
                    bottom = 48.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(cards, key = { _, card -> card.stableKey }) { index, card ->
                    if (hasMore && !loadingMore && index >= cards.size - 12) {
                        LaunchedEffect(cards.size) { loadingMore = true }
                    }
                    when (card) {
                        is BrowseCard.Series -> {
                            val s = card.dto
                            LunePosterCard(
                                title = s.title,
                                subtitle = listOfNotNull(
                                    s.year?.toString(),
                                    if (s.episodeCount > 0) "${s.episodeCount} eps" else null,
                                ).joinToString(" · "),
                                posterUrl = s.posterUrl,
                                enabledBadges = enabledBadges,
                                badgeData = PosterBadgeData.of(s),
                                onClick = { router.navigate(AppDestination.SeriesDetail(s.libraryId, s.title)) },
                            )
                        }
                        is BrowseCard.Item -> {
                            val item = card.dto
                            LunePosterCard(
                                title = item.title,
                                subtitle = listOfNotNull(
                                    item.year?.toString(),
                                    LuneFormat.formatDuration(item.durationMs).takeIf { it.isNotEmpty() },
                                ).joinToString(" · "),
                                posterUrl = item.posterUrl,
                                enabledBadges = enabledBadges,
                                badgeData = PosterBadgeData.of(item),
                                onClick = { router.navigate(AppDestination.ItemDetail(item.id)) },
                            )
                        }
                    }
                }
                if (loadingMore) {
                    item(span = { GridItemSpan(6) }) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = colors.inkSecondary)
                        }
                    }
                }
            }
        }
    }

    when (activePicker) {
        LibraryFilterPicker.SORT -> LunePickerDialog(
            title = "Sort By",
            options = SORT_OPTIONS.mapIndexed { idx, (_, label) ->
                PickerOption(label = label, selected = idx == sortIndex) { sortIndex = idx }
            },
            onDismiss = { activePicker = null },
        )
        LibraryFilterPicker.GENRE -> LunePickerDialog(
            title = "Genre",
            options = buildList {
                add(PickerOption(label = "All Genres", selected = selectedGenre == null) { selectedGenre = null })
                facets.genres.forEach { genre ->
                    add(PickerOption(label = genre, selected = selectedGenre == genre) { selectedGenre = genre })
                }
            },
            onDismiss = { activePicker = null },
        )
        LibraryFilterPicker.YEAR -> LunePickerDialog(
            title = "Year",
            options = buildList {
                add(PickerOption(label = "All Years", selected = selectedYear == null) { selectedYear = null })
                facets.years.forEach { year ->
                    add(PickerOption(label = year.toString(), selected = selectedYear == year) { selectedYear = year })
                }
            },
            onDismiss = { activePicker = null },
        )
        null -> Unit
    }
}
