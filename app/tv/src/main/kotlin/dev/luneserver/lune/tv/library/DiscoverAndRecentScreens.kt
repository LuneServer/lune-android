package dev.luneserver.lune.tv.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.PosterBadge
import dev.luneserver.lune.core.network.models.RecentlyAddedEntryDTO
import dev.luneserver.lune.core.network.models.SeriesSummaryDTO
import dev.luneserver.lune.core.ui.ambient.LocalLuneAmbientFocus
import dev.luneserver.lune.core.ui.ambient.LuneAmbient
import dev.luneserver.lune.core.ui.components.LunePosterCard
import dev.luneserver.lune.core.ui.components.PosterBadgeData
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.home.loadRecentEntries
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter
import kotlinx.coroutines.delay

@Composable
fun DiscoverScreen(
    authSession: AuthSession,
    router: AppRouter,
    kind: LuneClient.LocalDiscoverKind,
    value: String,
) {
    val colors = LuneThemeTokens.colors
    val ambientFocus = LocalLuneAmbientFocus.current
    val epoch by router.libraryRefreshEpoch.collectAsState()
    var series by remember(kind, value) { mutableStateOf<List<SeriesSummaryDTO>>(emptyList()) }
    var items by remember(kind, value) { mutableStateOf<List<MediaItemSummaryDTO>>(emptyList()) }
    var loading by remember(kind, value) { mutableStateOf(true) }
    var focusedArtwork by remember(kind, value) { mutableStateOf<String?>(null) }
    val enabledBadges: Set<PosterBadge> = remember(authSession.currentUser?.preferences?.posterBadges) {
        authSession.currentUser?.preferences?.posterBadges?.toSet() ?: emptySet()
    }

    LaunchedEffect(focusedArtwork) {
        val target = focusedArtwork ?: return@LaunchedEffect
        ambientFocus?.prepareArtwork(target)
        delay(LuneAmbient.FOCUS_REST_MS)
        ambientFocus?.setArtwork("discover", target)
    }
    DisposableEffect(kind, value) {
        onDispose { ambientFocus?.clear("discover") }
    }

    LaunchedEffect(kind, value, epoch) {
        loading = true
        runCatching {
            val (s, i) = authSession.client.discoverLocal(kind, value)
            series = s
            items = i
        }
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal)) {
            Text(value, color = colors.inkStrong, style = LuneFont.heroTitle)
            Text(
                text = kind.name.lowercase().replaceFirstChar { it.uppercase() },
                color = colors.inkSecondary,
                style = LuneFont.meta,
            )
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.ink)
            }
        } else if (series.isEmpty() && items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No matching titles found.", color = colors.inkSecondary, style = LuneFont.body)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                contentPadding = PaddingValues(
                    start = LuneSpacing.screenHorizontal,
                    end = LuneSpacing.screenHorizontal,
                    bottom = LuneSpacing.bottomSafePadding,
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(series, key = { "s_${it.stableId}" }) { s ->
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
                items(items, key = { "i_${it.id}" }) { item ->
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

@Composable
fun RecentLibraryScreen(
    authSession: AuthSession,
    router: AppRouter,
    libraryId: String,
    libraryName: String,
    libraryKind: String? = null,
) {
    val colors = LuneThemeTokens.colors
    val ambientFocus = LocalLuneAmbientFocus.current
    val epoch by router.libraryRefreshEpoch.collectAsState()
    var entries by remember(libraryId) { mutableStateOf<List<RecentlyAddedEntryDTO>>(emptyList()) }
    var loading by remember(libraryId) { mutableStateOf(true) }
    var focusedArtwork by remember(libraryId) { mutableStateOf<String?>(null) }
    val enabledBadges: Set<PosterBadge> = remember(authSession.currentUser?.preferences?.posterBadges) {
        authSession.currentUser?.preferences?.posterBadges?.toSet() ?: emptySet()
    }

    LaunchedEffect(focusedArtwork) {
        val target = focusedArtwork ?: return@LaunchedEffect
        ambientFocus?.prepareArtwork(target)
        delay(LuneAmbient.FOCUS_REST_MS)
        ambientFocus?.setArtwork("recent_$libraryId", target)
    }
    DisposableEffect(libraryId) {
        onDispose { ambientFocus?.clear("recent_$libraryId") }
    }

    LaunchedEffect(libraryId, epoch) {
        loading = true
        entries = loadRecentEntries(authSession.client, libraryId, libraryKind, RECENT_LIBRARY_LIMIT)
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Recently added in $libraryName",
            color = colors.inkStrong,
            style = LuneFont.heroTitle,
            modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
        )
        if (loading && entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.ink)
            }
        } else if (entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nothing has been added recently.", color = colors.inkSecondary, style = LuneFont.body)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                contentPadding = PaddingValues(
                    start = LuneSpacing.screenHorizontal,
                    end = LuneSpacing.screenHorizontal,
                    bottom = LuneSpacing.bottomSafePadding,
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(entries, key = { it.id }) { entry ->
                    val series = entry.series
                    val item = entry.item
                    if (entry.isSeries && series != null) {
                        LunePosterCard(
                            title = series.title,
                            subtitle = if (entry.newEpisodeCount > 0) LuneFormat.newEpisodesSubtitle(entry.newEpisodeCount) else LuneFormat.cardSubtitle(series),
                            posterUrl = series.posterUrl,
                            enabledBadges = enabledBadges,
                            badgeData = PosterBadgeData.of(series),
                            watched = entry.watched,
                            onFocusChange = { focused ->
                                if (focused) focusedArtwork = series.backdropUrl ?: series.posterUrl
                            },
                            onClick = { router.navigate(AppDestination.SeriesDetail(series.libraryId, series.title)) },
                        )
                    } else if (item != null) {
                        LunePosterCard(
                            title = LuneFormat.cardTitle(item),
                            subtitle = LuneFormat.recentCardSubtitle(item),
                            posterUrl = item.posterUrl,
                            enabledBadges = enabledBadges,
                            badgeData = PosterBadgeData.of(item),
                            watched = entry.watched,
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

private const val RECENT_LIBRARY_LIMIT = 30
