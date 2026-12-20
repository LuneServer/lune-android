package dev.luneserver.lune.tv.home

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.home.HomeSeenTitles
import dev.luneserver.lune.core.network.home.HomeTitleKeys
import dev.luneserver.lune.core.network.home.HomeUnwatchedPicks
import dev.luneserver.lune.core.network.models.ContinueWatchingItemDTO
import dev.luneserver.lune.core.network.models.HomeUpNextItem
import dev.luneserver.lune.core.network.models.LibraryDTO
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.MediaListQuery
import dev.luneserver.lune.core.network.models.NextUpItemDTO
import dev.luneserver.lune.core.network.models.PosterBadge
import dev.luneserver.lune.core.network.models.RecentlyAddedEntryDTO
import dev.luneserver.lune.core.network.models.SeriesListQuery
import dev.luneserver.lune.core.network.models.SeriesSummaryDTO
import dev.luneserver.lune.core.network.models.TogetherInvite
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.core.ui.ambient.LocalLuneAmbientFocus
import dev.luneserver.lune.core.ui.ambient.LuneAmbient
import dev.luneserver.lune.core.ui.components.LuneArtworkImage
import dev.luneserver.lune.core.ui.components.LuneBackdropCard
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LuneHeroScrim
import dev.luneserver.lune.core.ui.components.LuneMetaLine
import dev.luneserver.lune.core.ui.components.LunePosterCard
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.components.LuneRatingBadgesRow
import dev.luneserver.lune.core.ui.components.LuneStatusDot
import dev.luneserver.lune.core.ui.components.LuneStatusTone
import dev.luneserver.lune.core.ui.components.PosterBadgeData
import dev.luneserver.lune.core.ui.components.ProvideTvScrollPivot
import dev.luneserver.lune.core.ui.components.ratingBadges
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LocalReduceMotion
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneMotion
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.AlertAction
import dev.luneserver.lune.tv.common.LuneAlert
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter
import dev.luneserver.lune.tv.navigation.PlaybackLaunchRequest
import dev.luneserver.lune.tv.profiles.ProfileAvatar
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import dev.luneserver.lune.tv.watchnext.WatchNextSync
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class RecentShelf(
    val library: LibraryDTO,
    val entries: List<RecentlyAddedEntryDTO>,
)

private const val RECENT_SHELF_LIMIT = 15
private const val HOME_AMBIENT_OWNER = "home"

/**
 * Recently Added entries for one library from `GET /libraries/{id}/recent` (new episodes grouped by
 * series). Older servers without the endpoint fall back to the newest titles.
 */
internal suspend fun loadRecentEntries(
    client: LuneClient,
    libraryId: String,
    libraryKind: String?,
    limit: Int,
): List<RecentlyAddedEntryDTO> {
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
    val ambientFocus = LocalLuneAmbientFocus.current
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
    var unwatchedPicks by remember { mutableStateOf<List<MediaItemSummaryDTO>>(emptyList()) }

    var focusedUpNextKey by remember { mutableStateOf<String?>(null) }
    var featuredUpNextKey by remember { mutableStateOf<String?>(null) }
    var pendingRemoveItem by remember { mutableStateOf<HomeUpNextItem?>(null) }

    val combinedUpNext = remember(continueItems, nextUpItems) {
        LuneClient.combineContinueWatching(continueItems, nextUpItems)
    }

    // 200ms focus debounce + ambient pre-render so hero and room swap together
    LaunchedEffect(focusedUpNextKey) {
        val key = focusedUpNextKey ?: return@LaunchedEffect
        val upcomingBackdrop = combinedUpNext.firstOrNull { it.key == key }
            ?.let { it.item.backdropUrl ?: it.item.posterUrl }
        ambientFocus?.prepareArtwork(upcomingBackdrop)
        delay(LuneAmbient.FOCUS_REST_MS)
        featuredUpNextKey = key
    }

    LaunchedEffect(epoch, libraries) {
        if (recentShelves.isEmpty() && continueItems.isEmpty()) loading = true
        runCatching {
            coroutineScope {
                val cwDef = async { runCatching { authSession.client.continueWatching(20) }.getOrDefault(emptyList()) }
                val nuDef = async { runCatching { authSession.client.nextUp(20) }.getOrDefault(emptyList()) }
                val wlDef = async { runCatching { authSession.client.watchlist(limit = 20).items }.getOrDefault(emptyList()) }
                val picksDef = async { runCatching { authSession.client.items(HomeUnwatchedPicks.query).items }.getOrDefault(emptyList()) }
                val shelvesDef = libraries.map { lib ->
                    async { RecentShelf(lib, loadRecentEntries(authSession.client, lib.id, lib.kind, RECENT_SHELF_LIMIT)) }
                }
                continueItems = cwDef.await()
                nextUpItems = nuDef.await()
                watchlistItems = wlDef.await()
                unwatchedPicks = HomeUnwatchedPicks.dailyShuffled(picksDef.await())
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
    val featuredUnwatchedPick = remember(featuredUpNext, unwatchedPicks) {
        if (featuredUpNext == null) unwatchedPicks.firstOrNull() else null
    }
    val fallbackRecentEntry = remember(featuredUpNext, featuredUnwatchedPick, recentShelves) {
        if (featuredUpNext == null && featuredUnwatchedPick == null) {
            recentShelves.firstNotNullOfOrNull { it.entries.firstOrNull() }
        } else {
            null
        }
    }
    val fallbackRecentItem = fallbackRecentEntry?.takeIf { !it.isSeries }?.item
    val fallbackRecentSeries = fallbackRecentEntry?.takeIf { it.isSeries }?.series

    // Nothing Twice: drop anything shown in the hero or Up Next rows from My List & Recently Added.
    val deduped = remember(combinedUpNext, featuredUnwatchedPick, fallbackRecentItem, fallbackRecentSeries, watchlistItems, recentShelves) {
        val featuredKeys = buildList {
            featuredUnwatchedPick?.let { addAll(HomeTitleKeys.keys(it)) }
            fallbackRecentItem?.let { addAll(HomeTitleKeys.keys(it)) }
            fallbackRecentSeries?.let { addAll(HomeTitleKeys.keys(it)) }
        }
        val seen = HomeSeenTitles(upNext = combinedUpNext, featuredKeys = featuredKeys)
        HomeTitleKeys.dedupeRows(
            seen = seen,
            watchlist = watchlistItems,
            recent = recentShelves.map { it.entries },
        )
    }
    val visibleWatchlist = deduped.watchlist
    val visibleRecentShelves = remember(recentShelves, deduped.recent) {
        recentShelves.zip(deduped.recent)
            .map { (shelf, entries) -> shelf.copy(entries = entries) }
            .filter { it.entries.isNotEmpty() }
    }

    val heroBackdropUrl = featuredUpNext?.item?.backdropUrl ?: featuredUpNext?.item?.posterUrl
        ?: featuredUnwatchedPick?.backdropUrl ?: featuredUnwatchedPick?.posterUrl
        ?: fallbackRecentItem?.backdropUrl ?: fallbackRecentItem?.posterUrl
        ?: fallbackRecentSeries?.backdropUrl ?: fallbackRecentSeries?.posterUrl

    LaunchedEffect(heroBackdropUrl) {
        ambientFocus?.setArtwork(HOME_AMBIENT_OWNER, heroBackdropUrl)
    }
    DisposableEffect(Unit) {
        onDispose { ambientFocus?.clear(HOME_AMBIENT_OWNER) }
    }

    if (loading && combinedUpNext.isEmpty() && recentShelves.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = colors.ink)
        }
        return
    }

    // Eager vertical Column (bounded ~8 shelves, inner rows stay LazyRow): eliminates LazyColumn
    // height estimation overshoot and leaves zero empty gap below the last shelf (lune-apple #48/#49).
    val scrollState = rememberScrollState()
    val heroFocusRequester = remember { FocusRequester() }
    var didInitialHeroFocus by remember { mutableStateOf(false) }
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(bottom = LuneSpacing.bottomSafePadding),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // ── Hero Banner ──────────────────────────────────────────────────
            Box(
                modifier = Modifier.onFocusChanged { state ->
                    topSectionFocusedRef[0] = state.hasFocus
                    if (state.hasFocus && scrollState.value > 0) {
                        scope.launch { scrollState.animateScrollTo(0) }
                    }
                },
            ) {
                HomeHeroBanner(
                    upNext = featuredUpNext,
                    unwatchedPick = featuredUnwatchedPick,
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

            // ── Watch Together Invites ───────────────────────────────────────
            if (showInvites && together != null) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Watch Together invites",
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

            // ── Continue Watching / Next Up ──────────────────────────────────
            if (combineNextUp) {
                if (combinedUpNext.isNotEmpty()) {
                    UpNextShelf(
                        title = "Continue watching",
                        entries = combinedUpNext,
                        onOpenItem = { router.navigate(AppDestination.ItemDetail(it.item.id)) },
                        onFocusKey = { key -> focusedUpNextKey = key },
                        onLongPressRemove = { pendingRemoveItem = it },
                        onShelfFocusChanged = { focused ->
                            topSectionFocusedRef[1] = focused && !showInvites
                            if (focused && !showInvites && scrollState.value > 0) {
                                scope.launch { scrollState.animateScrollTo(0) }
                            }
                        },
                    )
                }
            } else {
                if (continueItems.isNotEmpty()) {
                    val cwEntries = continueItems.map {
                        HomeUpNextItem(it.item, it.progress, it.progress.lastPlayedAt ?: it.item.createdAt, false)
                    }
                    UpNextShelf(
                        title = "Continue watching",
                        entries = cwEntries,
                        onOpenItem = { router.navigate(AppDestination.ItemDetail(it.item.id)) },
                        onFocusKey = { key -> focusedUpNextKey = key },
                        onLongPressRemove = { pendingRemoveItem = it },
                        onShelfFocusChanged = { focused ->
                            topSectionFocusedRef[1] = focused && !showInvites
                            if (focused && !showInvites && scrollState.value > 0) {
                                scope.launch { scrollState.animateScrollTo(0) }
                            }
                        },
                    )
                }
                if (nextUpItems.isNotEmpty()) {
                    val nuEntries = nextUpItems.map {
                        HomeUpNextItem(it.item, null, it.lastPlayedAt, true)
                    }
                    val isFirstUpNext = continueItems.isEmpty()
                    UpNextShelf(
                        title = "Next up",
                        entries = nuEntries,
                        onOpenItem = { router.navigate(AppDestination.ItemDetail(it.item.id)) },
                        onFocusKey = { key -> focusedUpNextKey = key },
                        onLongPressRemove = { pendingRemoveItem = it },
                        onShelfFocusChanged = { focused ->
                            if (isFirstUpNext) {
                                topSectionFocusedRef[1] = focused && !showInvites
                                if (focused && !showInvites && scrollState.value > 0) {
                                    scope.launch { scrollState.animateScrollTo(0) }
                                }
                            }
                        },
                    )
                }
            }

            // ── My List Shelf ────────────────────────────────────────────────
            if (visibleWatchlist.isNotEmpty()) {
                MediaShelf(
                    title = "My List",
                    items = visibleWatchlist,
                    itemKey = { it.id },
                ) { item, focusMod ->
                    LunePosterCard(
                        title = LuneFormat.cardTitle(item),
                        subtitle = LuneFormat.cardSubtitle(item),
                        posterUrl = item.posterUrl,
                        enabledBadges = enabledBadges,
                        badgeData = PosterBadgeData.of(item),
                        cardModifier = focusMod,
                        onClick = { router.navigate(AppDestination.ItemDetail(item.id)) },
                    )
                }
            }

            // ── Recently Added Shelves per Library (trailing "See all", no header buttons) ──
            visibleRecentShelves.forEach { shelf ->
                // Keyed so a shelf keeps its own scroll and focus memory when shelves come and go.
                key(shelf.library.id) {
                    MediaShelf(
                        title = "Recently added in ${shelf.library.name}",
                        items = shelf.entries,
                        itemKey = { it.id },
                        onSeeAll = {
                            router.navigate(AppDestination.RecentLibrary(shelf.library.id, shelf.library.name, shelf.library.kind))
                        },
                    ) { entry, focusMod ->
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
                                cardModifier = focusMod,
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
                                cardModifier = focusMod,
                                onClick = { router.navigate(AppDestination.ItemDetail(item.id)) },
                            )
                        }
                    }
                }
            }
        }
    }

    // Remove from Continue watching / Next up dialog
    pendingRemoveItem?.let { entry ->
        LuneAlert(
            title = if (entry.isNextUp) "Remove from Next up?" else "Remove from Continue watching?",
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
    unwatchedPick: MediaItemSummaryDTO?,
    fallbackItem: MediaItemSummaryDTO?,
    fallbackSeries: SeriesSummaryDTO?,
    primaryFocusRequester: FocusRequester,
    onPlayItem: (String) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenSeries: (String, String) -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val reduceMotion = LocalReduceMotion.current

    val activeItem = upNext?.item ?: unwatchedPick ?: fallbackItem
    val backdropUrl = activeItem?.backdropUrl ?: activeItem?.posterUrl
        ?: fallbackSeries?.backdropUrl ?: fallbackSeries?.posterUrl

    val reason = when {
        upNext != null && !upNext.isNextUp -> "Continue watching"
        upNext != null && upNext.isNextUp -> "Next up"
        unwatchedPick != null -> "Pick for you"
        fallbackItem != null || fallbackSeries != null -> "Recently added"
        else -> null
    }
    val title = upNext?.let { it.item.seriesTitle ?: it.item.title }
        ?: activeItem?.title
        ?: fallbackSeries?.title
        ?: "Lune"

    val metaParts: List<String?> = when {
        upNext != null -> buildList {
            if (upNext.item.kind == "episode") add(LuneFormat.episodeSubtitle(upNext.item))
            add(LuneFormat.formatRemaining(upNext.progress, upNext.item.durationMs).takeIf { it.isNotEmpty() })
            add(LuneFormat.formatResolution(upNext.item.videoWidth, upNext.item.videoHeight))
            add(LuneFormat.formatHdr(upNext.item.videoHdr))
        }
        activeItem != null -> listOf(
            activeItem.year?.toString(),
            LuneFormat.formatDuration(activeItem.durationMs).takeIf { it.isNotEmpty() },
            LuneFormat.formatResolution(activeItem.videoWidth, activeItem.videoHeight),
            LuneFormat.formatHdr(activeItem.videoHdr),
        )
        fallbackSeries != null -> listOf(
            fallbackSeries.year?.toString(),
            if (fallbackSeries.seasonCount > 1) "${fallbackSeries.seasonCount} seasons"
            else if (fallbackSeries.episodeCount > 0) {
                if (fallbackSeries.episodeCount == 1) "1 episode" else "${fallbackSeries.episodeCount} episodes"
            } else null,
            LuneFormat.formatResolution(fallbackSeries.videoWidth, fallbackSeries.videoHeight),
            LuneFormat.formatHdr(fallbackSeries.videoHdr),
        )
        else -> emptyList()
    }

    val overview = activeItem?.overview ?: fallbackSeries?.overview
    val heroRatings = when {
        activeItem != null -> ratingBadges(activeItem.rating, activeItem.ratingVotes, activeItem.externalRatings, activeItem.kind == "episode")
        fallbackSeries != null -> ratingBadges(fallbackSeries.rating, fallbackSeries.ratingVotes, fallbackSeries.externalRatings, false)
        else -> emptyList()
    }
    val resumeFraction = upNext
        ?.takeIf { !it.isNextUp }
        ?.progress
        ?.fractionCompleted
        ?.takeIf { it > 0f && it < 1f }

    // Dark mode dissolves the hero foot smoothly into the ambient wash; Light mode ends cleanly.
    val footFadeModifier = if (colors.isDark) {
        Modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val fadePx = LuneAmbient.FOOT_FADE.toPx().coerceAtMost(size.height * 0.4f)
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black,
                        1f to Color.Transparent,
                        startY = size.height - fadePx,
                        endY = size.height,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
    } else {
        Modifier
    }

    val heroWidth = LocalConfiguration.current.screenWidthDp.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 296.dp),
    ) {
        Box(modifier = Modifier.matchParentSize().then(footFadeModifier)) {
            Crossfade(
                targetState = backdropUrl,
                animationSpec = LuneMotion.artworkSwap(reduceMotion),
                label = "heroBackdrop",
                modifier = Modifier.fillMaxSize(),
            ) { url ->
                LuneArtworkImage(
                    pathOrUrl = url,
                    contentDescription = title,
                    targetWidth = heroWidth,
                    showWatermarkFallback = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            LuneHeroScrim(
                modifier = Modifier.fillMaxSize(),
                opensIntoRoom = colors.isDark,
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = LuneSpacing.screenHorizontal,
                    end = LuneSpacing.screenHorizontal,
                    top = 28.dp,
                    bottom = 18.dp,
                )
                .widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = title,
                color = colors.onMedia,
                style = LuneFont.heroTitle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            LuneMetaLine(
                reason = reason,
                parts = metaParts,
                onArtwork = true,
            )
            if (heroRatings.isNotEmpty()) {
                LuneRatingBadgesRow(items = heroRatings, onArtwork = true)
            }
            if (!overview.isNullOrBlank()) {
                Text(
                    text = overview,
                    color = colors.onMedia.copy(alpha = 0.78f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (resumeFraction != null) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .width(200.dp)
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.28f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(resumeFraction.coerceIn(0.03f, 1f))
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White),
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    upNext != null -> {
                        LunePrimaryButton(
                            text = if (upNext.isNextUp) "Play" else "Resume",
                            icon = Icons.Filled.PlayArrow,
                            onArtwork = true,
                            modifier = Modifier.focusRequester(primaryFocusRequester),
                            onClick = { onPlayItem(upNext.item.id) },
                        )
                        LuneGlassButton(
                            text = "Details",
                            icon = Icons.Filled.Info,
                            onArtwork = true,
                            onClick = { onOpenItem(upNext.item.id) },
                        )
                    }
                    activeItem != null -> {
                        LunePrimaryButton(
                            text = "Play",
                            icon = Icons.Filled.PlayArrow,
                            onArtwork = true,
                            modifier = Modifier.focusRequester(primaryFocusRequester),
                            onClick = { onPlayItem(activeItem.id) },
                        )
                        LuneGlassButton(
                            text = "Details",
                            icon = Icons.Filled.Info,
                            onArtwork = true,
                            onClick = { onOpenItem(activeItem.id) },
                        )
                    }
                    fallbackSeries != null -> {
                        LunePrimaryButton(
                            text = "View series",
                            icon = Icons.Filled.Info,
                            onArtwork = true,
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
            LuneStatusDot(
                label = "${invite.fromDisplayName} invited you",
                tone = LuneStatusTone.LIVE,
                dotSize = 6.dp,
            )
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
    MediaShelf(
        title = title,
        items = entries,
        itemKey = { it.key },
        modifier = Modifier.padding(bottom = 12.dp),
        onShelfFocusChanged = onShelfFocusChanged,
    ) { entry, focusMod ->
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
            cardModifier = focusMod,
            onClick = { onOpenItem(entry) },
            onLongClick = { onLongPressRemove(entry) },
            onFocusChange = { focused ->
                if (focused) onFocusKey(entry.key) else onFocusKey(null)
            },
        )
    }
}
