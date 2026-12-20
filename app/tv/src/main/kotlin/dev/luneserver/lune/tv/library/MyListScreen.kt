package dev.luneserver.lune.tv.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.runtime.rememberCoroutineScope
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.models.PosterBadge
import dev.luneserver.lune.core.ui.components.PosterBadgeData
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.tv.common.AlertAction
import dev.luneserver.lune.tv.common.LuneAlert
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.ui.ambient.LocalLuneAmbientFocus
import dev.luneserver.lune.core.ui.ambient.LuneAmbient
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
    val ambientFocus = LocalLuneAmbientFocus.current
    val scope = rememberCoroutineScope()
    val epoch by router.libraryRefreshEpoch.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Watchlist, 1 = Favorites
    var watchlistItems by remember { mutableStateOf<List<MediaItemSummaryDTO>>(emptyList()) }
    var favoriteItems by remember { mutableStateOf<List<MediaItemSummaryDTO>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var pendingRemove by remember { mutableStateOf<MediaItemSummaryDTO?>(null) }
    var focusedArtwork by remember { mutableStateOf<String?>(null) }
    val enabledBadges: Set<PosterBadge> = remember(authSession.currentUser?.preferences?.posterBadges) {
        authSession.currentUser?.preferences?.posterBadges?.toSet() ?: emptySet()
    }

    LaunchedEffect(focusedArtwork) {
        val target = focusedArtwork ?: return@LaunchedEffect
        ambientFocus?.prepareArtwork(target)
        delay(LuneAmbient.FOCUS_REST_MS)
        ambientFocus?.setArtwork("my_list", target)
    }
    DisposableEffect(Unit) {
        onDispose { ambientFocus?.clear("my_list") }
    }

    // Both lists load together so each tab can show its count (matching tvOS).
    LaunchedEffect(epoch) {
        if (watchlistItems.isEmpty() && favoriteItems.isEmpty()) loading = true
        coroutineScope {
            val wl = async { runCatching { authSession.client.watchlist(limit = 200).items }.getOrNull() }
            val fav = async { runCatching { authSession.client.favorites(limit = 200).items }.getOrNull() }
            wl.await()?.let { watchlistItems = it }
            fav.await()?.let { favoriteItems = it }
        }
        loading = false
    }

    val items = if (selectedTab == 0) watchlistItems else favoriteItems

    fun remove(item: MediaItemSummaryDTO) {
        val fromWatchlist = selectedTab == 0
        scope.launch {
            runCatching {
                if (fromWatchlist) {
                    authSession.client.removeFromWatchlist(item.id)
                    watchlistItems = watchlistItems.filterNot { it.id == item.id }
                } else {
                    authSession.client.removeFromFavorites(item.id)
                    favoriteItems = favoriteItems.filterNot { it.id == item.id }
                }
                router.notifyLibraryMutation()
            }
            // Keep the UI stable on a transient failure.
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LuneSpacing.screenHorizontal),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("My List", color = colors.inkStrong, style = LuneFont.heroTitle)
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LuneGlassButton(
                    text = "Watchlist (${watchlistItems.size})",
                    icon = Icons.Filled.Bookmark,
                    active = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                )
                LuneGlassButton(
                    text = "Favorites (${favoriteItems.size})",
                    icon = Icons.Filled.Favorite,
                    active = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                )
            }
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
                    top = 6.dp,
                    bottom = LuneSpacing.bottomSafePadding,
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(items, key = { it.id }) { item ->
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
                        onLongClick = { pendingRemove = item },
                    )
                }
            }
        }
    }

    pendingRemove?.let { item ->
        val watchlist = selectedTab == 0
        LuneAlert(
            title = LuneFormat.cardTitle(item),
            message = null,
            actions = listOf(
                AlertAction(
                    label = if (watchlist) "Remove from watchlist" else "Remove from favorites",
                    destructive = true,
                    onClick = {
                        pendingRemove = null
                        remove(item)
                    },
                ),
                AlertAction(label = "Cancel", onClick = { pendingRemove = null }),
            ),
            onDismiss = { pendingRemove = null },
        )
    }
}
