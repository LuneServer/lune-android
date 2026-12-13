package dev.luneserver.lune.tv.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePosterCard
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter

@Composable
fun MyListScreen(
    authSession: AuthSession,
    router: AppRouter,
) {
    val colors = LuneThemeTokens.colors
    val epoch by router.libraryRefreshEpoch.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Watchlist, 1 = Favorites
    var items by remember { mutableStateOf<List<MediaItemSummaryDTO>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(selectedTab, epoch) {
        loading = true
        runCatching {
            items = if (selectedTab == 0) {
                authSession.client.watchlist(limit = 200).items
            } else {
                authSession.client.favorites(limit = 200).items
            }
        }
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("My List", color = colors.inkStrong, style = LuneFont.sectionTitle)
            LuneGlassButton(
                text = "Watchlist",
                active = selectedTab == 0,
                onClick = { selectedTab = 0 },
            )
            LuneGlassButton(
                text = "Favorites",
                active = selectedTab == 1,
                onClick = { selectedTab = 1 },
            )
        }

        if (loading && items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.ink)
            }
        } else if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (selectedTab == 0) "Your watchlist is empty." else "No favorites yet.",
                    color = colors.inkSecondary,
                    style = LuneFont.body,
                )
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
