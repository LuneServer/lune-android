package dev.luneserver.lune.tv

import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.models.HomeUpNextItem
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.ProgressDTO
import dev.luneserver.lune.core.network.models.SeriesSummaryDTO
import dev.luneserver.lune.core.ui.ambient.LuneAmbient
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneDetailTitle
import dev.luneserver.lune.tv.onboarding.DevicePairingErrors
import dev.luneserver.lune.tv.watchnext.WatchNextSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        assertEquals("S5 E8 · 42m", LuneFormat.cardSubtitle(ep))
        assertEquals("S5 E8 · Let It Burn", LuneFormat.recentCardSubtitle(ep))
        listOf("S05E08", "s5 e8", "S05:E08", "S5E8").forEach { title ->
            assertEquals("S5 E8", LuneFormat.recentCardSubtitle(ep.copy(title = title)))
            assertEquals("S5 E8", LuneFormat.episodeSubtitle(ep.copy(title = title)))
        }
        assertEquals("E5", LuneFormat.episodeCode(null, 5, null))
        assertEquals("EP 5", LuneFormat.episodeCode(null, null, 5))
        val absolute = ep.copy(seasonNumber = null, episodeNumber = null, absoluteEpisodeNumber = 5)
        listOf("E05", "EP 05", "ep5").forEach { title ->
            assertEquals("EP 5", LuneFormat.episodeSubtitle(absolute.copy(title = title)))
        }
        assertEquals("S5 E8 · S5 E80", LuneFormat.episodeSubtitle(ep.copy(title = "S5 E80")))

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

    @Test
    fun ambientDarkLumaCapPreventsMilkyWash() {
        // Pure white image should be dimmed down to <= DARK_LUMA_CAP before canvas veil.
        val brightPixels = IntArray(64 * 36) { 0xFFFFFFFF.toInt() }
        assertEquals(1.0f, LuneAmbient.compute95thPercentileLuma(brightPixels), 0.01f)
        assertEquals(LuneAmbient.DARK_LUMA_CAP, LuneAmbient.lumaDimScale(1.0f), 0.001f)

        LuneAmbient.applyAmbientBake(
            pixels = brightPixels,
            width = 64,
            height = 36,
            isDark = true,
            canvasArgb = 0xFF09090B.toInt(),
            blurRadius = 4,
        )
        // After dark luma cap + 38–80% obsidian veil, the entire wash stays dark enough for white copy.
        val bakedP95 = LuneAmbient.compute95thPercentileLuma(brightPixels)
        assertTrue("Expected baked dark luma <= 0.22, got $bakedP95", bakedP95 <= LuneAmbient.DARK_LUMA_CAP)

        // Typical dark cinema artwork sits below the cap and is not dimmed.
        assertEquals(1.0f, LuneAmbient.lumaDimScale(0.14f), 0.001f)
    }

    @Test
    fun watchNextContextLineSentenceCaseAndBadges() {
        val movie = MediaItemSummaryDTO(
            id = "m1",
            libraryId = "lib",
            kind = "movie",
            title = "Dune",
            durationMs = 155 * 60_000L,
            videoWidth = 3840,
            videoHeight = 2160,
            videoHdr = "dolby_vision",
        )
        val entry = HomeUpNextItem(
            item = movie,
            progress = ProgressDTO(positionMs = 55 * 60_000L, durationMs = 155 * 60_000L),
            lastPlayedAt = "2026-01-01T00:00:00Z",
            isNextUp = false,
        )
        assertEquals("Continue watching · 1h 40m left · 4K · DV", WatchNextSync.contextLine(entry))

        val hdEp = MediaItemSummaryDTO(
            id = "e1",
            libraryId = "lib",
            kind = "episode",
            title = "Pilot",
            seriesTitle = "Andor",
            seasonNumber = 1,
            episodeNumber = 1,
            durationMs = 45 * 60_000L,
            videoWidth = 1920,
            videoHeight = 1080,
        )
        val nextUp = HomeUpNextItem(item = hdEp, progress = null, lastPlayedAt = "", isNextUp = true)
        // 1080p is intentionally excluded (4K and HDR only)
        assertEquals("Next up · S1 E1 · 45m", WatchNextSync.contextLine(nextUp))
    }

    @Test
    fun pairingErrorMapperProducesFriendlySentenceCaseCopy() {
        assertEquals(
            "Couldn't reach the server. Check your network, then try again.",
            DevicePairingErrors.friendlyMessage(LuneApiError.NetworkError(RuntimeException("timeout"))),
        )
        assertEquals(
            "Too many tries. Wait a moment, then get a new code.",
            DevicePairingErrors.friendlyMessage(LuneApiError.RateLimited(30)),
        )
        assertEquals(
            "This TV is waiting for the server owner to approve it.",
            DevicePairingErrors.friendlyMessage(LuneApiError.AirlockPendingApproval()),
        )
        assertEquals(
            "This TV was removed from the server. Pair it again to continue.",
            DevicePairingErrors.friendlyMessage(LuneApiError.AirlockDeviceRevoked()),
        )
        assertEquals(
            "That code expired. Get a new one to sign in.",
            DevicePairingErrors.friendlyMessage(LuneApiError.ExpiredToken()),
        )
        assertEquals(
            "Sign-in was denied. Get a new code to try again.",
            DevicePairingErrors.friendlyMessage(LuneApiError.AccessDenied()),
        )
        assertEquals(
            "Your sign-in expired. Scan the code or sign in with your password.",
            DevicePairingErrors.friendlyRawMessage("authentication required"),
        )
        assertEquals(
            "Invalid username or password",
            DevicePairingErrors.friendlyRawMessage("invalid username or password"),
        )
        assertEquals(
            DevicePairingErrors.GENERIC_FAILURE,
            DevicePairingErrors.friendlyMessage(IllegalStateException("boom")),
        )
    }
}
