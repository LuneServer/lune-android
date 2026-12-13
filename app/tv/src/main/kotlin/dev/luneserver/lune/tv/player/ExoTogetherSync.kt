package dev.luneserver.lune.tv.player

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.luneserver.lune.core.network.models.TogetherActionKind
import dev.luneserver.lune.core.network.models.TogetherCloseReason
import dev.luneserver.lune.core.network.models.TogetherControlAction
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.core.network.models.TogetherRoom
import dev.luneserver.lune.core.network.together.TogetherPlayerSnapshot
import dev.luneserver.lune.core.network.together.TogetherSyncDecision
import dev.luneserver.lune.core.network.together.TogetherSyncState
import dev.luneserver.lune.core.network.together.TogetherTimeline
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import dev.luneserver.lune.tv.together.WatchTogetherSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max

/**
 * Keeps the ExoPlayer on a Watch Together room's shared timeline (port of lune-apple's
 * `AetherTogetherSync`). While bound, the room — not this player — decides when to play and where:
 * every 200 ms (immediately on a new `seq`, and exactly on a future start anchor) it runs
 * [TogetherSyncState.tick] and applies the seek / play / pause / playback-rate nudge it returns,
 * then reports this member's status in the session heartbeat. Main-thread only.
 */
class ExoTogetherSync {
    /** The bound membership (null outside a room). Compose-observable. */
    var session by mutableStateOf<WatchTogetherSession?>(null)
        private set

    /** Short-lived "Sam paused" / "Watch Together ended" notice for the status pill. */
    var notice by mutableStateOf<String?>(null)
        private set

    /** Seconds left in a synchronised start countdown, or null. */
    var countdownSeconds by mutableStateOf<Int?>(null)
        private set

    var player: ExoPlayer? = null

    /** The item the player is showing (or loading). */
    var localItemId: String? = null

    /** A negotiated plan is loaded into the player. */
    var hasPlan: Boolean = false

    /** Switch the player to the room's item at the shared position. */
    var onFollowItem: (itemId: String, startPositionMs: Long) -> Unit = { _, _ -> }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var syncState = TogetherSyncState()
    private var appliedRate = 1.0
    private var seekInFlight = false
    private var seekInFlightSince = 0.0
    private var loopJob: Job? = null
    private var anchorJob: Job? = null
    private var scheduledAnchor = -1L
    private var seekSendJob: Job? = null
    private var noticeJob: Job? = null
    private var roomJob: Job? = null
    private var seenSeq: Long? = null
    private var seenActionAt: String? = null
    private var followRequestedItemId: String? = null

    val isActive: Boolean get() = session != null

    // ── Membership ───────────────────────────────────────────────────────────

    fun bind(next: WatchTogetherSession?) {
        if (next === session) return
        loopJob?.cancel(); loopJob = null
        anchorJob?.cancel(); anchorJob = null
        seekSendJob?.cancel(); seekSendJob = null
        roomJob?.cancel(); roomJob = null
        scheduledAnchor = -1
        followRequestedItemId = null
        syncState = TogetherSyncState()
        countdownSeconds = null
        session = next
        seenSeq = next?.room?.value?.seq
        seenActionAt = next?.room?.value?.lastAction?.at
        if (next == null) {
            resetRate()
            return
        }
        tick()
        loopJob = scope.launch {
            while (isActive) {
                delay(TICK_INTERVAL_MS)
                tick()
            }
        }
        roomJob = scope.launch {
            next.room.collect { roomDidChange() }
        }
    }

    fun handleClosed(reason: TogetherCloseReason) {
        bind(null)
        when (reason) {
            TogetherCloseReason.REMOVED -> showNotice("You were removed from the Watch Together room", 5_000)
            TogetherCloseReason.ROOM_ENDED -> showNotice("Watch Together ended", 5_000)
            else -> Unit
        }
    }

    fun release() {
        bind(null)
        scope.cancel()
    }

    // ── Player observation ───────────────────────────────────────────────────

    fun noteItemLoading(itemId: String) {
        localItemId = itemId
        syncState.resetEpoch()
        if (followRequestedItemId == itemId) followRequestedItemId = null
    }

    /** ExoPlayer reached READY after a seek: corrections may resume. */
    fun notePlaybackState(state: Int) {
        if (state == Player.STATE_READY) seekInFlight = false
    }

    fun preciseTimeSeconds(): Double = (player?.currentPosition ?: 0L).coerceAtLeast(0L) / 1000.0

    // ── Room updates ─────────────────────────────────────────────────────────

    private fun roomDidChange() {
        val session = session ?: return
        val room = session.room.value
        if (room.seq != seenSeq) {
            seenSeq = room.seq
            tick()
        }
        val action = room.lastAction ?: return
        if (action.at == seenActionAt) return
        seenActionAt = action.at
        if (action.memberId == session.memberId) return
        val name = action.displayName?.takeIf { it.isNotEmpty() } ?: "Someone"
        when (action.kind) {
            TogetherActionKind.PLAY -> showNotice("$name pressed play")
            TogetherActionKind.PAUSE -> showNotice("$name paused")
            TogetherActionKind.SEEK -> showNotice("$name jumped to ${LuneFormat.formatTimecode(action.positionMs)}")
            TogetherActionKind.SET_ITEM -> showNotice("$name changed what’s playing")
            TogetherActionKind.START -> showNotice("$name started playback")
            else -> Unit
        }
    }

    // ── Sync loop ────────────────────────────────────────────────────────────

    fun tick() {
        val session = session ?: return
        if (session.isClosed) return
        val player = player ?: return
        val room = session.room.value
        val serverNow = session.serverNowMs()
        val now = now()
        scheduleAnchorTick(room, serverNow)

        // A seek that never settles (network stall) must not freeze corrections forever.
        if (seekInFlight && now - seekInFlightSince > SEEK_IN_FLIGHT_TIMEOUT) seekInFlight = false

        val state = player.playbackState
        val loaded = hasPlan && state != Player.STATE_IDLE
        val snapshot = TogetherPlayerSnapshot(
            itemId = localItemId,
            isLoaded = loaded,
            positionSeconds = preciseTimeSeconds(),
            isPlaying = player.playWhenReady && state == Player.STATE_READY,
            isSeeking = seekInFlight,
            isBuffering = state == Player.STATE_BUFFERING,
            hasEnded = state == Player.STATE_ENDED,
            rate = appliedRate,
        )
        val decision = syncState.tick(
            room = room,
            serverNowMs = serverNow,
            canWatch = session.canWatch,
            player = snapshot,
            isUserScrubbing = false,
            seekInFlight = seekInFlight,
            now = now,
        )
        when (val transport = decision.transport) {
            TogetherSyncDecision.Transport.None -> Unit
            TogetherSyncDecision.Transport.Play -> player.playWhenReady = true
            TogetherSyncDecision.Transport.Pause -> player.playWhenReady = false
            is TogetherSyncDecision.Transport.Seek -> performSeek(transport.toSeconds, player)
        }
        decision.rate?.let { applyRate(it, player) }
        val countdown = if (decision.isCountingDown) TogetherTimeline.countdownSeconds(room, serverNow) else null
        if (countdown != countdownSeconds) countdownSeconds = countdown

        // Follow the room to its item (someone changed episode, or we joined mid-switch).
        if (room.itemId != localItemId && session.canWatch && followRequestedItemId != room.itemId) {
            followRequestedItemId = room.itemId
            syncState.resetEpoch()
            onFollowItem(room.itemId, session.expectedPositionMs().toLong())
        }
        session.report(decision.status, decision.positionMs, decision.epoch)
    }

    private fun scheduleAnchorTick(room: TogetherRoom, serverNow: Double) {
        if (room.state != TogetherPlaybackState.PLAYING) return
        if (room.anchorServerTimeMs.toDouble() <= serverNow || room.anchorServerTimeMs == scheduledAnchor) return
        scheduledAnchor = room.anchorServerTimeMs
        anchorJob?.cancel()
        val delayMs = ceil(room.anchorServerTimeMs - serverNow).toLong()
        anchorJob = scope.launch {
            delay(delayMs)
            tick()
        }
    }

    private fun performSeek(seconds: Double, player: ExoPlayer) {
        seekInFlight = true
        seekInFlightSince = now()
        // ExoPlayer's default SeekParameters are EXACT, so a keyframe miss won't trigger another correction.
        player.seekTo((max(0.0, seconds) * 1000).toLong())
    }

    private fun applyRate(rate: Double, player: ExoPlayer) {
        appliedRate = rate
        player.playbackParameters = PlaybackParameters(rate.toFloat())
    }

    private fun resetRate() {
        if (appliedRate == 1.0) return
        appliedRate = 1.0
        player?.playbackParameters = PlaybackParameters.DEFAULT
    }

    // ── Local intents ────────────────────────────────────────────────────────

    /** False (with a notice) when this member may not control playback. */
    fun mayControl(message: String = "Only the host can control playback"): Boolean {
        val session = session ?: return true
        if (session.canControl) return true
        showNotice(message)
        return false
    }

    /** Play/pause from the remote: a Start vote in the lobby, else a room play/pause. */
    fun requestPlayPause() {
        val session = session ?: return
        val room = session.room.value
        if (room.state == TogetherPlaybackState.LOBBY) {
            if (!session.canWatch) return
            val nextReady = !(session.me?.startReady ?: false)
            send { session.setStartReady(nextReady) }
            return
        }
        if (!mayControl()) return
        if (room.state == TogetherPlaybackState.PAUSED) {
            send { session.control(TogetherControlAction.PLAY) }
            return
        }
        syncState.hold(TogetherSyncState.PAUSE_HOLD, room.seq, now())
        val positionMs = (max(0.0, preciseTimeSeconds()) * 1000).toLong()
        player?.playWhenReady = false
        send { session.control(TogetherControlAction.PAUSE, positionMs = positionMs) }
    }

    /** A local seek (already applied to the player) the room should follow. */
    fun noteLocalSeek(toSeconds: Double, immediate: Boolean = false, thenPlay: Boolean = false) {
        val session = session ?: return
        syncState.hold(TogetherSyncState.SEEK_HOLD, session.room.value.seq, now())
        seekSendJob?.cancel()
        val positionMs = (max(0.0, toSeconds) * 1000).toLong()
        seekSendJob = scope.launch {
            if (!immediate) delay(SEEK_SEND_DEBOUNCE_MS)
            runSend { session.control(TogetherControlAction.SEEK, positionMs = positionMs) }
            if (thenPlay && session.room.value.state == TogetherPlaybackState.PAUSED) {
                runSend { session.control(TogetherControlAction.PLAY) }
            }
        }
    }

    /** Asks the room to move to [itemId] (next episode); the player follows like everyone else. */
    fun requestSetItem(itemId: String, silent: Boolean = false) {
        val session = session ?: return
        if (!session.canControl) {
            if (!silent) showNotice("Only the host can change what’s playing")
            return
        }
        send { session.control(TogetherControlAction.SET_ITEM, itemId = itemId) }
    }

    private fun send(operation: suspend () -> Unit) {
        scope.launch { runSend(operation) }
    }

    private suspend fun runSend(operation: suspend () -> Unit) {
        try {
            operation()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            showNotice(WatchTogetherCoordinator.message(e))
        }
    }

    // ── Notices ──────────────────────────────────────────────────────────────

    fun showNotice(message: String, durationMs: Long = 3_500) {
        noticeJob?.cancel()
        notice = message
        noticeJob = scope.launch {
            delay(durationMs)
            notice = null
        }
    }

    companion object {
        const val TICK_INTERVAL_MS = 200L
        const val SEEK_SEND_DEBOUNCE_MS = 250L
        private const val SEEK_IN_FLIGHT_TIMEOUT = 5.0

        private fun now(): Double = SystemClock.elapsedRealtimeNanos() / 1_000_000_000.0
    }
}
