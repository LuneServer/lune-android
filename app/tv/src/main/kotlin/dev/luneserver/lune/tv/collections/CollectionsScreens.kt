package dev.luneserver.lune.tv.collections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.models.CollectionDTO
import dev.luneserver.lune.core.network.models.CollectionDetailDTO
import dev.luneserver.lune.core.network.models.PosterBadge
import dev.luneserver.lune.core.ui.ambient.LocalLuneAmbientFocus
import dev.luneserver.lune.core.ui.ambient.LuneAmbient
import dev.luneserver.lune.core.ui.components.LuneChip
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePosterCard
import dev.luneserver.lune.core.ui.components.PosterBadgeData
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneDetailTitle
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.detail.DetailHeroBackdrop
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PAGE_SIZE = 60
private const val PREFETCH_THRESHOLD = 12
private const val COLLECTIONS_AMBIENT_OWNER = "collections"
private const val COLLECTION_DETAIL_AMBIENT_OWNER = "collection_detail"

private fun titlesLabel(count: Int) = if (count == 1) "1 title" else "$count titles"

/** Collections tab: every collection as a 6-column poster grid with infinite scroll. */
@Composable
fun CollectionsScreen(authSession: AuthSession, router: AppRouter) {
    val colors = LuneThemeTokens.colors
    val ambientFocus = LocalLuneAmbientFocus.current
    val scope = rememberCoroutineScope()
    val epoch by router.libraryRefreshEpoch.collectAsState()
    var collections by remember { mutableStateOf<List<CollectionDTO>>(emptyList()) }
    var total by remember { mutableIntStateOf(0) }
    var nextOffset by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var focusedArtwork by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(focusedArtwork) {
        val target = focusedArtwork ?: return@LaunchedEffect
        ambientFocus?.prepareArtwork(target)
        delay(LuneAmbient.FOCUS_REST_MS)
        ambientFocus?.setArtwork(COLLECTIONS_AMBIENT_OWNER, target)
    }
    DisposableEffect(Unit) {
        onDispose { ambientFocus?.clear(COLLECTIONS_AMBIENT_OWNER) }
    }

    LaunchedEffect(epoch, reloadNonce) {
        val gen = ++generation
        if (collections.isEmpty()) loading = true
        error = null
        try {
            val response = authSession.client.listCollections(limit = maxOf(PAGE_SIZE, collections.size).coerceAtMost(200))
            if (gen == generation) {
                collections = response.collections
                total = response.resolvedTotal
                nextOffset = response.collections.size
                if (focusedArtwork == null) {
                    focusedArtwork = response.collections.firstOrNull()?.let { it.backdropUrl ?: it.posterUrl }
                }
            }
        } catch (e: Exception) {
            if (gen == generation) error = e.message ?: "Something went wrong."
        }
        if (gen == generation) loading = false
    }

    fun loadMore() {
        if (loadingMore || collections.size >= total) return
        val gen = generation
        loadingMore = true
        scope.launch {
            try {
                val response = authSession.client.listCollections(limit = PAGE_SIZE, offset = nextOffset)
                if (gen == generation) {
                    val existing = collections.map { it.id }.toSet()
                    collections = collections + response.collections.filterNot { it.id in existing }
                    total = response.resolvedTotal
                    nextOffset += response.collections.size
                }
            } catch (_: Exception) {
            } finally {
                if (gen == generation) loadingMore = false
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            loading && collections.isEmpty() -> CircularProgressIndicator(color = colors.ink, modifier = Modifier.align(Alignment.Center))
            error != null && collections.isEmpty() -> Column(
                modifier = Modifier.align(Alignment.Center).padding(40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Couldn't load collections", color = colors.ink, style = LuneFont.sectionTitle)
                Text(error.orEmpty(), color = colors.inkSecondary, style = LuneFont.body)
                LuneGlassButton(text = "Try again", onClick = { reloadNonce++ })
            }
            collections.isEmpty() -> Column(
                modifier = Modifier.align(Alignment.Center).padding(40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Filled.GridView, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(36.dp))
                Text("No collections yet", color = colors.ink, style = LuneFont.sectionTitle)
                Text("Collections created in Lune will appear here.", color = colors.inkSecondary, style = LuneFont.body)
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                contentPadding = PaddingValues(
                    start = LuneSpacing.screenHorizontal,
                    end = LuneSpacing.screenHorizontal,
                    top = 24.dp,
                    bottom = LuneSpacing.bottomSafePadding,
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("Collections", color = colors.inkStrong, style = LuneFont.heroTitle)
                }
                itemsIndexed(collections, key = { _, c -> c.id }) { index, collection ->
                    LaunchedEffect(index, collections.size, total) {
                        if (collections.size < total && index >= collections.size - PREFETCH_THRESHOLD) loadMore()
                    }
                    LunePosterCard(
                        title = collection.name,
                        subtitle = titlesLabel(collection.itemCount),
                        posterUrl = collection.posterUrl ?: collection.backdropUrl,
                        onFocusChange = { focused ->
                            if (focused) focusedArtwork = collection.backdropUrl ?: collection.posterUrl
                        },
                        onClick = { router.navigate(AppDestination.CollectionDetail(collection.id)) },
                    )
                }
                if (loadingMore) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(modifier = Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = colors.inkSecondary, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * One collection: full-bleed backdrop hero with length-banded title, count chip and overview,
 * then its titles. Ambient wash stays locked to the collection hero art (`lune` #117/#118).
 */
@Composable
fun CollectionDetailScreen(authSession: AuthSession, router: AppRouter, collectionId: String) {
    val colors = LuneThemeTokens.colors
    val ambientFocus = LocalLuneAmbientFocus.current
    val epoch by router.libraryRefreshEpoch.collectAsState()
    var detail by remember(collectionId) { mutableStateOf<CollectionDetailDTO?>(null) }
    var loading by remember(collectionId) { mutableStateOf(true) }
    var error by remember(collectionId) { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    val enabledBadges: Set<PosterBadge> = remember(authSession.currentUser?.preferences?.posterBadges) {
        authSession.currentUser?.preferences?.posterBadges?.toSet() ?: emptySet()
    }

    LaunchedEffect(collectionId, epoch, reloadNonce) {
        if (detail == null) loading = true
        error = null
        try {
            detail = authSession.client.getCollection(collectionId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Something went wrong."
        }
        loading = false
    }

    val heroBackdrop = detail?.let { d -> d.backdropUrl ?: d.items.firstOrNull()?.backdropUrl ?: d.posterUrl }
    LaunchedEffect(heroBackdrop) {
        ambientFocus?.setArtwork(COLLECTION_DETAIL_AMBIENT_OWNER, heroBackdrop)
    }
    DisposableEffect(collectionId) {
        onDispose { ambientFocus?.clear(COLLECTION_DETAIL_AMBIENT_OWNER) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val loaded = detail
        when {
            loaded != null -> CollectionDetailContent(loaded, enabledBadges, router)
            loading -> Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(color = colors.ink)
                Text("Loading collection…", color = colors.inkSecondary, style = LuneFont.body)
            }
            else -> Column(
                modifier = Modifier.align(Alignment.Center).padding(40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Couldn't load collection", color = colors.ink, style = LuneFont.sectionTitle)
                error?.let { Text(it, color = colors.inkSecondary, style = LuneFont.body) }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LuneGlassButton(text = "Try again", onClick = { reloadNonce++ })
                    LuneGlassButton(text = "Go back", onClick = { router.popBack() })
                }
            }
        }
    }
}

@Composable
private fun CollectionDetailContent(detail: CollectionDetailDTO, enabledBadges: Set<PosterBadge>, router: AppRouter) {
    val colors = LuneThemeTokens.colors
    val backdrop = detail.backdropUrl ?: detail.items.firstOrNull()?.backdropUrl ?: detail.posterUrl
    val count = if (detail.items.isEmpty()) detail.itemCount else detail.items.size
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(bottom = LuneSpacing.bottomSafePadding),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 260.dp),
        ) {
            if (backdrop != null) {
                DetailHeroBackdrop(
                    backdropUrl = backdrop,
                    contentDescription = detail.name,
                    modifier = Modifier.matchParentSize(),
                )
            }
            val onArt = backdrop != null
            val primaryInk = if (onArt) colors.onMedia else colors.inkStrong
            val secondaryInk = if (onArt) colors.onMedia.copy(alpha = 0.80f) else colors.inkSecondary
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(
                        start = LuneSpacing.screenHorizontal,
                        end = LuneSpacing.screenHorizontal,
                        top = 42.dp,
                        bottom = 18.dp,
                    )
                    .widthIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = detail.name,
                    color = primaryInk,
                    style = LuneDetailTitle.style(detail.name),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                LuneChip(text = titlesLabel(count), onArtwork = onArt)
                detail.overview?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    Text(
                        text = it,
                        color = secondaryInk,
                        style = LuneFont.body,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (detail.items.isEmpty()) {
            Text(
                text = "This collection has no titles yet.",
                color = colors.inkSecondary,
                style = LuneFont.body,
                modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
            )
        } else {
            detail.items.chunked(6).forEach { row ->
                Row(
                    modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    row.forEach { item ->
                        LunePosterCard(
                            title = LuneFormat.cardTitle(item),
                            subtitle = LuneFormat.cardSubtitle(item),
                            posterUrl = item.posterUrl,
                            enabledBadges = enabledBadges,
                            badgeData = PosterBadgeData.of(item),
                            onClick = { router.navigate(AppDestination.ItemDetail(item.id)) },
                        )
                    }
                }
            }
        }
    }
}
