package dev.luneserver.lune.tv.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.CheckCircle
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.AudioTrackDTO
import dev.luneserver.lune.core.network.models.MediaItemDetailDTO
import dev.luneserver.lune.core.network.models.SeriesEpisodeDTO
import dev.luneserver.lune.core.network.models.SimilarItemsResponse
import dev.luneserver.lune.core.network.models.SubtitleStreamDTO
import dev.luneserver.lune.core.ui.components.LuneArtworkImage
import dev.luneserver.lune.core.ui.components.LuneBackdropCard
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LuneHeroScrim
import dev.luneserver.lune.core.ui.components.LuneLeftScrim
import dev.luneserver.lune.core.ui.components.LuneIconButton
import dev.luneserver.lune.core.ui.components.LunePersonPortrait
import dev.luneserver.lune.core.ui.components.LunePillBadge
import dev.luneserver.lune.core.ui.components.LunePosterCard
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
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreHoriz
import dev.luneserver.lune.core.network.models.MediaVersionDTO
import dev.luneserver.lune.core.ui.components.LuneRatingBadgesRow
import dev.luneserver.lune.core.ui.components.ratingBadges
import dev.luneserver.lune.tv.common.AlertAction
import dev.luneserver.lune.tv.common.LuneAlert
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

private enum class HeroInlinePanel { TRACKS, MEDIA_INFO }

@Composable
fun ItemDetailScreen(
    authSession: AuthSession,
    router: AppRouter,
    itemId: String,
    together: WatchTogetherCoordinator? = null,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val epoch by router.libraryRefreshEpoch.collectAsState()
    // The version on screen; picking another version swaps the page in place (lune-apple parity).
    var currentItemId by remember(itemId) { mutableStateOf(itemId) }
    var showVersionPicker by remember { mutableStateOf(false) }
    var startingTogether by remember { mutableStateOf(false) }
    var togetherError by remember(itemId) { mutableStateOf<String?>(null) }

    var detail by remember(itemId) { mutableStateOf<MediaItemDetailDTO?>(null) }
    var seasonEpisodes by remember(itemId) { mutableStateOf<List<SeriesEpisodeDTO>>(emptyList()) }
    var similar by remember(itemId) { mutableStateOf(SimilarItemsResponse()) }
    var loading by remember(itemId) { mutableStateOf(true) }
    var selectedAudioIdx by remember(itemId) { mutableStateOf<Int?>(null) }
    var selectedSubtitleId by remember(itemId) { mutableStateOf<String?>(null) }
    var expandedPanel by remember(itemId) { mutableStateOf<HeroInlinePanel?>(null) }

    LaunchedEffect(currentItemId, epoch) {
        if (detail == null) loading = true
        runCatching {
            coroutineScope {
                val detDef = async { authSession.client.itemDetail(currentItemId) }
                val simDef = async { runCatching { authSession.client.similarItems(currentItemId, 12) }.getOrDefault(SimilarItemsResponse()) }
                val loaded = detDef.await()
                detail = loaded
                if (selectedAudioIdx == null) selectedAudioIdx = loaded.selectedAudioIndex
                if (selectedSubtitleId == null) selectedSubtitleId = loaded.selectedSubtitleIndex?.toString()
                similar = simDef.await()
                if (loaded.kind == "episode" && !loaded.seriesTitle.isNullOrBlank()) {
                    val sd = runCatching { authSession.client.seriesDetail(loaded.libraryId, loaded.seriesTitle!!) }.getOrNull()
                    seasonEpisodes = sd?.seasons
                        ?.firstOrNull { it.seasonNumber == (loaded.seasonNumber ?: 1) }
                        ?.episodes
                        .orEmpty()
                } else {
                    seasonEpisodes = emptyList()
                }
            }
        }
        loading = false
    }

    val item = detail
    if (loading || item == null) {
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

    val hasResume = (item.progress?.positionMs ?: 0L) > 5_000L && item.progress?.completed != true
    val isWatched = item.progress?.completed == true
    val listState = rememberLazyListState()
    val playFocusRequester = remember(itemId) { FocusRequester() }
    val heroFocusedRef = remember(itemId) { booleanArrayOf(true) }

    // Land initial focus on the Play button (matching lune-apple's `.defaultFocus(..., .play)`)
    // and ensure scroll starts at the very top.
    LaunchedEffect(item.id) {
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
            // ── Hero Backdrop Header (matches lune-apple ItemDetailView) ─────
            item(key = "header") {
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
                        pathOrUrl = item.backdropUrl ?: item.posterUrl,
                        contentDescription = item.title,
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
                            pathOrUrl = item.posterUrl ?: item.backdropUrl,
                            contentDescription = item.title,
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
                            // Breadcrumb for episodes (navigates back to open Series page if in stack)
                            if (item.kind == "episode" && !item.seriesTitle.isNullOrBlank()) {
                                val code = LuneFormat.episodeCode(item.seasonNumber, item.episodeNumber)
                                val crumb = listOfNotNull(code, item.seriesTitle).joinToString(" · ")
                                LuneGlassButton(
                                    text = crumb,
                                    onClick = {
                                        router.navigate(AppDestination.SeriesDetail(item.libraryId, item.seriesTitle!!))
                                    },
                                )
                            } else {
                                Text(
                                    text = item.kind.uppercase(),
                                    color = colors.inkSecondary,
                                    style = LuneFont.pill,
                                )
                            }

                            Text(
                                text = item.title,
                                color = colors.inkStrong,
                                style = LuneFont.heroTitle,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )

                            val ratingItems = ratingBadges(item.rating, item.ratingVotes, item.externalRatings, item.kind == "episode")
                            if (ratingItems.isNotEmpty()) LuneRatingBadgesRow(items = ratingItems)

                            // Metadata strip
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                item.contentRating?.takeIf { it.isNotBlank() }?.let { LunePillBadge(it) }
                                item.year?.let { Text(it.toString(), color = colors.inkSecondary, style = LuneFont.cardSubtitle) }
                                LuneFormat.formatDuration(item.durationMs).takeIf { it.isNotEmpty() }?.let {
                                    Text("· $it", color = colors.inkSecondary, style = LuneFont.cardSubtitle)
                                }
                                item.edition?.trim()?.takeIf { it.isNotEmpty() }?.let { LunePillBadge(it) }
                                LuneFormat.formatResolution(item.videoWidth, item.videoHeight)?.let { LunePillBadge(it) }
                                LuneFormat.formatHdr(item.videoHdr)?.let { LunePillBadge(it) }
                                LuneFormat.formatChannels(item.audioChannels)?.let { LunePillBadge(it) }
                                if (item.dualAudio == true) LunePillBadge("DUAL AUDIO", telemetry = true)
                            }

                            if (!item.overview.isNullOrBlank()) {
                                Text(
                                    text = item.overview!!,
                                    color = colors.inkSecondary,
                                    style = LuneFont.body,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            // Action Bar (Primary Play + Start Over + sleek circular icon buttons)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val playLabel = if (hasResume) {
                                    "Resume · ${LuneFormat.formatRemaining(item.progress, item.durationMs)}"
                                } else {
                                    "Play"
                                }
                                LunePrimaryButton(
                                    text = playLabel,
                                    icon = Icons.Filled.PlayArrow,
                                    modifier = Modifier.focusRequester(playFocusRequester),
                                    onClick = {
                                        router.startPlayback(
                                            PlaybackLaunchRequest(
                                                itemId = item.id,
                                                startPositionMs = null,
                                                audioStreamIndex = selectedAudioIdx,
                                                subtitleId = selectedSubtitleId,
                                            )
                                        )
                                    },
                                )

                                if (hasResume) {
                                    LuneGlassButton(
                                        text = "Start Over",
                                        icon = Icons.Filled.Replay,
                                        onClick = {
                                            router.startPlayback(
                                                PlaybackLaunchRequest(
                                                    itemId = item.id,
                                                    startPositionMs = 0L,
                                                    audioStreamIndex = selectedAudioIdx,
                                                    subtitleId = selectedSubtitleId,
                                                )
                                            )
                                        },
                                    )
                                }

                                if (item.versions.size >= 2) {
                                    LuneGlassButton(
                                        text = currentVersionButtonTitle(item),
                                        icon = Icons.Filled.Layers,
                                        onClick = { showVersionPicker = true },
                                    )
                                }

                                if (together != null && authSession.watchTogetherEnabled) {
                                    LuneIconButton(
                                        icon = if (startingTogether) Icons.Filled.MoreHoriz else Icons.Filled.Group,
                                        contentDescription = "Watch Together",
                                        onClick = {
                                            if (startingTogether) return@LuneIconButton
                                            startingTogether = true
                                            togetherError = null
                                            val startMs = if (hasResume) item.progress?.positionMs ?: 0L else 0L
                                            scope.launch {
                                                try {
                                                    together.create(item.id, startMs)
                                                    router.startPlayback(
                                                        PlaybackLaunchRequest(
                                                            itemId = item.id,
                                                            startPositionMs = startMs,
                                                            audioStreamIndex = selectedAudioIdx,
                                                            subtitleId = selectedSubtitleId,
                                                        ),
                                                    )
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

                                LuneIconButton(
                                    icon = if (item.inWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                    contentDescription = if (item.inWatchlist) "Remove from My List" else "Add to My List",
                                    active = item.inWatchlist,
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                if (item.inWatchlist) authSession.client.removeFromWatchlist(item.id)
                                                else authSession.client.addToWatchlist(item.id)
                                                detail = item.copy(inWatchlist = !item.inWatchlist)
                                                router.notifyLibraryMutation()
                                            }
                                        }
                                    },
                                )

                                LuneIconButton(
                                    icon = if (item.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = if (item.isFavorite) "Remove from Favorites" else "Add to Favorites",
                                    active = item.isFavorite,
                                    tintOverride = if (item.isFavorite) colors.danger else null,
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                if (item.isFavorite) authSession.client.removeFromFavorites(item.id)
                                                else authSession.client.addToFavorites(item.id)
                                                detail = item.copy(isFavorite = !item.isFavorite)
                                                router.notifyLibraryMutation()
                                            }
                                        }
                                    },
                                )

                                LuneIconButton(
                                    icon = if (isWatched) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                                    contentDescription = if (isWatched) "Mark Unwatched" else "Mark Watched",
                                    active = isWatched,
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                if (isWatched) {
                                                    authSession.client.clearProgress(item.id)
                                                    detail = item.copy(progress = null)
                                                } else {
                                                    val updated = authSession.client.updateProgress(item.id, item.durationMs, completed = true)
                                                    detail = item.copy(progress = updated)
                                                }
                                                router.notifyLibraryMutation()
                                            }
                                        }
                                    },
                                )

                                if (item.audioTracks.isNotEmpty() || item.subtitles.isNotEmpty()) {
                                    val isTracksOpen = expandedPanel == HeroInlinePanel.TRACKS
                                    LuneIconButton(
                                        icon = Icons.Filled.ClosedCaption,
                                        contentDescription = "Audio & Subtitles",
                                        active = isTracksOpen,
                                        onClick = {
                                            expandedPanel = if (isTracksOpen) null else HeroInlinePanel.TRACKS
                                        },
                                    )
                                }

                                val isInfoOpen = expandedPanel == HeroInlinePanel.MEDIA_INFO
                                LuneIconButton(
                                    icon = Icons.Filled.Info,
                                    contentDescription = "Media Info",
                                    active = isInfoOpen,
                                    onClick = {
                                        expandedPanel = if (isInfoOpen) null else HeroInlinePanel.MEDIA_INFO
                                    },
                                )
                            }
                            togetherError?.let {
                                Text(it, color = colors.danger, style = LuneFont.cardSubtitle)
                            }

                            // Inline collapsible Tracks / Media Info panel (matches lune-apple ItemDetailView)
                            AnimatedVisibility(
                                visible = expandedPanel != null,
                                enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                                exit = fadeOut(tween(140)) + shrinkVertically(tween(180)),
                            ) {
                                expandedPanel?.let { panel ->
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 6.dp)
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(LuneRadius.md))
                                            .background(colors.surface.copy(alpha = 0.90f))
                                            .border(1.dp, colors.tone.copy(alpha = 0.14f), RoundedCornerShape(LuneRadius.md))
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                    ) {
                                        when (panel) {
                                            HeroInlinePanel.TRACKS -> InlineTracksPanel(
                                                audioTracks = item.audioTracks,
                                                subtitles = item.subtitles,
                                                selectedAudioIdx = selectedAudioIdx,
                                                selectedSubtitleId = selectedSubtitleId,
                                                onSelectAudio = { selectedAudioIdx = it },
                                                onSelectSubtitle = { selectedSubtitleId = it },
                                            )
                                            HeroInlinePanel.MEDIA_INFO -> InlineMediaInfoPanel(item = item)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ── Collections this title belongs to ────────────────────────────
            if (authSession.collectionsEnabled && item.collections.isNotEmpty()) {
                item(key = "collections") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Collections",
                            color = colors.ink,
                            style = LuneFont.sectionTitle,
                            modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(item.collections, key = { it.id }) { collection ->
                                LuneGlassButton(
                                    text = collection.name,
                                    icon = Icons.Filled.GridView,
                                    onClick = { router.navigate(AppDestination.CollectionDetail(collection.id)) },
                                )
                            }
                        }
                    }
                }
            }

            // ── More from Season (episodes only, matches lune-apple) ─────────
            if (seasonEpisodes.isNotEmpty()) {
                item(key = "more_from_season") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val seasonLabel = if ((item.seasonNumber ?: 1) == 0) "Specials" else "Season ${item.seasonNumber ?: 1}"
                        Text(
                            text = "More from $seasonLabel",
                            color = colors.ink,
                            style = LuneFont.sectionTitle,
                            modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                        )
                        ProvideTvScrollPivot(parentFraction = 0.06f) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                            ) {
                                items(seasonEpisodes, key = { it.item.id }) { ep ->
                                    val isCurrent = ep.item.id == item.id
                                    val badge = when {
                                        isCurrent -> "Current"
                                        ep.progress?.completed == true -> "Watched"
                                        else -> LuneFormat.formatDuration(ep.item.durationMs).takeIf { it.isNotEmpty() }
                                    }
                                    LuneBackdropCard(
                                        title = LuneFormat.episodeSubtitle(ep.item),
                                        subtitle = ep.item.overview,
                                        imageUrl = ep.item.backdropUrl ?: item.backdropUrl ?: ep.item.posterUrl,
                                        badgeText = badge,
                                        progressFraction = if (ep.progress?.completed == true) null else ep.progress?.fractionCompleted,
                                        onClick = {
                                            if (!isCurrent) router.navigate(AppDestination.ItemDetail(ep.item.id))
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── Chapters ─────────────────────────────────────────────────────
            if (item.chapters.isNotEmpty()) {
                item(key = "chapters") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Chapters",
                            color = colors.ink,
                            style = LuneFont.sectionTitle,
                            modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                        )
                        ProvideTvScrollPivot(parentFraction = 0.06f) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                items(item.chapters, key = { it.index }) { ch ->
                                    LuneBackdropCard(
                                        title = ch.title?.takeIf { it.isNotBlank() } ?: "Chapter ${ch.index + 1}",
                                        subtitle = LuneFormat.formatTimecode(ch.startMs),
                                        imageUrl = ch.thumbnailUrl ?: item.backdropUrl,
                                        width = 192.dp,
                                        onClick = {
                                            router.startPlayback(
                                                PlaybackLaunchRequest(
                                                    itemId = item.id,
                                                    startPositionMs = ch.startMs,
                                                    audioStreamIndex = selectedAudioIdx,
                                                    subtitleId = selectedSubtitleId,
                                                )
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── Cast ─────────────────────────────────────────────────────────
            if (item.cast.isNotEmpty()) {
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
                                contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                items(item.cast.take(20), key = { "${it.name}_${it.role}" }) { person ->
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

            // ── Genres & Studios ─────────────────────────────────────────────
            if (item.genres.isNotEmpty() || item.studios.isNotEmpty()) {
                item(key = "genres") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Genres & Studios",
                            color = colors.ink,
                            style = LuneFont.sectionTitle,
                            modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(item.genres) { genre ->
                                LuneGlassButton(
                                    text = genre,
                                    onClick = { router.navigate(AppDestination.Discover(LuneClient.LocalDiscoverKind.GENRE, genre)) },
                                )
                            }
                            items(item.studios) { studio ->
                                LuneGlassButton(
                                    text = studio,
                                    onClick = { router.navigate(AppDestination.Discover(LuneClient.LocalDiscoverKind.STUDIO, studio)) },
                                )
                            }
                        }
                    }
                }
            }

            // ── More Like This ───────────────────────────────────────────────
            if (similar.items.isNotEmpty() || similar.series.isNotEmpty()) {
                item(key = "similar") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "More Like This",
                            color = colors.ink,
                            style = LuneFont.sectionTitle,
                            modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
                        )
                        ProvideTvScrollPivot(parentFraction = 0.06f) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                            ) {
                                items(similar.series, key = { it.stableId }) { s ->
                                    LunePosterCard(
                                        title = s.title,
                                        subtitle = s.year?.toString(),
                                        posterUrl = s.posterUrl,
                                        onClick = { router.navigate(AppDestination.SeriesDetail(s.libraryId, s.title)) },
                                    )
                                }
                                items(similar.items, key = { it.id }) { m ->
                                    LunePosterCard(
                                        title = m.title,
                                        subtitle = m.year?.toString(),
                                        posterUrl = m.posterUrl,
                                        onClick = { router.navigate(AppDestination.ItemDetail(m.id)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showVersionPicker) {
        LuneAlert(
            title = "Select Version",
            message = null,
            onDismiss = { showVersionPicker = false },
            actions = item.versions.map { version ->
                AlertAction(versionOptionLabel(version), primary = version.id == item.id) {
                    showVersionPicker = false
                    if (version.id != currentItemId) {
                        selectedAudioIdx = null
                        selectedSubtitleId = null
                        expandedPanel = null
                        currentItemId = version.id
                    }
                }
            } + AlertAction("Cancel") { showVersionPicker = false },
        )
    }
}

/** Inline Audio & Subtitles picker panel matching lune-apple's `InlineTracksPanel`. */
@Composable
private fun InlineTracksPanel(
    audioTracks: List<AudioTrackDTO>,
    subtitles: List<SubtitleStreamDTO>,
    selectedAudioIdx: Int?,
    selectedSubtitleId: String?,
    onSelectAudio: (Int) -> Unit,
    onSelectSubtitle: (String) -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val effectiveAudio = selectedAudioIdx
        ?: audioTracks.firstOrNull { it.isDefault == true }?.index
        ?: audioTracks.firstOrNull()?.index
    val isSubOff = selectedSubtitleId == PlaybackLaunchRequest.SUBTITLES_OFF_ID || selectedSubtitleId == null

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (audioTracks.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "AUDIO",
                    color = colors.inkMuted,
                    style = LuneFont.pill.copy(letterSpacing = 1.1.sp),
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp),
                ) {
                    items(audioTracks, key = { it.index }) { track ->
                        val isSelected = effectiveAudio == track.index
                        val label = buildList {
                            LuneFormat.languageDisplayName(track.language)?.let { add(it) }
                            add(track.codec.uppercase())
                            LuneFormat.formatChannels(track.channels)?.let { add(it) }
                        }.joinToString(" · ").ifEmpty { LuneFormat.audioTrackLabel(track) }
                        LuneGlassButton(
                            text = label,
                            icon = if (isSelected) Icons.Filled.Check else null,
                            active = isSelected,
                            onClick = { onSelectAudio(track.index) },
                        )
                    }
                }
            }
        }

        if (subtitles.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "SUBTITLES",
                    color = colors.inkMuted,
                    style = LuneFont.pill.copy(letterSpacing = 1.1.sp),
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp),
                ) {
                    item(key = "sub_off") {
                        LuneGlassButton(
                            text = "Off",
                            icon = if (isSubOff) Icons.Filled.Check else null,
                            active = isSubOff,
                            onClick = { onSelectSubtitle(PlaybackLaunchRequest.SUBTITLES_OFF_ID) },
                        )
                    }
                    items(subtitles, key = { it.index }) { sub ->
                        val isSelected = !isSubOff && selectedSubtitleId == sub.index.toString()
                        val label = buildString {
                            append(LuneFormat.subtitleTrackLabel(sub))
                            if (sub.requiresBurnIn == true) append(" · Burn-in")
                        }
                        LuneGlassButton(
                            text = label,
                            icon = if (isSelected) Icons.Filled.Check else null,
                            active = isSelected,
                            onClick = { onSelectSubtitle(sub.index.toString()) },
                        )
                    }
                }
            }
        }
    }
}

/** Inline 2-column technical spec grid matching lune-apple's `InlineMediaInfoPanel`. */
@Composable
private fun InlineMediaInfoPanel(item: MediaItemDetailDTO) {
    val videoSummary = buildList {
        LuneFormat.formatResolution(item.videoWidth, item.videoHeight)?.let { add(it) }
        item.videoCodec?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
        add(LuneFormat.formatHdr(item.videoHdr) ?: "SDR")
    }.joinToString(" · ").ifEmpty { "—" }

    val audioSummary = buildList {
        val primary = item.audioTracks.firstOrNull { it.isDefault == true } ?: item.audioTracks.firstOrNull()
        if (primary != null) {
            LuneFormat.languageDisplayName(primary.language)?.let { add(it) }
            add(primary.codec.uppercase())
            LuneFormat.formatChannels(primary.channels)?.let { add(it) }
            if (item.audioTracks.size > 1) add("+${item.audioTracks.size - 1}")
        } else {
            item.audioCodec?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
            LuneFormat.formatChannels(item.audioChannels)?.let { add(it) }
        }
    }.joinToString(" · ").ifEmpty { "—" }

    val fileSummary = buildList {
        item.container?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
        LuneFormat.formatFileSize(item.fileSize).takeIf { it.isNotEmpty() }?.let { add(it) }
        LuneFormat.formatBitrate(item.bitrate).takeIf { it.isNotEmpty() }?.let { add(it) }
    }.joinToString(" · ").ifEmpty { "—" }

    val subtitleSummary = if (item.subtitles.isEmpty()) {
        "None"
    } else {
        val langs = item.subtitles.mapNotNull { LuneFormat.languageDisplayName(it.language) }.distinct()
        when {
            langs.isEmpty() -> "${item.subtitles.size} tracks"
            langs.size <= 3 -> langs.joinToString(", ")
            else -> "${langs.take(3).joinToString(", ")} +${langs.size - 3}"
        }
    }

    val cells = buildList {
        add("VIDEO" to videoSummary)
        add("AUDIO" to audioSummary)
        add("FILE" to fileSummary)
        add("SUBTITLES" to subtitleSummary)
        item.edition?.trim()?.takeIf { it.isNotEmpty() }?.let { add("EDITION" to it) }
        item.releaseGroup?.trim()?.takeIf { it.isNotEmpty() }?.let { add("RELEASE" to it) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cells.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                pair.forEach { (label, value) ->
                    InlineSpecCell(label = label, value = value, modifier = Modifier.weight(1f))
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun InlineSpecCell(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LuneThemeTokens.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            color = colors.inkMuted,
            style = LuneFont.pill.copy(letterSpacing = 1.0.sp),
            maxLines = 1,
        )
        Text(
            text = value,
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            style = LuneFont.tabular,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The version button's title: the active version's label, else its edition. */
private fun currentVersionButtonTitle(item: MediaItemDetailDTO): String {
    item.versions.firstOrNull { it.id == item.id }?.let { active ->
        val label = versionOptionLabel(active, includeSize = false)
        if (label.isNotEmpty()) return label
    }
    item.edition?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    item.versionLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    return "Version"
}

/** `Director's Cut · 4K · HDR · HEVC · 54.2 GB` (lune-apple `versionOptionLabel`). */
private fun versionOptionLabel(version: MediaVersionDTO, includeSize: Boolean = true): String {
    val edition = version.edition?.trim().orEmpty()
    val rawLabel = version.versionLabel.trim()
    val parts = mutableListOf<String>()
    if (rawLabel.isNotEmpty()) {
        if (edition.isNotEmpty() && !rawLabel.contains(edition, ignoreCase = true)) parts += edition
        parts += rawLabel
    } else {
        if (edition.isNotEmpty()) parts += edition
        LuneFormat.formatResolution(version.videoWidth, version.videoHeight)?.let { parts += it }
        LuneFormat.formatHdr(version.videoHdr)?.let { parts += it }
        version.videoCodec?.takeIf { it.isNotEmpty() }?.let { parts += it.uppercase() }
    }
    val size = version.fileSize
    if (includeSize && size != null && size > 0) {
        val sizeLabel = LuneFormat.formatFileSize(size)
        if (!parts.joinToString(" ").contains(sizeLabel, ignoreCase = true)) parts += sizeLabel
    }
    return if (parts.isEmpty()) "Version" else parts.joinToString(" · ")
}
