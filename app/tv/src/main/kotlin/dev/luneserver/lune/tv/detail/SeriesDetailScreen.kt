package dev.luneserver.lune.tv.detail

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.SeriesDetailDTO
import dev.luneserver.lune.core.ui.components.LuneArtworkImage
import dev.luneserver.lune.core.ui.components.LuneBackdropCard
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LuneHeroScrim
import dev.luneserver.lune.core.ui.components.LuneLeftScrim
import dev.luneserver.lune.core.ui.components.LuneIconButton
import dev.luneserver.lune.core.ui.components.LunePersonPortrait
import dev.luneserver.lune.core.ui.components.LunePillBadge
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.components.ProvideTvScrollPivot
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter
import dev.luneserver.lune.tv.navigation.PlaybackLaunchRequest
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.MoreHoriz
import dev.luneserver.lune.core.ui.components.LuneRatingBadgesRow
import dev.luneserver.lune.core.ui.components.ratingBadges
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import kotlinx.coroutines.launch

@Composable
fun SeriesDetailScreen(
    authSession: AuthSession,
    router: AppRouter,
    libraryId: String?,
    title: String,
    together: WatchTogetherCoordinator? = null,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    var startingTogether by remember { mutableStateOf(false) }
    var togetherError by remember(libraryId, title) { mutableStateOf<String?>(null) }
    val epoch by router.libraryRefreshEpoch.collectAsState()

    var detail by remember(libraryId, title) { mutableStateOf<SeriesDetailDTO?>(null) }
    var loading by remember(libraryId, title) { mutableStateOf(true) }
    var selectedSeasonNumber by remember(libraryId, title) { mutableIntStateOf(-1) }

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

    val series = detail
    if (loading || series == null) {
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

    val currentSeason = series.seasons.firstOrNull { it.seasonNumber == selectedSeasonNumber }
        ?: series.seasons.firstOrNull()
    val firstPlayable = series.nextUp
        ?: currentSeason?.episodes?.firstOrNull()?.item
        ?: series.seasons.firstOrNull()?.episodes?.firstOrNull()?.item
    val allWatched = series.episodeCount > 0 && series.watchedCount >= series.episodeCount

    val listState = rememberLazyListState()
    val playFocusRequester = remember(libraryId, title) { FocusRequester() }
    val heroFocusedRef = remember(libraryId, title) { booleanArrayOf(true) }

    LaunchedEffect(series.stableId) {
        heroFocusedRef[0] = true
        listState.scrollToItem(0)
        runCatching { playFocusRequester.requestFocus() }
    }

    ProvideTvScrollPivot(parentFraction = 0.24f, isHeroFocused = { heroFocusedRef[0] }) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas),
            contentPadding = PaddingValues(bottom = 52.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp),
        ) {
            // ── Hero Header (matches lune-apple SeriesDetailView) ────────────
            item(key = "hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 380.dp)
                        .onFocusChanged { state ->
                            heroFocusedRef[0] = state.hasFocus
                            if (state.hasFocus) {
                                scope.launch { listState.animateScrollToItem(0) }
                            }
                        },
                ) {
                    LuneArtworkImage(
                        pathOrUrl = series.backdropUrl ?: series.posterUrl,
                        contentDescription = series.title,
                        showWatermarkFallback = false,
                        modifier = Modifier.matchParentSize(),
                    )
                    LuneHeroScrim(modifier = Modifier.matchParentSize(), leftScrim = LuneLeftScrim.SOFT)

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(
                                start = LuneSpacing.screenHorizontal,
                                end = LuneSpacing.screenHorizontal,
                                top = 60.dp,
                                bottom = 22.dp,
                            ),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        // 2:3 Poster on left (matching lune-apple 260x390pt -> 130x195dp)
                        LuneArtworkImage(
                            pathOrUrl = series.posterUrl ?: series.backdropUrl,
                            contentDescription = series.title,
                            modifier = Modifier
                                .width(130.dp)
                                .height(195.dp)
                                .shadow(16.dp, RoundedCornerShape(LuneRadius.md))
                                .clip(RoundedCornerShape(LuneRadius.md))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(LuneRadius.md)),
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(max = 680.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = if (series.libraryKind == "anime") "ANIME SERIES" else "SERIES",
                                color = colors.inkSecondary,
                                style = LuneFont.pill,
                            )
                            Text(
                                text = series.title,
                                color = colors.inkStrong,
                                style = LuneFont.heroTitle,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )

                            val ratingItems = ratingBadges(series.rating, series.ratingVotes, series.externalRatings, false)
                            if (ratingItems.isNotEmpty()) LuneRatingBadgesRow(items = ratingItems)

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                series.contentRating?.takeIf { it.isNotBlank() }?.let { LunePillBadge(it) }
                                series.year?.let { Text(it.toString(), color = colors.inkSecondary, style = LuneFont.cardSubtitle) }
                                Text(
                                    text = "${series.seasonCount} Seasons · ${series.episodeCount} Episodes",
                                    color = colors.inkSecondary,
                                    style = LuneFont.cardSubtitle,
                                )
                                if (series.episodeCount > 0) {
                                    LunePillBadge("${series.watchedCount}/${series.episodeCount} Watched")
                                }
                                if (series.dualAudio == true) LunePillBadge("DUAL AUDIO", telemetry = true)
                            }

                            if (!series.overview.isNullOrBlank()) {
                                Text(
                                    text = series.overview!!,
                                    color = colors.inkSecondary,
                                    style = LuneFont.body,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            togetherError?.let { Text(it, color = colors.danger, style = LuneFont.cardSubtitle) }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (firstPlayable != null) {
                                    val epCode = LuneFormat.episodeCode(firstPlayable.seasonNumber, firstPlayable.episodeNumber)
                                    LunePrimaryButton(
                                        text = if (epCode != null) "Play $epCode" else "Play",
                                        icon = Icons.Filled.PlayArrow,
                                        modifier = Modifier.focusRequester(playFocusRequester),
                                        onClick = {
                                            router.startPlayback(PlaybackLaunchRequest(itemId = firstPlayable.id))
                                        },
                                    )
                                    if (together != null && authSession.watchTogetherEnabled) {
                                        LuneIconButton(
                                            icon = if (startingTogether) Icons.Filled.MoreHoriz else Icons.Filled.Group,
                                            contentDescription = "Watch Together",
                                            onClick = {
                                                if (startingTogether) return@LuneIconButton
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
                                val repId = series.representativeItemId ?: firstPlayable?.id
                                if (repId != null) {
                                    LuneIconButton(
                                        icon = if (series.inWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                        contentDescription = if (series.inWatchlist) "Remove from My List" else "Add to My List",
                                        active = series.inWatchlist,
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
                                    LuneIconButton(
                                        icon = if (series.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                        contentDescription = if (series.isFavorite) "Remove from Favorites" else "Add to Favorites",
                                        active = series.isFavorite,
                                        tintOverride = if (series.isFavorite) colors.danger else null,
                                        onClick = {
                                            scope.launch {
                                                runCatching {
                                                    if (series.isFavorite) authSession.client.removeFromFavorites(repId)
                                                    else authSession.client.addToFavorites(repId)
                                                    detail = series.copy(isFavorite = !series.isFavorite)
                                                    router.notifyLibraryMutation()
                                                }
                                            }
                                        },
                                    )
                                }
                                LuneIconButton(
                                    icon = if (allWatched) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                                    contentDescription = if (allWatched) "Mark Series Unwatched" else "Mark Series Watched",
                                    active = allWatched,
                                    onClick = {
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
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // ── Season Tabs + Horizontal 16:9 Episodes Shelf (matches lune-apple) ──
            if (series.seasons.isNotEmpty()) {
                item(key = "seasons_and_episodes") {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal),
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
                            if (currentSeason != null) {
                                item(key = "mark_season_watched") {
                                    val seasonAllWatched = currentSeason.episodes.isNotEmpty() &&
                                        currentSeason.episodes.all { it.progress?.completed == true }
                                    LuneGlassButton(
                                        text = if (seasonAllWatched) "Mark Season Unwatched" else "Mark Season Watched",
                                        icon = Icons.Filled.Check,
                                        active = seasonAllWatched,
                                        onClick = {
                                            scope.launch {
                                                runCatching {
                                                    authSession.client.markSeriesWatched(
                                                        libraryId = series.libraryId,
                                                        title = series.title,
                                                        seasonNumber = currentSeason.seasonNumber,
                                                        completed = !seasonAllWatched,
                                                    )
                                                    router.notifyLibraryMutation()
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        val episodes = currentSeason?.episodes.orEmpty()
                        if (episodes.isNotEmpty()) {
                            ProvideTvScrollPivot(parentFraction = 0.06f) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal),
                                    horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                                ) {
                                    items(episodes, key = { it.item.id }) { ep ->
                                        val isWatched = ep.progress?.completed == true
                                        val isNextUp = ep.item.id == series.nextUp?.id
                                        val badge = when {
                                            isWatched -> "Watched"
                                            isNextUp -> "Next up"
                                            else -> LuneFormat.formatDuration(ep.item.durationMs).takeIf { it.isNotEmpty() }
                                        }
                                        LuneBackdropCard(
                                            title = LuneFormat.episodeSubtitle(ep.item),
                                            subtitle = ep.item.overview,
                                            imageUrl = ep.item.backdropUrl ?: series.backdropUrl ?: ep.item.posterUrl,
                                            badgeText = badge,
                                            progressFraction = if (isWatched) null else ep.progress?.fractionCompleted,
                                            onClick = { router.navigate(AppDestination.ItemDetail(ep.item.id)) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ── Genres & Studios ─────────────────────────────────────────────
            if (series.genres.isNotEmpty() || series.studios.isNotEmpty()) {
                item(key = "genres") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Genres & Studios",
                            color = colors.ink,
                            style = LuneFont.sectionTitle,
                            modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(series.genres) { genre ->
                                LuneGlassButton(
                                    text = genre,
                                    onClick = { router.navigate(AppDestination.Discover(LuneClient.LocalDiscoverKind.GENRE, genre)) },
                                )
                            }
                            items(series.studios) { studio ->
                                LuneGlassButton(
                                    text = studio,
                                    onClick = { router.navigate(AppDestination.Discover(LuneClient.LocalDiscoverKind.STUDIO, studio)) },
                                )
                            }
                        }
                    }
                }
            }

            // ── Cast ─────────────────────────────────────────────────────────
            if (series.cast.isNotEmpty()) {
                item(key = "cast") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Cast",
                            color = colors.ink,
                            style = LuneFont.sectionTitle,
                            modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                        )
                        ProvideTvScrollPivot(parentFraction = 0.06f) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal),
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
                }
            }
        }
    }
}
