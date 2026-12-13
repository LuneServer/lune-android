package dev.luneserver.lune.core.network

import dev.luneserver.lune.core.network.models.AnimeAudioMode
import dev.luneserver.lune.core.network.models.ChapterInfo
import dev.luneserver.lune.core.network.models.SubtitleStyle
import dev.luneserver.lune.core.network.models.TrickplayInfo
import dev.luneserver.lune.core.network.models.UserPreferences
import dev.luneserver.lune.core.network.playback.AutoSkipMode
import dev.luneserver.lune.core.network.playback.AutoSkipPolicy
import dev.luneserver.lune.core.network.playback.SkipSegment
import dev.luneserver.lune.core.network.playback.SkipSegmentTracker
import dev.luneserver.lune.core.network.playback.UpNextPhase
import dev.luneserver.lune.core.network.playback.UpNextTiming
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LuneNetworkTests {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun skipSegmentTrackerCountsDownOnPlayheadAndHandlesOnce() {
        val intro = SkipSegment(kind = "intro", startMs = 10_000, endMs = 100_000, source = "theintrodb")
        val tracker = SkipSegmentTracker(listOf(intro))
        val policy = AutoSkipPolicy(intro = AutoSkipMode.COUNTDOWN, isEpisode = true, canAdvanceToNext = true)

        val s0 = tracker.update(positionMs = 10_000, durationMs = 1_400_000, policy = policy)
        assertEquals(intro, s0.segment)
        assertEquals(5, s0.countdownRemaining)
        assertFalse(s0.shouldSkipNow)

        val s3 = tracker.update(positionMs = 12_500, durationMs = 1_400_000, policy = policy)
        assertEquals(3, s3.countdownRemaining)

        val sFire = tracker.update(positionMs = 15_000, durationMs = 1_400_000, policy = policy)
        assertTrue(sFire.shouldSkipNow)
        tracker.markHandled(intro)

        val afterSkip = tracker.update(positionMs = 16_000, durationMs = 1_400_000, policy = policy)
        assertEquals(intro, afterSkip.segment)
        assertNull(afterSkip.countdownRemaining)
        assertFalse(afterSkip.shouldSkipNow)
    }

    @Test
    fun movieCreditsNeverAutoSkip() {
        val outro = SkipSegment(kind = "outro", startMs = 5_000_000, endMs = 5_400_000)
        val policy = AutoSkipPolicy(credits = AutoSkipMode.INSTANT, isEpisode = false, canAdvanceToNext = false)
        assertEquals(AutoSkipMode.OFF, policy.mode(outro, durationMs = 5_400_000))
    }

    @Test
    fun adjacentChaptersMergeIntoOneSegment() {
        val chapters = listOf(
            ChapterInfo(index = 0, title = "OP 1", startMs = 0, endMs = 30_000, kind = "intro"),
            ChapterInfo(index = 1, title = "OP 2", startMs = 30_500, endMs = 90_000, kind = "intro"),
        )
        val merged = SkipSegment.fromChapters(chapters)
        assertEquals(1, merged.size)
        assertEquals(0L, merged.first().startMs)
        assertEquals(90_000L, merged.first().endMs)
    }

    @Test
    fun upNextStartsAtClosingCreditsAndNeverLengthensCountdown() {
        val segments = listOf(
            SkipSegment(kind = "outro", startMs = 1_320_000, endMs = 1_395_000),
        )
        val duration = 1_400_000L
        assertNull(UpNextTiming.phase(1_000_000, duration, segments, hasEnded = false))
        assertEquals(UpNextPhase.CREDITS, UpNextTiming.phase(1_325_000, duration, segments, hasEnded = false))
        assertEquals(UpNextPhase.ENDED, UpNextTiming.phase(1_400_000, duration, segments, hasEnded = true))
        assertEquals(3, UpNextTiming.startingCountdown(UpNextPhase.ENDED, current = 3))
        assertEquals(5, UpNextTiming.startingCountdown(UpNextPhase.ENDED, current = 8))
    }

    @Test
    fun trickplayBinarySearchAndTileLocation() {
        val info = TrickplayInfo(
            timestampsMs = listOf(0, 5_000, 12_000, 20_000),
            intervalMs = 10_000,
            thumbWidth = 320,
            thumbHeight = 180,
            columns = 2,
            rows = 2,
            thumbCount = 4,
            sheetUrls = listOf("/api/v1/items/1/trickplay/0"),
        )
        assertEquals(0, info.tileIndex(2_000))
        assertEquals(1, info.tileIndex(11_999))
        assertEquals(2, info.tileIndex(12_000))
        assertEquals(3, info.tileIndex(99_000))

        val loc = info.tileLocation(3)
        assertNotNull(loc)
        assertEquals(0, loc!!.sheetIndex)
        assertEquals(320, loc.x)
        assertEquals(180, loc.y)
    }

    @Test
    fun subtitleStyleAndAnimeAudioDecodeLeniently() {
        val prefs = json.decodeFromString<UserPreferences>(
            """{"anime_audio":"unknown_mode","subtitle_style":{"size":"huge","color":"neon","background":false,"outline":true}}"""
        )
        assertEquals(AnimeAudioMode.SUBBED, prefs.animeAudio)
        assertEquals(SubtitleStyle.Size.MEDIUM, prefs.effectiveSubtitleStyle.size)
        assertEquals(SubtitleStyle.Color.WHITE, prefs.effectiveSubtitleStyle.color)
        assertFalse(prefs.effectiveSubtitleStyle.background)
        assertTrue(prefs.effectiveSubtitleStyle.outline)
    }
}
