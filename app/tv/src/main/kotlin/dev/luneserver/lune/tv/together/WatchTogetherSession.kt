package dev.luneserver.lune.tv.together

import android.os.SystemClock
import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.client.TogetherStreamEvent
import dev.luneserver.lune.core.network.client.togetherEvents
import dev.luneserver.lune.core.network.models.TogetherCloseReason
import dev.luneserver.lune.core.network.models.TogetherControlAction
import dev.luneserver.lune.core.network.models.TogetherControlMode
import dev.luneserver.lune.core.network.models.TogetherInviteResult
import dev.luneserver.lune.core.network.models.TogetherLocalStatus
import dev.luneserver.lune.core.network.models.TogetherMember
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.core.network.models.TogetherRoom
import dev.luneserver.lune.core.network.models.TogetherRoomResponse
import dev.luneserver.lune.core.network.together.TogetherClock
import dev.luneserver.lune.core.network.together.TogetherTimeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * One Watch Together membership: follows the room over SSE, sends 2 s heartbeats (which also
 * refine the server clock offset), and exposes the latest room snapshot. Port of lune-apple's
 * `WatchTogetherSession`. All state is touched on the main thread.
 */
class WatchTogetherSession(response: TogetherRoomResponse, private val client: LuneClient) {
    val roomId: String = response.room.id
    val memberId: String = response.memberId

    private val _room = MutableStateFlow(response.room)
    val room: StateFlow<TogetherRoom> = _room.asStateFlow()

    private val _closedReason = MutableStateFlow<TogetherCloseReason?>(null)
    val closedReason: StateFlow<TogetherCloseReason?> = _closedReason.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clock = TogetherClock(response.room.serverTimeMs, wallMs())
    private var local = Local(TogetherLocalStatus.LOADING, 0, 0)
    private var heartbeatJob: Job? = null
    private var streamJob: Job? = null
    private var heartbeatInFlight = false
    private var heartbeatQueued = false
    private var isStarted = false

    private data class Local(val status: TogetherLocalStatus, val positionMs: Long, val epoch: Long)

    // ── Derived state ────────────────────────────────────────────────────────

    val me: TogetherMember? get() = _room.value.member(memberId)
    val isHost: Boolean get() = _room.value.hostMemberId == memberId
    val isInLobby: Boolean get() = _room.value.state == TogetherPlaybackState.LOBBY
    val canControl: Boolean get() = _room.value.controlMode == TogetherControlMode.EVERYONE || isHost
    val canWatch: Boolean get() = me?.canWatch ?: true
    val isClosed: Boolean get() = _closedReason.value != null

    fun serverNowMs(): Double = clock.serverNow(wallMs())

    fun expectedPositionMs(): Double = TogetherTimeline.expectedPositionMs(_room.value, serverNowMs())

    // ── Lifecycle ────────────────────────────────────────────────────────────

    fun start() {
        if (isStarted || isClosed) return
        isStarted = true
        openStream()
        heartbeatJob = scope.launch {
            while (isActive) {
                sendHeartbeat()
                delay(HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    fun stop() {
        isStarted = false
        heartbeatJob?.cancel()
        heartbeatJob = null
        streamJob?.cancel()
        streamJob = null
    }

    /** Leaves the room (best effort) and closes this membership as [TogetherCloseReason.LEFT]. */
    suspend fun leave() {
        stop()
        close(TogetherCloseReason.LEFT)
        runCatching { client.removeTogetherMember(roomId, "me") }
        scope.cancel()
    }

    /** Releases resources without leaving the room on the server. */
    fun dispose() {
        stop()
        scope.cancel()
    }

    // ── Reporting & control ──────────────────────────────────────────────────

    /** Records local playback; a status or epoch change sends a heartbeat straight away. */
    fun report(status: TogetherLocalStatus, positionMs: Long, epoch: Long) {
        val changed = status != local.status || epoch != local.epoch
        local = Local(status, maxOf(0L, positionMs), epoch)
        if (changed) scope.launch { sendHeartbeat() }
    }

    suspend fun control(action: TogetherControlAction, positionMs: Long? = null, itemId: String? = null): TogetherRoom {
        val updated = client.controlTogetherRoom(roomId, action, positionMs, itemId)
        apply(updated)
        return updated
    }

    suspend fun setStartReady(ready: Boolean) {
        control(if (ready) TogetherControlAction.READY else TogetherControlAction.UNREADY)
    }

    suspend fun startNow() {
        control(TogetherControlAction.START)
    }

    suspend fun invite(
        usernames: List<String>? = null,
        userIds: List<String>? = null,
        groupIds: List<String>? = null,
    ): List<TogetherInviteResult> = client.inviteToTogetherRoom(roomId, usernames, userIds, groupIds)

    suspend fun updateSettings(controlMode: TogetherControlMode? = null, waitForAll: Boolean? = null, locked: Boolean? = null) {
        apply(client.updateTogetherRoom(roomId, controlMode, waitForAll, locked))
    }

    suspend fun removeMember(id: String) {
        client.removeTogetherMember(roomId, id)
    }

    // ── Internals ────────────────────────────────────────────────────────────

    private fun close(reason: TogetherCloseReason) {
        if (isClosed) return
        stop()
        _closedReason.value = reason
    }

    private fun apply(snapshot: TogetherRoom) {
        if (isClosed || snapshot.id != roomId) return
        // Member-only changes keep the same seq, so accept equal seqs.
        if (snapshot.seq < _room.value.seq) return
        if (snapshot != _room.value) _room.value = snapshot
    }

    private fun openStream() {
        if (streamJob != null) return
        streamJob = scope.launch {
            var refused = false
            client.togetherEvents(roomId).collect { event ->
                when (event) {
                    TogetherStreamEvent.Connected -> Unit
                    is TogetherStreamEvent.State -> apply(event.room)
                    is TogetherStreamEvent.Closed -> {
                        close(event.reason)
                        return@collect
                    }
                    is TogetherStreamEvent.Refused -> refused = true
                }
            }
            if (!isActive) return@launch
            streamJob = null
            // A refused stream (403/404) closes for good: find out whether the room is gone.
            if (refused) resync(reopenStream = true)
        }
    }

    private suspend fun resync(reopenStream: Boolean = false) {
        try {
            apply(client.togetherRoom(roomId).room)
            if (reopenStream && isStarted && streamJob == null) {
                delay(1_000)
                if (isStarted && streamJob == null && !isClosed) openStream()
            }
        } catch (e: Exception) {
            handleMembershipError(e)
        }
    }

    private fun handleMembershipError(error: Exception) {
        when ((error as? LuneApiError)?.httpStatus) {
            404 -> close(TogetherCloseReason.ROOM_ENDED)
            403 -> close(TogetherCloseReason.REMOVED)
        }
    }

    private suspend fun sendHeartbeat() {
        if (!isStarted || isClosed) return
        if (heartbeatInFlight) {
            heartbeatQueued = true
            return
        }
        heartbeatInFlight = true
        try {
            val sentAt = SystemClock.elapsedRealtimeNanos()
            val sentWall = wallMs()
            val snapshot = local
            val ack = client.togetherHeartbeat(roomId, snapshot.status, snapshot.positionMs, snapshot.epoch)
            val rttMs = (SystemClock.elapsedRealtimeNanos() - sentAt) / 1_000_000.0
            clock.addSample(ack.serverTimeMs, sentWall, rttMs)
            if (ack.seq > _room.value.seq) {
                // Missed an SSE update (reconnecting); fetch the snapshot.
                scope.launch { resync() }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            handleMembershipError(e)
        } finally {
            heartbeatInFlight = false
            if (heartbeatQueued) {
                heartbeatQueued = false
                scope.launch { sendHeartbeat() }
            }
        }
    }

    companion object {
        const val HEARTBEAT_INTERVAL_MS = 2_000L

        private fun wallMs(): Double = System.currentTimeMillis().toDouble()
    }
}
