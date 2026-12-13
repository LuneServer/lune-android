package dev.luneserver.lune.tv.library

import androidx.compose.foundation.background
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
import dev.luneserver.lune.core.network.models.MediaListQuery
import dev.luneserver.lune.core.network.models.SeriesSummaryDTO
import dev.luneserver.lune.core.ui.components.LunePosterCard
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter

@Composable
fun DiscoverScreen(
    authSession: AuthSession,
    router: AppRouter,
    kind: LuneClient.LocalDiscoverKind,
    value: String,
) {
    val colors = LuneThemeTokens.colors
    val epoch by router.libraryRefreshEpoch.collectAsState()
    var series by remember(kind, value) { mutableStateOf<List<SeriesSummaryDTO>>(emptyList()) }
    var items by remember(kind, value) { mutableStateOf<List<MediaItemSummaryDTO>>(emptyList()) }
    var loading by remember(kind, value) { mutableStateOf(true) }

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
            .background(colors.canvas)
            .padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal)) {
            Text(kind.name, color = colors.inkMuted, style = LuneFont.pill)
            Text(value, color = colors.inkStrong, style = LuneFont.heroTitle)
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
                    bottom = 48.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(series, key = { "s_${it.stableId}" }) { s ->
                    LunePosterCard(
                        title = s.title,
                        subtitle = s.year?.toString(),
                        posterUrl = s.posterUrl,
                        onClick = { router.navigate(AppDestination.SeriesDetail(s.libraryId, s.title)) },
                    )
                }
                items(items, key = { "i_${it.id}" }) { item ->
                    LunePosterCard(
                        title = item.title,
                        subtitle = item.year?.toString(),
                        posterUrl = item.posterUrl,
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
) {
    val colors = LuneThemeTokens.colors
    val epoch by router.libraryRefreshEpoch.collectAsState()
    var items by remember(libraryId) { mutableStateOf<List<MediaItemSummaryDTO>>(emptyList()) }
    var loading by remember(libraryId) { mutableStateOf(true) }

    LaunchedEffect(libraryId, epoch) {
        loading = true
        runCatching {
            items = authSession.client.items(
                MediaListQuery(libraryId = libraryId, sort = "recent", limit = 100)
            ).items
        }
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Recently Added in $libraryName",
            color = colors.inkStrong,
            style = LuneFont.sectionTitle,
            modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
        )
        if (loading && items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.ink)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                contentPadding = PaddingValues(
                    start = LuneSpacing.screenHorizontal,
                    end = LuneSpacing.screenHorizontal,
                    bottom = 48.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(items, key = { it.id }) { item ->
                    LunePosterCard(
                        title = item.seriesTitle ?: item.title,
                        subtitle = item.year?.toString(),
                        posterUrl = item.posterUrl,
                        onClick = { router.navigate(AppDestination.ItemDetail(item.id)) },
                    )
                }
            }
        }
    }
}
