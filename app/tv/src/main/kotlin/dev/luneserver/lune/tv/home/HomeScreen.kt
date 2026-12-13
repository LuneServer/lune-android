package dev.luneserver.lune.tv.home

import dev.luneserver.lune.tv.watchnext.WatchNextSync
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
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Group
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import dev.luneserver.lune.core.network.models.RecentlyAddedEntryDTO
import dev.luneserver.lune.core.network.models.TogetherInvite
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.core.ui.components.LuneRatingBadgesRow
import dev.luneserver.lune.core.ui.components.ratingBadges
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.tv.common.AlertAction
import dev.luneserver.lune.tv.common.LuneAlert
import dev.luneserver.lune.tv.profiles.ProfileAvatar
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class RecentShelf(
    val library: LibraryDTO,
    val entries: List<RecentlyAddedEntryDTO>,
)

private const val RECENT_SHELF_LIMIT = 15

/**
 * Recently Added entries for one library from `GET /libraries/{id}/recent` (new episodes grouped by
 * series). Older servers without the endpoint fall back to the newest titles.
 */
internal suspend fun loadRecentEntries(client: LuneClient, libraryId: String, libraryKind: String?, limit: Int): List<RecentlyAddedEntryDTO> {
    try {
        return client.recentlyAdded(libraryId, limit)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        // Fall through to the legacy listing.
    }
    return if (libraryKind == "shows" || libraryKind == "anime") {
        runCatching { client.series(SeriesListQuery(libraryId = libraryId, sort = "recent")) }
            .getOrDefault(emptyList())
            .take(limit)
            .map { RecentlyAddedEntryDTO(type = "series", series = it) }
    } else {
        runCatching { client.items(MediaListQuery(libraryId = libraryId, sort = "recent", limit = limit)).items }
            .getOrDefault(emptyList())
            .map { RecentlyAddedEntryDTO(type = "item", item = it) }
    }
}

@Composable
fun HomeScreen(
    authSession: AuthSession,
    router: AppRouter,
    libraries: List<LibraryDTO>,
    together: WatchTogetherCoordinator? = null,
    onAcceptInvite: (TogetherInvite) -> Unit = {},
    watchNext: WatchNextSync? = null,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val emptyInvites = remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList<TogetherInvite>()) }
    val invites by (together?.invites ?: emptyInvites).collectAsState()
    val inviteItems by (together?.inviteItems ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyMap()) }).collectAsState()
    val showInvites = authSession.watchTogetherEnabled && invites.isNotEmpty()
    val epoch by router.libraryRefreshEpoch.collectAsState()
    val user = authSession.currentUser
    val prefs = user?.preferences
    val enabledBadges: Set<PosterBadge> = remember(prefs?.posterBadges) {
        prefs?.posterBadges?.toSet() ?: emptySet()
    }
    val combineNextUp = prefs?.combineNextUp ?: true

    var loading by remember { mutableStateOf(true) }
    var homeLoaded by remember { mutableStateOf(false) }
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
                    async { RecentShelf(lib, loadRecentEntries(authSession.client, lib.id, lib.kind, RECENT_SHELF_LIMIT)) }
                }
                continueItems = cwDef.await()
                nextUpItems = nuDef.await()
                watchlistItems = wlDef.await()
                recentShelves = shelvesDef.map { it.await() }.filter { it.entries.isNotEmpty() }
            }
        }
        loading = false
        homeLoaded = true
    }

    // Mirror Continue Watching / Next Up onto the home screen's Watch Next row (tvOS Top Shelf).
    LaunchedEffect(homeLoaded, continueItems, nextUpItems, combineNextUp) {
        if (homeLoaded) watchNext?.sync(continueItems, nextUpItems, combineNextUp)
    }

    val featuredUpNext = remember(featuredUpNextKey, combinedUpNext) {
        combinedUpNext.firstOrNull { it.key == featuredUpNextKey } ?: combinedUpNext.firstOrNull()
    }
    val fallbackRecentEntry = remember(recentShelves) {
        recentShelves.firstNotNullOfOrNull { it.entries.firstOrNull() }
    }
    val fallbackRecentItem = fallbackRecentEntry?.takeIf { !it.isSeries }?.item
    val fallbackRecentSeries = fallbackRecentEntry?.takeIf { it.isSeries }?.series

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
    // [0] = Hero banner focused, [1] = First Continue Watching shelf focused.
    // While either holds focus, keep Home pinned at scroll index 0 so sweeping across Continue
    // Watching updates the full hero banner right above it (matching lune-apple's HomeView).
    val topSectionFocusedRef = remember { booleanArrayOf(true, false) }

    LaunchedEffect(loading) {
        if (!loading && !didInitialHeroFocus) {
            didInitialHeroFocus = true
            runCatching { heroFocusRequester.requestFocus() }
        }
    }

    ProvideTvScrollPivot(
        parentFraction = 0.24f,
        isHeroFocused = { topSectionFocusedRef[0] || topSectionFocusedRef[1] },
    ) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // ── Hero Banner ──────────────────────────────────────────────────────
        item(key = "hero") {
            Box(
                modifier = Modifier.onFocusChanged { state ->
                    topSectionFocusedRef[0] = state.hasFocus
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

        // ── Watch Together Invites ───────────────────────────────────────────
        if (showInvites && together != null) {
            item(key = "together_invites") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Watch Together Invites",
                        color = colors.ink,
                        style = LuneFont.sectionTitle,
                        modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(invites, key = { it.roomId }) { invite ->
                            TogetherInviteCard(
                                invite = invite,
                                title = inviteItems.let { together.itemTitle(invite) },
                                onJoin = { onAcceptInvite(invite) },
                                onDecline = { scope.launch { runCatching { together.declineInvite(invite) } } },
                            )
                        }
                    }
                }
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
                        onShelfFocusChanged = { focused ->
                            topSectionFocusedRef[1] = focused && !showInvites
                            if (focused && !showInvites) {
                                scope.launch { listState.animateScrollToItem(0) }
                            }
                        },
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
                        onShelfFocusChanged = { focused ->
                            topSectionFocusedRef[1] = focused && !showInvites
                            if (focused && !showInvites) {
                                scope.launch { listState.animateScrollToItem(0) }
                            }
                        },
                    )
                }
            }
            if (nextUpItems.isNotEmpty()) {
                val nuEntries = nextUpItems.map {
                    HomeUpNextItem(it.item, null, it.lastPlayedAt, true)
                }
                item(key = "next_up") {
                    val isFirstUpNext = continueItems.isEmpty()
                    UpNextShelf(
                        title = "Next Up",
                        entries = nuEntries,
                        onOpenItem = { router.navigate(AppDestination.ItemDetail(it.item.id)) },
                        onFocusKey = { key -> focusedUpNextKey = key },
                        onLongPressRemove = { pendingRemoveItem = it },
                        onShelfFocusChanged = { focused ->
                            if (isFirstUpNext) {
                                topSectionFocusedRef[1] = focused && !showInvites
                                if (focused && !showInvites) {
                                    scope.launch { listState.animateScrollToItem(0) }
                                }
                            }
                        },
                    )
                }
            }
        }

        // ── My List Shelf ────────────────────────────────────────────────────
        if (watchlistItems.isNotEmpty()) {
            item(key = "my_list") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "My List",
                        color = colors.ink,
                        style = LuneFont.sectionTitle,
                        modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                    )
                    ProvideTvScrollPivot(parentFraction = 0.06f) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                        ) {
                            items(watchlistItems, key = { it.id }) { item ->
                                LunePosterCard(
                                    title = item.title,
                                    subtitle = item.year?.toString(),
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

        // ── Recently Added Shelves per Library ───────────────────────────────
        items(recentShelves, key = { "recent_${it.library.id}" }) { shelf ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            router.navigate(AppDestination.RecentLibrary(shelf.library.id, shelf.library.name, shelf.library.kind))
                        },
                    )
                }
                ProvideTvScrollPivot(parentFraction = 0.06f) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                    ) {
                        items(shelf.entries, key = { it.id }) { entry ->
                            val series = entry.series
                            val item = entry.item
                            if (entry.isSeries && series != null) {
                                LunePosterCard(
                                    title = series.title,
                                    subtitle = if (entry.newEpisodeCount > 0) {
                                        LuneFormat.newEpisodesSubtitle(entry.newEpisodeCount)
                                    } else {
                                        LuneFormat.cardSubtitle(series)
                                    },
                                    posterUrl = series.posterUrl,
                                    enabledBadges = enabledBadges,
                                    badgeData = PosterBadgeData.of(series),
                                    watched = entry.watched,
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

    // Remove from Continue Watching / Next Up dialog
    pendingRemoveItem?.let { entry ->
        LuneAlert(
            title = if (entry.isNextUp) "Remove from Next Up?" else "Remove from Continue Watching?",
            message = "Remove \"${entry.item.seriesTitle ?: entry.item.title}\" from your Home shelf?",
            onDismiss = { pendingRemoveItem = null },
            actions = listOf(
                AlertAction(label = "Cancel", onClick = { pendingRemoveItem = null }),
                AlertAction(
                    label = "Remove",
                    destructive = true,
                    primary = true,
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
                ),
            ),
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
    val heroRatings = when {
        upNext != null -> ratingBadges(upNext.item.rating, upNext.item.ratingVotes, upNext.item.externalRatings, upNext.item.kind == "episode")
        fallbackItem != null -> ratingBadges(fallbackItem.rating, fallbackItem.ratingVotes, fallbackItem.externalRatings, fallbackItem.kind == "episode")
        fallbackSeries != null -> ratingBadges(fallbackSeries.rating, fallbackSeries.ratingVotes, fallbackSeries.externalRatings, false)
        else -> emptyList()
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 274.dp),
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
                    top = 24.dp,
                    bottom = 14.dp,
                )
                .widthIn(max = 540.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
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
            if (heroRatings.isNotEmpty()) {
                LuneRatingBadgesRow(items = heroRatings)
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
private fun TogetherInviteCard(
    invite: TogetherInvite,
    title: String,
    onJoin: () -> Unit,
    onDecline: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(LuneRadius.lg))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(LuneRadius.lg))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProfileAvatar(invite.fromAvatarUrl, invite.fromAvatarIcon, size = 36.dp)
        Column(modifier = Modifier.widthIn(min = 140.dp, max = 220.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${invite.fromDisplayName} invited you", color = colors.telemetry, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(title, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${if (invite.state == TogetherPlaybackState.LOBBY) "Waiting to start" else "Already watching"} · ${invite.memberCount} in the room",
                color = colors.inkSecondary,
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
        LunePrimaryButton(text = "Join", icon = Icons.Filled.Group, onClick = onJoin)
        LuneGlassButton(text = "Decline", onClick = onDecline)
    }
}

@Composable
private fun UpNextShelf(
    title: String,
    entries: List<HomeUpNextItem>,
    onOpenItem: (HomeUpNextItem) -> Unit,
    onFocusKey: (String?) -> Unit,
    onLongPressRemove: (HomeUpNextItem) -> Unit,
    onShelfFocusChanged: (Boolean) -> Unit = {},
) {
    val colors = LuneThemeTokens.colors
    var shelfFocused by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LuneSpacing.screenHorizontal),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                color = colors.ink,
                style = LuneFont.sectionTitle,
            )
            if (shelfFocused) {
                Text(
                    text = "Hold Select to remove",
                    color = colors.inkMuted,
                    style = LuneFont.cardSubtitle,
                )
            }
        }
        ProvideTvScrollPivot(parentFraction = 0.06f) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                modifier = Modifier.onFocusChanged { state ->
                    shelfFocused = state.hasFocus
                    onShelfFocusChanged(state.hasFocus)
                },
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
                        width = 220.dp,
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
}
