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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.AudioTrackDTO
import dev.luneserver.lune.core.network.models.MediaItemDetailDTO
import dev.luneserver.lune.core.network.models.MediaVersionDTO
import dev.luneserver.lune.core.network.models.SeriesEpisodeDTO
import dev.luneserver.lune.core.network.models.SimilarItemsResponse
import dev.luneserver.lune.core.network.models.SubtitleStreamDTO
import dev.luneserver.lune.core.ui.ambient.LocalLuneAmbientFocus
import dev.luneserver.lune.core.ui.ambient.LuneAmbient
import dev.luneserver.lune.core.ui.components.LuneBackdropCard
import dev.luneserver.lune.core.ui.components.LuneChip
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LuneMetaLine
import dev.luneserver.lune.core.ui.components.LunePersonPortrait
import dev.luneserver.lune.core.ui.components.LunePosterCard
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.components.LuneRatingBadgesRow
import dev.luneserver.lune.core.ui.components.PosterBadgeData
import dev.luneserver.lune.core.ui.components.ProvideTvScrollPivot
import dev.luneserver.lune.core.ui.components.ratingBadges
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneDetailTitle
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.AlertAction
import dev.luneserver.lune.tv.common.LuneAlert
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.navigation.AppRouter
import dev.luneserver.lune.tv.navigation.PlaybackLaunchRequest
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val ITEM_AMBIENT_OWNER = "item_detail"

/**
 * Movie / episode page (`lune-brand` v3 Detail archetype, matching `lune-apple` `ItemDetailView`):
 * Full-bleed hero backdrop with length-banded title, quiet chips, 3-line synopsis, and at most
 * 4 labelled pills (`Play`/`Resume`, `Watch Together`, `My List`, `More`), followed by one
 * tabbed panel (`DetailTabStrip`: Episodes, Chapters, Cast & crew, More like this, Details).
 */
@Composable
fun ItemDetailScreen(
    authSession: AuthSession,
    router: AppRouter,
    itemId: String,
    together: WatchTogetherCoordinator? = null,
) {
    val colors = LuneThemeTokens.colors
    val ambientFocus = LocalLuneAmbientFocus.current
    val scope = rememberCoroutineScope()
    val epoch by router.libraryRefreshEpoch.collectAsState()
    val enabledBadges = remember(authSession.currentUser?.preferences?.posterBadges) {
        authSession.currentUser?.preferences?.posterBadges?.toSet() ?: emptySet()
    }

    var currentItemId by remember(itemId) { mutableStateOf(itemId) }
    var showMoreDialog by remember { mutableStateOf(false) }
    var showVersionPicker by remember { mutableStateOf(false) }
    var showTracksDialog by remember { mutableStateOf(false) }
    var episodeMenuTarget by remember { mutableStateOf<SeriesEpisodeDTO?>(null) }
    var startingTogether by remember { mutableStateOf(false) }
    var togetherError by remember(itemId) { mutableStateOf<String?>(null) }

    var detail by remember(itemId) { mutableStateOf<MediaItemDetailDTO?>(null) }
    var seasonEpisodes by remember(itemId) { mutableStateOf<List<SeriesEpisodeDTO>>(emptyList()) }
    var similar by remember(itemId) { mutableStateOf(SimilarItemsResponse()) }
    var loading by remember(itemId) { mutableStateOf(true) }
    var selectedAudioIdx by remember(itemId) { mutableStateOf<Int?>(null) }
    var selectedSubtitleId by remember(itemId) { mutableStateOf<String?>(null) }
    var selectedTab by remember(itemId) { mutableStateOf<DetailTab?>(null) }
    var focusedEpisodeBackdrop by remember(itemId) { mutableStateOf<String?>(null) }
    var shownEpisodeBackdrop by remember(itemId) { mutableStateOf<String?>(null) }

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

    // Room keeps pace with focused episode (`lune-apple` #47)
    LaunchedEffect(focusedEpisodeBackdrop) {
        ambientFocus?.prepareArtwork(focusedEpisodeBackdrop)
        delay(LuneAmbient.FOCUS_REST_MS)
        shownEpisodeBackdrop = focusedEpisodeBackdrop
    }

    val item = detail
    val activeBackdrop = shownEpisodeBackdrop ?: item?.backdropUrl ?: item?.posterUrl
    LaunchedEffect(activeBackdrop) {
        ambientFocus?.setArtwork(ITEM_AMBIENT_OWNER, activeBackdrop)
    }
    DisposableEffect(Unit) {
        onDispose { ambientFocus?.clear(ITEM_AMBIENT_OWNER) }
    }

    if (loading || item == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = colors.ink)
        }
        return
    }

    val availableTabs = remember(item, seasonEpisodes, similar) {
        DetailTab.available(
            episodes = seasonEpisodes.isNotEmpty(),
            chapters = item.chapters.isNotEmpty(),
            cast = item.cast.isNotEmpty(),
            similar = similar.series.isNotEmpty() || similar.items.isNotEmpty(),
            details = true,
        )
    }
    val currentTab = selectedTab?.takeIf { it in availableTabs } ?: availableTabs.first()

    val hasResume = (item.progress?.positionMs ?: 0L) > 5_000L && item.progress?.completed != true
    val isWatched = item.progress?.completed == true
    val scrollState = rememberScrollState()
    val playFocusRequester = remember(itemId) { FocusRequester() }
    val heroFocusedRef = remember(itemId) { booleanArrayOf(true) }

    LaunchedEffect(item.id) {
        heroFocusedRef[0] = true
        scrollState.scrollTo(0)
        runCatching { playFocusRequester.requestFocus() }
    }

    fun toggleWatched() {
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
    }

    fun toggleFavorite() {
        scope.launch {
            runCatching {
                if (item.isFavorite) authSession.client.removeFromFavorites(item.id)
                else authSession.client.addToFavorites(item.id)
                detail = item.copy(isFavorite = !item.isFavorite)
                router.notifyLibraryMutation()
            }
        }
    }

    ProvideTvScrollPivot(parentFraction = 0.24f, isHeroFocused = { heroFocusedRef[0] }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(bottom = LuneSpacing.bottomSafePadding),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // ── Full-Bleed Hero (no side poster box, no uppercase eyebrow) ───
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
                    contentDescription = item.title,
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
                    if (item.kind == "episode" && !item.seriesTitle.isNullOrBlank()) {
                        val code = LuneFormat.episodeCode(item.seasonNumber, item.episodeNumber, item.absoluteEpisodeNumber)
                        val crumb = listOfNotNull(code, item.seriesTitle).joinToString(" · ")
                        LuneGlassButton(
                            text = crumb,
                            onArtwork = true,
                            onClick = {
                                router.navigate(AppDestination.SeriesDetail(item.libraryId, item.seriesTitle!!))
                            },
                        )
                    }

                    Text(
                        text = item.title,
                        color = colors.onMedia,
                        style = LuneDetailTitle.style(item.title),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    // Ratings + MetaLine + quiet static spec chips (never Lunar Blue on static facts)
                    val ratingItems = ratingBadges(item.rating, item.ratingVotes, item.externalRatings, item.kind == "episode")
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (ratingItems.isNotEmpty()) LuneRatingBadgesRow(items = ratingItems, onArtwork = true)
                        item.contentRating?.takeIf { it.isNotBlank() }?.let { LuneChip(it, onArtwork = true) }
                        LuneMetaLine(
                            parts = listOf(
                                item.year?.toString(),
                                LuneFormat.formatDuration(item.durationMs).takeIf { it.isNotEmpty() },
                                item.edition?.trim()?.takeIf { it.isNotEmpty() },
                            ),
                            onArtwork = true,
                        )
                        LuneFormat.formatResolution(item.videoWidth, item.videoHeight)?.let { LuneChip(it, onArtwork = true) }
                        LuneFormat.formatHdr(item.videoHdr)?.let { LuneChip(it, onArtwork = true) }
                        LuneFormat.formatChannels(item.audioChannels)?.let { LuneChip(it, onArtwork = true) }
                        if (item.dualAudio == true) LuneChip("Dual audio", onArtwork = true)
                    }

                    if (!item.overview.isNullOrBlank()) {
                        Text(
                            text = item.overview!!,
                            color = colors.onMedia.copy(alpha = 0.80f),
                            style = LuneFont.body,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    // 4-pill action bar (Play/Resume, Watch Together, My List, More)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val playLabel = if (hasResume) {
                            "Resume · ${LuneFormat.formatTimecode(item.progress?.positionMs ?: 0L)}"
                        } else {
                            "Play"
                        }
                        LunePrimaryButton(
                            text = playLabel,
                            icon = Icons.Filled.PlayArrow,
                            onArtwork = true,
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

                        LuneGlassButton(
                            text = if (item.inWatchlist) "In My List" else "My List",
                            icon = if (item.inWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            active = item.inWatchlist,
                            onArtwork = true,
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

                        LuneGlassButton(
                            text = "More",
                            icon = Icons.Filled.MoreHoriz,
                            onArtwork = true,
                            onClick = { showMoreDialog = true },
                        )
                    }

                    togetherError?.let {
                        Text(it, color = colors.danger, style = LuneFont.cardSubtitle)
                    }
                }
            }

            // ── Detail Tab Strip & Active Tab Panel ──────────────────────────
            DetailTabStrip(
                tabs = availableTabs,
                selectedTab = currentTab,
                onSelectTab = { selectedTab = it },
            )

            when (currentTab) {
                DetailTab.EPISODES -> {
                    ProvideTvScrollPivot(parentFraction = 0.06f) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                        ) {
                            items(seasonEpisodes, key = { it.item.id }) { ep ->
                                val isCurrent = ep.item.id == item.id
                                EpisodeCard(
                                    episode = ep,
                                    fallbackBackdropUrl = item.backdropUrl,
                                    isCurrent = isCurrent,
                                    onClick = {
                                        if (!isCurrent) router.navigate(AppDestination.ItemDetail(ep.item.id))
                                    },
                                    onLongClick = { episodeMenuTarget = ep },
                                    onFocusChange = { focused ->
                                        if (focused) {
                                            focusedEpisodeBackdrop = if (isCurrent) null else (ep.item.backdropUrl ?: ep.item.posterUrl)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                DetailTab.CHAPTERS -> {
                    ProvideTvScrollPivot(parentFraction = 0.06f) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                        ) {
                            items(item.chapters, key = { it.index }) { ch ->
                                LuneBackdropCard(
                                    title = ch.title?.takeIf { it.isNotBlank() } ?: "Chapter ${ch.index + 1}",
                                    subtitle = LuneFormat.formatTimecode(ch.startMs),
                                    imageUrl = ch.thumbnailUrl ?: item.backdropUrl,
                                    width = 196.dp,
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

                DetailTab.CAST -> {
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

                DetailTab.SIMILAR -> {
                    ProvideTvScrollPivot(parentFraction = 0.06f) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(LuneSpacing.cardSpacing),
                        ) {
                            items(similar.series, key = { it.stableId }) { s ->
                                LunePosterCard(
                                    title = s.title,
                                    subtitle = LuneFormat.cardSubtitle(s),
                                    posterUrl = s.posterUrl,
                                    enabledBadges = enabledBadges,
                                    badgeData = PosterBadgeData.of(s),
                                    onClick = { router.navigate(AppDestination.SeriesDetail(s.libraryId, s.title)) },
                                )
                            }
                            items(similar.items, key = { it.id }) { m ->
                                LunePosterCard(
                                    title = LuneFormat.cardTitle(m),
                                    subtitle = LuneFormat.cardSubtitle(m),
                                    posterUrl = m.posterUrl,
                                    enabledBadges = enabledBadges,
                                    badgeData = PosterBadgeData.of(m),
                                    onClick = { router.navigate(AppDestination.ItemDetail(m.id)) },
                                )
                            }
                        }
                    }
                }

                DetailTab.DETAILS -> {
                    DetailMetadataTabContent(
                        genres = item.genres,
                        studios = item.studios,
                        collections = if (authSession.collectionsEnabled) item.collections else emptyList(),
                        router = router,
                        item = item,
                    )
                }
            }
        }
    }

    // ── More Actions Sheet ───────────────────────────────────────────────────
    if (showMoreDialog) {
        val actions = buildList {
            if (hasResume) {
                add(
                    AlertAction("Start over") {
                        showMoreDialog = false
                        router.startPlayback(
                            PlaybackLaunchRequest(
                                itemId = item.id,
                                startPositionMs = 0L,
                                audioStreamIndex = selectedAudioIdx,
                                subtitleId = selectedSubtitleId,
                            )
                        )
                    }
                )
            }
            if (item.versions.size >= 2) {
                add(
                    AlertAction("Version · ${currentVersionButtonTitle(item)}") {
                        showMoreDialog = false
                        showVersionPicker = true
                    }
                )
            }
            if (item.audioTracks.isNotEmpty() || item.subtitles.isNotEmpty()) {
                add(
                    AlertAction("Audio & subtitles") {
                        showMoreDialog = false
                        showTracksDialog = true
                    }
                )
            }
            add(
                AlertAction(if (item.isFavorite) "Remove from favorites" else "Add to favorites") {
                    showMoreDialog = false
                    toggleFavorite()
                }
            )
            add(
                AlertAction(if (isWatched) "Mark unwatched" else "Mark watched") {
                    showMoreDialog = false
                    toggleWatched()
                }
            )
            add(AlertAction("Cancel") { showMoreDialog = false })
        }
        LuneAlert(
            title = item.title,
            message = null,
            actions = actions,
            onDismiss = { showMoreDialog = false },
        )
    }

    // ── Version Picker ───────────────────────────────────────────────────────
    if (showVersionPicker) {
        LuneAlert(
            title = "Select version",
            message = null,
            onDismiss = { showVersionPicker = false },
            actions = item.versions.map { version ->
                AlertAction(versionOptionLabel(version), primary = version.id == item.id) {
                    showVersionPicker = false
                    if (version.id != currentItemId) {
                        selectedAudioIdx = null
                        selectedSubtitleId = null
                        currentItemId = version.id
                    }
                }
            } + AlertAction("Cancel") { showVersionPicker = false },
        )
    }

    // ── Audio & Subtitles Modal Sheet ────────────────────────────────────────
    if (showTracksDialog) {
        ItemTracksDialog(
            audioTracks = item.audioTracks,
            subtitles = item.subtitles,
            selectedAudioIdx = selectedAudioIdx,
            selectedSubtitleId = selectedSubtitleId,
            onSelectAudio = { selectedAudioIdx = it },
            onSelectSubtitle = { selectedSubtitleId = it },
            onDismiss = { showTracksDialog = false },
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

@Composable
private fun ItemTracksDialog(
    audioTracks: List<AudioTrackDTO>,
    subtitles: List<SubtitleStreamDTO>,
    selectedAudioIdx: Int?,
    selectedSubtitleId: String?,
    onSelectAudio: (Int) -> Unit,
    onSelectSubtitle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val shape = RoundedCornerShape(LuneRadius.lg)
    val effectiveAudio = selectedAudioIdx
        ?: audioTracks.firstOrNull { it.isDefault == true }?.index
        ?: audioTracks.firstOrNull()?.index
    val isSubOff = selectedSubtitleId == PlaybackLaunchRequest.SUBTITLES_OFF_ID || selectedSubtitleId == null

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 380.dp, max = 560.dp)
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.hairline, shape)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Audio & subtitles", color = colors.inkStrong, style = LuneFont.sectionTitle)

            if (audioTracks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Audio", color = colors.inkSecondary, style = LuneFont.meta)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                    ) {
                        items(audioTracks, key = { it.index }) { track ->
                            val isSelected = effectiveAudio == track.index
                            LuneGlassButton(
                                text = LuneFormat.audioTrackLabel(track),
                                icon = if (isSelected) Icons.Filled.Check else null,
                                active = isSelected,
                                onClick = { onSelectAudio(track.index) },
                            )
                        }
                    }
                }
            }

            if (subtitles.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Subtitles", color = colors.inkSecondary, style = LuneFont.meta)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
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
                            val subId = sub.index.toString()
                            val isSelected = selectedSubtitleId == subId
                            LuneGlassButton(
                                text = LuneFormat.subtitleTrackLabel(sub),
                                icon = if (isSelected) Icons.Filled.Check else null,
                                active = isSelected,
                                onClick = { onSelectSubtitle(subId) },
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                LunePrimaryButton(text = "Done", onClick = onDismiss)
            }
        }
    }
}

private fun currentVersionButtonTitle(item: MediaItemDetailDTO): String {
    val active = item.versions.firstOrNull { it.id == item.id }
    val label = active?.let { versionShortLabel(it) }
    return if (!label.isNullOrBlank()) "$label (${item.versions.size})" else "${item.versions.size} versions"
}

private fun versionShortLabel(v: MediaVersionDTO): String = listOfNotNull(
    v.edition?.trim()?.takeIf { it.isNotEmpty() },
    LuneFormat.formatResolution(v.videoWidth, v.videoHeight),
    LuneFormat.formatHdr(v.videoHdr),
).joinToString(" · ").ifEmpty { "Version" }

private fun versionOptionLabel(v: MediaVersionDTO): String = listOfNotNull(
    v.edition?.trim()?.takeIf { it.isNotEmpty() },
    LuneFormat.formatResolution(v.videoWidth, v.videoHeight),
    LuneFormat.formatHdr(v.videoHdr),
    v.videoCodec?.uppercase(),
    LuneFormat.formatBitrate(v.bitrate ?: 0L).takeIf { it.isNotEmpty() },
    LuneFormat.formatFileSize(v.fileSize ?: 0L).takeIf { it.isNotEmpty() },
).joinToString(" · ").ifEmpty { "Version" }
