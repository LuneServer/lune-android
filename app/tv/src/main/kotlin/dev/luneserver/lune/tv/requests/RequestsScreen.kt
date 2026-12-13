package dev.luneserver.lune.tv.requests

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.models.AnnotatedDiscoverItem
import dev.luneserver.lune.core.network.models.DiscoverQuery
import dev.luneserver.lune.core.network.models.MediaRequestDTO
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePosterCard
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter
import kotlinx.coroutines.launch

private val DISCOVER_TABS = listOf(
    "trending" to "Trending",
    "movies" to "Movies",
    "tv" to "TV Shows",
    "anime" to "Anime",
    "my_requests" to "My Requests",
)

@Composable
fun RequestsScreen(
    authSession: AuthSession,
    router: AppRouter,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    var tabIndex by remember { mutableIntStateOf(0) }
    var discoverItems by remember { mutableStateOf<List<AnnotatedDiscoverItem>>(emptyList()) }
    var myRequests by remember { mutableStateOf<List<MediaRequestDTO>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selectedItem by remember { mutableStateOf<AnnotatedDiscoverItem?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    val tabKey = DISCOVER_TABS[tabIndex].first

    LaunchedEffect(tabKey, refreshNonce) {
        loading = true
        runCatching {
            if (tabKey == "my_requests") {
                myRequests = authSession.client.listRequests().requests
            } else {
                discoverItems = authSession.client.discoverRequests(DiscoverQuery(tab = tabKey)).results
            }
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
        Row(
            modifier = Modifier.padding(start = LuneSpacing.screenHorizontal),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Requests", color = colors.inkStrong, style = LuneFont.sectionTitle)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(DISCOVER_TABS.size) { idx ->
                    LuneGlassButton(
                        text = DISCOVER_TABS[idx].second,
                        active = idx == tabIndex,
                        onClick = { tabIndex = idx },
                    )
                }
            }
        }

        if (loading && ((tabKey == "my_requests" && myRequests.isEmpty()) || (tabKey != "my_requests" && discoverItems.isEmpty()))) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.ink)
            }
        } else if (tabKey == "my_requests") {
            if (myRequests.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No requests yet.", color = colors.inkSecondary, style = LuneFont.body)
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
                    items(myRequests, key = { it.id }) { req ->
                        LunePosterCard(
                            title = req.title,
                            subtitle = req.status.replaceFirstChar { it.uppercase() },
                            posterUrl = req.posterUrl,
                            onClick = {},
                        )
                    }
                }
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
                items(discoverItems, key = { it.stableId }) { item ->
                    val statusSub = when {
                        item.inLibrary -> "In Library"
                        !item.requestStatus.isNullOrBlank() -> item.requestStatus!!.replaceFirstChar { it.uppercase() }
                        else -> item.year?.toString()
                    }
                    LunePosterCard(
                        title = item.title,
                        subtitle = statusSub,
                        posterUrl = item.posterUrl,
                        onClick = {
                            if (item.inLibrary && !item.libraryItemId.isNullOrBlank()) {
                                router.navigate(AppDestination.ItemDetail(item.libraryItemId!!))
                            } else if (item.inLibrary && !item.librarySeriesTitle.isNullOrBlank()) {
                                router.navigate(AppDestination.SeriesDetail(item.libraryId, item.librarySeriesTitle!!))
                            } else {
                                selectedItem = item
                            }
                        },
                    )
                }
            }
        }
    }

    selectedItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedItem = null },
            containerColor = colors.surface,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = { Text(item.title, style = LuneFont.sectionTitle) },
            text = {
                Text(item.overview?.takeIf { it.isNotBlank() } ?: "Request this title to be added to Lune?")
            },
            confirmButton = {
                if (item.requestStatus.isNullOrBlank()) {
                    LunePrimaryButton(
                        text = "Request",
                        onClick = {
                            selectedItem = null
                            scope.launch {
                                runCatching {
                                    authSession.client.createRequest(
                                        mediaType = item.mediaType,
                                        tmdbId = item.tmdbId,
                                        isAnime = item.isAnime,
                                    )
                                    refreshNonce++
                                }
                            }
                        },
                    )
                }
            },
            dismissButton = {
                LuneGlassButton(text = "Close", onClick = { selectedItem = null })
            },
        )
    }
}
