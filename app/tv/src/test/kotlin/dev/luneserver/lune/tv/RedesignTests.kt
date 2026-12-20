package dev.luneserver.lune.tv

import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.SeriesSummaryDTO
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneDetailTitle
import org.junit.Assert.assertEquals
import org.junit.Test

class RedesignTests {
    @Test
    fun posterCaptionsMatchAppleAndWebRedesign() {
        val film = MediaItemSummaryDTO(
            id = "m1",
            libraryId = "lib",
            kind = "movie",
            title = "Arrival",
            year = 2016,
            durationMs = (116 * 60 + 45) * 1000L, // whole minutes rounded down → 1h 56m
            rating = 8.4,
            ratingVotes = 12_000,
        )
        assertEquals("2016 · 1h 56m", LuneFormat.cardSubtitle(film))

        val shortClip = film.copy(year = null, durationMs = 42_000L)
        assertEquals("42s", LuneFormat.cardSubtitle(shortClip))

        val ep = MediaItemSummaryDTO(
            id = "e1",
            libraryId = "lib",
            kind = "episode",
            title = "Let It Burn",
            seriesTitle = "Andor",
            seasonNumber = 5,
            episodeNumber = 8,
            durationMs = 42 * 60_000L,
            rating = 9.1,
            ratingVotes = 500,
        )
        assertEquals("S05E08 · 42m", LuneFormat.cardSubtitle(ep))
        assertEquals("S05E08 · Let It Burn", LuneFormat.recentCardSubtitle(ep))
        assertEquals("S05E08", LuneFormat.recentCardSubtitle(ep.copy(title = "S05E08")))

        val multiSeason = SeriesSummaryDTO(libraryId = "lib", title = "Andor", year = 2022, seasonCount = 2, episodeCount = 24)
        assertEquals("2022 · 2 seasons", LuneFormat.cardSubtitle(multiSeason))

        val singleSeason = SeriesSummaryDTO(libraryId = "lib", title = "Chernobyl", year = 2019, seasonCount = 1, episodeCount = 5)
        assertEquals("2019 · 5 episodes", LuneFormat.cardSubtitle(singleSeason))
        assertEquals("2019 · 1 episode", LuneFormat.cardSubtitle(singleSeason.copy(episodeCount = 1)))

        assertEquals("1 new episode", LuneFormat.newEpisodesSubtitle(1))
        assertEquals("4 new episodes", LuneFormat.newEpisodesSubtitle(4))
    }

    @Test
    fun detailTitleLengthBands() {
        assertEquals(LuneDetailTitle.LengthBand.SHORT, LuneDetailTitle.LengthBand.of("Dune"))
        assertEquals(LuneDetailTitle.LengthBand.SHORT, LuneDetailTitle.LengthBand.of("1234567890123456"))
        assertEquals(LuneDetailTitle.LengthBand.MEDIUM, LuneDetailTitle.LengthBand.of("There Will Be Blood"))
        assertEquals(LuneDetailTitle.LengthBand.LONG, LuneDetailTitle.LengthBand.of("An Archdemon's Dilemma: How to Love Your Elf Bride"))
        assertEquals(46f, LuneDetailTitle.fontSizeSp(LuneDetailTitle.LengthBand.SHORT), 0.01f)
        assertEquals(36f, LuneDetailTitle.fontSizeSp(LuneDetailTitle.LengthBand.MEDIUM), 0.01f)
        assertEquals(28f, LuneDetailTitle.fontSizeSp(LuneDetailTitle.LengthBand.LONG), 0.01f)
    }
}
