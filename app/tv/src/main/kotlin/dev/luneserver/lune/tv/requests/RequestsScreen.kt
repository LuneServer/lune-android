package dev.luneserver.lune.tv.requests

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.models.AnnotatedDiscoverItem
import dev.luneserver.lune.core.network.models.DiscoverQuery
import dev.luneserver.lune.core.network.models.MediaRequestDTO
import dev.luneserver.lune.core.ui.brand.LuneHorizonMark
import dev.luneserver.lune.core.ui.components.LuneArtworkImage
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LuneHeroScrim
import dev.luneserver.lune.core.ui.components.LuneMetaLine
import dev.luneserver.lune.core.ui.components.LunePillBadge
import dev.luneserver.lune.core.ui.components.LuneStatusDot
import dev.luneserver.lune.core.ui.components.LuneStatusTone
import dev.luneserver.lune.core.ui.components.LunePosterCard
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.components.LuneRatingBadgesRow
import dev.luneserver.lune.core.ui.components.ratingBadges
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.LunePickerDialog
import dev.luneserver.lune.tv.common.PickerOption
import dev.luneserver.lune.tv.common.TvInputField
import dev.luneserver.lune.tv.navigation.AppRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class DiscoverPicker { SORT, GENRE, YEAR, SCORE, LANGUAGE }

/**
 * Media Requests & TMDB Discover (port of tvOS `RequestsView`). Shown only when requests are enabled
 * on the server and the user may request.
 */
@Composable
fun RequestsScreen(
    authSession: AuthSession,
    router: AppRouter,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val model = remember { RequestsBrowseModel() }
    val isAdmin = authSession.currentUser?.isAdmin == true
    val ratingSource = authSession.primaryRatingSource

    var showSearch by remember { mutableStateOf(false) }
    var selectedDiscover by remember { mutableStateOf<AnnotatedDiscoverItem?>(null) }
    var selectedRequest by remember { mutableStateOf<MediaRequestDTO?>(null) }
    var picker by remember { mutableStateOf<DiscoverPicker?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(model.activeTab, model.filters, ratingSource, reloadNonce) {
        model.loadCurrentTab(authSession.client)
    }
    LaunchedEffect(model.hideInLibrary) {
        if (model.hideInLibrary && model.activeTab.isDiscover && model.visibleDiscoverItems.isEmpty() && model.hasMoreDiscoverPages) {
            model.loadNextPageIfNeeded(authSession.client)
        }
    }

    val fullSpan: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan) = { GridItemSpan(maxLineSpan) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(6),
        contentPadding = PaddingValues(start = LuneSpacing.screenHorizontal, end = LuneSpacing.screenHorizontal, top = 20.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        // ── Section tabs + Search ──
        item(key = "tabs", span = fullSpan) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(model.availableTabs(isAdmin), key = { it.wire }) { tab ->
                    LuneGlassButton(
                        text = model.tabLabel(tab, isAdmin),
                        active = model.activeTab == tab,
                        onClick = { model.selectTab(tab) },
                    )
                }
                item(key = "search") {
                    LuneGlassButton(
                        text = "Search",
                        icon = Icons.Filled.Search,
                        onClick = { showSearch = true },
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }

        // ── Discover filter bar ──
        if (model.activeTab.isDiscover) {
            item(key = "filters", span = fullSpan) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    item {
                        LuneGlassButton(
                            text = model.filters.sort.label,
                            icon = Icons.AutoMirrored.Filled.Sort,
                            active = model.filters.sort != DiscoverSortOption.POPULARITY,
                            onClick = { picker = DiscoverPicker.SORT },
                        )
                    }
                    item {
                        LuneGlassButton(
                            text = model.selectedGenreName ?: "Genre",
                            icon = Icons.Filled.Sell,
                            active = model.filters.genreId != null,
                            onClick = { picker = DiscoverPicker.GENRE },
                        )
                    }
                    item {
                        LuneGlassButton(
                            text = model.filters.dateFilter.label,
                            icon = Icons.Filled.CalendarMonth,
                            active = model.filters.dateFilter != DiscoverDateFilter.Any,
                            onClick = { picker = DiscoverPicker.YEAR },
                        )
                    }
                    item {
                        LuneGlassButton(
                            text = model.filters.minRating?.let { ratingSource.minimumScoreLabel(it) } ?: "Score",
                            icon = Icons.Filled.Star,
                            active = model.filters.minRating != null,
                            onClick = { picker = DiscoverPicker.SCORE },
                        )
                    }
                    item {
                        LuneGlassButton(
                            text = model.selectedLanguageLabel ?: "Language",
                            icon = Icons.Filled.Language,
                            active = model.filters.language != null,
                            onClick = { picker = DiscoverPicker.LANGUAGE },
                        )
                    }
                    item {
                        LuneGlassButton(
                            text = "Not in Library",
                            icon = if (model.hideInLibrary) Icons.Filled.CheckCircle else Icons.Filled.FilterList,
                            active = model.hideInLibrary,
                            onClick = { model.hideInLibrary = !model.hideInLibrary },
                        )
                    }
                    if (model.hasAnyDiscoverFilter) {
                        item {
                            LuneGlassButton(text = "Clear", icon = Icons.Filled.Close, onClick = { model.clearFilters() })
                        }
                    }
                }
            }
        }

        val error = model.errorMessage
        if (error != null && model.discoverItems.isEmpty() && model.requestsList.isEmpty()) {
            item(key = "error", span = fullSpan) {
                RequestsErrorState(error) { reloadNonce++ }
            }
        } else if (model.activeTab.isDiscover) {
            val visible = model.visibleDiscoverItems
            if ((model.isLoadingDiscover || model.isLoadingMore) && visible.isEmpty()) {
                item(key = "loading", span = fullSpan) { RequestsLoadingState("Discovering titles…") }
            } else if (visible.isEmpty()) {
                val (title, message) = model.discoverEmptyState
                item(key = "empty", span = fullSpan) { RequestsEmptyState(title, message) }
            } else {
                val prefetch = model.prefetchIds
                items(visible, key = { it.stableId }) { item ->
                    LunePosterCard(
                        title = item.title,
                        subtitle = RequestsFormat.discoverSubtitle(item),
                        posterUrl = item.posterUrl,
                        labelBadges = listOf(RequestsFormat.typeBadge(item)),
                        trailingRating = RequestsFormat.ratingData(item),
                        watched = item.inLibrary,
                        onClick = { selectedDiscover = item },
                        onFocusChange = { focused ->
                            if (focused && item.stableId in prefetch) {
                                scope.launch { model.loadNextPageIfNeeded(authSession.client) }
                            }
                        },
                    )
                }
                if (model.hasMoreDiscoverPages) {
                    item(key = "footer", span = fullSpan) {
                        Box(modifier = Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                color = colors.inkSecondary,
                                modifier = Modifier.size(22.dp).alpha(if (model.isLoadingMore) 1f else 0f),
                            )
                        }
                    }
                }
            }
        } else {
            if (model.isLoadingRequests && model.requestsList.isEmpty()) {
                item(key = "loading", span = fullSpan) { RequestsLoadingState("Loading requests…") }
            } else if (model.requestsList.isEmpty()) {
                item(key = "empty", span = fullSpan) {
                    RequestsEmptyState(
                        model.requestsEmptyTitle,
                        "Browse Trending, Movies, TV Shows, or Anime above to request titles for your server.",
                    )
                }
            } else {
                items(model.requestsList, key = { it.id }) { req ->
                    LunePosterCard(
                        title = req.title,
                        subtitle = RequestsFormat.requestSubtitle(req, showsRequester = model.activeTab == RequestsSectionTab.ALL_REQUESTS),
                        posterUrl = req.posterUrl,
                        labelBadges = listOf(RequestsFormat.statusBadge(req.status)),
                        onClick = { selectedRequest = req },
                    )
                }
            }
        }
    }

    // ── Filter pickers ──
    when (picker) {
        DiscoverPicker.SORT -> LunePickerDialog(
            title = "Sort By",
            options = DiscoverSortOption.entries.map { option ->
                PickerOption(option.label, model.filters.sort == option) { model.filters = model.filters.copy(sort = option) }
            },
            onDismiss = { picker = null },
        )
        DiscoverPicker.GENRE -> LunePickerDialog(
            title = "Genre",
            options = listOf(PickerOption("All Genres", model.filters.genreId == null) { model.filters = model.filters.copy(genreId = null) }) +
                model.availableGenres.map { genre ->
                    PickerOption(genre.name, model.filters.genreId == genre.id) { model.filters = model.filters.copy(genreId = genre.id) }
                },
            onDismiss = { picker = null },
        )
        DiscoverPicker.YEAR -> {
            val current = model.filters.dateFilter
            fun set(value: DiscoverDateFilter) {
                model.filters = model.filters.copy(dateFilter = value)
            }
            LunePickerDialog(
                title = "Year",
                options = buildList {
                    add(PickerOption("Any Year", current == DiscoverDateFilter.Any) { set(DiscoverDateFilter.Any) })
                    add(PickerOption("Last 90 Days", current == DiscoverDateFilter.Last90Days) { set(DiscoverDateFilter.Last90Days) })
                    DiscoverFilterCatalog.decades.forEach { d ->
                        add(PickerOption("${d}s", current == DiscoverDateFilter.Decade(d)) { set(DiscoverDateFilter.Decade(d)) })
                    }
                    DiscoverFilterCatalog.years.forEach { y ->
                        add(PickerOption(y.toString(), current == DiscoverDateFilter.Year(y)) { set(DiscoverDateFilter.Year(y)) })
                    }
                },
                onDismiss = { picker = null },
            )
        }
        DiscoverPicker.SCORE -> LunePickerDialog(
            title = "Minimum Score",
            options = listOf(PickerOption("Any Score", model.filters.minRating == null) { model.filters = model.filters.copy(minRating = null) }) +
                listOf(7, 8, 9).map { minimum ->
                    PickerOption(ratingSource.minimumScoreLabel(minimum), model.filters.minRating == minimum) {
                        model.filters = model.filters.copy(minRating = minimum)
                    }
                },
            onDismiss = { picker = null },
        )
        DiscoverPicker.LANGUAGE -> LunePickerDialog(
            title = "Language",
            options = listOf(PickerOption("Any Language", model.filters.language == null) { model.filters = model.filters.copy(language = null) }) +
                DiscoverFilterCatalog.languages.map { lang ->
                    PickerOption(lang.label, model.filters.language == lang.code) { model.filters = model.filters.copy(language = lang.code) }
                },
            onDismiss = { picker = null },
        )
        null -> Unit
    }

    if (showSearch) {
        RequestSearchSheet(
            authSession = authSession,
            onSelect = { item ->
                showSearch = false
                selectedDiscover = item
            },
            onDismiss = { showSearch = false },
        )
    }

    selectedDiscover?.let { item ->
        RequestDiscoverSheet(
            authSession = authSession,
            item = item,
            onOpenInLibrary = { destination ->
                selectedDiscover = null
                router.navigate(destination)
            },
            onRequestCreated = { created ->
                model.applyCreatedRequest(created)
                selectedDiscover = model.currentItem(item) ?: item.copy(requestId = created.id, requestStatus = created.status)
            },
            onRequestCancelled = { id -> model.applyCancelledRequest(id) },
            onDismiss = { selectedDiscover = null },
        )
    }

    selectedRequest?.let { req ->
        ExistingRequestSheet(
            authSession = authSession,
            request = req,
            canDelete = req.status == "pending" || isAdmin,
            onDeleted = { id ->
                selectedRequest = null
                model.applyCancelledRequest(id)
            },
            onDismiss = { selectedRequest = null },
        )
    }
}

// ── States ───────────────────────────────────────────────────────────────────

@Composable
private fun RequestsLoadingState(message: String) {
    val colors = LuneThemeTokens.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CircularProgressIndicator(color = colors.inkSecondary)
        Text(message, color = colors.inkSecondary, style = LuneFont.cardSubtitle)
    }
}

@Composable
private fun RequestsEmptyState(title: String, message: String) {
    val colors = LuneThemeTokens.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 50.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LuneHorizonMark(size = 28.dp)
        Text(title, color = colors.ink, style = LuneFont.sectionTitle)
        Text(
            message,
            color = colors.inkSecondary,
            style = LuneFont.body,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp),
        )
    }
}

@Composable
private fun RequestsErrorState(message: String, onRetry: () -> Unit) {
    val colors = LuneThemeTokens.colors
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .clip(RoundedCornerShape(LuneRadius.lg))
                .background(colors.surface)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.warning, modifier = Modifier.size(22.dp))
            Text(message, color = colors.ink, style = LuneFont.body, textAlign = TextAlign.Center)
            LunePrimaryButton(text = "Try Again", icon = Icons.Filled.Refresh, onClick = onRetry)
        }
    }
}

// ── Request Confirmation Sheet ───────────────────────────────────────────────

@Composable
private fun RequestDiscoverSheet(
    authSession: AuthSession,
    item: AnnotatedDiscoverItem,
    onOpenInLibrary: (dev.luneserver.lune.tv.navigation.AppDestination) -> Unit,
    onRequestCreated: (MediaRequestDTO) -> Unit,
    onRequestCancelled: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var currentStatus by remember(item.stableId) { mutableStateOf(item.requestStatus) }
    var currentRequestId by remember(item.stableId) { mutableStateOf(item.requestId) }
    val primaryFocus = remember { FocusRequester() }
    val libraryDestination = RequestsFormat.libraryDestination(item)

    FullScreenSheet(onDismiss = onDismiss) {
        val backdropWidth = LocalConfiguration.current.screenWidthDp.dp
        Box(modifier = Modifier.fillMaxSize().background(colors.canvas)) {
            val backdrop = item.backdropUrl ?: item.posterUrl
            if (backdrop != null) {
                LuneArtworkImage(
                    pathOrUrl = backdrop,
                    contentDescription = null,
                    targetWidth = backdropWidth,
                    modifier = Modifier.fillMaxSize().alpha(0.35f),
                    showWatermarkFallback = false,
                )
                LuneHeroScrim()
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 50.dp, vertical = 30.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                LuneArtworkImage(
                    pathOrUrl = item.posterUrl,
                    contentDescription = item.title,
                    targetWidth = 150.dp,
                    modifier = Modifier
                        .width(150.dp)
                        .height(225.dp)
                        .clip(RoundedCornerShape(LuneRadius.md)),
                )
                Column(
                    modifier = Modifier.widthIn(max = 430.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            item.title,
                            color = colors.onMedia,
                            style = LuneFont.heroTitle,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (RequestsFormat.showsOriginalTitle(item)) {
                            Text(item.originalTitle.orEmpty(), color = colors.onMedia.copy(alpha = 0.72f), fontSize = 12.sp, maxLines = 1)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LuneMetaLine(
                            parts = listOf(
                                RequestsFormat.typeBadge(item).text,
                                item.year?.takeIf { it > 0 }?.toString(),
                            ),
                            onArtwork = true,
                        )
                        LuneRatingBadgesRow(ratingBadges(item.rating, item.ratingVotes, item.externalRatings, false), onArtwork = true)
                        if (item.inLibrary) {
                            LuneStatusDot(label = "In library", tone = LuneStatusTone.HEALTHY, onArtwork = true)
                        } else if (!currentStatus.isNullOrEmpty()) {
                            LuneStatusDot(
                                label = currentStatus!!.replaceFirstChar { it.uppercase() },
                                tone = requestStatusTone(currentStatus!!),
                                onArtwork = true,
                            )
                        }
                    }
                    item.overview?.trim()?.takeIf { it.isNotEmpty() }?.let { ScrollingOverviewText(it) }
                    errorMessage?.let { Text(it, color = colors.danger, fontSize = 11.sp, fontWeight = FontWeight.Medium) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        when {
                            item.inLibrary && libraryDestination != null -> LunePrimaryButton(
                                text = "Open in library",
                                icon = Icons.Filled.PlayArrow,
                                onArtwork = true,
                                onClick = { onOpenInLibrary(libraryDestination) },
                                modifier = Modifier.focusRequester(primaryFocus),
                            )
                            currentStatus == null -> LunePrimaryButton(
                                text = if (isSubmitting) "Requesting…" else "Request title",
                                icon = Icons.Filled.Add,
                                onArtwork = true,
                                enabled = !isSubmitting,
                                onClick = {
                                    scope.launch {
                                        isSubmitting = true
                                        errorMessage = null
                                        try {
                                            val created = authSession.client.createRequest(item.mediaType, item.tmdbId, item.isAnime)
                                            currentStatus = created.status
                                            currentRequestId = created.id
                                            onRequestCreated(created)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            errorMessage = e.message ?: "Couldn't request this title."
                                        } finally {
                                            isSubmitting = false
                                        }
                                    }
                                },
                                modifier = Modifier.focusRequester(primaryFocus),
                            )
                            currentStatus == "pending" && currentRequestId != null -> LuneGlassButton(
                                text = if (isSubmitting) "Cancelling…" else "Cancel request",
                                icon = Icons.Filled.Cancel,
                                onArtwork = true,
                                enabled = !isSubmitting,
                                onClick = {
                                    val id = currentRequestId ?: return@LuneGlassButton
                                    scope.launch {
                                        isSubmitting = true
                                        errorMessage = null
                                        try {
                                            authSession.client.deleteRequest(id)
                                            currentStatus = null
                                            currentRequestId = null
                                            onRequestCancelled(id)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            errorMessage = e.message ?: "Couldn't cancel this request."
                                        } finally {
                                            isSubmitting = false
                                        }
                                    }
                                },
                                modifier = Modifier.focusRequester(primaryFocus),
                            )
                        }
                        val closeModifier = if (item.inLibrary && libraryDestination != null || currentStatus == null ||
                            (currentStatus == "pending" && currentRequestId != null)
                        ) {
                            Modifier
                        } else {
                            Modifier.focusRequester(primaryFocus)
                        }
                        LuneGlassButton(text = "Close", onArtwork = true, onClick = onDismiss, modifier = closeModifier)
                    }
                }
            }
        }
    }
    LaunchedEffect(item.stableId, currentStatus) {
        delay(80)
        runCatching { primaryFocus.requestFocus() }
    }
}

// ── Existing Request Detail Sheet ────────────────────────────────────────────

@Composable
private fun ExistingRequestSheet(
    authSession: AuthSession,
    request: MediaRequestDTO,
    canDelete: Boolean,
    onDeleted: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    var isDeleting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val doneFocus = remember { FocusRequester() }

    FullScreenSheet(onDismiss = onDismiss) {
        Box(modifier = Modifier.fillMaxSize().background(colors.canvas)) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 50.dp, vertical = 30.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                LuneArtworkImage(
                    pathOrUrl = request.posterUrl,
                    contentDescription = request.title,
                    targetWidth = 140.dp,
                    modifier = Modifier
                        .width(140.dp)
                        .height(210.dp)
                        .clip(RoundedCornerShape(LuneRadius.md)),
                )
                Column(
                    modifier = Modifier.widthIn(max = 410.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LuneStatusDot(
                        label = request.status.replaceFirstChar { it.uppercase() },
                        tone = requestStatusTone(request.status),
                    )
                    Text(
                        request.title,
                        color = colors.inkStrong,
                        style = LuneFont.heroTitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        request.year?.takeIf { it > 0 }?.let {
                            Text(it.toString(), color = colors.inkSecondary, style = LuneFont.cardSubtitle)
                        }
                        Text("Requested by ${request.displayName}", color = colors.inkSecondary, style = LuneFont.cardSubtitle)
                    }
                    request.statusNote?.takeIf { it.isNotEmpty() }?.let {
                        Text(it, color = colors.warning, style = LuneFont.body)
                    }
                    request.overview?.trim()?.takeIf { it.isNotEmpty() }?.let { ScrollingOverviewText(it) }
                    errorMessage?.let { Text(it, color = colors.danger, fontSize = 11.sp, fontWeight = FontWeight.Medium) }
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (canDelete) {
                            LuneGlassButton(
                                text = if (isDeleting) "Removing…" else "Remove request",
                                icon = Icons.Filled.Delete,
                                enabled = !isDeleting,
                                onClick = {
                                    scope.launch {
                                        isDeleting = true
                                        errorMessage = null
                                        try {
                                            authSession.client.deleteRequest(request.id)
                                            onDeleted(request.id)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            errorMessage = e.message ?: "Couldn't remove this request."
                                        } finally {
                                            isDeleting = false
                                        }
                                    }
                                },
                            )
                        }
                        LunePrimaryButton(text = "Done", onClick = onDismiss, modifier = Modifier.focusRequester(doneFocus))
                    }
                }
            }
        }
    }
    LaunchedEffect(request.id) {
        delay(80)
        runCatching { doneFocus.requestFocus() }
    }
}

// ── Dedicated TMDB Request Search ────────────────────────────────────────────

@Composable
private fun RequestSearchSheet(
    authSession: AuthSession,
    onSelect: (AnnotatedDiscoverItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<AnnotatedDiscoverItem>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val fieldFocus = remember { FocusRequester() }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            results = emptyList()
            hasSearched = false
            errorMessage = null
            return@LaunchedEffect
        }
        delay(350)
        isSearching = true
        errorMessage = null
        try {
            results = authSession.client.discoverRequests(DiscoverQuery(tab = "trending", query = trimmed, page = 1)).results
            hasSearched = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            results = emptyList()
            hasSearched = true
            errorMessage = e.message ?: "Search failed."
        } finally {
            isSearching = false
        }
    }

    FullScreenSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .padding(top = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TvInputField(
                label = "Request a Title",
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .padding(horizontal = LuneSpacing.screenHorizontal)
                    .widthIn(max = 420.dp)
                    .focusRequester(fieldFocus),
            )
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    query.isBlank() -> SearchMessage("Search for a Movie, Show, or Anime", "Type or dictate a title above to request it for your Lune server.")
                    isSearching && results.isEmpty() -> CircularProgressIndicator(color = colors.inkSecondary)
                    errorMessage != null && results.isEmpty() -> SearchMessage("Search Failed", errorMessage)
                    hasSearched && results.isEmpty() -> SearchMessage("No Matches Found", null)
                    else -> LazyVerticalGrid(
                        columns = GridCells.Fixed(6),
                        contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(results, key = { it.stableId }) { item ->
                            LunePosterCard(
                                title = item.title,
                                subtitle = RequestsFormat.discoverSubtitle(item),
                                posterUrl = item.posterUrl,
                                labelBadges = listOf(RequestsFormat.typeBadge(item)),
                                trailingRating = RequestsFormat.ratingData(item),
                                watched = item.inLibrary,
                                onClick = { onSelect(item) },
                            )
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { fieldFocus.requestFocus() }
    }
}

@Composable
private fun SearchMessage(title: String, message: String?) {
    val colors = LuneThemeTokens.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 60.dp),
    ) {
        LuneHorizonMark(size = 26.dp)
        Text(title, color = colors.ink, style = LuneFont.sectionTitle)
        message?.let {
            Text(it, color = colors.inkSecondary, style = LuneFont.body, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 360.dp))
        }
    }
}

// ── Shared sheet pieces ──────────────────────────────────────────────────────

/** Full-screen modal (tvOS `.sheet` / `.fullScreenCover`): traps focus; Back dismisses. */
@Composable
private fun FullScreenSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        content()
    }
}

/**
 * The full overview, scrolling (focusable; D-pad up/down) only when it would not fit, so the header
 * and buttons always stay on screen (tvOS `ScrollingOverviewText`).
 */
@Composable
private fun ScrollingOverviewText(text: String) {
    val colors = LuneThemeTokens.colors
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val canScroll = scroll.maxValue > 0
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .heightIn(max = 150.dp)
            .clip(RoundedCornerShape(LuneRadius.sm))
            .background(if (focused && canScroll) colors.surface.copy(alpha = 0.5f) else androidx.compose.ui.graphics.Color.Transparent)
            .onPreviewKeyEvent { ev ->
                if (!canScroll || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_DOWN -> if (scroll.value < scroll.maxValue) {
                        scope.launch { scroll.animateScrollBy(80f) }
                        true
                    } else {
                        false
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> if (scroll.value > 0) {
                        scope.launch { scroll.animateScrollBy(-80f) }
                        true
                    } else {
                        false
                    }
                    else -> false
                }
            }
            .then(
                if (canScroll) {
                    Modifier
                        .onFocusChanged { focused = it.isFocused }
                        .focusable()
                } else {
                    Modifier
                },
            )
            .verticalScroll(scroll),
    ) {
        Text(text, color = colors.inkSecondary, style = LuneFont.body, modifier = Modifier.padding(4.dp))
    }
}

/** Maps a media request status to a [LuneStatusTone] (Live Blue strictly for active downloads). */
private fun requestStatusTone(status: String): LuneStatusTone = when (status.lowercase()) {
    "downloading", "processing" -> LuneStatusTone.LIVE
    "available" -> LuneStatusTone.HEALTHY
    "declined", "failed" -> LuneStatusTone.DANGER
    "pending" -> LuneStatusTone.WARNING
    else -> LuneStatusTone.IDLE
}

