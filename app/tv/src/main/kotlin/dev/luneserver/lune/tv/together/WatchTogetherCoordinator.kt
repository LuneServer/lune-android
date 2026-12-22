package dev.luneserver.lune.tv.together

import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.MediaItemDetailDTO
import dev.luneserver.lune.core.network.models.TogetherInvite
import dev.luneserver.lune.core.network.models.TogetherRoomResponse
import dev.luneserver.lune.core.network.models.TogetherRoomSummary
import dev.luneserver.lune.core.ui.format.LuneFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.Locale

/**
 * App-wide Watch Together membership. It lives above the player, so starting, joining, rejoining
 * at launch, and leaving on sign-out / profile switch all go through one place. The player follows
 * [activeSession]. Port of lune-apple's `WatchTogetherCoordinator`. Main-thread only.
 */
class WatchTogetherCoordinator(private val client: LuneClient) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** The current membership, including one that has just closed (until the player has shown why). */
    private val _session = MutableStateFlow<WatchTogetherSession?>(null)
    val session: StateFlow<WatchTogetherSession?> = _session.asStateFlow()

    /** A room this session was still in at launch, offered for rejoining. */
    private val _pendingRejoin = MutableStateFlow<TogetherRoomResponse?>(null)
    val pendingRejoin: StateFlow<TogetherRoomResponse?> = _pendingRejoin.asStateFlow()

    /** Pending invitations waiting for this user, newest first. */
    private val _invites = MutableStateFlow<List<TogetherInvite>>(emptyList())
    val invites: StateFlow<List<TogetherInvite>> = _invites.asStateFlow()

    /** Cached item details for pending invites so banners and lists can show the title. */
    private val _inviteItems = MutableStateFlow<Map<String, MediaItemDetailDTO>>(emptyMap())
    val inviteItems: StateFlow<Map<String, MediaItemDetailDTO>> = _inviteItems.asStateFlow()

    /** The most recently arrived live invite (shown as a dialog until answered or dismissed). */
    private val _incomingInvite = MutableStateFlow<TogetherInvite?>(null)
    val incomingInvite: StateFlow<TogetherInvite?> = _incomingInvite.asStateFlow()

    /** Short-lived notice for an invite that arrived while watching something else. */
    private val _inPlayerInviteNotice = MutableStateFlow<String?>(null)
    val inPlayerInviteNotice: StateFlow<String?> = _inPlayerInviteNotice.asStateFlow()

    private var didCheckForExistingRoom = false
    private val seenInviteKeys = mutableSetOf<String>()
    private val fetchingItemIds = mutableSetOf<String>()
    private var inPlayerNoticeJob: Job? = null

    val activeSession: WatchTogetherSession?
        get() = _session.value?.takeUnless { it.isClosed }

    // ── Joining & leaving ────────────────────────────────────────────────────

    /** Starts a room for [itemId] in the lobby at [positionMs]. */
    suspend fun create(itemId: String, positionMs: Long = 0): WatchTogetherSession =
        adopt(client.createTogetherRoom(itemId, positionMs))

    /** Joins by code. The caller opens the player on `room.itemId` at `expectedPositionMs()`. */
    suspend fun join(code: String): WatchTogetherSession = adopt(client.joinTogetherRoom(code))

    /** Accepts a pending invite (works even if the room is locked). */
    suspend fun acceptInvite(invite: TogetherInvite): WatchTogetherSession {
        val response = client.acceptTogetherInvite(invite.roomId)
        dropInvite(invite.roomId)
        return adopt(response)
    }

    suspend fun declineInvite(invite: TogetherInvite) {
        client.declineTogetherInvite(invite.roomId)
        dropInvite(invite.roomId)
    }

    /** Hides the live invite dialog without answering (the invite stays in the list). */
    fun dismissIncomingInvite() {
        _incomingInvite.value = null
    }

    private fun dropInvite(roomId: String) {
        _invites.update { list -> list.filterNot { it.roomId == roomId } }
        if (_incomingInvite.value?.roomId == roomId) _incomingInvite.value = null
    }

    /** Makes [response] the current membership and starts following it. */
    fun adopt(response: TogetherRoomResponse): WatchTogetherSession {
        val current = _session.value
        if (current != null && current.roomId == response.room.id && current.memberId == response.memberId && !current.isClosed) {
            return current
        }
        current?.dispose()
        val next = WatchTogetherSession(response, client)
        _session.value = next
        _pendingRejoin.value = null
        dropInvite(response.room.id)
        next.start()
        return next
    }

    /** Leaves the current room (best effort). */
    suspend fun leave() {
        val current = _session.value ?: return
        _session.value = null
        if (!current.isClosed) current.leave() else current.dispose()
    }

    /** [leave] on the coordinator's own scope (the player is going away, so its scope is too). */
    fun leaveInBackground() {
        scope.launch { leave() }
    }

    /** Drops a membership that has closed (after the player has shown why). */
    fun discardClosedSession() {
        val current = _session.value ?: return
        if (!current.isClosed) return
        current.dispose()
        _session.value = null
    }

    // ── Launch & invites ─────────────────────────────────────────────────────

    /**
     * Finds a room this session is still in (the app was quit mid-room) and offers it through
     * [pendingRejoin], while also populating pending [invites]. Runs once per sign-in.
     */
    suspend fun checkForExistingRoom(enabled: Boolean) {
        if (!enabled || didCheckForExistingRoom || _session.value != null) return
        didCheckForExistingRoom = true
        val overview = runCatching { client.togetherOverview() }.getOrNull() ?: return
        applyInvites(overview.invites, notifyNew = false, isPlaying = false)
        if (_session.value == null) overview.current?.let { _pendingRejoin.value = it }
    }

    /** Refreshes pending invitations (called on `together.invites` SSE events and on resume). */
    suspend fun refreshInvites(enabled: Boolean, notifyNew: Boolean = true, isPlaying: Boolean = false) {
        if (!enabled) {
            _invites.value = emptyList()
            _incomingInvite.value = null
            return
        }
        val overview = runCatching { client.togetherOverview() }.getOrNull() ?: return
        applyInvites(overview.invites, notifyNew, isPlaying)
    }

    private fun applyInvites(latest: List<TogetherInvite>, notifyNew: Boolean, isPlaying: Boolean) {
        val activeRoomId = activeSession?.roomId
        val filtered = latest.filter { it.roomId != activeRoomId }
        _invites.value = filtered
        _incomingInvite.value?.let { banner ->
            if (filtered.none { it.roomId == banner.roomId }) _incomingInvite.value = null
        }
        if (notifyNew) {
            filtered.firstOrNull { inviteKey(it) !in seenInviteKeys }?.let { newest ->
                if (isPlaying) {
                    showInPlayerInviteNotice(newest)
                } else if (_incomingInvite.value == null) {
                    presentIncomingInviteAfterPrefetch(newest)
                }
            }
        }
        filtered.forEach { seenInviteKeys += inviteKey(it) }
        filtered.forEach { prefetchItem(it.itemId) }
    }

    private suspend fun fetchItemIfNeeded(id: String) {
        if (_inviteItems.value[id] != null) return
        runCatching { client.itemDetail(id) }.getOrNull()?.let { detail ->
            _inviteItems.update { it + (id to detail) }
        }
    }

    private fun presentIncomingInviteAfterPrefetch(invite: TogetherInvite) {
        scope.launch {
            fetchItemIfNeeded(invite.itemId)
            if (_incomingInvite.value != null || _invites.value.none { it.roomId == invite.roomId }) return@launch
            _incomingInvite.value = invite
        }
    }

    private fun prefetchItem(id: String) {
        if (_inviteItems.value[id] != null || id in fetchingItemIds) return
        fetchingItemIds += id
        scope.launch {
            try {
                fetchItemIfNeeded(id)
            } finally {
                fetchingItemIds -= id
            }
        }
    }

    private fun showInPlayerInviteNotice(invite: TogetherInvite) {
        inPlayerNoticeJob?.cancel()
        inPlayerNoticeJob = scope.launch {
            fetchItemIfNeeded(invite.itemId)
            _inPlayerInviteNotice.value =
                "${invite.fromDisplayName} invited you to watch ${itemTitle(invite)} — check Home or Settings ▸ Watch Together"
            delay(6_000)
            _inPlayerInviteNotice.value = null
        }
    }

    fun itemTitle(invite: TogetherInvite): String {
        val item = _inviteItems.value[invite.itemId] ?: return "something"
        val series = item.seriesTitle
        val s = item.seasonNumber
        val e = item.episodeNumber
        if (!series.isNullOrEmpty() && s != null && e != null) {
            // Invite rows and alerts wrap, so keep "S1 E2" together.
            val code = LuneFormat.episodeCode(s, e)?.replace(' ', '\u00A0')
            return "$series $code"
        }
        val year = item.year
        return if (year != null && year > 0) "${item.title} ($year)" else item.title
    }

    /** Declines the launch offer and leaves that room. */
    suspend fun declineRejoin(pending: TogetherRoomResponse) {
        if (_pendingRejoin.value?.room?.id == pending.room.id) _pendingRejoin.value = null
        runCatching { client.removeTogetherMember(pending.room.id, "me") }
    }

    fun clearPendingRejoin() {
        _pendingRejoin.value = null
    }

    /** Household rooms the user may join (for the join screen). */
    suspend fun joinableRooms(): List<TogetherRoomSummary> {
        val overview = runCatching { client.togetherOverview() }.getOrNull() ?: return emptyList()
        applyInvites(overview.invites, notifyNew = false, isPlaying = false)
        return overview.joinable
    }

    /** Resets per-account state (sign-out, profile switch). */
    suspend fun resetForAccountChange() {
        leave()
        _pendingRejoin.value = null
        _invites.value = emptyList()
        _incomingInvite.value = null
        _inPlayerInviteNotice.value = null
        inPlayerNoticeJob?.cancel()
        inPlayerNoticeJob = null
        seenInviteKeys.clear()
        _inviteItems.value = emptyMap()
        fetchingItemIds.clear()
        didCheckForExistingRoom = false
    }

    companion object {
        private fun inviteKey(invite: TogetherInvite): String {
            val stamp = invite.invitedAt?.let { runCatching { Instant.parse(it).epochSecond.toString() }.getOrNull() ?: it } ?: ""
            return "${invite.roomId}:$stamp"
        }

        /** A user-facing message for a failed Watch Together request, capitalised. */
        fun message(error: Throwable, fallback: String = "Watch Together request failed"): String {
            val description = (error as? LuneApiError)?.message?.trim().orEmpty()
            if (description.isEmpty()) return fallback
            return description.replaceFirstChar { it.titlecase(Locale.getDefault()) }
        }

        /** "Sam", "Sam and Ana", "Sam, Ana and 2 more". */
        fun formatNames(names: List<String>): String = when (names.size) {
            0 -> ""
            1 -> names[0]
            2 -> "${names[0]} and ${names[1]}"
            else -> "${names[0]}, ${names[1]} and ${names.size - 2} more"
        }
    }
}
