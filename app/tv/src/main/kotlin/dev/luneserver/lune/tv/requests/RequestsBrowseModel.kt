package dev.luneserver.lune.tv.requests

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.AnnotatedDiscoverItem
import dev.luneserver.lune.core.network.models.DiscoverQuery
import dev.luneserver.lune.core.network.models.MediaRequestDTO
import dev.luneserver.lune.core.ui.components.PosterBadgeData
import dev.luneserver.lune.core.ui.components.PosterLabelBadge
import dev.luneserver.lune.tv.navigation.AppDestination
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.ZoneOffset

// Media Requests & TMDB Discover (port of lune-apple's shared `RequestsBrowseModel.swift`): the
// section tabs, the Discover filter catalog and state, card labels and badges, and the model that
// loads and pages Discover and the request lists.

enum class RequestsSectionTab(val wire: String, val label: String, val isDiscover: Boolean) {
    TRENDING("trending", "Trending", true),
    MOVIES("movies", "Movies", true),
    TV("tv", "TV Shows", true),
    ANIME("anime", "Anime", true),
    MY_REQUESTS("my_requests", "My Requests", false),
    ALL_REQUESTS("all_requests", "All Requests", false),
}

enum class DiscoverSortOption(val wire: String, val label: String) {
    POPULARITY("popularity", "Most Popular"),
    RATING("rating", "Top Rated"),
    NEWEST("newest", "Newest"),
    UPCOMING("upcoming", "Upcoming"),
}

sealed interface DiscoverDateFilter {
    val label: String

    data object Any : DiscoverDateFilter {
        override val label = "Year"
    }

    data object Last90Days : DiscoverDateFilter {
        override val label = "Last 90d"
    }

    data class Decade(val start: Int) : DiscoverDateFilter {
        override val label get() = "${start}s"
    }

    data class Year(val year: Int) : DiscoverDateFilter {
        override val label get() = year.toString()
    }

    val yearParam: Int? get() = (this as? Year)?.year

    fun dateRangeParams(today: LocalDate = LocalDate.now(ZoneOffset.UTC)): Pair<String, String>? = when (this) {
        Any, is Year -> null
        Last90Days -> today.minusDays(90).toString() to today.toString()
        is Decade -> "$start-01-01" to "${start + 9}-12-31"
    }
}

data class DiscoverGenreOption(val id: Int, val name: String)
data class DiscoverLanguageOption(val code: String, val label: String)

object DiscoverFilterCatalog {
    val movieGenres = listOf(
        DiscoverGenreOption(28, "Action"),
        DiscoverGenreOption(12, "Adventure"),
        DiscoverGenreOption(16, "Animation"),
        DiscoverGenreOption(35, "Comedy"),
        DiscoverGenreOption(80, "Crime"),
        DiscoverGenreOption(99, "Documentary"),
        DiscoverGenreOption(18, "Drama"),
        DiscoverGenreOption(10751, "Family"),
        DiscoverGenreOption(14, "Fantasy"),
        DiscoverGenreOption(36, "History"),
        DiscoverGenreOption(27, "Horror"),
        DiscoverGenreOption(10402, "Music"),
        DiscoverGenreOption(9648, "Mystery"),
        DiscoverGenreOption(10749, "Romance"),
        DiscoverGenreOption(878, "Sci-Fi"),
        DiscoverGenreOption(53, "Thriller"),
        DiscoverGenreOption(10752, "War"),
        DiscoverGenreOption(37, "Western"),
    )

    val tvGenres = listOf(
        DiscoverGenreOption(10759, "Action & Adventure"),
        DiscoverGenreOption(16, "Animation"),
        DiscoverGenreOption(35, "Comedy"),
        DiscoverGenreOption(80, "Crime"),
        DiscoverGenreOption(99, "Documentary"),
        DiscoverGenreOption(18, "Drama"),
        DiscoverGenreOption(10751, "Family"),
        DiscoverGenreOption(10762, "Kids"),
        DiscoverGenreOption(9648, "Mystery"),
        DiscoverGenreOption(10765, "Sci-Fi & Fantasy"),
        DiscoverGenreOption(10768, "War & Politics"),
        DiscoverGenreOption(37, "Western"),
    )

    val animeGenres = tvGenres.filter { it.id != 16 }

    val languages = listOf(
        DiscoverLanguageOption("en", "English"),
        DiscoverLanguageOption("ja", "Japanese"),
        DiscoverLanguageOption("ko", "Korean"),
        DiscoverLanguageOption("fr", "French"),
        DiscoverLanguageOption("es", "Spanish"),
        DiscoverLanguageOption("de", "German"),
        DiscoverLanguageOption("zh", "Chinese"),
        DiscoverLanguageOption("it", "Italian"),
    )

    val decades = listOf(2020, 2010, 2000, 1990, 1980)

    val years: List<Int>
        get() {
            val maxYear = LocalDate.now(ZoneOffset.UTC).year + 1
            return (1970..maxOf(1970, maxYear)).reversed().toList()
        }

    fun genres(tab: RequestsSectionTab): List<DiscoverGenreOption> = when (tab) {
        RequestsSectionTab.TV -> tvGenres
        RequestsSectionTab.ANIME -> animeGenres
        else -> movieGenres
    }
}

data class DiscoverFilterState(
    val sort: DiscoverSortOption = DiscoverSortOption.POPULARITY,
    val genreId: Int? = null,
    val dateFilter: DiscoverDateFilter = DiscoverDateFilter.Any,
    val minRating: Int? = null,
    val language: String? = null,
) {
    val hasActiveFilters: Boolean
        get() = sort != DiscoverSortOption.POPULARITY || genreId != null ||
            dateFilter != DiscoverDateFilter.Any || minRating != null || language != null
}

// ── Card Labels & Badges ─────────────────────────────────────────────────────

object RequestsFormat {
    /** "2024 · In Library" / "2024 · Requested". */
    fun discoverSubtitle(item: AnnotatedDiscoverItem): String? {
        val parts = buildList {
            item.year?.takeIf { it > 0 }?.let { add(it.toString()) }
            if (item.inLibrary) {
                add("In Library")
            } else if (!item.requestStatus.isNullOrEmpty()) {
                add(statusLabel(item.requestStatus!!))
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** Top-left media type badge (`Movie`, `Series`, or `Anime`), matching lune-web. */
    fun typeBadge(item: AnnotatedDiscoverItem): PosterLabelBadge = when {
        item.isAnime -> PosterLabelBadge("Anime")
        item.mediaType == "tv" -> PosterLabelBadge("Series")
        else -> PosterLabelBadge("Movie")
    }

    /** Top-right rating chip using the effective rating rule. */
    fun ratingData(item: AnnotatedDiscoverItem) = PosterBadgeData(
        rating = item.rating,
        ratingVotes = item.ratingVotes,
        externalRatings = item.externalRatings,
    )

    fun statusLabel(status: String): String = when (status.lowercase()) {
        "available" -> "Available"
        "approved", "processing" -> "Approved"
        "declined" -> "Declined"
        else -> "Requested"
    }

    fun statusBadge(status: String): PosterLabelBadge = when (status.lowercase()) {
        "available" -> PosterLabelBadge("AVAILABLE")
        "approved", "processing" -> PosterLabelBadge("APPROVED", telemetry = true)
        "declined" -> PosterLabelBadge("DECLINED")
        else -> PosterLabelBadge("REQUESTED", telemetry = true)
    }

    /** "2024 · Movie" on My Requests; "2024 · Requester" on All Requests. */
    fun requestSubtitle(request: MediaRequestDTO, showsRequester: Boolean): String? {
        val parts = buildList {
            request.year?.takeIf { it > 0 }?.let { add(it.toString()) }
            if (showsRequester && request.displayName.isNotEmpty()) {
                add(request.displayName)
            } else {
                add(if (request.isAnime) "Anime" else if (request.mediaType == "tv") "Series" else "Movie")
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** "ANIME" / "TV SERIES" / "MOVIE" eyebrow on the request sheet. */
    fun typeEyebrow(item: AnnotatedDiscoverItem): String =
        if (item.isAnime) "ANIME" else if (item.mediaType == "tv") "TV SERIES" else "MOVIE"

    /** Where "Open in Library" goes for a title the server already has. */
    fun libraryDestination(item: AnnotatedDiscoverItem): AppDestination? {
        val libId = item.libraryId
        val seriesTitle = item.librarySeriesTitle
        if (libId != null && !seriesTitle.isNullOrEmpty()) return AppDestination.SeriesDetail(libId, seriesTitle)
        val itemId = item.libraryItemId
        if (!itemId.isNullOrEmpty()) return AppDestination.ItemDetail(itemId)
        return null
    }

    fun showsOriginalTitle(item: AnnotatedDiscoverItem): Boolean {
        val original = item.originalTitle?.trim().orEmpty()
        return original.isNotEmpty() && !original.equals(item.title, ignoreCase = true)
    }
}

// ── Browse Model ─────────────────────────────────────────────────────────────

/**
 * Discover grid + My / All Requests state: loading, server-driven infinite scroll (following
 * `next_page`), the "Not in Library" filter, and optimistic updates after a request is made or
 * cancelled.
 */
class RequestsBrowseModel {
    var activeTab by mutableStateOf(RequestsSectionTab.TRENDING)
        private set
    var filters by mutableStateOf(DiscoverFilterState())
    var hideInLibrary by mutableStateOf(false)

    var discoverItems by mutableStateOf<List<AnnotatedDiscoverItem>>(emptyList())
        private set
    var requestsList by mutableStateOf<List<MediaRequestDTO>>(emptyList())
        private set
    var pendingCount by mutableIntStateOf(0)
        private set
    var isLoadingDiscover by mutableStateOf(false)
        private set
    var isLoadingMore by mutableStateOf(false)
        private set
    var isLoadingRequests by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var hasMoreDiscoverPages by mutableStateOf(false)
        private set

    /** The server's `next_page` (it can skip pages it already folded into one response). */
    private var nextDiscoverPage = 2

    /** Bumped on every reload so an in-flight page from a previous tab can't append stale results. */
    private var loadGeneration = 0

    fun selectTab(tab: RequestsSectionTab) {
        activeTab = tab
        // A genre the new tab doesn't offer (TV and movie genre IDs differ) is dropped.
        val genreId = filters.genreId
        if (genreId != null && DiscoverFilterCatalog.genres(tab).none { it.id == genreId }) {
            filters = filters.copy(genreId = null)
        }
    }

    fun availableTabs(isAdmin: Boolean): List<RequestsSectionTab> = buildList {
        addAll(listOf(RequestsSectionTab.TRENDING, RequestsSectionTab.MOVIES, RequestsSectionTab.TV, RequestsSectionTab.ANIME, RequestsSectionTab.MY_REQUESTS))
        if (isAdmin) add(RequestsSectionTab.ALL_REQUESTS)
    }

    /** "My Requests (3)": pending requests badge the admin's All Requests or the user's own list. */
    fun tabLabel(tab: RequestsSectionTab, isAdmin: Boolean): String {
        if (pendingCount <= 0) return tab.label
        val badgeTab = if (isAdmin) RequestsSectionTab.ALL_REQUESTS else RequestsSectionTab.MY_REQUESTS
        return if (tab == badgeTab) "${tab.label} ($pendingCount)" else tab.label
    }

    val visibleDiscoverItems: List<AnnotatedDiscoverItem>
        get() = if (hideInLibrary) discoverItems.filter { !it.inLibrary } else discoverItems

    val availableGenres: List<DiscoverGenreOption> get() = DiscoverFilterCatalog.genres(activeTab)

    val selectedGenreName: String?
        get() = filters.genreId?.let { id -> availableGenres.firstOrNull { it.id == id }?.name }

    val selectedLanguageLabel: String?
        get() = filters.language?.let { code -> DiscoverFilterCatalog.languages.firstOrNull { it.code == code }?.label }

    val hasAnyDiscoverFilter: Boolean get() = filters.hasActiveFilters || hideInLibrary

    fun clearFilters() {
        filters = DiscoverFilterState()
        hideInLibrary = false
    }

    /** Empty-state wording for the Discover grid. */
    val discoverEmptyState: Pair<String, String>
        get() = if (hideInLibrary && discoverItems.isNotEmpty()) {
            "Everything Here is in Your Library" to "Turn off \"Not in Library\" to see all matching titles."
        } else {
            "No Titles Found" to if (filters.hasActiveFilters) {
                "Try adjusting or clearing your active filters."
            } else {
                "Try another category or search for a different title."
            }
        }

    val requestsEmptyTitle: String
        get() = if (activeTab == RequestsSectionTab.ALL_REQUESTS) "No Requests Yet" else "You Haven't Requested Anything Yet"

    private fun discoverQuery(tab: String, page: Int): DiscoverQuery {
        val range = filters.dateFilter.dateRangeParams()
        return DiscoverQuery(
            tab = tab,
            page = page,
            sort = filters.sort.takeIf { it != DiscoverSortOption.POPULARITY }?.wire,
            genre = filters.genreId,
            year = filters.dateFilter.yearParam,
            dateFrom = range?.first,
            dateTo = range?.second,
            minRating = filters.minRating?.toDouble(),
            language = filters.language,
        )
    }

    suspend fun loadCurrentTab(client: LuneClient) {
        val generation = ++loadGeneration
        isLoadingMore = false
        errorMessage = null
        val tab = activeTab
        if (tab.isDiscover) {
            isLoadingDiscover = true
            try {
                val result = client.discoverRequests(discoverQuery(tab.wire, 1))
                if (generation != loadGeneration) return
                discoverItems = result.results
                nextDiscoverPage = result.resolvedNextPage(1)
                hasMoreDiscoverPages = result.resolvedHasMore
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation != loadGeneration) return
                errorMessage = e.message ?: "Couldn't load titles."
            }
            if (generation == loadGeneration) {
                isLoadingDiscover = false
                // A short or empty first page (or one that is all in-library under "Not in
                // Library") must not end the list while more pages exist.
                if (visibleDiscoverItems.isEmpty() && hasMoreDiscoverPages) loadNextPageIfNeeded(client)
            }
        } else {
            isLoadingRequests = true
            try {
                val scope = if (tab == RequestsSectionTab.ALL_REQUESTS) "all" else "mine"
                val response = client.listRequests(scope = scope, limit = 100)
                if (generation != loadGeneration) return
                requestsList = response.requests
                pendingCount = response.pendingCount
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation != loadGeneration) return
                errorMessage = e.message ?: "Couldn't load requests."
            } finally {
                if (generation == loadGeneration) isLoadingRequests = false
            }
        }
    }

    /** Call when a card near the end gains focus, or when "Not in Library" hides everything loaded. */
    suspend fun loadNextPageIfNeeded(client: LuneClient) {
        if (!hasMoreDiscoverPages || isLoadingMore || isLoadingDiscover) return
        isLoadingMore = true
        val generation = loadGeneration
        val tab = activeTab.wire
        try {
            // Keep paging until at least one visible card is appended, so short, empty, or
            // all-in-library pages don't stall infinite scroll. Capped per call.
            var fetched = 0
            while (hasMoreDiscoverPages && fetched < MAX_PAGES_PER_LOAD) {
                fetched++
                val requested = nextDiscoverPage
                val result = client.discoverRequests(discoverQuery(tab, requested))
                if (generation != loadGeneration) return
                nextDiscoverPage = result.resolvedNextPage(requested)
                hasMoreDiscoverPages = result.resolvedHasMore
                val existing = discoverItems.map { it.stableId }.toSet()
                val appended = result.results.filter { it.stableId !in existing }
                discoverItems = discoverItems + appended
                val visibleAdded = if (hideInLibrary) appended.filter { !it.inLibrary } else appended
                if (visibleAdded.isNotEmpty()) break
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep existing items on pagination failure; the next focused card retries.
        } finally {
            if (generation == loadGeneration) isLoadingMore = false
        }
    }

    /** Stable ids of the cards whose focus should fetch the next page. */
    val prefetchIds: Set<String>
        get() = visibleDiscoverItems.takeLast(PREFETCH_THRESHOLD).map { it.stableId }.toSet()

    fun applyCreatedRequest(created: MediaRequestDTO) {
        discoverItems = discoverItems.map { item ->
            if (item.tmdbId == created.tmdbId && item.mediaType == created.mediaType) {
                item.copy(requestId = created.id, requestStatus = created.status)
            } else {
                item
            }
        }
        if (created.status == "pending") pendingCount++
    }

    fun applyCancelledRequest(requestId: String) {
        discoverItems = discoverItems.map { item ->
            if (item.requestId == requestId) item.copy(requestId = null, requestStatus = null) else item
        }
        requestsList = requestsList.filterNot { it.id == requestId }
        pendingCount = maxOf(0, pendingCount - 1)
    }

    /** The current copy of a Discover title (after its request state changed). */
    fun currentItem(matching: AnnotatedDiscoverItem): AnnotatedDiscoverItem? =
        discoverItems.firstOrNull { it.stableId == matching.stableId }

    companion object {
        /** Start fetching the next page once a card this close to the end gains focus. */
        const val PREFETCH_THRESHOLD = 12

        /** Most Discover pages one [loadNextPageIfNeeded] call fetches while looking for a visible card. */
        const val MAX_PAGES_PER_LOAD = 10
    }
}
