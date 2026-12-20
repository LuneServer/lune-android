package dev.luneserver.lune.tv

import dev.luneserver.lune.core.network.models.AnnotatedDiscoverItem
import dev.luneserver.lune.core.network.models.ContinueWatchingItemDTO
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.MediaRequestDTO
import dev.luneserver.lune.core.network.models.NextUpItemDTO
import dev.luneserver.lune.core.network.models.ProgressDTO
import dev.luneserver.lune.tv.navigation.AppDestination
import dev.luneserver.lune.tv.requests.DiscoverDateFilter
import dev.luneserver.lune.tv.requests.DiscoverFilterState
import dev.luneserver.lune.tv.requests.RequestsBrowseModel
import dev.luneserver.lune.tv.requests.RequestsFormat
import dev.luneserver.lune.tv.requests.RequestsSectionTab
import dev.luneserver.lune.tv.watchnext.WatchNextSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TvParityTests {
    private fun item(id: String, kind: String = "movie", series: String? = null, lib: String = "lib") =
        MediaItemSummaryDTO(id = id, libraryId = lib, kind = kind, title = "T$id", seriesTitle = series)

    private fun discover(tmdb: Int, inLibrary: Boolean = false, status: String? = null, requestId: String? = null) =
        AnnotatedDiscoverItem(
            mediaType = "movie",
            tmdbId = tmdb,
            title = "Movie $tmdb",
            year = 2024,
            inLibrary = inLibrary,
            requestStatus = status,
            requestId = requestId,
        )

    // ── Requests ──

    @Test
    fun dateFilterParams() {
        val today = LocalDate.of(2026, 3, 31)
        assertNull(DiscoverDateFilter.Any.dateRangeParams(today))
        assertNull(DiscoverDateFilter.Year(2020).dateRangeParams(today))
        assertEquals(2020, DiscoverDateFilter.Year(2020).yearParam)
        assertEquals("1990-01-01" to "1999-12-31", DiscoverDateFilter.Decade(1990).dateRangeParams(today))
        assertEquals("2025-12-31" to "2026-03-31", DiscoverDateFilter.Last90Days.dateRangeParams(today))
        assertEquals("1990s", DiscoverDateFilter.Decade(1990).label)
    }

    @Test
    fun filterStateActiveFlags() {
        assertFalse(DiscoverFilterState().hasActiveFilters)
        assertTrue(DiscoverFilterState(minRating = 7).hasActiveFilters)
        assertTrue(DiscoverFilterState(dateFilter = DiscoverDateFilter.Last90Days).hasActiveFilters)
    }

    @Test
    fun switchingTabDropsUnavailableGenre() {
        val model = RequestsBrowseModel()
        model.filters = model.filters.copy(genreId = 28) // Action: movies only
        model.selectTab(RequestsSectionTab.TV)
        assertNull(model.filters.genreId)
        model.filters = model.filters.copy(genreId = 35) // Comedy: both
        model.selectTab(RequestsSectionTab.MOVIES)
        assertEquals(35, model.filters.genreId)
    }

    @Test
    fun tabsAndPendingBadge() {
        val model = RequestsBrowseModel()
        assertFalse(RequestsSectionTab.ALL_REQUESTS in model.availableTabs(isAdmin = false))
        assertTrue(RequestsSectionTab.ALL_REQUESTS in model.availableTabs(isAdmin = true))
        model.applyCreatedRequest(MediaRequestDTO(id = "r1", title = "x", status = "pending", tmdbId = 1, mediaType = "movie"))
        assertEquals("My Requests (1)", model.tabLabel(RequestsSectionTab.MY_REQUESTS, isAdmin = false))
        assertEquals("My Requests", model.tabLabel(RequestsSectionTab.MY_REQUESTS, isAdmin = true))
        assertEquals("All Requests (1)", model.tabLabel(RequestsSectionTab.ALL_REQUESTS, isAdmin = true))
    }

    @Test
    fun cardLabels() {
        assertEquals("2024 · In Library", RequestsFormat.discoverSubtitle(discover(1, inLibrary = true)))
        assertEquals("2024 · Approved", RequestsFormat.discoverSubtitle(discover(1, status = "processing")))
        assertEquals("2024 · Requested", RequestsFormat.discoverSubtitle(discover(1, status = "pending")))
        assertEquals("Movie", RequestsFormat.typeBadge(discover(1)).text)
        assertEquals("Anime", RequestsFormat.typeBadge(discover(1).copy(isAnime = true, mediaType = "tv")).text)
        val req = MediaRequestDTO(id = "r", title = "x", year = 2023, displayName = "Sam", mediaType = "tv")
        assertEquals("2023 · Series", RequestsFormat.requestSubtitle(req, showsRequester = false))
        assertEquals("2023 · Sam", RequestsFormat.requestSubtitle(req, showsRequester = true))
        assertEquals(
            AppDestination.SeriesDetail("lib", "Show"),
            RequestsFormat.libraryDestination(discover(1).copy(libraryId = "lib", librarySeriesTitle = "Show", libraryItemId = "i")),
        )
        assertEquals(AppDestination.ItemDetail("i"), RequestsFormat.libraryDestination(discover(1).copy(libraryItemId = "i")))
        assertFalse(RequestsFormat.showsOriginalTitle(discover(1).copy(originalTitle = "movie 1")))
        assertTrue(RequestsFormat.showsOriginalTitle(discover(1).copy(originalTitle = "Película")))
    }

    // ── Watch Next ──

    @Test
    fun watchNextCombinedOrderAndCap() {
        val cw = (1..10).map { i ->
            ContinueWatchingItemDTO(item(i.toString()), ProgressDTO(positionMs = 1_000, durationMs = 10_000, lastPlayedAt = "2026-01-%02dT00:00:00Z".format(i)))
        }
        val nu = (11..20).map { i ->
            NextUpItemDTO(item(i.toString(), kind = "episode", series = "S$i"), lastPlayedAt = "2025-12-01T00:00:00Z")
        }
        val combined = WatchNextSync.buildEntries(cw, nu, combineNextUp = true)
        assertEquals(WatchNextSync.MAX_ITEMS, combined.size)

        val separate = WatchNextSync.buildEntries(cw, nu, combineNextUp = false)
        assertEquals(20, separate.size)
        assertTrue(separate.take(10).none { it.isNextUp })
        assertTrue(separate.drop(10).all { it.isNextUp })
    }

    @Test
    fun watchNextArtworkCacheFilenameIncludesWidthBucket() {
        val path = "/api/v1/items/abc/artwork/backdrop?v=123"
        val file720 = WatchNextSync.artworkCacheFilename(path, 720)
        val file1280 = WatchNextSync.artworkCacheFilename(path, 1280)
        val safeName = Regex("^[a-f0-9]{16,64}\\.jpg$")
        assertTrue(safeName.matches(file720))
        assertTrue(safeName.matches(file1280))
        assertTrue(file720 != file1280)
    }
}
