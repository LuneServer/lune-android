package dev.luneserver.lune.core.network

import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.client.ProfileAuthChallenge
import dev.luneserver.lune.core.network.client.SseMessageParser
import dev.luneserver.lune.core.network.client.TogetherStreamEvent
import dev.luneserver.lune.core.network.models.ContinueWatchingItemDTO
import dev.luneserver.lune.core.network.models.DiscoverResult
import dev.luneserver.lune.core.network.models.ExternalRatingsDTO
import dev.luneserver.lune.core.network.models.MediaItemDetailDTO
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.NextUpItemDTO
import dev.luneserver.lune.core.network.models.ProfileSummaryDTO
import dev.luneserver.lune.core.network.models.ProfileSwitchRequirement
import dev.luneserver.lune.core.network.models.ProgressDTO
import dev.luneserver.lune.core.network.models.RatingBadgeItem
import dev.luneserver.lune.core.network.models.RatingSource
import dev.luneserver.lune.core.network.models.RecentlyAddedResponse
import dev.luneserver.lune.core.network.models.ServerEvent
import dev.luneserver.lune.core.network.models.SystemInfo
import dev.luneserver.lune.core.network.models.TogetherCloseReason
import dev.luneserver.lune.core.network.models.TogetherCode
import dev.luneserver.lune.core.network.models.TogetherLocalStatus
import dev.luneserver.lune.core.network.models.TogetherMember
import dev.luneserver.lune.core.network.models.TogetherMemberStatus
import dev.luneserver.lune.core.network.models.TogetherOverview
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.core.network.models.TogetherRoom
import dev.luneserver.lune.core.network.models.UserNotificationsListResponse
import dev.luneserver.lune.core.network.models.UserPreferences
import dev.luneserver.lune.core.network.together.PlayheadEstimator
import dev.luneserver.lune.core.network.together.TogetherClock
import dev.luneserver.lune.core.network.together.TogetherPlayerSnapshot
import dev.luneserver.lune.core.network.together.TogetherRateController
import dev.luneserver.lune.core.network.together.TogetherSyncDecision.Transport
import dev.luneserver.lune.core.network.together.TogetherSyncState
import dev.luneserver.lune.core.network.together.TogetherTimeline
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ParityFeatureTests {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    // ── Ratings ──────────────────────────────────────────────────────────────

    private fun sources(
        selected: List<RatingSource>,
        rating: Double? = 7.4,
        votes: Int? = null,
        imdb: Double? = null,
        rtCritic: Int? = null,
        episode: Boolean = false,
    ) = RatingSource.effectiveSources(selected, rating, votes, ExternalRatingsDTO(imdb = imdb, rtCritic = rtCritic), episode)

    @Test
    fun emptySelectionShowsNoRating() {
        assertEquals(emptyList<RatingSource>(), sources(emptyList(), votes = 500))
        assertEquals(emptyList<RatingSource>(), sources(emptyList(), votes = null))
    }

    @Test
    fun selectedSourcesWithValuesWinInOrder() {
        assertEquals(listOf(RatingSource.IMDB, RatingSource.RT_CRITIC), sources(listOf(RatingSource.IMDB, RatingSource.RT_CRITIC), imdb = 8.1, rtCritic = 91))
        assertEquals(listOf(RatingSource.RT_CRITIC), sources(listOf(RatingSource.IMDB, RatingSource.RT_CRITIC), rtCritic = 91))
        assertEquals(listOf(RatingSource.IMDB), sources(listOf(RatingSource.IMDB), votes = 5000, imdb = 8.1))
    }

    @Test
    fun tmdbFallsBackOnlyWithEnoughVotes() {
        assertEquals(listOf(RatingSource.TMDB), sources(listOf(RatingSource.IMDB)))
        assertEquals(listOf(RatingSource.TMDB), sources(listOf(RatingSource.IMDB), votes = 50))
        assertEquals(emptyList<RatingSource>(), sources(listOf(RatingSource.IMDB), votes = 49))
        assertEquals(emptyList<RatingSource>(), sources(listOf(RatingSource.IMDB), rating = null))
        assertEquals(listOf(RatingSource.TMDB), sources(listOf(RatingSource.IMDB), votes = 10, episode = true))
        assertEquals(emptyList<RatingSource>(), sources(listOf(RatingSource.IMDB), votes = 9, episode = true))
    }

    @Test
    fun selectedTmdbIsNeverAFallback() {
        assertEquals(listOf(RatingSource.TMDB), sources(listOf(RatingSource.IMDB, RatingSource.TMDB), votes = 3))
        assertEquals(listOf(RatingSource.TMDB, RatingSource.IMDB), sources(listOf(RatingSource.TMDB, RatingSource.IMDB), votes = 3, imdb = 6.5))
    }

    @Test
    fun activeSourcesFollowServerAvailability() {
        val avail = listOf(RatingSource.IMDB, RatingSource.TMDB)
        assertTrue(RatingSource.active(emptyList(), avail).isEmpty())
        assertEquals(listOf(RatingSource.TMDB), RatingSource.active(listOf(RatingSource.RT_CRITIC), avail))
        assertEquals(listOf(RatingSource.IMDB, RatingSource.TMDB), RatingSource.active(listOf(RatingSource.TMDB, RatingSource.IMDB), avail))
        assertTrue(RatingSource.active(listOf(RatingSource.RT_CRITIC), listOf(RatingSource.IMDB)).isEmpty())
    }

    @Test
    fun ratingBadgesFormatPerSource() {
        val badges = RatingBadgeItem.build(
            selected = RatingSource.entries.toList(),
            rating = 7.44,
            ratingVotes = 900,
            externalRatings = ExternalRatingsDTO(imdb = 8.0, rtCritic = 55, rtAudience = 88, metacritic = 70),
            isEpisode = false,
        )
        assertEquals(listOf("IMDb 8.0", "RT 55%", "Aud 88%", "MC 70", "TMDB 7.4"), badges.map { it.plainText })
        assertFalse(badges[1].rtFresh)
    }

    @Test
    fun preferencesDecodeRatingSourcesAndDropUnknowns() {
        val prefs = json.decodeFromString<UserPreferences>("""{"rating_sources":["IMDb"," tmdb","letterboxd"],"notifications_enabled":false}""")
        assertEquals(listOf(RatingSource.IMDB, RatingSource.TMDB), prefs.ratingSources)
        assertFalse(prefs.isNotificationsEnabled)
        val defaults = json.decodeFromString<UserPreferences>("{}")
        assertNull(defaults.ratingSources)
        assertEquals(RatingSource.DefaultSources, defaults.effectiveRatingSources)
        assertTrue(defaults.isNotificationsEnabled)
        // Omitted fields stay omitted on PATCH so the server keeps the stored values.
        val encoded = json.encodeToString(UserPreferences.serializer(), defaults)
        assertFalse(encoded.contains("rating_sources"))
        assertFalse(encoded.contains("notifications_enabled"))
        val hidden = json.encodeToString(UserPreferences.serializer(), defaults.copy(ratingSources = emptyList()))
        assertTrue(hidden.contains("\"rating_sources\":[]"))
    }

    @Test
    fun systemInfoDefaultsForOlderServers() {
        val info = json.decodeFromString<SystemInfo>("""{"brand":"Lune"}""")
        assertFalse(info.collectionsEnabled)
        assertFalse(info.watchTogetherEnabled)
        assertEquals(RatingSource.DefaultAvailableSources, info.availableRatingSources)
        val newer = json.decodeFromString<SystemInfo>(
            """{"brand":"Lune","collections_enabled":true,"watch_together_enabled":true,"available_rating_sources":["imdb","rt_critic","tmdb"]}""",
        )
        assertTrue(newer.collectionsEnabled)
        assertTrue(newer.watchTogetherEnabled)
        assertEquals(listOf(RatingSource.IMDB, RatingSource.RT_CRITIC, RatingSource.TMDB), newer.availableRatingSources)
    }

    @Test
    fun discoverPagingFollowsNextPage() {
        val multi = json.decodeFromString<DiscoverResult>("""{"results":[],"page":1,"total_pages":9,"next_page":4,"has_more":true}""")
        assertEquals(4, multi.resolvedNextPage(1))
        assertTrue(multi.resolvedHasMore)
        val end = json.decodeFromString<DiscoverResult>("""{"results":[],"page":5,"total_pages":9,"has_more":false}""")
        assertFalse(end.resolvedHasMore)
        val old = json.decodeFromString<DiscoverResult>("""{"results":[],"page":2,"total_pages":3}""")
        assertEquals(3, old.resolvedNextPage(2))
        assertTrue(old.resolvedHasMore)
    }

    // ── Versions, collections, recently added, up next ───────────────────────

    @Test
    fun itemDetailDecodesVersionsCollectionsAndRatings() {
        val detail = json.decodeFromString<MediaItemDetailDTO>(
            """{"id":"m1","title":"Film","edition":"Director's Cut","version_count":2,"rating":7.1,"rating_votes":26000,
               "external_ratings":{"imdb":8.7},"versions":[{"id":"m1","version_label":"4K"},{"id":"m2","version_label":"1080p"}],
               "collections":[{"id":"c1","name":"Saga","item_count":3}]}""",
        )
        assertEquals("Director's Cut", detail.edition)
        assertEquals(2, detail.versions.size)
        assertEquals("Saga", detail.collections.single().name)
        assertEquals(8.7, detail.externalRatings?.imdb)
        assertEquals(26000, detail.toSummary().ratingVotes)
    }

    @Test
    fun recentlyAddedDecodesItemAndSeriesCards() {
        val response = json.decodeFromString<RecentlyAddedResponse>(
            """{"items":[
                {"type":"series","added_at":"2026-01-02T00:00:00Z","watched":true,"new_episode_count":3,
                 "series":{"library_id":"l","title":"Show"},"latest_episode":{"id":"e3","title":"Three","kind":"episode"}},
                {"type":"item","added_at":"2026-01-01T00:00:00Z","item":{"id":"m","title":"Movie"}}
            ]}""",
        )
        val (series, item) = response.items
        assertTrue(series.isSeries)
        assertEquals(3, series.newEpisodeCount)
        assertTrue(series.watched)
        assertEquals("series:l::Show", series.id)
        assertFalse(item.isSeries)
        assertEquals("item:m", item.id)
        assertFalse(item.watched)
    }

    @Test
    fun upNextSortsNextUpByActivity() {
        fun summary(id: String, series: String? = null) = MediaItemSummaryDTO(id = id, title = id, libraryId = "l", seriesTitle = series, kind = if (series != null) "episode" else "movie")
        val merged = LuneClient.combineContinueWatching(
            continueItems = listOf(
                ContinueWatchingItemDTO(summary("movie"), ProgressDTO(itemId = "movie", lastPlayedAt = "2026-01-05T00:00:00Z")),
            ),
            nextUpItems = listOf(
                NextUpItemDTO(summary("ep", "Show"), lastPlayedAt = "2026-01-01T00:00:00Z", activityAt = "2026-01-09T00:00:00Z", newEpisode = true),
                NextUpItemDTO(summary("old", "Other"), lastPlayedAt = "2026-01-03T00:00:00Z"),
            ),
        )
        assertEquals(listOf("ep", "movie", "old"), merged.map { it.item.id })
    }

    // ── Profiles & errors ────────────────────────────────────────────────────

    @Test
    fun profileSwitchRequirementFallsBackToHasPin() {
        val owner = json.decodeFromString<ProfileSummaryDTO>("""{"id":"a","display_name":"A","switch_requires":"owner_password"}""")
        assertEquals(ProfileSwitchRequirement.OWNER_PASSWORD, owner.effectiveSwitchRequirement)
        val legacy = json.decodeFromString<ProfileSummaryDTO>("""{"id":"b","display_name":"B","has_pin":true}""")
        assertEquals(ProfileSwitchRequirement.PIN, legacy.effectiveSwitchRequirement)
        val future = json.decodeFromString<ProfileSummaryDTO>("""{"id":"c","display_name":"C","switch_requires":"retina_scan"}""")
        assertNull(future.effectiveSwitchRequirement)
    }

    @Test
    fun profileAuthHeaderMapsToChallenge() {
        val e = LuneApiError.fromHttp(401, """{"detail":"PIN required"}""", profileAuthHeader = "owner_pin_required")
        assertTrue(e is LuneApiError.ProfileAuth)
        assertEquals(ProfileAuthChallenge.OWNER_PIN_REQUIRED, e.profileAuthChallenge)
        assertEquals(ProfileSwitchRequirement.OWNER_PIN, e.profileAuthChallenge?.switchRequirement)
        assertTrue(e.isPinChallenge)
        assertEquals(ProfileAuthChallenge.INVALID_PIN, LuneApiError.fromHttp(401, "", profileAuthHeader = "nonsense").profileAuthChallenge)
        assertTrue(LuneApiError.fromHttp(401, "", pinRequiredHeader = true) is LuneApiError.PinRequired)
        assertFalse(LuneApiError.fromHttp(401, "").isPinChallenge)
    }

    @Test
    fun cleartextWarningOnlyForPublicHosts() {
        assertTrue(LuneClient.isCleartextToPublicHost("http://media.example.com:5863"))
        assertTrue(LuneClient.isCleartextToPublicHost("http://8.8.8.8"))
        assertFalse(LuneClient.isCleartextToPublicHost("https://media.example.com"))
        assertFalse(LuneClient.isCleartextToPublicHost("http://192.168.1.10:5863"))
        assertFalse(LuneClient.isCleartextToPublicHost("http://100.100.1.2"))
        assertFalse(LuneClient.isCleartextToPublicHost("http://nas.lan"))
        assertFalse(LuneClient.isCleartextToPublicHost("http://box.tail1234.ts.net"))
        assertFalse(LuneClient.isCleartextToPublicHost("http://localhost:5863"))
        assertFalse(LuneClient.isCleartextToPublicHost("http://[::1]:5863"))
    }

    // ── Notifications & SSE ──────────────────────────────────────────────────

    @Test
    fun notificationsDecodeWithDefaults() {
        val list = json.decodeFromString<UserNotificationsListResponse>(
            """{"notifications":[{"id":"n1","title":"Now Available","body":"","severity":"SPARKLY","action_path":"/items/x","read_at":"2026-01-01T00:00:00Z"},
                                 {"id":"n2","title":"Hi","created_at":"2026-01-01T00:00:00Z"}],"unread_count":1}""",
        )
        val (a, b) = list.notifications
        assertNull(a.body)
        assertEquals("/items/x", a.actionPath)
        assertTrue(a.read)
        assertFalse(b.read)
        assertTrue(b.markingRead("2026-02-01T00:00:00Z").read)
        assertEquals(1, list.unreadCount)
    }

    @Test
    fun serverEventLinesParse() {
        assertEquals("library.updated", ServerEvent.parseSseLine("""data: {"type":"library.updated","library_id":"l1","added":2}""")?.type)
        assertNull(ServerEvent.parseSseLine(": keepalive"))
        assertNull(ServerEvent.parseSseLine("event: message"))
        assertNull(ServerEvent.parseSseLine("data: not json"))
    }

    @Test
    fun namedSseMessagesDispatchOnBlankLine() {
        val parser = SseMessageParser()
        assertNull(parser.feed(": connected"))
        assertNull(parser.feed("event: together.closed"))
        assertNull(parser.feed("""data: {"reason":"removed"}"""))
        val message = parser.feed("")
        assertNotNull(message)
        assertEquals(TogetherStreamEvent.Closed(TogetherCloseReason.REMOVED), TogetherStreamEvent.decode(message!!))
        assertNull(parser.feed(""))
        parser.feed("event: together.closed")
        parser.feed("data: {}")
        assertEquals(TogetherStreamEvent.Closed(TogetherCloseReason.ROOM_ENDED), TogetherStreamEvent.decode(parser.feed("")!!))
    }

    // ── Watch Together ───────────────────────────────────────────────────────

    private fun room(
        seq: Long = 1,
        epoch: Long = 0,
        itemId: String = "item-1",
        state: TogetherPlaybackState = TogetherPlaybackState.PLAYING,
        positionMs: Long = 10_000,
        anchorMs: Long = 1_000_000,
        durationMs: Long? = null,
    ) = TogetherRoom(
        id = "room", code = "ABCDEF", seq = seq, epoch = epoch, itemId = itemId, state = state,
        positionMs = positionMs, anchorServerTimeMs = anchorMs, serverTimeMs = anchorMs, durationMs = durationMs,
    )

    private fun player(
        item: String? = "item-1",
        loaded: Boolean = true,
        position: Double,
        playing: Boolean,
        seeking: Boolean = false,
        buffering: Boolean = false,
        rate: Double = 1.0,
    ) = TogetherPlayerSnapshot(item, loaded, position, playing, seeking, buffering, rate = rate)

    @Test
    fun codesNormaliseAndFormat() {
        assertEquals("ABCDEF", TogetherCode.normalize("abc-def"))
        assertEquals("ABC123", TogetherCode.sanitizeInput("abc 1234"))
        assertEquals("ABC-DEF", TogetherCode.format("abcdef"))
        assertEquals("ABCD", TogetherCode.format("ABCD"))
        assertTrue(TogetherCode.isComplete("ab c-d ef"))
    }

    @Test
    fun clockUsesLowestRttOfLastEight() {
        val clock = TogetherClock(seedServerTimeMs = 10_000, localWallMs = 9_000.0)
        assertEquals(1_000.0, clock.offsetMs, 0.0)
        clock.addSample(serverTimeMs = 20_000, sendWallMs = 18_000.0, rttMs = 400.0) // offset 1800
        clock.addSample(serverTimeMs = 20_000, sendWallMs = 18_950.0, rttMs = 100.0) // offset 1000
        assertEquals(1_000.0, clock.offsetMs, 0.0)
        repeat(8) { clock.addSample(serverTimeMs = 30_000, sendWallMs = 29_000.0, rttMs = 200.0) } // offset 900
        assertEquals(8, clock.samples.size)
        assertEquals(900.0, clock.offsetMs, 0.0)
        assertEquals(1_900.0, clock.serverNow(1_000.0), 0.0)
    }

    @Test
    fun timelineAdvancesFromAnchorAndCountsDown() {
        assertEquals(10_000.0, TogetherTimeline.expectedPositionMs(room(state = TogetherPlaybackState.PAUSED), 2_000_000.0), 0.0)
        assertEquals(15_000.0, TogetherTimeline.expectedPositionMs(room(anchorMs = 0), 5_000.0), 0.0)
        val future = room(anchorMs = 3_000)
        assertEquals(10_000.0, TogetherTimeline.expectedPositionMs(future, 1_000.0), 0.0)
        assertEquals(2, TogetherTimeline.countdownSeconds(future, 1_000.0))
        assertNull(TogetherTimeline.countdownSeconds(future, 3_000.0))
        assertEquals(12_000.0, TogetherTimeline.expectedPositionMs(room(anchorMs = 0, durationMs = 12_000), 50_000.0), 0.0)
    }

    @Test
    fun rateControllerHasHysteresisAndClamps() {
        val c = TogetherRateController()
        assertEquals(1.0, c.rate(0.02), 0.0)
        assertTrue(c.rate(0.03) < 1.0)
        assertTrue(c.rate(0.01) < 1.0) // still correcting until within 8 ms
        assertEquals(1.0, c.rate(0.005), 0.0)
        assertEquals(TogetherRateController.MAX_RATE, c.rate(-1.0), 0.0)
        assertEquals(TogetherRateController.MIN_RATE, TogetherRateController.clampedRate(1.0), 0.0)
    }

    @Test
    fun playheadEstimatorExtrapolatesAndSnapsToSeeks() {
        val e = PlayheadEstimator()
        e.sample(10.0, 0.0)
        e.setAdvancing(true, 0.0)
        assertEquals(10.5, e.position(0.5), 1e-9)
        assertEquals(11.0, e.position(5.0), 1e-9)
        e.setAdvancing(false, 1.0)
        e.noteSeek(45.0, 1.0)
        e.sample(44.96, 1.1)
        assertEquals(45.0, e.position(1.1), 0.0)
    }

    @Test
    fun plannerSeeksOnLargeDriftThenCoolsDown() {
        val s = TogetherSyncState()
        val r = room(positionMs = 10_000, anchorMs = 0)
        val d1 = s.tick(r, 5_000.0, true, player(position = 30.0, playing = true), now = 100.0)
        assertEquals(Transport.Seek(15.0), d1.transport)
        assertEquals(TogetherLocalStatus.BUFFERING, d1.status)
        val d2 = s.tick(r, 5_200.0, true, player(position = 30.0, playing = true), now = 100.2)
        assertEquals(Transport.None, d2.transport)
    }

    @Test
    fun plannerPausedSnapAndRateNudge() {
        val s = TogetherSyncState()
        val paused = room(state = TogetherPlaybackState.PAUSED, positionMs = 10_000)
        assertEquals(Transport.Pause, s.tick(paused, 0.0, true, player(position = 10.03, playing = true), now = 0.0).transport)
        assertEquals(Transport.Seek(10.0), s.tick(paused, 0.0, true, player(position = 10.06, playing = false), now = 1.0).transport)

        val s2 = TogetherSyncState()
        val d = s2.tick(room(positionMs = 10_000, anchorMs = 0), 1_000.0, true, player(position = 11.1, playing = true), now = 10.0)
        assertEquals(Transport.None, d.transport)
        assertTrue(abs(d.rate!! - 0.95) < 1e-9)
        assertEquals(TogetherLocalStatus.READY, d.status)
    }

    @Test
    fun plannerPlaysAtAnchorAndHonoursHolds() {
        val s = TogetherSyncState()
        val r = room(positionMs = 10_000, anchorMs = 2_000)
        val before = s.tick(r, 1_500.0, true, player(position = 10.0, playing = false), now = 0.0)
        assertEquals(Transport.None, before.transport)
        assertTrue(before.isCountingDown)
        assertEquals(Transport.Play, s.tick(r, 2_000.0, true, player(position = 10.0, playing = false), now = 0.5).transport)

        val h = TogetherSyncState()
        h.hold(TogetherSyncState.PAUSE_HOLD, seq = 4, now = 0.0)
        assertEquals(Transport.None, h.tick(room(seq = 4, anchorMs = 0), 0.0, true, player(position = 10.0, playing = false), now = 1.0).transport)
        assertEquals(Transport.Play, h.tick(room(seq = 5, anchorMs = 0), 0.0, true, player(position = 10.0, playing = false), now = 1.1).transport)
    }

    @Test
    fun plannerHoldsForOtherItemsAndTracksEpochs() {
        val s = TogetherSyncState()
        val d = s.tick(room(itemId = "item-2"), 0.0, true, player(item = "item-1", position = 5.0, playing = true, rate = 1.04), now = 0.0)
        assertEquals(Transport.Pause, d.transport)
        assertEquals(1.0, d.rate)
        assertTrue(d.isHoldingForItem)

        val e = TogetherSyncState()
        assertEquals(0L, e.tick(room(epoch = 3), 0.0, true, player(loaded = false, position = 0.0, playing = false), now = 0.0).epoch)
        val paused = room(epoch = 3, state = TogetherPlaybackState.PAUSED, positionMs = 10_000)
        val seeking = e.tick(paused, 0.0, true, player(position = 10.0, playing = false, seeking = true), now = 0.0)
        assertEquals(TogetherLocalStatus.LOADING, seeking.status)
        val settled = e.tick(paused, 0.0, true, player(position = 10.0, playing = false), now = 2.0)
        assertEquals(TogetherLocalStatus.READY, settled.status)
        assertEquals(3L, settled.epoch)

        val b = TogetherSyncState()
        val buffering = b.tick(room(positionMs = 10_000, anchorMs = 0), 500.0, true, player(position = 10.5, playing = true, buffering = true), now = 5.0)
        assertEquals(TogetherLocalStatus.BUFFERING, buffering.status)
    }

    @Test
    fun togetherDtosDecodeLobbyStateAndOverview() {
        val r = json.decodeFromString<TogetherRoom>(
            """{"id":"r","code":"ABCDEF","seq":7,"epoch":2,"item_id":"i","state":"lobby","position_ms":0,
               "members":[{"id":"m1","display_name":"A","is_host":true,"start_ready":true,"status":"ready"},
                          {"id":"m2","display_name":"B","status":"away"},
                          {"id":"m3","display_name":"C","status":"teleporting"}],
               "invited":[{"user_id":"u9","display_name":"Z"}]}""",
        )
        assertEquals(TogetherPlaybackState.LOBBY, r.state)
        assertEquals(1 to 2, r.lobbyVotes)
        assertEquals(TogetherMemberStatus.LOADING, r.members[2].status)
        assertEquals(listOf("m3"), r.waitingOn.map(TogetherMember::id))
        assertEquals("Z", r.invited.single().displayName)
        val overview = json.decodeFromString<TogetherOverview>(
            """{"invites":[{"room_id":"r","item_id":"i","from_display_name":"Sam"}],"joinable":[]}""",
        )
        assertNull(overview.current)
        assertEquals("Sam", overview.invites.single().fromDisplayName)
    }
}
