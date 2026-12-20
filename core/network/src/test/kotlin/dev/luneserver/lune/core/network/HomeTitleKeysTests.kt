package dev.luneserver.lune.core.network

import dev.luneserver.lune.core.network.home.HomeSeenTitles
import dev.luneserver.lune.core.network.home.HomeTitleKeys
import dev.luneserver.lune.core.network.home.HomeUnwatchedPicks
import dev.luneserver.lune.core.network.models.HomeUpNextItem
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.RecentlyAddedEntryDTO
import dev.luneserver.lune.core.network.models.SeriesSummaryDTO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HomeTitleKeysTests {
    private fun movie(id: String, title: String = "Movie $id") =
        MediaItemSummaryDTO(id = id, libraryId = "movies", kind = "movie", title = title)

    private fun episode(id: String, seriesTitle: String) =
        MediaItemSummaryDTO(id = id, libraryId = "shows", kind = "episode", title = "Ep $id", seriesTitle = seriesTitle)

    private fun series(title: String) =
        SeriesSummaryDTO(libraryId = "shows", title = title)

    @Test
    fun dedupeDropsStageAndEarlierShelfDuplicatesIncludingEpisodeToSeries() {
        val stageMovie = movie("m1")
        val stageEpisode = episode("e1", "Andor")
        val watchlistMovie = movie("m2")
        val freshMovie = movie("m3")
        val freshSeries = series("Severance")

        val seen = HomeSeenTitles(
            upNext = listOf(
                HomeUpNextItem(stageMovie, progress = null, lastPlayedAt = "", isNextUp = false),
                HomeUpNextItem(stageEpisode, progress = null, lastPlayedAt = "", isNextUp = true),
            ),
        )

        val result = HomeTitleKeys.dedupeRows(
            seen = seen,
            watchlist = listOf(stageMovie, watchlistMovie),
            recent = listOf(
                listOf(
                    RecentlyAddedEntryDTO(type = "item", item = stageMovie),
                    RecentlyAddedEntryDTO(type = "item", item = watchlistMovie),
                    RecentlyAddedEntryDTO(type = "item", item = freshMovie),
                ),
                listOf(
                    // Same series as stageEpisode → dropped
                    RecentlyAddedEntryDTO(type = "series", series = series("andor")),
                    RecentlyAddedEntryDTO(type = "series", series = freshSeries),
                ),
            ),
        )

        assertEquals(listOf("m2"), result.watchlist.map { it.id })
        assertEquals(listOf("m3"), result.recent[0].mapNotNull { it.item?.id })
        assertEquals(listOf("Severance"), result.recent[1].mapNotNull { it.series?.title })
    }

    @Test
    fun watchlistCappedAtVisibleCountAndExcessDoesNotHideRecentEntries() {
        val wl = (1..20).map { movie("m$it") }
        val result = HomeTitleKeys.dedupeRows(
            seen = HomeSeenTitles(),
            watchlist = wl,
            recent = listOf(listOf(RecentlyAddedEntryDTO(type = "item", item = movie("m18")))),
        )
        assertEquals(HomeTitleKeys.WATCHLIST_VISIBLE_COUNT, result.watchlist.size)
        // m18 wasn't visible in watchlist (capped at 15), so it still appears in Recently Added.
        assertEquals(listOf("m18"), result.recent[0].mapNotNull { it.item?.id })
    }

    @Test
    fun dailyShuffleStableWithinDayAndChangesAcrossDays() {
        val items = (1..20).toList()
        val d1 = LocalDate.of(2026, 4, 10)
        val d2 = LocalDate.of(2026, 4, 11)
        val a = HomeUnwatchedPicks.dailyShuffled(items, d1)
        val b = HomeUnwatchedPicks.dailyShuffled(items, d1)
        val c = HomeUnwatchedPicks.dailyShuffled(items, d2)
        assertEquals(a, b)
        assertNotEquals(a, c)
        assertTrue(a.toSet() == items.toSet())
    }
}
