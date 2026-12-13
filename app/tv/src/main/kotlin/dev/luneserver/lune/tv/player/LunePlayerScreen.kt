package dev.luneserver.lune.tv.player

import android.graphics.Color as AndroidColor
import android.net.Uri
import android.util.TypedValue
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.focus.onFocusChanged
import dev.luneserver.lune.core.ui.components.LocalLuneArtworkContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.models.MediaItemDetailDTO
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.PlaybackPlan
import dev.luneserver.lune.core.network.models.SubtitleStyle
import dev.luneserver.lune.core.network.playback.AutoSkipPolicy
import dev.luneserver.lune.core.network.playback.SkipSegmentTracker
import dev.luneserver.lune.core.network.playback.SkipState
import dev.luneserver.lune.core.network.playback.UpNextPhase
import dev.luneserver.lune.core.network.playback.UpNextTiming
import dev.luneserver.lune.core.ui.components.LuneArtworkImage
import dev.luneserver.lune.core.ui.components.LuneBackdropCard
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePillBadge
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneTheme
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.navigation.PlaybackLaunchRequest
import kotlinx.coroutines.delay
import androidx.compose.material.icons.filled.Groups
import androidx.compose.runtime.collectAsState
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import dev.luneserver.lune.tv.together.WatchTogetherLobbyCard
import dev.luneserver.lune.tv.together.WatchTogetherPanel
import dev.luneserver.lune.tv.together.WatchTogetherSession
import dev.luneserver.lune.tv.together.WatchTogetherStatusPill
import dev.luneserver.lune.tv.together.togetherStatusText
import kotlinx.coroutines.launch

private enum class PlayerDrawerTab(val label: String) {
    INFO("Info"),
    CHAPTERS("Chapters"),
    MEDIA_INFO("Media Info"),
}

private val QUALITY_PRESETS: List<Pair<Long?, String>> = listOf(
    null to "Original",
    20_000_000L to "20 Mbps",
    10_000_000L to "10 Mbps",
    5_000_000L to "5 Mbps",
)

@OptIn(UnstableApi::class)
@Composable
fun LunePlayerScreen(
    authSession: AuthSession,
    launchRequest: PlaybackLaunchRequest,
    onPlayNext: (PlaybackLaunchRequest) -> Unit,
    onDismiss: () -> Unit,
    together: WatchTogetherCoordinator? = null,
) {
    // Cinema-dark invariant: playback is always dark regardless of System/Light preference.
    LuneTheme(forceDark = true) {
        val colors = LuneThemeTokens.colors
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val prefs = authSession.currentUser?.preferences

        var detail by remember(launchRequest.itemId) { mutableStateOf<MediaItemDetailDTO?>(null) }
        var plan by remember(launchRequest.itemId) { mutableStateOf<PlaybackPlan?>(null) }
        var nextEpisode by remember(launchRequest.itemId) { mutableStateOf<MediaItemSummaryDTO?>(null) }
        var errorMessage by remember(launchRequest.itemId) { mutableStateOf<String?>(null) }

        var selectedBitrate by remember(launchRequest.itemId) { mutableStateOf<Long?>(null) }
        var selectedAudioIdx by remember(launchRequest.itemId) { mutableStateOf(launchRequest.audioStreamIndex) }
        var selectedSubtitleId by remember(launchRequest.itemId) { mutableStateOf(launchRequest.subtitleId) }
        var subtitleStyle by remember { mutableStateOf(prefs?.effectiveSubtitleStyle ?: SubtitleStyle.Default) }
        var reloadNonce by remember(launchRequest.itemId) { mutableIntStateOf(0) }

        var isPlaying by remember { mutableStateOf(true) }
        var isBuffering by remember { mutableStateOf(true) }
        var positionMs by remember { mutableLongStateOf(0L) }
        var durationMs by remember { mutableLongStateOf(0L) }
        var hasEnded by remember { mutableStateOf(false) }

        var hudVisible by remember { mutableStateOf(true) }
        var hudInteractionNonce by remember { mutableIntStateOf(0) }
        var activeDrawerTab by remember { mutableStateOf<PlayerDrawerTab?>(null) }

        val skipTracker = remember(launchRequest.itemId) { SkipSegmentTracker() }
        var skipState by remember(launchRequest.itemId) { mutableStateOf(SkipState.None) }
        var upNextPhase by remember(launchRequest.itemId) { mutableStateOf<UpNextPhase?>(null) }
        var upNextCountdown by remember(launchRequest.itemId) { mutableStateOf<Int?>(null) }
        var upNextDismissed by remember(launchRequest.itemId) { mutableStateOf(false) }

        // ── Watch Together: while in a room, the room (not this player) decides when to play and where.
        val togetherSync = remember { ExoTogetherSync() }
        val noSession = remember { kotlinx.coroutines.flow.MutableStateFlow<WatchTogetherSession?>(null) }
        val membership by (together?.session ?: noSession).collectAsState()
        val closedReason by (membership?.closedReason ?: remember { kotlinx.coroutines.flow.MutableStateFlow(null) }).collectAsState()
        val activeTogether = membership?.takeIf { closedReason == null }
        val noRoom = remember { kotlinx.coroutines.flow.MutableStateFlow<dev.luneserver.lune.core.network.models.TogetherRoom?>(null) }
        val togetherRoom by (activeTogether?.room ?: noRoom).collectAsState()
        val inviteNotice by (together?.inPlayerInviteNotice ?: remember { kotlinx.coroutines.flow.MutableStateFlow(null) }).collectAsState()
        val isInTogetherLobby = activeTogether != null && togetherRoom?.state == TogetherPlaybackState.LOBBY
        var showTogetherPanel by remember { mutableStateOf(false) }
        var togetherPanelFocusInvite by remember { mutableStateOf(false) }

        // Build ExoPlayer with Jellyfin FFmpeg audio extension enabled
        val exoPlayer = remember(context) {
            val renderersFactory = DefaultRenderersFactory(context)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            val dataSourceFactory = OkHttpDataSource.Factory(authSession.client.httpClient)
            ExoPlayer.Builder(context, renderersFactory)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .build()
                .apply {
                    // In a room the room decides when to play: mount paused and let the sync start it.
                    playWhenReady = together?.activeSession == null
                }
        }

        LaunchedEffect(exoPlayer) {
            togetherSync.player = exoPlayer
            togetherSync.onFollowItem = { itemId, startMs ->
                onPlayNext(PlaybackLaunchRequest(itemId = itemId, startPositionMs = startMs.coerceAtLeast(0L)))
            }
        }

        LaunchedEffect(activeTogether?.roomId) {
            togetherSync.bind(activeTogether)
            if (activeTogether == null) showTogetherPanel = false
        }

        LaunchedEffect(closedReason) {
            val reason = closedReason ?: return@LaunchedEffect
            togetherSync.handleClosed(reason)
            together?.discardClosedSession()
        }

        LaunchedEffect(togetherRoom?.state) {
            if (togetherRoom?.state != TogetherPlaybackState.LOBBY && showTogetherPanel && !hudVisible) showTogetherPanel = false
        }

        DisposableEffect(exoPlayer) {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    togetherSync.notePlaybackState(playbackState)
                    isBuffering = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_ENDED) {
                        hasEnded = true
                    }
                }
            }
            exoPlayer.addListener(listener)
            onDispose {
                val activePlan = plan
                val finalPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val finalDur = exoPlayer.duration.coerceAtLeast(durationMs)
                exoPlayer.removeListener(listener)
                // Leaving the player leaves the Watch Together room.
                togetherSync.release()
                together?.leaveInBackground()
                exoPlayer.release()
                if (activePlan != null) {
                    scope.launch {
                        val completed = finalDur > 0 && finalPos >= finalDur - 15_000L
                        runCatching {
                            authSession.client.updateProgress(
                                itemId = activePlan.itemId,
                                positionMs = finalPos,
                                completed = if (completed) true else null,
                                sessionId = activePlan.sessionId,
                            )
                        }
                        runCatching { authSession.client.stopPlaybackSession(activePlan.sessionId) }
                    }
                }
            }
        }

        // Negotiate playback & load stream
        LaunchedEffect(launchRequest.itemId, selectedBitrate, selectedAudioIdx, reloadNonce) {
            errorMessage = null
            isBuffering = true
            hasEnded = false
            togetherSync.noteItemLoading(launchRequest.itemId)
            togetherSync.hasPlan = false
            try {
                val loadedDetail = detail ?: authSession.client.itemDetail(launchRequest.itemId).also { detail = it }
                if (loadedDetail.kind == "episode" && nextEpisode == null) {
                    nextEpisode = runCatching { authSession.client.nextEpisode(launchRequest.itemId) }.getOrNull()
                }

                val explicitStart = if (reloadNonce > 0) exoPlayer.currentPosition else launchRequest.startPositionMs
                val caps = AndroidTvCapabilities.probe(
                    context = context,
                    audioStreamIndex = selectedAudioIdx,
                    startPositionMs = explicitStart,
                    maxBitrate = selectedBitrate,
                    forceTranscode = if (selectedBitrate != null) true else null,
                )
                val negotiated = authSession.client.negotiatePlayback(launchRequest.itemId, caps)
                plan = negotiated
                durationMs = negotiated.durationMs.takeIf { it > 0 } ?: loadedDetail.durationMs
                skipTracker.reset(negotiated.segments)

                val streamUrl = authSession.client.resolveUrl(negotiated.streamUrl)
                    ?: throw IllegalStateException("Invalid stream URL")

                val subtitleConfigs = negotiated.subtitles.mapNotNull { sub ->
                    val subUrl = authSession.client.resolveUrl(sub.url) ?: return@mapNotNull null
                    val mime = when (sub.format?.lowercase()) {
                        "ass", "ssa" -> MimeTypes.TEXT_SSA
                        "srt", "subrip" -> MimeTypes.APPLICATION_SUBRIP
                        else -> MimeTypes.TEXT_VTT
                    }
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUrl))
                        .setId(sub.index.toString())
                        .setLabel(LuneFormat.subtitleTrackLabel(sub))
                        .setLanguage(sub.language.ifBlank { null })
                        .setMimeType(mime)
                        .setSelectionFlags(
                            if (selectedSubtitleId == sub.index.toString() ||
                                (selectedSubtitleId == null && negotiated.selectedSubtitleIndex == sub.index)
                            ) C.SELECTION_FLAG_DEFAULT else 0
                        )
                        .build()
                }

                val mediaItem = MediaItem.Builder()
                    .setUri(Uri.parse(streamUrl))
                    .setSubtitleConfigurations(subtitleConfigs)
                    .build()

                val startPos = when {
                    explicitStart != null && explicitStart < 1_000L -> 0L
                    explicitStart != null -> explicitStart
                    negotiated.resumePositionMs > 0 -> negotiated.resumePositionMs
                    else -> 0L
                }

                exoPlayer.setMediaItem(mediaItem, startPos)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = !togetherSync.isActive
                togetherSync.hasPlan = true
                togetherSync.tick()

                // Turn off subtitles if explicitly requested
                if (selectedSubtitleId == PlaybackLaunchRequest.SUBTITLES_OFF_ID) {
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                }
            } catch (e: Throwable) {
                errorMessage = e.message ?: "Failed to start playback"
                isBuffering = false
            }
        }

        /** Next episode: in a room it is everyone's, so ask the room and follow it like other members. */
        fun playNextEpisode(next: MediaItemSummaryDTO, automatic: Boolean = false) {
            if (togetherSync.isActive) {
                togetherSync.requestSetItem(next.id, silent = automatic)
            } else {
                onPlayNext(PlaybackLaunchRequest(itemId = next.id, startPositionMs = 0L))
            }
        }

        fun togglePlayPause() {
            if (togetherSync.isActive) togetherSync.requestPlayPause() else exoPlayer.playWhenReady = !exoPlayer.playWhenReady
        }

        /** A user seek; in a room it goes to everyone (or is refused in host-only rooms). */
        fun userSeek(targetMs: Long) {
            if (togetherSync.isActive && !togetherSync.mayControl()) return
            val clamped = targetMs.coerceIn(0L, if (durationMs > 0) durationMs else Long.MAX_VALUE)
            exoPlayer.seekTo(clamped)
            togetherSync.noteLocalSeek(clamped / 1000.0)
        }

        // Playhead polling, skip segment evaluation, Up Next trigger, and periodic progress sync
        LaunchedEffect(plan?.sessionId) {
            val activePlan = plan ?: return@LaunchedEffect
            var lastSyncTime = System.currentTimeMillis()
            while (true) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration.takeIf { it > 0 } ?: durationMs
                positionMs = pos
                if (dur > 0) durationMs = dur

                val isEp = detail?.kind == "episode"
                val canAdvance = nextEpisode != null && (prefs?.autoplayNext ?: true)
                val policy = AutoSkipPolicy.from(prefs, isEpisode = isEp, canAdvanceToNext = canAdvance)
                val nextSkip = skipTracker.update(pos, dur, policy)
                skipState = nextSkip

                val seg = nextSkip.segment
                // In a room only the host auto-skips (it moves everyone); others keep the Skip pill.
                val mayAutoSkip = togetherSync.session?.isHost ?: true
                if (nextSkip.shouldSkipNow && seg != null && mayAutoSkip) {
                    skipTracker.markHandled(seg)
                    if (nextSkip.endsPlayback && canAdvance && nextEpisode != null) {
                        playNextEpisode(nextEpisode!!, automatic = true)
                        if (!togetherSync.isActive) return@LaunchedEffect
                    } else {
                        exoPlayer.seekTo(seg.endMs)
                        togetherSync.noteLocalSeek(seg.endMs / 1000.0, immediate = true)
                    }
                }

                // Up Next timing
                if (canAdvance && !upNextDismissed && nextEpisode != null) {
                    val phase = UpNextTiming.phase(pos, dur, activePlan.segments, hasEnded)
                    if (phase != null && phase != upNextPhase) {
                        upNextPhase = phase
                        upNextCountdown = UpNextTiming.startingCountdown(phase, upNextCountdown)
                    } else if (phase == null) {
                        upNextPhase = null
                        upNextCountdown = null
                    }
                }

                // Periodic progress sync every 10s
                val now = System.currentTimeMillis()
                if (now - lastSyncTime >= 10_000L && isPlaying) {
                    lastSyncTime = now
                    runCatching {
                        authSession.client.updateProgress(
                            itemId = activePlan.itemId,
                            positionMs = pos,
                            sessionId = activePlan.sessionId,
                        )
                    }
                }

                delay(500L)
            }
        }

        // Up Next countdown ticker
        LaunchedEffect(upNextPhase, upNextDismissed) {
            if (upNextPhase == null || upNextDismissed) return@LaunchedEffect
            while ((upNextCountdown ?: 0) > 0) {
                delay(1_000L)
                val nextVal = (upNextCountdown ?: 1) - 1
                upNextCountdown = nextVal
                if (nextVal <= 0) {
                    nextEpisode?.let { ep -> playNextEpisode(ep, automatic = true) }
                    return@LaunchedEffect
                }
            }
        }

        // ── Scrubbing: D-pad left/right moves a target (with a trickplay preview); the seek lands on
        // Select or once the remote goes quiet, Back cancels.
        val trickplay = remember { TrickplayPreviewStore() }
        val artworkContext = LocalLuneArtworkContext.current
        LaunchedEffect(plan?.trickplay) { trickplay.configure(plan?.trickplay, context, artworkContext) }
        var scrubTargetMs by remember { mutableStateOf<Long?>(null) }
        var scrubNonce by remember { mutableIntStateOf(0) }
        var scrubberFocused by remember { mutableStateOf(false) }

        fun commitScrub() {
            val target = scrubTargetMs ?: return
            scrubTargetMs = null
            userSeek(target)
        }

        /** Moves the scrub target; held keys (repeat count) speed it up. */
        fun stepScrub(forward: Boolean, repeatCount: Int) {
            if (durationMs <= 0) return
            if (togetherSync.isActive && !togetherSync.mayControl()) {
                togetherSync.showNotice("Only the host can seek")
                return
            }
            val step = when {
                repeatCount >= 30 -> maxOf(120_000L, durationMs / 40)
                repeatCount >= 15 -> 60_000L
                repeatCount >= 5 -> 30_000L
                else -> 10_000L
            }
            val from = scrubTargetMs ?: exoPlayer.currentPosition
            val target = (from + if (forward) step else -step).coerceIn(0L, durationMs)
            scrubTargetMs = target
            scrubNonce++
            trickplay.prepare(target, scope)
        }

        LaunchedEffect(scrubTargetMs, scrubNonce) {
            if (scrubTargetMs == null) return@LaunchedEffect
            delay(SCRUB_COMMIT_DELAY_MS)
            commitScrub()
        }

        // Auto-hide HUD after 5s while playing and no drawer open
        LaunchedEffect(hudVisible, isPlaying, activeDrawerTab, hudInteractionNonce, scrubTargetMs) {
            if (hudVisible && isPlaying && activeDrawerTab == null && scrubTargetMs == null) {
                delay(5_000L)
                hudVisible = false
            }
        }

        BackHandler {
            when {
                scrubTargetMs != null -> scrubTargetMs = null
                showTogetherPanel -> showTogetherPanel = false
                isInTogetherLobby -> onDismiss()
                upNextPhase != null && !upNextDismissed -> {
                    upNextDismissed = true
                    skipState.segment?.let { skipTracker.markHandled(it) }
                }
                activeDrawerTab != null -> activeDrawerTab = null
                hudVisible -> hudVisible = false
                else -> onDismiss()
            }
        }

        fun revealHud() {
            hudVisible = true
            hudInteractionNonce++
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusable()
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    // The lobby and room panel own the remote while they are showing.
                    if ((isInTogetherLobby || showTogetherPanel) &&
                        ev.nativeKeyEvent.keyCode != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    ) {
                        return@onPreviewKeyEvent false
                    }
                    val keyCode = ev.nativeKeyEvent.keyCode
                    val isLeft = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_MEDIA_REWIND
                    val isRight = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                    // Scrub with the HUD hidden, on the focused timeline, or while a scrub is pending.
                    if ((isLeft || isRight) && upNextPhase == null &&
                        (!hudVisible || scrubberFocused || scrubTargetMs != null)
                    ) {
                        stepScrub(forward = isRight, repeatCount = ev.nativeKeyEvent.repeatCount)
                        revealHud()
                        return@onPreviewKeyEvent true
                    }
                    if (scrubTargetMs != null &&
                        (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
                    ) {
                        commitScrub()
                        revealHud()
                        return@onPreviewKeyEvent true
                    }
                    when (keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                            togglePlayPause()
                            revealHud()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            if (!hudVisible && upNextPhase == null) {
                                togglePlayPause()
                                revealHud()
                                true
                            } else {
                                hudInteractionNonce++
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND,
                        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            hudInteractionNonce++
                            false
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (!hudVisible) {
                                revealHud()
                                activeDrawerTab = PlayerDrawerTab.INFO
                                true
                            } else {
                                hudInteractionNonce++
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (activeDrawerTab != null) {
                                activeDrawerTab = null
                                revealHud()
                                true
                            } else {
                                revealHud()
                                false
                            }
                        }
                        else -> false
                    }
                },
        ) {
            // ── Video Surface + Synced Subtitle Style ────────────────────────
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        player = exoPlayer
                        keepScreenOn = true
                    }
                },
                update = { view ->
                    view.player = exoPlayer
                    view.subtitleView?.let { subView ->
                        val fg = when (subtitleStyle.color) {
                            SubtitleStyle.Color.WHITE -> AndroidColor.WHITE
                            SubtitleStyle.Color.YELLOW -> AndroidColor.rgb(255, 229, 92)
                            SubtitleStyle.Color.CYAN -> AndroidColor.rgb(100, 210, 255)
                            SubtitleStyle.Color.GREEN -> AndroidColor.rgb(100, 232, 138)
                            SubtitleStyle.Color.MAGENTA -> AndroidColor.rgb(255, 122, 217)
                        }
                        val bg = if (subtitleStyle.background) AndroidColor.argb(185, 9, 9, 11) else AndroidColor.TRANSPARENT
                        val edgeType = if (subtitleStyle.outline) CaptionStyleCompat.EDGE_TYPE_OUTLINE else CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                        subView.setStyle(
                            CaptionStyleCompat(fg, bg, AndroidColor.TRANSPARENT, edgeType, AndroidColor.BLACK, null)
                        )
                        val spSize = when (subtitleStyle.size) {
                            SubtitleStyle.Size.SMALL -> 18f
                            SubtitleStyle.Size.MEDIUM -> 22f
                            SubtitleStyle.Size.LARGE -> 28f
                        }
                        subView.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, spSize)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            // ── Buffering / Error State ──────────────────────────────────────
            if (isBuffering && errorMessage == null) {
                CircularProgressIndicator(
                    color = colors.accent,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            if (errorMessage != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(LuneRadius.lg))
                        .background(colors.surface.copy(alpha = 0.94f))
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("Playback Error", color = colors.danger, style = LuneFont.sectionTitle)
                    Text(errorMessage!!, color = colors.inkSecondary, style = LuneFont.body)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LunePrimaryButton(text = "Retry", onClick = { reloadNonce++ })
                        LuneGlassButton(text = "Close", onClick = onDismiss)
                    }
                }
            }

            // ── Floating Skip Segment Pill (when Up Next is not showing) ─────
            val activeSeg = skipState.segment
            if (activeSeg != null && (upNextPhase == null || upNextDismissed)) {
                val label = skipState.countdownRemaining?.let { activeSeg.countdownLabel(it) } ?: activeSeg.skipLabel
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 48.dp, bottom = if (hudVisible) 156.dp else 44.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (skipState.countdownRemaining != null) {
                        LuneGlassButton(
                            text = "Watch",
                            onClick = { skipTracker.markHandled(activeSeg) },
                        )
                    }
                    LunePrimaryButton(
                        text = label,
                        icon = Icons.Filled.SkipNext,
                        onClick = {
                            if (togetherSync.isActive && !togetherSync.mayControl()) return@LunePrimaryButton
                            skipTracker.markHandled(activeSeg)
                            if (skipState.endsPlayback && nextEpisode != null) {
                                playNextEpisode(nextEpisode!!)
                            } else {
                                userSeek(activeSeg.endMs)
                            }
                        },
                    )
                }
            }

            // ── Main Liquid-Style Dark HUD ───────────────────────────────────
            AnimatedVisibility(
                visible = hudVisible && (upNextPhase == null || upNextDismissed) && !isInTogetherLobby,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.65f),
                                0.35f to Color.Transparent,
                                0.65f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.88f),
                            )
                        )
                        .padding(horizontal = 48.dp, vertical = 32.dp),
                ) {
                    // Bottom HUD container
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        // Title + Format Pills + Action Buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                val titleText = detail?.let { d ->
                                    if (d.kind == "episode" && !d.seriesTitle.isNullOrBlank()) {
                                        "${d.seriesTitle} · ${LuneFormat.episodeSubtitle(d.toSummary())}"
                                    } else {
                                        d.title
                                    }
                                } ?: ""
                                Text(
                                    text = titleText,
                                    color = colors.accent,
                                    style = LuneFont.sectionTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    LuneFormat.formatResolution(detail?.videoWidth, detail?.videoHeight)?.let {
                                        LunePillBadge(it, onArtwork = true)
                                    }
                                    LuneFormat.formatHdr(detail?.videoHdr)?.let {
                                        LunePillBadge(it, onArtwork = true)
                                    }
                                    LuneFormat.formatChannels(detail?.audioChannels)?.let {
                                        LunePillBadge(it, onArtwork = true)
                                    }
                                }
                            }

                            // Transport & Track Actions
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LuneGlassButton(
                                    text = "-10s",
                                    icon = Icons.Filled.FastRewind,
                                    onClick = {
                                        userSeek(exoPlayer.currentPosition - 10_000L)
                                        revealHud()
                                    },
                                )
                                LunePrimaryButton(
                                    text = if (isPlaying) "Pause" else "Play",
                                    icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    onClick = {
                                        togglePlayPause()
                                        revealHud()
                                    },
                                )
                                LuneGlassButton(
                                    text = "+10s",
                                    icon = Icons.Filled.FastForward,
                                    onClick = {
                                        userSeek(exoPlayer.currentPosition + 10_000L)
                                        revealHud()
                                    },
                                )

                                // Audio picker
                                val audioTracks = plan?.audioTracks.orEmpty()
                                if (audioTracks.size > 1) {
                                    LuneGlassButton(
                                        text = "Audio",
                                        icon = Icons.Filled.GraphicEq,
                                        onClick = {
                                            val curIdx = audioTracks.indexOfFirst { it.index == (selectedAudioIdx ?: plan?.selectedAudioIndex) }
                                            val next = audioTracks[(curIdx + 1) % audioTracks.size]
                                            selectedAudioIdx = next.index
                                            reloadNonce++
                                            revealHud()
                                        },
                                    )
                                }

                                // Subtitle picker
                                val subs = plan?.subtitles.orEmpty()
                                if (subs.isNotEmpty()) {
                                    LuneGlassButton(
                                        text = if (selectedSubtitleId == PlaybackLaunchRequest.SUBTITLES_OFF_ID) "Subs: Off" else "Subtitles",
                                        icon = Icons.Filled.ClosedCaption,
                                        onClick = {
                                            val options = listOf(PlaybackLaunchRequest.SUBTITLES_OFF_ID) + subs.map { it.index.toString() }
                                            val cur = selectedSubtitleId ?: plan?.selectedSubtitleIndex?.toString()
                                                ?: PlaybackLaunchRequest.SUBTITLES_OFF_ID
                                            val next = options[(options.indexOf(cur) + 1) % options.size]
                                            selectedSubtitleId = next
                                            if (next == PlaybackLaunchRequest.SUBTITLES_OFF_ID) {
                                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                    .build()
                                            } else {
                                                val textGroup = exoPlayer.currentTracks.groups.firstOrNull { g ->
                                                    g.type == C.TRACK_TYPE_TEXT && (0 until g.length).any { i ->
                                                        g.getTrackFormat(i).id == next
                                                    }
                                                }
                                                val builder = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                if (textGroup != null) {
                                                    val idx = (0 until textGroup.length).firstOrNull { i ->
                                                        textGroup.getTrackFormat(i).id == next
                                                    } ?: 0
                                                    builder.setOverrideForType(TrackSelectionOverride(textGroup.mediaTrackGroup, idx))
                                                }
                                                exoPlayer.trackSelectionParameters = builder.build()
                                            }
                                            revealHud()
                                        },
                                    )
                                }

                                // Quality picker
                                LuneGlassButton(
                                    text = QUALITY_PRESETS.firstOrNull { it.first == selectedBitrate }?.second ?: "Original",
                                    icon = Icons.Filled.HighQuality,
                                    onClick = {
                                        val idx = QUALITY_PRESETS.indexOfFirst { it.first == selectedBitrate }.coerceAtLeast(0)
                                        selectedBitrate = QUALITY_PRESETS[(idx + 1) % QUALITY_PRESETS.size].first
                                        reloadNonce++
                                        revealHud()
                                    },
                                )

                                // Watch Together room panel
                                if (activeTogether != null) {
                                    LuneGlassButton(
                                        text = "Together · ${togetherRoom?.members?.size ?: 1}",
                                        icon = Icons.Filled.Groups,
                                        active = showTogetherPanel,
                                        onClick = {
                                            togetherPanelFocusInvite = false
                                            activeDrawerTab = null
                                            showTogetherPanel = !showTogetherPanel
                                            revealHud()
                                        },
                                    )
                                }

                                // Info / Chapters / Media Info drawer toggle
                                LuneGlassButton(
                                    text = "Info",
                                    icon = Icons.Filled.Info,
                                    active = activeDrawerTab != null,
                                    onClick = {
                                        activeDrawerTab = if (activeDrawerTab == null) PlayerDrawerTab.INFO else null
                                        revealHud()
                                    },
                                )
                            }
                        }

                        // Scrubber bar: focusable, so left/right on it scrubs (with a trickplay preview)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val shownMs = scrubTargetMs ?: positionMs
                            val frac = if (durationMs > 0) (shownMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            val playedFrac = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                val barWidth = maxWidth
                                val target = scrubTargetMs
                                if (target != null) {
                                    val previewWidth = TRICKPLAY_THUMB_WIDTH
                                    val x = (barWidth * frac - previewWidth / 2).coerceIn(0.dp, (barWidth - previewWidth).coerceAtLeast(0.dp))
                                    TrickplayScrubPreview(
                                        store = trickplay,
                                        targetMs = target,
                                        currentMs = positionMs,
                                        modifier = Modifier
                                            .width(previewWidth)
                                            .offset(x = x)
                                            .align(Alignment.BottomStart)
                                            .padding(bottom = 18.dp),
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(14.dp)
                                    .onFocusChanged { scrubberFocused = it.isFocused }
                                    .focusable(),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                val barHeight = if (scrubberFocused || scrubTargetMs != null) 8.dp else 6.dp
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(barHeight)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.White.copy(alpha = 0.25f)),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(playedFrac)
                                            .height(barHeight)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color.White.copy(alpha = if (scrubTargetMs != null) 0.55f else 1f)),
                                    )
                                    if (scrubTargetMs != null) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(frac)
                                                .height(barHeight)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(colors.accent.copy(alpha = 0.85f)),
                                        )
                                    }
                                }
                                if (scrubberFocused || scrubTargetMs != null) {
                                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                        Box(
                                            modifier = Modifier
                                                .offset(x = (maxWidth * frac - 7.dp).coerceAtLeast(0.dp))
                                                .size(14.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Color.White),
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = LuneFormat.formatTimecode(positionMs),
                                    color = colors.accent.copy(alpha = 0.85f),
                                    style = LuneFont.cardSubtitle,
                                )
                                Text(
                                    text = "-${LuneFormat.formatTimecode((durationMs - positionMs).coerceAtLeast(0L))}",
                                    color = colors.accent.copy(alpha = 0.70f),
                                    style = LuneFont.cardSubtitle,
                                )
                            }
                        }

                        // ── Uniform-Height Info / Chapters / Media Info Drawer ──
                        if (activeDrawerTab != null) {
                            PlayerInfoDrawer(
                                activeTab = activeDrawerTab!!,
                                onSelectTab = { activeDrawerTab = it },
                                detail = detail,
                                plan = plan,
                                onSeekChapter = { startMs ->
                                    userSeek(startMs)
                                    activeDrawerTab = null
                                    revealHud()
                                },
                            )
                        }
                    }
                }
            }

            // ── Watch Together: status pill, lobby, and room panel ───────────
            val status = togetherStatusText(
                session = activeTogether,
                room = togetherRoom,
                activeItemId = launchRequest.itemId,
                countdownSeconds = togetherSync.countdownSeconds,
                notice = togetherSync.notice,
                inviteNotice = inviteNotice,
            )
            if (status != null && !isInTogetherLobby) {
                WatchTogetherStatusPill(
                    text = status.first,
                    showsSpinner = status.second,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 28.dp),
                )
            }
            if (isInTogetherLobby) {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF09090B).copy(alpha = 0.62f)))
            }
            if (activeTogether != null && isInTogetherLobby && !showTogetherPanel) {
                WatchTogetherLobbyCard(
                    session = activeTogether,
                    title = detail?.let { d ->
                        if (d.kind == "episode" && !d.seriesTitle.isNullOrBlank()) "${d.seriesTitle} · ${d.title}" else d.title
                    } ?: "Watch Together",
                    onInvite = {
                        togetherPanelFocusInvite = true
                        showTogetherPanel = true
                    },
                    onLeave = { onDismiss() },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            if (activeTogether != null && showTogetherPanel && (isInTogetherLobby || hudVisible)) {
                WatchTogetherPanel(
                    session = activeTogether,
                    client = authSession.client,
                    focusInvite = togetherPanelFocusInvite,
                    onClose = { showTogetherPanel = false },
                    onLeave = {
                        val wasLobby = isInTogetherLobby
                        showTogetherPanel = false
                        togetherSync.bind(null)
                        together?.leaveInBackground()
                        if (wasLobby) onDismiss()
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 32.dp, top = 24.dp, bottom = 24.dp),
                )
            }

            // ── Up Next Credits Overlay ──────────────────────────────────────
            val upNextEp = nextEpisode
            if (upNextPhase != null && !upNextDismissed && upNextEp != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF09090B).copy(alpha = 0.86f))
                        .padding(48.dp),
                ) {
                    LuneArtworkImage(
                        pathOrUrl = upNextEp.backdropUrl ?: upNextEp.posterUrl,
                        contentDescription = upNextEp.title,
                        showWatermarkFallback = false,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(380.dp)
                            .height(214.dp)
                            .clip(RoundedCornerShape(LuneRadius.lg)),
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(440.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("UP NEXT", color = colors.accent.copy(alpha = 0.7f), style = LuneFont.pill)
                        Text(
                            text = upNextEp.seriesTitle ?: upNextEp.title,
                            color = colors.accent,
                            style = LuneFont.heroTitle,
                            maxLines = 2,
                        )
                        Text(
                            text = LuneFormat.episodeSubtitle(upNextEp),
                            color = colors.inkSecondary,
                            style = LuneFont.sectionTitle,
                        )
                        if (!upNextEp.overview.isNullOrBlank()) {
                            Text(
                                text = upNextEp.overview!!,
                                color = colors.inkSecondary,
                                style = LuneFont.body,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            LunePrimaryButton(
                                text = "Play Next in ${upNextCountdown ?: 0}",
                                icon = Icons.Filled.PlayArrow,
                                onClick = { playNextEpisode(upNextEp) },
                            )
                            LuneGlassButton(
                                text = "Watch Credits",
                                onClick = {
                                    upNextDismissed = true
                                    skipState.segment?.let { skipTracker.markHandled(it) }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerInfoDrawer(
    activeTab: PlayerDrawerTab,
    onSelectTab: (PlayerDrawerTab) -> Unit,
    detail: MediaItemDetailDTO?,
    plan: PlaybackPlan?,
    onSeekChapter: (Long) -> Unit,
) {
    val colors = LuneThemeTokens.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp) // Uniform height across Info / Chapters / Media Info tabs
            .clip(RoundedCornerShape(LuneRadius.lg))
            .background(colors.surface.copy(alpha = 0.92f))
            .border(1.dp, colors.hairline, RoundedCornerShape(LuneRadius.lg))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlayerDrawerTab.entries.forEach { tab ->
                LuneGlassButton(
                    text = tab.label,
                    active = tab == activeTab,
                    onClick = { onSelectTab(tab) },
                )
            }
        }

        when (activeTab) {
            PlayerDrawerTab.INFO -> {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    LuneArtworkImage(
                        pathOrUrl = detail?.posterUrl,
                        contentDescription = detail?.title,
                        modifier = Modifier
                            .width(84.dp)
                            .height(126.dp)
                            .clip(RoundedCornerShape(LuneRadius.sm)),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(detail?.title ?: "", color = colors.inkStrong, style = LuneFont.cardTitle)
                        Text(
                            text = detail?.overview ?: "No synopsis available.",
                            color = colors.inkSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            PlayerDrawerTab.CHAPTERS -> {
                val chapters = plan?.chapters.orEmpty()
                if (chapters.isEmpty()) {
                    Text("No chapters in this file.", color = colors.inkSecondary, style = LuneFont.body)
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(end = 16.dp),
                    ) {
                        items(chapters, key = { it.index }) { ch ->
                            LuneBackdropCard(
                                title = ch.title?.takeIf { it.isNotBlank() } ?: "Chapter ${ch.index + 1}",
                                subtitle = LuneFormat.formatTimecode(ch.startMs),
                                imageUrl = ch.thumbnailUrl ?: detail?.backdropUrl,
                                width = 164.dp,
                                onClick = { onSeekChapter(ch.startMs) },
                            )
                        }
                    }
                }
            }
            PlayerDrawerTab.MEDIA_INFO -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    plan?.let { p ->
                        Text(
                            text = "Playback: ${p.modeLabel}",
                            color = if (p.mode == "direct") colors.healthy else colors.telemetry,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (p.mode != "direct") {
                            val videoState = if (p.videoCopy) "Original (remuxed)" else "Transcoded"
                            val audioState = if (p.audioCopy) "Original (remuxed)" else "Transcoded"
                            Text("Video: $videoState · Audio: $audioState", color = colors.inkSecondary, fontSize = 13.sp)
                        }
                        p.hwAccel?.takeIf { it.isNotBlank() }?.let {
                            Text("Hardware: $it", color = colors.telemetry, fontSize = 13.sp)
                        }
                    }
                    detail?.let { d ->
                        val specs = listOfNotNull(
                            d.container?.uppercase(),
                            LuneFormat.formatResolution(d.videoWidth, d.videoHeight),
                            d.videoCodec?.uppercase(),
                            LuneFormat.formatHdr(d.videoHdr),
                            d.audioCodec?.uppercase(),
                            LuneFormat.formatBitrate(d.bitrate).takeIf { it.isNotEmpty() },
                        ).joinToString(" · ")
                        Text(specs, color = colors.ink, style = LuneFont.cardSubtitle)
                    }
                }
            }
        }
    }
}

/** How long the remote must be quiet before a scrub lands. */
private const val SCRUB_COMMIT_DELAY_MS = 900L
