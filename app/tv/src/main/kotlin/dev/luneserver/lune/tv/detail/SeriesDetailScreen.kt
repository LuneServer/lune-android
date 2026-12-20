package dev.luneserver.lune.tv.detail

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.SeriesDetailDTO
import dev.luneserver.lune.core.network.models.SeriesEpisodeDTO
import dev.luneserver.lune.core.ui.ambient.LocalLuneAmbientFocus
import dev.luneserver.lune.core.ui.ambient.LuneAmbient
import dev.luneserver.lune.core.ui.components.LuneChip
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LuneMetaLine
import dev.luneserver.lune.core.ui.components.LunePersonPortrait
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.components.LuneRatingBadgesRow
import dev.luneserver.lune.core.ui.components.ProvideTvScrollPivot
import dev.luneserver.lune.core.ui.components.ratingBadges
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneDetailTitle
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.AlertAction
import dev.luneserver.lune.tv.common.LuneAlert
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter
import dev.luneserver.lune.tv.navigation.PlaybackLaunchRequest
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SERIES_AMBIENT_OWNER = "series_detail"

/**
 * Series page (`lune-brand` v3 Detail archetype, matching `lune-apple` `SeriesDetailView`):
 * Full-bleed hero backdrop with length-banded title, quiet chips, 3-line synopsis, 4 labelled
 * pills (`Play S01E01`, `Watch Together`, `My List`, `More`), and tabbed lower section
 * (`Episodes`, `Cast & crew`, `Details`).
 */
@Composable
fun SeriesDetailScreen(
    authSession: AuthSession,
    router: AppRouter,
    libraryId: String?,
    title: String,
    together: WatchTogetherCoordinator? = null,
) {
    val colors = LuneThemeTokens.colors
    val ambientFocus = LocalLuneAmbientFocus.current
    val scope = rememberCoroutineScope()
    var startingTogether by remember { mutableStateOf(false) }
    var togetherError by remember(libraryId, title) { mutableStateOf<String?>(null) }
    var showMoreDialog by remember { mutableStateOf(false) }
    var episodeMenuTarget by remember { mutableStateOf<SeriesEpisodeDTO?>(null) }
    val epoch by router.libraryRefreshEpoch.collectAsState()

    var detail by remember(libraryId, title) { mutableStateOf<SeriesDetailDTO?>(null) }
    var loading by remember(libraryId, title) { mutableStateOf(true) }
    var selectedSeasonNumber by remember(libraryId, title) { mutableIntStateOf(-1) }
    var selectedTab by remember(libraryId, title) { mutableStateOf<DetailTab?>(null) }
    var focusedEpisodeBackdrop by remember(libraryId, title) { mutableStateOf<String?>(null) }
    var shownEpisodeBackdrop by remember(libraryId, title) { mutableStateOf<String?>(null) }

    LaunchedEffect(libraryId, title, epoch) {
        if (detail == null) loading = true
        runCatching {
            val loaded = authSession.client.seriesDetail(libraryId, title)
            detail = loaded
            if (selectedSeasonNumber == -1) {
                selectedSeasonNumber = loaded.nextUp?.seasonNumber
                    ?: loaded.seasons.firstOrNull { !it.isSpecials }?.seasonNumber
                    ?: loaded.seasons.firstOrNull()?.seasonNumber
                    ?: 1
            }
        }
        loading = false
    }

    LaunchedEffect(focusedEpisodeBackdrop) {
        ambientFocus?.prepareArtwork(focusedEpisodeBackdrop)
        delay(LuneAmbient.FOCUS_REST_MS)
        shownEpisodeBackdrop = focusedEpisodeBackdrop
    }

    val series = detail
    val activeBackdrop = shownEpisodeBackdrop ?: series?.backdropUrl ?: series?.posterUrl
    LaunchedEffect(activeBackdrop) {
        ambientFocus?.setArtwork(SERIES_AMBIENT_OWNER, activeBackdrop)
    }
    DisposableEffect(Unit) {
        onDispose { ambientFocus?.clear(SERIES_AMBIENT_OWNER) }
    }

    if (loading || series == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = colors.ink)
        }
        return
    }

    val currentSeason = series.seasons.firstOrNull { it.seasonNumber == selectedSeasonNumber }
        ?: series.seasons.firstOrNull()
    val firstPlayable = series.nextUp
        ?: currentSeason?.episodes?.firstOrNull()?.item
        ?: series.seasons.firstOrNull()?.episodes?.firstOrNull()?.item
    val allWatched = series.episodeCount > 0 && series.watchedCount >= series.episodeCount
    val repId = series.representativeItemId ?: firstPlayable?.id

    val availableTabs = remember(series) {
        DetailTab.available(
            episodes = series.seasons.isNotEmpty(),
            cast = series.cast.isNotEmpty(),
            details = series.genres.isNotEmpty() || series.studios.isNotEmpty(),
        )
    }
    val currentTab = selectedTab?.takeIf { it in availableTabs } ?: availableTabs.firstOrNull() ?: DetailTab.EPISODES

    val scrollState = rememberScrollState()
    val playFocusRequester = remember(libraryId, title) { FocusRequester() }
    val heroFocusedRef = remember(libraryId, title) { booleanArrayOf(true) }

    LaunchedEffect(series.stableId) {
        heroFocusedRef[0] = true
        scrollState.scrollTo(0)
        runCatching { playFocusRequester.requestFocus() }
    }

    ProvideTvScrollPivot(parentFraction = 0.24f, isHeroFocused = { heroFocusedRef[0] }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(bottom = LuneSpacing.bottomSafePadding),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // ── Full-Bleed Hero ──────────────────────────────────────────────
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 326.dp)
                    .onFocusChanged { state ->
                        heroFocusedRef[0] = state.hasFocus
                        if (state.hasFocus && scrollState.value > 0) {
                            scope.launch { scrollState.animateScrollTo(0) }
                        }
                    },
            ) {
                DetailHeroBackdrop(
                    backdropUrl = activeBackdrop,
                    contentDescription = series.title,
                    modifier = Modifier.matchParentSize(),
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(
                            start = LuneSpacing.screenHorizontal,
                            end = LuneSpacing.screenHorizontal,
                            top = 42.dp,
                            bottom = 18.dp,
                        )
                        .widthIn(max = 680.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Text(
                        text = series.title,
                        color = colors.onMedia,
                        style = LuneDetailTitle.style(series.title),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    val ratingItems = ratingBadges(series.rating, series.ratingVotes, series.externalRatings, false)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (ratingItems.isNotEmpty()) LuneRatingBadgesRow(items = ratingItems, onArtwork = true)
                        series.contentRating?.takeIf { it.isNotBlank() }?.let { LuneChip(it, onArtwork = true) }
                        LuneMetaLine(
                            parts = listOf(
                                series.year?.toString(),
                                if (series.seasonCount == 1) "1 season" else if (series.seasonCount > 1) "${series.seasonCount} seasons" else null,
                                if (series.episodeCount == 1) "1 episode" else if (series.episodeCount > 1) "${series.episodeCount} episodes" else null,
                            ),
                            onArtwork = true,
                        )
                        if (series.episodeCount > 0) {
                            LuneChip("${series.watchedCount}/${series.episodeCount} watched", onArtwork = true)
                        }
                        if (series.dualAudio == true) LuneChip("Dual audio", onArtwork = true)
                    }

                    if (!series.overview.isNullOrBlank()) {
                        Text(
                            text = series.overview!!,
                            color = colors.onMedia.copy(alpha = 0.80f),
                            style = LuneFont.body,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    togetherError?.let { Text(it, color = colors.danger, style = LuneFont.cardSubtitle) }

                    // 4-pill action bar
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (firstPlayable != null) {
                            val epCode = LuneFormat.episodeCode(
                                firstPlayable.seasonNumber,
                                firstPlayable.episodeNumber,
                                firstPlayable.absoluteEpisodeNumber,
                            )
                            LunePrimaryButton(
                                text = if (epCode != null) "Play $epCode" else "Play",
                                icon = Icons.Filled.PlayArrow,
                                onArtwork = true,
                                modifier = Modifier.focusRequester(playFocusRequester),
                                onClick = {
                                    router.startPlayback(PlaybackLaunchRequest(itemId = firstPlayable.id))
                                },
                            )
                            if (together != null && authSession.watchTogetherEnabled) {
                                LuneGlassButton(
                                    text = if (startingTogether) "Starting…" else "Watch Together",
                                    icon = Icons.Filled.Group,
                                    onArtwork = true,
                                    enabled = !startingTogether,
                                    onClick = {
                                        if (startingTogether) return@LuneGlassButton
                                        startingTogether = true
                                        togetherError = null
                                        scope.launch {
                                            try {
                                                val progress = series.seasons.asSequence()
                                                    .flatMap { it.episodes.asSequence() }
                                                    .firstOrNull { it.item.id == firstPlayable.id }?.progress
                                                val startMs = if (progress?.completed == true) 0L else progress?.positionMs ?: 0L
                                                together.create(firstPlayable.id, startMs)
                                                router.startPlayback(PlaybackLaunchRequest(itemId = firstPlayable.id, startPositionMs = startMs))
                                            } catch (e: kotlinx.coroutines.CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                togetherError = WatchTogetherCoordinator.message(e, "Couldn’t start Watch Together. Try again.")
                                            } finally {
                                                startingTogether = false
                                            }
                                        }
                                    },
                                )
                            }
                        }

                        if (repId != null) {
                            LuneGlassButton(
                                text = if (series.inWatchlist) "In My List" else "My List",
                                icon = if (series.inWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                active = series.inWatchlist,
                                onArtwork = true,
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            if (series.inWatchlist) authSession.client.removeFromWatchlist(repId)
                                            else authSession.client.addToWatchlist(repId)
                                            detail = series.copy(inWatchlist = !series.inWatchlist)
                                            router.notifyLibraryMutation()
                                        }
                                    }
                                },
                            )
                        }

                        LuneGlassButton(
                            text = "More",
                            icon = Icons.Filled.MoreHoriz,
                            onArtwork = true,
                            onClick = { showMoreDialog = true },
                        )
                    }
                }
            }

            // ── Detail Tab Strip & Active Tab Content ────────────────────────
            if (availableTabs.size > 1) {
                DetailTabStrip(
                    tabs = availableTabs,
                    selectedTab = currentTab,
                    onSelectTab = { selectedTab = it },
                )
            }

            when (currentTab) {
                DetailTab.EPISODES -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (series.seasons.size > 1) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(series.seasons, key = { it.seasonNumber }) { season ->
                                    val label = if (season.isSpecials) "Specials" else "Season ${season.seasonNumber}"
                                    LuneGlassButton(
                                        text = label,
                                        active = season.seasonNumber == currentSeason?.seasonNumber,
                                        onClick = { selectedSeasonNumber = season.seasonNumber },
                                    )
                                }
                            }
                        }

                        val episodes = currentSeason?.episodes.orEmpty()
                        if (episodes.isNotEmpty()) {
                            ProvideTvScrollPivot(parentFraction = 0.06f) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                                ) {
                                    items(episodes, key = { it.item.id }) { ep ->
                                        val isNextUp = ep.item.id == series.nextUp?.id
                                        EpisodeCard(
                                            episode = ep,
                                            fallbackBackdropUrl = series.backdropUrl,
                                            tag = if (isNextUp) "Up next" else null,
                                            onClick = { router.navigate(AppDestination.ItemDetail(ep.item.id)) },
                                            onLongClick = { episodeMenuTarget = ep },
                                            onFocusChange = { focused ->
                                                if (focused) {
                                                    focusedEpisodeBackdrop = ep.item.backdropUrl ?: ep.item.posterUrl
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                DetailTab.CAST -> {
                    ProvideTvScrollPivot(parentFraction = 0.06f) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            items(series.cast.take(20), key = { "${it.name}_${it.role}" }) { person ->
                                LunePersonPortrait(
                                    name = person.name,
                                    role = person.role,
                                    photoUrl = person.photoUrl,
                                    onClick = {
                                        router.navigate(AppDestination.Discover(LuneClient.LocalDiscoverKind.PERSON, person.name))
                                    },
                                )
                            }
                        }
                    }
                }

                DetailTab.DETAILS -> {
                    DetailMetadataTabContent(
                        genres = series.genres,
                        studios = series.studios,
                        collections = emptyList(),
                        router = router,
                    )
                }

                else -> Unit
            }
        }
    }

    // ── More Actions Sheet ───────────────────────────────────────────────────
    if (showMoreDialog) {
        val season = currentSeason
        val seasonLabel = if (season?.isSpecials == true) "Specials" else "Season ${season?.seasonNumber ?: 1}"
        val seasonAllWatched = season != null && season.episodes.isNotEmpty() && season.episodes.all { it.progress?.completed == true }
        val actions = buildList {
            if (repId != null) {
                add(
                    AlertAction(if (series.isFavorite) "Remove from favorites" else "Add to favorites") {
                        showMoreDialog = false
                        scope.launch {
                            runCatching {
                                if (series.isFavorite) authSession.client.removeFromFavorites(repId)
                                else authSession.client.addToFavorites(repId)
                                detail = series.copy(isFavorite = !series.isFavorite)
                                router.notifyLibraryMutation()
                            }
                        }
                    }
                )
            }
            if (season != null) {
                add(
                    AlertAction(if (seasonAllWatched) "Mark $seasonLabel unwatched" else "Mark $seasonLabel watched") {
                        showMoreDialog = false
                        scope.launch {
                            runCatching {
                                authSession.client.markSeriesWatched(
                                    libraryId = series.libraryId,
                                    title = series.title,
                                    seasonNumber = season.seasonNumber,
                                    completed = !seasonAllWatched,
                                )
                                router.notifyLibraryMutation()
                            }
                        }
                    }
                )
            }
            add(
                AlertAction(if (allWatched) "Mark series unwatched" else "Mark series watched") {
                    showMoreDialog = false
                    scope.launch {
                        runCatching {
                            authSession.client.markSeriesWatched(
                                libraryId = series.libraryId,
                                title = series.title,
                                seasonNumber = null,
                                completed = !allWatched,
                            )
                            router.notifyLibraryMutation()
                        }
                    }
                }
            )
            add(AlertAction("Cancel") { showMoreDialog = false })
        }
        LuneAlert(
            title = series.title,
            message = null,
            actions = actions,
            onDismiss = { showMoreDialog = false },
        )
    }

    // ── Episode Long-Press Context Actions ───────────────────────────────────
    episodeMenuTarget?.let { ep ->
        val epWatched = ep.progress?.completed == true
        LuneAlert(
            title = LuneFormat.episodeSubtitle(ep.item),
            message = null,
            onDismiss = { episodeMenuTarget = null },
            actions = listOf(
                AlertAction("Play", primary = true) {
                    episodeMenuTarget = null
                    router.startPlayback(PlaybackLaunchRequest(itemId = ep.item.id))
                },
                AlertAction("Start over") {
                    episodeMenuTarget = null
                    router.startPlayback(PlaybackLaunchRequest(itemId = ep.item.id, startPositionMs = 0L))
                },
                AlertAction(if (epWatched) "Mark unwatched" else "Mark watched") {
                    episodeMenuTarget = null
                    scope.launch {
                        runCatching {
                            if (epWatched) authSession.client.clearProgress(ep.item.id)
                            else authSession.client.updateProgress(ep.item.id, ep.item.durationMs, completed = true)
                            router.notifyLibraryMutation()
                        }
                    }
                },
                AlertAction("Cancel") { episodeMenuTarget = null },
            ),
        )
    }
}
