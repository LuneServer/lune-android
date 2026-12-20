package dev.luneserver.lune.tv.player

import android.graphics.Color as AndroidColor
import android.net.Uri
import android.util.TypedValue
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import dev.luneserver.lune.core.ui.components.LocalLuneArtworkContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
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
import dev.luneserver.lune.core.network.playback.AutoQuality
import dev.luneserver.lune.core.network.playback.AutoQualityState
import dev.luneserver.lune.core.network.playback.AutoStepDownController
import dev.luneserver.lune.core.network.playback.AutoSkipPolicy
import dev.luneserver.lune.core.network.playback.NetworkProbeCache
import dev.luneserver.lune.core.network.playback.QualityPreset
import dev.luneserver.lune.core.network.playback.QualitySelection
import dev.luneserver.lune.core.network.playback.SkipSegmentTracker
import dev.luneserver.lune.core.network.playback.SkipState
import dev.luneserver.lune.core.network.playback.StepDownContext
import dev.luneserver.lune.core.network.playback.StepDownResult
import dev.luneserver.lune.core.network.playback.resolveLoadQuality
import dev.luneserver.lune.core.network.playback.UpNextPhase
import dev.luneserver.lune.core.network.playback.UpNextTiming
import dev.luneserver.lune.core.ui.components.LuneArtworkImage
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LuneIconButton
import dev.luneserver.lune.core.ui.components.LuneMetaLine
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.components.LuneStatusDot
import dev.luneserver.lune.core.ui.components.LuneStatusTone
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneTheme
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.navigation.PlaybackLaunchRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import androidx.compose.material.icons.filled.Groups
import androidx.compose.runtime.collectAsState
import androidx.tv.material3.Icon
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import dev.luneserver.lune.tv.together.WatchTogetherLobbyCard
import dev.luneserver.lune.tv.together.WatchTogetherPanel
import dev.luneserver.lune.tv.together.WatchTogetherSession
import dev.luneserver.lune.tv.together.WatchTogetherStatusPill
import dev.luneserver.lune.tv.together.togetherStatusText
import kotlinx.coroutines.launch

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

        var qualitySelection by remember(launchRequest.itemId) { mutableStateOf<QualitySelection>(QualitySelection.Auto) }
        // Auto quality state is read by the load, never a key of it: storing the probe's pick must
        // not restart (and so re-negotiate) the load that made it.
        var autoQuality by remember(launchRequest.itemId) { mutableStateOf(AutoQualityState()) }
        var qualityNotice by remember(launchRequest.itemId) { mutableStateOf<String?>(null) }
        val stepDown = remember(launchRequest.itemId) { AutoStepDownController() }
        // The ExoPlayer and its listener outlive a next-episode switch: read per-title state through these.
        val currentStepDown by rememberUpdatedState(stepDown)
        val currentPlan by rememberUpdatedState(plan)
        var showPauseSynopsis by remember(launchRequest.itemId) { mutableStateOf(false) }

        var selectedAudioIdx by remember(launchRequest.itemId) { mutableStateOf(launchRequest.audioStreamIndex) }
        var selectedSubtitleId by remember(launchRequest.itemId) { mutableStateOf(launchRequest.subtitleId) }
        var subtitleStyle by remember { mutableStateOf(prefs?.effectiveSubtitleStyle ?: SubtitleStyle.Default) }
        var reloadNonce by remember(launchRequest.itemId) { mutableIntStateOf(0) }

        var isPlaying by remember { mutableStateOf(true) }
        var isBuffering by remember { mutableStateOf(true) }
        var positionMs by remember { mutableLongStateOf(0L) }
        var bufferedPositionMs by remember { mutableLongStateOf(0L) }
        var durationMs by remember { mutableLongStateOf(0L) }
        var hasEnded by remember { mutableStateOf(false) }

        var hudVisible by remember { mutableStateOf(true) }
        var hudInteractionNonce by remember { mutableIntStateOf(0) }
        var activeDrawerTab by remember { mutableStateOf<PlayerDrawerTab?>(null) }
        var activeMenu by remember { mutableStateOf<PlayerMenuSheet?>(null) }
        val scrubberFocusRequester = remember { FocusRequester() }
        val infoTabFocusRequester = remember { FocusRequester() }
        val skipPillFocusRequester = remember { FocusRequester() }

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
                    currentStepDown.onIsPlayingChanged(playing, exoPlayer.playWhenReady)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    togetherSync.notePlaybackState(playbackState)
                    isBuffering = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_BUFFERING) {
                        currentStepDown.onBuffering(System.currentTimeMillis(), paused = !exoPlayer.playWhenReady)
                    } else if (playbackState == Player.STATE_READY) {
                        currentStepDown.onReady()
                    }
                    if (playbackState == Player.STATE_ENDED) {
                        hasEnded = true
                    }
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    // Every seek (viewer, auto-skip, Watch Together sync) rebuffers by design.
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                        currentStepDown.onSeek(System.currentTimeMillis())
                    }
                }
            }
            exoPlayer.addListener(listener)
            onDispose {
                val activePlan = currentPlan
                val finalPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val finalDur = exoPlayer.duration.coerceAtLeast(durationMs)
                exoPlayer.removeListener(listener)
                // Leaving the player leaves the Watch Together room.
                togetherSync.release()
                together?.leaveInBackground()
                exoPlayer.release()
                if (activePlan != null) {
                    // Not `scope`: it is cancelled with this composition before the report could run.
                    PlayerTeardownScope.launch {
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

        // Clear transient quality step-down notice after 4s
        LaunchedEffect(qualityNotice) {
            if (qualityNotice != null) {
                delay(4_000L)
                qualityNotice = null
            }
        }

        /** Loads [negotiated] into the player at [explicitStart] (null = the plan's resume point). */
        fun loadPlan(negotiated: PlaybackPlan, explicitStart: Long?, fallbackDurationMs: Long) {
            plan = negotiated
            stepDown.onPlanAdopted(System.currentTimeMillis())
            durationMs = negotiated.durationMs.takeIf { it > 0 } ?: fallbackDurationMs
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
        }

        // Negotiate playback & load the stream. Auto quality state is deliberately not a key: the
        // start probe's pick is stored after negotiating, without restarting this load.
        LaunchedEffect(launchRequest.itemId, qualitySelection, selectedAudioIdx, reloadNonce) {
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

                val srcH = loadedDetail.videoHeight ?: 0
                val srcBitrate = loadedDetail.bitrate.takeIf { it > 0L }
                val load = resolveLoadQuality(
                    selection = qualitySelection,
                    auto = autoQuality,
                    available = AutoQuality.presetsForSource(loadedDetail.videoWidth ?: 0, srcH),
                    sourceBitrate = srcBitrate,
                    sourceHeight = srcH,
                    probe = { authSession.client.playbackProbe() },
                )
                autoQuality = load.auto

                val explicitStart = if (reloadNonce > 0 || plan != null) {
                    exoPlayer.currentPosition.takeIf { it > 0L } ?: launchRequest.startPositionMs
                } else {
                    launchRequest.startPositionMs
                }

                val caps = AndroidTvCapabilities.probe(
                    context = context,
                    audioStreamIndex = selectedAudioIdx,
                    startPositionMs = explicitStart,
                    maxBitrate = load.request.maxBitrate,
                    maxWidth = load.request.maxWidth,
                    maxHeight = load.request.maxHeight,
                    forceTranscode = load.request.forceTranscode,
                    qualityReason = load.request.reason,
                )
                val negotiated = authSession.client.negotiatePlayback(launchRequest.itemId, caps)
                loadPlan(negotiated, explicitStart, loadedDetail.durationMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                errorMessage = e.message ?: "Failed to start playback"
                isBuffering = false
            }
        }

        /**
         * Auto step-down (`lune` #123): negotiates one rung lower first and switches only when that
         * works, so a failed negotiation keeps the current stream playing.
         */
        fun startStepDown(current: PlaybackPlan, next: QualityPreset) {
            val d = detail ?: return
            val srcBitrate = d.bitrate.takeIf { it > 0L }
            scope.launch {
                val result = stepDown.stepDown(
                    current = current,
                    next = next,
                    sourceBitrate = srcBitrate,
                    positionMs = { exoPlayer.currentPosition },
                    isStillCurrent = { plan?.sessionId == current.sessionId },
                    negotiate = { request, startMs ->
                        val caps = AndroidTvCapabilities.probe(
                            context = context,
                            audioStreamIndex = selectedAudioIdx,
                            startPositionMs = startMs,
                            maxBitrate = request.maxBitrate,
                            maxWidth = request.maxWidth,
                            maxHeight = request.maxHeight,
                            forceTranscode = request.forceTranscode,
                            qualityReason = request.reason,
                        )
                        authSession.client.negotiatePlayback(current.itemId, caps)
                    },
                    stopSession = { authSession.client.stopPlaybackSession(it) },
                )
                if (result is StepDownResult.Adopt) {
                    if (result.lowered) {
                        autoQuality = autoQuality.copy(preset = next, reason = "auto_step_down")
                        // This title stays at the lowered rung; the next play probes the connection again.
                        NetworkProbeCache.clear()
                        qualityNotice = "Lowered quality to ${AutoQuality.describeCurrentQuality(result.plan, d.videoHeight ?: 0)}"
                    }
                    runCatching {
                        loadPlan(result.plan, result.startMs ?: exoPlayer.currentPosition, d.durationMs)
                    }.onFailure { errorMessage = it.message ?: "Failed to start playback" }
                }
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
            // The player listener resets the stall tracker on every seek discontinuity.
            exoPlayer.seekTo(clamped)
            togetherSync.noteLocalSeek(clamped / 1000.0)
        }

        // Playhead polling, skip segment evaluation, Up Next trigger, and periodic progress sync
        LaunchedEffect(plan?.sessionId) {
            val activePlan = plan ?: return@LaunchedEffect
            var lastSyncTime = System.currentTimeMillis()
            while (true) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration.takeIf { it > 0 } ?: durationMs
                positionMs = pos
                bufferedPositionMs = buf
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

                // Smart remote quality: step down one rung on persistent stall (`lune` #123).
                val now = System.currentTimeMillis()
                val due = stepDown.checkDue(
                    now,
                    StepDownContext(
                        autoMode = qualitySelection is QualitySelection.Auto,
                        plan = activePlan,
                        inWatchTogether = togetherSync.isActive,
                        paused = !exoPlayer.playWhenReady,
                    ),
                )
                if (due) {
                    val d = detail
                    val avail = AutoQuality.presetsForSource(d?.videoWidth ?: 0, d?.videoHeight ?: 0)
                    AutoQuality.nextLowerPreset(avail, activePlan, d?.bitrate?.takeIf { it > 0L })
                        ?.let { startStepDown(activePlan, it) }
                }

                // Periodic progress sync every 10s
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

        val resolvedChapters = remember(plan, detail) {
            plan?.chapters?.takeIf { it.isNotEmpty() } ?: detail?.chapters.orEmpty()
        }
        val availableInfoTabs = remember(detail, resolvedChapters) {
            buildList {
                if (detail != null) add(PlayerDrawerTab.INFO)
                if (resolvedChapters.isNotEmpty()) add(PlayerDrawerTab.CHAPTERS)
                if (detail != null) add(PlayerDrawerTab.MEDIA_INFO)
            }
        }
        val effectiveAudioIdx = selectedAudioIdx ?: plan?.selectedAudioIndex
        val effectiveSubtitleId = selectedSubtitleId
            ?: plan?.selectedSubtitleIndex?.toString()
            ?: PlaybackLaunchRequest.SUBTITLES_OFF_ID
        val subtitlesActive = effectiveSubtitleId != PlaybackLaunchRequest.SUBTITLES_OFF_ID
        val formatPills = remember(detail, plan, effectiveAudioIdx, subtitlesActive) {
            buildList {
                LuneFormat.formatResolution(detail?.videoWidth, detail?.videoHeight)?.let { add(it) }
                LuneFormat.formatHdr(detail?.videoHdr)?.let { add(it) }
                val activeTrack = plan?.audioTracks?.firstOrNull { it.index == effectiveAudioIdx }
                if (activeTrack?.isAtmos == true) {
                    add("Atmos")
                } else {
                    val activeChannels = activeTrack?.channels ?: detail?.audioChannels
                    if (activeChannels != null && activeChannels > 2) {
                        LuneFormat.formatChannels(activeChannels)?.let { add(it) }
                    }
                }
                if (subtitlesActive) add("CC")
            }
        }

        fun revealHud() {
            showPauseSynopsis = false
            hudVisible = true
            hudInteractionNonce++
        }

        fun applySubtitleSelection(targetId: String) {
            selectedSubtitleId = targetId
            if (targetId == PlaybackLaunchRequest.SUBTITLES_OFF_ID) {
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            } else {
                val textGroup = exoPlayer.currentTracks.groups.firstOrNull { g ->
                    g.type == C.TRACK_TYPE_TEXT && (0 until g.length).any { i ->
                        g.getTrackFormat(i).id == targetId
                    }
                }
                val builder = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                if (textGroup != null) {
                    val idx = (0 until textGroup.length).firstOrNull { i ->
                        textGroup.getTrackFormat(i).id == targetId
                    } ?: 0
                    builder.setOverrideForType(TrackSelectionOverride(textGroup.mediaTrackGroup, idx))
                }
                exoPlayer.trackSelectionParameters = builder.build()
            }
            revealHud()
        }

        fun updateSubtitleStyle(next: SubtitleStyle) {
            subtitleStyle = next
            hudInteractionNonce++
            scope.launch {
                runCatching { authSession.updatePreferences { it.copy(subtitleStyle = next) } }
            }
        }

        fun performSkipSegment(seg: dev.luneserver.lune.core.network.playback.SkipSegment) {
            if (togetherSync.isActive && !togetherSync.mayControl()) return
            skipTracker.markHandled(seg)
            if (skipState.endsPlayback && nextEpisode != null) {
                playNextEpisode(nextEpisode!!)
            } else {
                userSeek(seg.endMs)
            }
        }

        // Pausing reveals the HUD, then settles into the quiet pause synopsis after 4s idle (`lune-apple` PR #46).
        LaunchedEffect(isPlaying, isInTogetherLobby, upNextPhase, upNextDismissed) {
            if (isPlaying) {
                showPauseSynopsis = false
            } else if (!isInTogetherLobby && (upNextPhase == null || upNextDismissed)) {
                hudVisible = true
            }
        }

        LaunchedEffect(
            isPlaying,
            hasEnded,
            hudVisible,
            activeDrawerTab,
            activeMenu,
            showTogetherPanel,
            isInTogetherLobby,
            upNextPhase,
            upNextDismissed,
            skipState.segment?.id,
            scrubTargetMs,
            hudInteractionNonce,
        ) {
            val eligibleForPauseSynopsis = !isPlaying &&
                !hasEnded &&
                !isBuffering &&
                errorMessage == null &&
                activeDrawerTab == null &&
                activeMenu == null &&
                !showTogetherPanel &&
                !isInTogetherLobby &&
                (upNextPhase == null || upNextDismissed) &&
                skipState.segment == null &&
                scrubTargetMs == null &&
                detail != null
            if (!eligibleForPauseSynopsis) {
                showPauseSynopsis = false
                return@LaunchedEffect
            }
            if (hudVisible) {
                delay(4_000L)
                hudVisible = false
                showPauseSynopsis = true
            }
        }

        // Auto-hide HUD after 5s while playing and no drawer/menu/panel/scrub active.
        LaunchedEffect(hudVisible, isPlaying, activeDrawerTab, activeMenu, showTogetherPanel, hudInteractionNonce, scrubTargetMs) {
            if (hudVisible && isPlaying && activeDrawerTab == null && activeMenu == null && !showTogetherPanel && scrubTargetMs == null) {
                delay(5_000L)
                hudVisible = false
            }
        }

        // Restore focus onto the scrubber (or first Info tab) when the HUD or drawer opens/closes.
        // Keyed on `isDrawerOpen` (not `activeDrawerTab`) so switching tabs never snaps focus back to Info.
        val isDrawerOpen = activeDrawerTab != null
        LaunchedEffect(hudVisible, isDrawerOpen, activeMenu, showTogetherPanel, isInTogetherLobby, upNextPhase, upNextDismissed) {
            if (isInTogetherLobby || showTogetherPanel || activeMenu != null) return@LaunchedEffect
            if (upNextPhase != null && !upNextDismissed) return@LaunchedEffect
            if (hudVisible) {
                delay(40)
                if (isDrawerOpen) {
                    runCatching { infoTabFocusRequester.requestFocus() }
                } else {
                    runCatching { scrubberFocusRequester.requestFocus() }
                }
            }
        }

        // Focus the floating Skip pill when it appears over hidden-HUD video so Select skips immediately.
        LaunchedEffect(hudVisible, skipState.segment?.id, upNextPhase, upNextDismissed, isInTogetherLobby) {
            if (!hudVisible && skipState.segment != null && (upNextPhase == null || upNextDismissed) && !isInTogetherLobby) {
                delay(40)
                runCatching { skipPillFocusRequester.requestFocus() }
            }
        }

        BackHandler {
            val activeSeg = skipState.segment
            when {
                activeMenu == PlayerMenuSheet.SUBTITLE_STYLE -> activeMenu = PlayerMenuSheet.SUBTITLES
                activeMenu != null -> activeMenu = null
                scrubTargetMs != null -> scrubTargetMs = null
                showTogetherPanel -> showTogetherPanel = false
                isInTogetherLobby -> onDismiss()
                upNextPhase != null && !upNextDismissed -> {
                    upNextDismissed = true
                    activeSeg?.let { skipTracker.markHandled(it) }
                }
                !hudVisible && activeSeg != null && skipState.countdownRemaining != null -> {
                    skipTracker.markHandled(activeSeg)
                }
                activeDrawerTab != null -> activeDrawerTab = null
                showPauseSynopsis -> {
                    showPauseSynopsis = false
                    hudVisible = true
                }
                hudVisible -> hudVisible = false
                else -> onDismiss()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusable()
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    // Dialogs, the lobby, and the room panel own the remote while they are showing.
                    if (activeMenu != null) return@onPreviewKeyEvent false
                    if ((isInTogetherLobby || showTogetherPanel) &&
                        ev.nativeKeyEvent.keyCode != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    ) {
                        return@onPreviewKeyEvent false
                    }
                    val keyCode = ev.nativeKeyEvent.keyCode
                    // Dismiss quiet pause synopsis on any key; Play/Pause also resumes.
                    if (showPauseSynopsis) {
                        showPauseSynopsis = false
                        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || keyCode == KeyEvent.KEYCODE_SPACE) {
                            togglePlayPause()
                        }
                        revealHud()
                        return@onPreviewKeyEvent true
                    }
                    val isLeft = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_MEDIA_REWIND
                    val isRight = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                    // Scrub with the HUD hidden, on the focused timeline, or while a scrub is pending.
                    if ((isLeft || isRight) && (upNextPhase == null || upNextDismissed) &&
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
                            if (scrubTargetMs != null) commitScrub() else togglePlayPause()
                            revealHud()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            when {
                                !hudVisible && (upNextPhase == null || upNextDismissed) && skipState.segment == null -> {
                                    togglePlayPause()
                                    revealHud()
                                    true
                                }
                                hudVisible && scrubberFocused -> {
                                    togglePlayPause()
                                    revealHud()
                                    true
                                }
                                else -> {
                                    hudInteractionNonce++
                                    false
                                }
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND,
                        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            hudInteractionNonce++
                            false
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            when {
                                !hudVisible -> {
                                    revealHud()
                                    if (availableInfoTabs.isNotEmpty()) activeDrawerTab = availableInfoTabs.first()
                                    true
                                }
                                scrubberFocused && activeDrawerTab == null && availableInfoTabs.isNotEmpty() -> {
                                    activeDrawerTab = availableInfoTabs.first()
                                    revealHud()
                                    true
                                }
                                else -> {
                                    hudInteractionNonce++
                                    false
                                }
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (!hudVisible) {
                                revealHud()
                                true
                            } else {
                                hudInteractionNonce++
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

            // ── Floating Skip Segment Pill (when HUD & Up Next are hidden, matching lune-apple) ──
            val activeSeg = skipState.segment
            if (activeSeg != null && !hudVisible && (upNextPhase == null || upNextDismissed) && !isInTogetherLobby) {
                val label = skipState.countdownRemaining?.let { activeSeg.countdownLabel(it) } ?: activeSeg.skipLabel
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 40.dp, bottom = 40.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LunePrimaryButton(
                        text = label,
                        icon = Icons.Filled.SkipNext,
                        modifier = Modifier.focusRequester(skipPillFocusRequester),
                        onClick = { performSkipSegment(activeSeg) },
                    )
                    if (skipState.countdownRemaining != null) {
                        Text(
                            text = "Press Back to keep watching",
                            color = colors.accent.copy(alpha = 0.75f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // ── Quiet Pause Synopsis (`lune-apple` PR #46) ───────────────────
            AnimatedVisibility(
                visible = showPauseSynopsis && !hudVisible && detail != null,
                enter = fadeIn(tween(260)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.fillMaxSize(),
            ) {
                detail?.let { PlayerPauseSynopsisOverlay(detail = it) }
            }

            // ── Quality Auto Step-Down Notice ────────────────────────────────
            AnimatedVisibility(
                visible = qualityNotice != null && !isInTogetherLobby,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 28.dp, end = 40.dp),
            ) {
                qualityNotice?.let { msg ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(LuneRadius.pill))
                            .background(colors.scrimInk.copy(alpha = 0.78f))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(text = msg, color = colors.onMedia, style = LuneFont.cardSubtitle)
                    }
                }
            }

            // ── Main Apple-Matched Cinema Transport HUD ──────────────────────
            AnimatedVisibility(
                visible = hudVisible && (upNextPhase == null || upNextDismissed) && !isInTogetherLobby,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.fillMaxSize(),
            ) {
                val showInfoPanel = activeDrawerTab != null && availableInfoTabs.isNotEmpty()
                val bottomScrimHeight by animateDpAsState(
                    targetValue = if (showInfoPanel) 380.dp else 210.dp,
                    animationSpec = tween(220),
                    label = "hudBottomScrimHeight",
                )
                val topRowAlpha by animateFloatAsState(
                    targetValue = if (scrubTargetMs != null) 0f else 1f,
                    animationSpec = tween(150),
                    label = "hudTopRowAlpha",
                )

                Box(modifier = Modifier.fillMaxSize()) {
                    // Subtle Scrim Ink edge scrims so HUD text stays legible over bright frames
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(90.dp)
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to colors.scrimInk.copy(alpha = 0.60f),
                                        1.0f to Color.Transparent,
                                    )
                                ),
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(bottomScrimHeight)
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to Color.Transparent,
                                        1.0f to colors.scrimInk.copy(alpha = if (showInfoPanel) 0.92f else 0.84f),
                                    )
                                ),
                        )
                    }

                    // Bottom HUD container (Title + Actions → Scrubber + Timecode → Swipe-Down Info Panel)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(
                                start = 40.dp,
                                end = 40.dp,
                                bottom = if (showInfoPanel) 18.dp else 28.dp,
                            ),
                    ) {
                        // Title (left) + Apple-matched action buttons (right), above the scrubber.
                        // Fades out while scrubbing so the Trickplay preview floats cleanly into this space.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .alpha(topRowAlpha),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                val d = detail
                                if (d != null && d.kind == "episode" && !d.seriesTitle.isNullOrBlank()) {
                                    val code = LuneFormat.episodeCode(d.seasonNumber, d.episodeNumber, d.absoluteEpisodeNumber)
                                    LuneMetaLine(
                                        parts = listOf(code, d.seriesTitle),
                                        onArtwork = true,
                                    )
                                }
                                Text(
                                    text = d?.title.orEmpty(),
                                    color = colors.onMedia,
                                    style = LuneFont.overlayTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                // Format badges (4K, HDR, 5.1, CC), shown only while the scrubber is focused.
                                AnimatedVisibility(
                                    visible = scrubberFocused && scrubTargetMs == null && formatPills.isNotEmpty(),
                                    enter = fadeIn(tween(180)),
                                    exit = fadeOut(tween(150)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(top = 3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        formatPills.forEach { PlayerFormatPill(it) }
                                    }
                                }
                            }

                            // Transport actions (matching lune-apple: Skip, Together, Audio, Subtitles, Quality)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (activeSeg != null) {
                                    val label = skipState.countdownRemaining?.let { activeSeg.countdownLabel(it) }
                                        ?: activeSeg.skipLabel
                                    // One White Pill rule: Skip is the primary action in its moment.
                                    LunePrimaryButton(
                                        text = label,
                                        icon = Icons.Filled.SkipNext,
                                        onArtwork = true,
                                        onClick = { performSkipSegment(activeSeg) },
                                    )
                                }

                                if (activeTogether != null) {
                                    LuneGlassButton(
                                        text = "Together · ${togetherRoom?.members?.size ?: 1}",
                                        leading = {
                                            LuneStatusDot(
                                                label = "",
                                                tone = LuneStatusTone.LIVE,
                                                dotSize = 7.dp,
                                                onArtwork = true,
                                            )
                                        },
                                        active = showTogetherPanel,
                                        onArtwork = true,
                                        onClick = {
                                            togetherPanelFocusInvite = false
                                            activeDrawerTab = null
                                            showTogetherPanel = !showTogetherPanel
                                            revealHud()
                                        },
                                    )
                                }

                                val audioTracks = plan?.audioTracks.orEmpty()
                                if (audioTracks.isNotEmpty()) {
                                    LuneIconButton(
                                        icon = Icons.Filled.GraphicEq,
                                        contentDescription = "Audio",
                                        active = activeMenu == PlayerMenuSheet.AUDIO,
                                        onClick = {
                                            activeMenu = PlayerMenuSheet.AUDIO
                                            revealHud()
                                        },
                                    )
                                }

                                val subs = plan?.subtitles.orEmpty()
                                if (subs.isNotEmpty()) {
                                    LuneIconButton(
                                        icon = Icons.Filled.ClosedCaption,
                                        contentDescription = "Subtitles",
                                        active = activeMenu == PlayerMenuSheet.SUBTITLES || activeMenu == PlayerMenuSheet.SUBTITLE_STYLE,
                                        onClick = {
                                            activeMenu = PlayerMenuSheet.SUBTITLES
                                            revealHud()
                                        },
                                    )
                                }

                                LuneIconButton(
                                    icon = Icons.Filled.Tune,
                                    contentDescription = "Quality",
                                    active = activeMenu == PlayerMenuSheet.QUALITY,
                                    onClick = {
                                        activeMenu = PlayerMenuSheet.QUALITY
                                        revealHud()
                                    },
                                )
                            }
                        }

                        // Focusable scrubber: Select toggles play/pause (or commits scrub), Left/Right
                        // scrubs with trickplay preview, Down opens the Info/Chapters/Media Info panel.
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            val shownMs = scrubTargetMs ?: positionMs
                            val frac = if (durationMs > 0) (shownMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            val playedFrac = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            val bufferedFrac = if (durationMs > 0) (bufferedPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            val isScrubbing = scrubTargetMs != null
                            val barHeight by animateDpAsState(
                                targetValue = if (scrubberFocused || isScrubbing) 6.dp else 4.dp,
                                animationSpec = tween(150),
                                label = "scrubberHeight",
                            )
                            val showChapterTicks = (prefs?.showChapterMarkers ?: true) && durationMs > 0L

                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                val barWidth = maxWidth
                                val target = scrubTargetMs
                                if (target != null) {
                                    val previewWidth = TRICKPLAY_THUMB_WIDTH
                                    val x = (barWidth * frac - previewWidth / 2)
                                        .coerceIn(0.dp, (barWidth - previewWidth).coerceAtLeast(0.dp))
                                    TrickplayScrubPreview(
                                        store = trickplay,
                                        targetMs = target,
                                        currentMs = positionMs,
                                        modifier = Modifier
                                            .width(previewWidth)
                                            .offset(x = x)
                                            .align(Alignment.BottomStart)
                                            .padding(bottom = 14.dp),
                                    )
                                }
                            }

                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(16.dp)
                                    .focusRequester(scrubberFocusRequester)
                                    .onFocusChanged { scrubberFocused = it.isFocused }
                                    .focusable(),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                val trackWidth = maxWidth
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(barHeight)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.White.copy(alpha = if (scrubberFocused || isScrubbing) 0.26f else 0.18f)),
                                ) {
                                    if (bufferedFrac > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(bufferedFrac)
                                                .height(barHeight)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Color.White.copy(alpha = 0.32f)),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(frac)
                                            .height(barHeight)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(colors.accent),
                                    )
                                }

                                // Chapter ticks on the scrubber track
                                if (showChapterTicks && resolvedChapters.isNotEmpty()) {
                                    resolvedChapters.forEach { ch ->
                                        val chFrac = (ch.startMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                                        if (chFrac > 0.01f && chFrac < 0.99f) {
                                            Box(
                                                modifier = Modifier
                                                    .offset(x = trackWidth * chFrac)
                                                    .width(2.dp)
                                                    .height(barHeight + 1.dp)
                                                    .background(Color.Black.copy(alpha = 0.65f)),
                                            )
                                        }
                                    }
                                }

                                // Origin marker while scrubbing (shows where Back returns)
                                if (isScrubbing) {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = (trackWidth * playedFrac - 1.5.dp).coerceIn(0.dp, (trackWidth - 3.dp).coerceAtLeast(0.dp)))
                                            .width(2.5.dp)
                                            .height(barHeight + 6.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(colors.ink.copy(alpha = 0.75f)),
                                    )
                                }

                                // Focused playhead dot
                                if (scrubberFocused || isScrubbing) {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = (trackWidth * frac - 6.dp).coerceIn(0.dp, (trackWidth - 12.dp).coerceAtLeast(0.dp)))
                                            .size(12.dp)
                                            .shadow(4.dp, CircleShape)
                                            .clip(CircleShape)
                                            .background(colors.ink),
                                    )
                                }
                            }

                            // Elapsed timecode (with pause indicator when paused) and remaining timecode
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (!isPlaying) {
                                        Icon(
                                            imageVector = Icons.Filled.Pause,
                                            contentDescription = "Paused",
                                            tint = colors.ink,
                                            modifier = Modifier.size(13.dp),
                                        )
                                    }
                                    Text(
                                        text = LuneFormat.formatTimecode(shownMs),
                                        color = colors.ink,
                                        style = LuneFont.cardSubtitle.copy(fontWeight = FontWeight.Medium),
                                    )
                                }
                                Text(
                                    text = "-${LuneFormat.formatTimecode((durationMs - shownMs).coerceAtLeast(0L))}",
                                    color = colors.inkSecondary,
                                    style = LuneFont.cardSubtitle.copy(fontWeight = FontWeight.Medium),
                                )
                            }
                        }

                        // ── Frameless Swipe-Down Info / Chapters / Media Info Panel ──
                        AnimatedVisibility(
                            visible = showInfoPanel,
                            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 3 },
                            exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 3 },
                        ) {
                            activeDrawerTab?.let { tab ->
                                PlayerInfoPanel(
                                    availableTabs = availableInfoTabs,
                                    activeTab = tab,
                                    onSelectTab = {
                                        activeDrawerTab = it
                                        hudInteractionNonce++
                                    },
                                    onCloseToScrubber = {
                                        activeDrawerTab = null
                                        revealHud()
                                    },
                                    firstTabFocusRequester = infoTabFocusRequester,
                                    detail = detail,
                                    plan = plan,
                                    chapters = resolvedChapters,
                                    selectedAudioIdx = effectiveAudioIdx,
                                    selectedSubtitleId = effectiveSubtitleId,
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
                            .background(colors.scrimInk.copy(alpha = 0.88f))
                            .padding(48.dp),
                    ) {
                        LuneArtworkImage(
                            pathOrUrl = upNextEp.backdropUrl ?: upNextEp.posterUrl,
                            contentDescription = upNextEp.title,
                            targetWidth = 380.dp,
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
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            LuneMetaLine(
                                reason = "Up next",
                                parts = listOf(LuneFormat.episodeSubtitle(upNextEp)),
                                onArtwork = true,
                            )
                            Text(
                                text = upNextEp.seriesTitle ?: upNextEp.title,
                                color = colors.onMedia,
                                style = LuneFont.heroTitle,
                                maxLines = 2,
                            )
                            if (!upNextEp.overview.isNullOrBlank()) {
                                Text(
                                    text = upNextEp.overview!!,
                                    color = colors.onMedia.copy(alpha = 0.78f),
                                    style = LuneFont.body,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                LunePrimaryButton(
                                    text = "Play next in ${upNextCountdown ?: 0}",
                                    icon = Icons.Filled.PlayArrow,
                                    onArtwork = true,
                                    onClick = { playNextEpisode(upNextEp) },
                                )
                                LuneGlassButton(
                                    text = "Watch credits",
                                    onArtwork = true,
                                    onClick = {
                                        upNextDismissed = true
                                        skipState.segment?.let { skipTracker.markHandled(it) }
                                    },
                                )
                            }
                        }
                    }
            }
            // ── Native Android TV Picker Sheets (Audio, Subtitles, Subtitle Style, Quality) ──
            when (activeMenu) {
                PlayerMenuSheet.AUDIO -> {
                    PlayerAudioPickerDialog(
                        tracks = plan?.audioTracks.orEmpty(),
                        selectedIndex = effectiveAudioIdx,
                        onPick = { idx ->
                            if (idx != effectiveAudioIdx) {
                                selectedAudioIdx = idx
                                reloadNonce++
                            }
                            revealHud()
                        },
                        onDismiss = {
                            activeMenu = null
                            revealHud()
                        },
                    )
                }
                PlayerMenuSheet.SUBTITLES -> {
                    PlayerSubtitlePickerDialog(
                        subtitles = plan?.subtitles.orEmpty(),
                        selectedSubtitleId = effectiveSubtitleId,
                        subtitleStyle = subtitleStyle,
                        onPickOff = { applySubtitleSelection(PlaybackLaunchRequest.SUBTITLES_OFF_ID) },
                        onPickTrack = { sub -> applySubtitleSelection(sub.index.toString()) },
                        onOpenStyle = {
                            activeMenu = PlayerMenuSheet.SUBTITLE_STYLE
                            hudInteractionNonce++
                        },
                        onDismiss = {
                            activeMenu = null
                            revealHud()
                        },
                    )
                }
                PlayerMenuSheet.SUBTITLE_STYLE -> {
                    PlayerSubtitleStyleDialog(
                        style = subtitleStyle,
                        onChangeStyle = ::updateSubtitleStyle,
                        onDismiss = {
                            activeMenu = PlayerMenuSheet.SUBTITLES
                            revealHud()
                        },
                    )
                }
                PlayerMenuSheet.QUALITY -> {
                    PlayerQualityPickerDialog(
                        selection = qualitySelection,
                        plan = plan,
                        sourceWidth = detail?.videoWidth ?: 0,
                        sourceHeight = detail?.videoHeight ?: 0,
                        sourceBitrate = detail?.bitrate?.takeIf { it > 0L },
                        onSelect = { next ->
                            if (next != qualitySelection) {
                                qualitySelection = next
                                if (next is QualitySelection.Auto) {
                                    // Same start as a fresh play: probe (cached up to 10 min), then pick a rung.
                                    autoQuality = AutoQualityState()
                                }
                                reloadNonce++
                            }
                            revealHud()
                        },
                        onDismiss = {
                            activeMenu = null
                            revealHud()
                        },
                    )
                }
                null -> Unit
            }
        }
    }
}

/** How long the remote must be quiet before a scrub lands. */
private const val SCRUB_COMMIT_DELAY_MS = 900L

/** Outlives the player composition so the final progress report and session stop still run. */
private val PlayerTeardownScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
