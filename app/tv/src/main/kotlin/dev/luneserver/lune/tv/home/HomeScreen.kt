package dev.luneserver.lune.tv.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.ContinueWatchingItemDTO
import dev.luneserver.lune.core.network.models.HomeUpNextItem
import dev.luneserver.lune.core.network.models.LibraryDTO
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.MediaListQuery
import dev.luneserver.lune.core.network.models.NextUpItemDTO
import dev.luneserver.lune.core.network.models.PosterBadge
import dev.luneserver.lune.core.network.models.SeriesListQuery
import dev.luneserver.lune.core.network.models.SeriesSummaryDTO
import dev.luneserver.lune.core.ui.components.LuneArtworkImage
import dev.luneserver.lune.core.ui.components.LuneBackdropCard
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LuneHeroScrim
import dev.luneserver.lune.core.ui.components.LunePillBadge
import dev.luneserver.lune.core.ui.components.LunePosterCard
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.components.PosterBadgeData
import dev.luneserver.lune.core.ui.components.ProvideTvScrollPivot
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter
import dev.luneserver.lune.tv.navigation.PlaybackLaunchRequest
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class RecentShelf(
    val library: LibraryDTO,
    val series: List<SeriesSummaryDTO>,
    val items: List<MediaItemSummaryDTO>,
)

@Composable
fun HomeScreen(
    authSession: AuthSession,
    router: AppRouter,
    libraries: List<LibraryDTO>,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val epoch by router.libraryRefreshEpoch.collectAsState()
    val user = authSession.currentUser
    val prefs = user?.preferences
    val enabledBadges: Set<PosterBadge> = remember(prefs?.posterBadges) {
        prefs?.posterBadges?.toSet() ?: emptySet()
    }
    val combineNextUp = prefs?.combineNextUp ?: true

    var loading by remember { mutableStateOf(true) }
    var continueItems by remember { mutableStateOf<List<ContinueWatchingItemDTO>>(emptyList()) }
    var nextUpItems by remember { mutableStateOf<List<NextUpItemDTO>>(emptyList()) }
    var watchlistItems by remember { mutableStateOf<List<MediaItemSummaryDTO>>(emptyList()) }
    var recentShelves by remember { mutableStateOf<List<RecentShelf>>(emptyList()) }

    var focusedUpNextKey by remember { mutableStateOf<String?>(null) }
    var featuredUpNextKey by remember { mutableStateOf<String?>(null) }
    var pendingRemoveItem by remember { mutableStateOf<HomeUpNextItem?>(null) }

    val combinedUpNext = remember(continueItems, nextUpItems) {
        LuneClient.combineContinueWatching(continueItems, nextUpItems)
    }

    // 220ms focus debounce matching lune-apple
    LaunchedEffect(focusedUpNextKey) {
        val key = focusedUpNextKey ?: return@LaunchedEffect
        delay(220)
        featuredUpNextKey = key
    }

    LaunchedEffect(epoch, libraries) {
        if (recentShelves.isEmpty() && continueItems.isEmpty()) loading = true
        runCatching {
            coroutineScope {
                val cwDef = async { runCatching { authSession.client.continueWatching(20) }.getOrDefault(emptyList()) }
                val nuDef = async { runCatching { authSession.client.nextUp(20) }.getOrDefault(emptyList()) }
                val wlDef = async { runCatching { authSession.client.watchlist(limit = 20).items }.getOrDefault(emptyList()) }
                val shelvesDef = libraries.map { lib ->
                    async {
                        if (lib.kind == "shows" || lib.kind == "anime") {
                            val s = runCatching {
                                authSession.client.series(SeriesListQuery(libraryId = lib.id, sort = "recent"))
                            }.getOrDefault(emptyList()).take(18)
                            RecentShelf(lib, series = s, items = emptyList())
                        } else {
                            val it = runCatching {
                                authSession.client.items(MediaListQuery(libraryId = lib.id, sort = "recent", limit = 18)).items
                            }.getOrDefault(emptyList())
                            RecentShelf(lib, series = emptyList(), items = it)
                        }
                    }
                }
                continueItems = cwDef.await()
                nextUpItems = nuDef.await()
                watchlistItems = wlDef.await()
                recentShelves = shelvesDef.map { it.await() }.filter { it.series.isNotEmpty() || it.items.isNotEmpty() }
            }
        }
        loading = false
    }

    val featuredUpNext = remember(featuredUpNextKey, combinedUpNext) {
        combinedUpNext.firstOrNull { it.key == featuredUpNextKey } ?: combinedUpNext.firstOrNull()
    }
    val fallbackRecentItem = remember(recentShelves) {
        recentShelves.firstNotNullOfOrNull { it.items.firstOrNull() }
    }
    val fallbackRecentSeries = remember(recentShelves) {
        recentShelves.firstNotNullOfOrNull { it.series.firstOrNull() }
    }

    if (loading && combinedUpNext.isEmpty() && recentShelves.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = colors.ink)
        }
        return
    }

    val listState = rememberLazyListState()
    val heroFocusRequester = remember { FocusRequester() }
    var didInitialHeroFocus by remember { mutableStateOf(false) }
    val heroFocusedRef = remember { booleanArrayOf(true) }

    LaunchedEffect(loading) {
        if (!loading && !didInitialHeroFocus) {
            didInitialHeroFocus = true
            runCatching { heroFocusRequester.requestFocus() }
        }
    }

    ProvideTvScrollPivot(parentFraction = 0.24f, isHeroFocused = { heroFocusedRef[0] }) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(LuneSpacing.shelfSpacing),
    ) {
        // ── Hero Banner ──────────────────────────────────────────────────────
        item(key = "hero") {
            Box(
                modifier = Modifier.onFocusChanged { state ->
                    heroFocusedRef[0] = state.hasFocus
                    if (state.hasFocus) {
                        scope.launch { listState.animateScrollToItem(0) }
                    }
                },
            ) {
                HomeHeroBanner(
                    upNext = featuredUpNext,
                    fallbackItem = fallbackRecentItem,
                    fallbackSeries = fallbackRecentSeries,
                    primaryFocusRequester = heroFocusRequester,
                    onPlayItem = { itemId ->
                        router.startPlayback(PlaybackLaunchRequest(itemId = itemId))
                    },
                    onOpenItem = { itemId ->
                        router.navigate(AppDestination.ItemDetail(itemId))
                    },
                    onOpenSeries = { libId, title ->
                        router.navigate(AppDestination.SeriesDetail(libId, title))
                    },
                )
            }
        }

        // ── Continue Watching / Next Up ──────────────────────────────────────
        if (combineNextUp) {
            if (combinedUpNext.isNotEmpty()) {
                item(key = "up_next_combined") {
                    UpNextShelf(
                        title = "Continue Watching",
                        entries = combinedUpNext,
                        onOpenItem = { router.navigate(AppDestination.ItemDetail(it.item.id)) },
                        onFocusKey = { key -> focusedUpNextKey = key },
                        onLongPressRemove = { pendingRemoveItem = it },
                    )
                }
            }
        } else {
            if (continueItems.isNotEmpty()) {
                val cwEntries = continueItems.map {
                    HomeUpNextItem(it.item, it.progress, it.progress.lastPlayedAt ?: it.item.createdAt, false)
                }
                item(key = "continue_watching") {
                    UpNextShelf(
                        title = "Continue Watching",
                        entries = cwEntries,
                        onOpenItem = { router.navigate(AppDestination.ItemDetail(it.item.id)) },
                        onFocusKey = { key -> focusedUpNextKey = key },
                        onLongPressRemove = { pendingRemoveItem = it },
                    )
                }
            }
            if (nextUpItems.isNotEmpty()) {
                val nuEntries = nextUpItems.map {
                    HomeUpNextItem(it.item, null, it.lastPlayedAt, true)
                }
                item(key = "next_up") {
                    UpNextShelf(
                        title = "Next Up",
                        entries = nuEntries,
                        onOpenItem = { router.navigate(AppDestination.ItemDetail(it.item.id)) },
                        onFocusKey = { key -> focusedUpNextKey = key },
                        onLongPressRemove = { pendingRemoveItem = it },
                    )
                }
            }
        }

        // ── My List Shelf ────────────────────────────────────────────────────
        if (watchlistItems.isNotEmpty()) {
            item(key = "my_list") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "My List",
                        color = colors.ink,
                        style = LuneFont.sectionTitle,
                        modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal),
                        horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                    ) {
                        items(watchlistItems, key = { it.id }) { item ->
                            LunePosterCard(
                                title = item.title,
                                subtitle = item.year?.toString(),
                                posterUrl = item.posterUrl,
                                enabledBadges = enabledBadges,
                                badgeData = PosterBadgeData(
                                    videoWidth = item.videoWidth,
                                    videoHeight = item.videoHeight,
                                    videoHdr = item.videoHdr,
                                    dualAudio = item.dualAudio,
                                    rating = item.rating,
                                ),
                                onClick = { router.navigate(AppDestination.ItemDetail(item.id)) },
                            )
                        }
                    }
                }
            }
        }

        // ── Recently Added Shelves per Library ───────────────────────────────
        items(recentShelves, key = { "recent_${it.library.id}" }) { shelf ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LuneSpacing.screenHorizontal),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Recently Added in ${shelf.library.name}",
                        color = colors.ink,
                        style = LuneFont.sectionTitle,
                    )
                    LuneGlassButton(
                        text = "See All",
                        onClick = {
                            router.navigate(AppDestination.RecentLibrary(shelf.library.id, shelf.library.name))
                        },
                    )
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal),
                    horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                ) {
                    if (shelf.series.isNotEmpty()) {
                        items(shelf.series, key = { it.stableId }) { s ->
                            LunePosterCard(
                                title = s.title,
                                subtitle = listOfNotNull(
                                    s.year?.toString(),
                                    if (s.episodeCount > 0) "${s.episodeCount} eps" else null,
                                ).joinToString(" · "),
                                posterUrl = s.posterUrl,
                                enabledBadges = enabledBadges,
                                badgeData = PosterBadgeData(
                                    videoWidth = s.videoWidth,
                                    videoHeight = s.videoHeight,
                                    videoHdr = s.videoHdr,
                                    dualAudio = s.dualAudio,
                                    seasonCount = s.seasonCount,
                                    rating = s.rating,
                                ),
                                onClick = { router.navigate(AppDestination.SeriesDetail(s.libraryId, s.title)) },
                            )
                        }
                    } else {
                        items(shelf.items, key = { it.id }) { item ->
                            LunePosterCard(
                                title = item.title,
                                subtitle = listOfNotNull(
                                    item.year?.toString(),
                                    LuneFormat.formatDuration(item.durationMs).takeIf { it.isNotEmpty() },
                                ).joinToString(" · "),
                                posterUrl = item.posterUrl,
                                enabledBadges = enabledBadges,
                                badgeData = PosterBadgeData(
                                    videoWidth = item.videoWidth,
                                    videoHeight = item.videoHeight,
                                    videoHdr = item.videoHdr,
                                    dualAudio = item.dualAudio,
                                    rating = item.rating,
                                ),
                                onClick = { router.navigate(AppDestination.ItemDetail(item.id)) },
                            )
                        }
                    }
                }
            }
        }
    }
    }

    // Remove from Continue Watching / Next Up dialog
    pendingRemoveItem?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingRemoveItem = null },
            containerColor = colors.surface,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = {
                Text(if (entry.isNextUp) "Remove from Next Up?" else "Remove from Continue Watching?")
            },
            text = {
                Text("Remove \"${entry.item.seriesTitle ?: entry.item.title}\" from your Home shelf?")
            },
            confirmButton = {
                LunePrimaryButton(
                    text = "Remove",
                    onClick = {
                        pendingRemoveItem = null
                        scope.launch {
                            if (entry.progress != null) {
                                runCatching { authSession.client.clearProgress(entry.item.id) }
                            }
                            if (entry.item.kind == "episode") {
                                runCatching { authSession.client.hideNextUp(entry.item.id) }
                            }
                            continueItems = continueItems.filterNot { it.item.id == entry.item.id }
                            nextUpItems = nextUpItems.filterNot {
                                it.item.id == entry.item.id ||
                                    (entry.item.seriesTitle != null &&
                                        it.item.libraryId == entry.item.libraryId &&
                                        it.item.seriesTitle.equals(entry.item.seriesTitle, ignoreCase = true))
                            }
                            router.notifyLibraryMutation()
                        }
                    },
                )
            },
            dismissButton = {
                LuneGlassButton(text = "Cancel", onClick = { pendingRemoveItem = null })
            },
        )
    }
}

@Composable
private fun HomeHeroBanner(
    upNext: HomeUpNextItem?,
    fallbackItem: MediaItemSummaryDTO?,
    fallbackSeries: SeriesSummaryDTO?,
    primaryFocusRequester: FocusRequester,
    onPlayItem: (String) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenSeries: (String, String) -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val backdropUrl = upNext?.item?.backdropUrl ?: upNext?.item?.posterUrl
        ?: fallbackItem?.backdropUrl ?: fallbackItem?.posterUrl
        ?: fallbackSeries?.backdropUrl ?: fallbackSeries?.posterUrl

    val eyebrow = when {
        upNext != null && !upNext.isNextUp -> "CONTINUE WATCHING"
        upNext != null && upNext.isNextUp -> "NEXT UP"
        fallbackItem != null || fallbackSeries != null -> "RECENTLY ADDED"
        else -> null
    }
    val title = upNext?.let { it.item.seriesTitle ?: it.item.title }
        ?: fallbackItem?.title
        ?: fallbackSeries?.title
        ?: "Lune"
    val subtitle = when {
        upNext != null -> buildList {
            if (upNext.item.kind == "episode") add(LuneFormat.episodeSubtitle(upNext.item))
            val rem = LuneFormat.formatRemaining(upNext.progress, upNext.item.durationMs)
            if (rem.isNotEmpty()) add(rem)
        }.joinToString(" · ")
        fallbackItem != null -> listOfNotNull(
            fallbackItem.year?.toString(),
            LuneFormat.formatDuration(fallbackItem.durationMs).takeIf { it.isNotEmpty() },
        ).joinToString(" · ")
        fallbackSeries != null -> listOfNotNull(
            fallbackSeries.year?.toString(),
            if (fallbackSeries.seasonCount > 0) "${fallbackSeries.seasonCount} Seasons" else null,
        ).joinToString(" · ")
        else -> null
    }
    val overview = upNext?.item?.overview ?: fallbackItem?.overview ?: fallbackSeries?.overview

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 310.dp),
    ) {
        Crossfade(
            targetState = backdropUrl,
            animationSpec = tween(durationMillis = 360),
            label = "heroBackdrop",
            modifier = Modifier.matchParentSize(),
        ) { url ->
            LuneArtworkImage(
                pathOrUrl = url,
                contentDescription = title,
                showWatermarkFallback = false,
                modifier = Modifier.fillMaxSize(),
            )
        }
        LuneHeroScrim(modifier = Modifier.matchParentSize())

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = LuneSpacing.screenHorizontal,
                    end = LuneSpacing.screenHorizontal,
                    top = 36.dp,
                    bottom = 22.dp,
                )
                .widthIn(max = 540.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (eyebrow != null) {
                Text(
                    text = eyebrow,
                    color = colors.inkSecondary,
                    style = LuneFont.pill,
                )
            }
            Text(
                text = title,
                color = colors.inkStrong,
                style = LuneFont.heroTitle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = colors.inkSecondary,
                    style = LuneFont.cardTitle.merge(LuneFont.tabular),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!overview.isNullOrBlank()) {
                Text(
                    text = overview,
                    color = colors.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    upNext != null -> {
                        LunePrimaryButton(
                            text = if (upNext.isNextUp) "Play" else "Resume",
                            icon = Icons.Filled.PlayArrow,
                            modifier = Modifier.focusRequester(primaryFocusRequester),
                            onClick = { onPlayItem(upNext.item.id) },
                        )
                        LuneGlassButton(
                            text = "Details",
                            icon = Icons.Filled.Info,
                            onClick = { onOpenItem(upNext.item.id) },
                        )
                    }
                    fallbackItem != null -> {
                        LunePrimaryButton(
                            text = "Play",
                            icon = Icons.Filled.PlayArrow,
                            modifier = Modifier.focusRequester(primaryFocusRequester),
                            onClick = { onPlayItem(fallbackItem.id) },
                        )
                        LuneGlassButton(
                            text = "Details",
                            icon = Icons.Filled.Info,
                            onClick = { onOpenItem(fallbackItem.id) },
                        )
                    }
                    fallbackSeries != null -> {
                        LunePrimaryButton(
                            text = "View Series",
                            icon = Icons.Filled.Info,
                            modifier = Modifier.focusRequester(primaryFocusRequester),
                            onClick = { onOpenSeries(fallbackSeries.libraryId, fallbackSeries.title) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpNextShelf(
    title: String,
    entries: List<HomeUpNextItem>,
    onOpenItem: (HomeUpNextItem) -> Unit,
    onFocusKey: (String?) -> Unit,
    onLongPressRemove: (HomeUpNextItem) -> Unit,
) {
    val colors = LuneThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            color = colors.ink,
            style = LuneFont.sectionTitle,
            modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal),
            horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
        ) {
            items(entries, key = { it.key }) { entry ->
                val isEp = entry.item.kind == "episode"
                val cardTitle = if (isEp) entry.item.seriesTitle ?: entry.item.title else entry.item.title
                val cardSub = if (isEp) {
                    LuneFormat.episodeSubtitle(entry.item)
                } else {
                    LuneFormat.formatRemaining(entry.progress, entry.item.durationMs)
                }
                val badge = if (entry.isNextUp) {
                    "Next up"
                } else {
                    LuneFormat.formatRemaining(entry.progress, entry.item.durationMs)
                }
                LuneBackdropCard(
                    title = cardTitle,
                    subtitle = cardSub,
                    imageUrl = entry.item.backdropUrl ?: entry.item.posterUrl,
                    badgeText = badge,
                    progressFraction = entry.progress?.fractionCompleted,
                    onClick = { onOpenItem(entry) },
                    onLongClick = { onLongPressRemove(entry) },
                    onFocusChange = { focused ->
                        if (focused) onFocusKey(entry.key) else onFocusKey(null)
                    },
                )
            }
        }
    }
}
