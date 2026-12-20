package dev.luneserver.lune.tv.player

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.luneserver.lune.core.network.models.AudioTrackDTO
import dev.luneserver.lune.core.network.models.ChapterInfo
import dev.luneserver.lune.core.network.models.MediaItemDetailDTO
import dev.luneserver.lune.core.network.models.PlaybackPlan
import dev.luneserver.lune.core.network.models.SubtitleStreamDTO
import dev.luneserver.lune.core.network.models.SubtitleStyle
import dev.luneserver.lune.core.network.playback.AutoQuality
import dev.luneserver.lune.core.network.playback.QualitySelection
import dev.luneserver.lune.core.ui.components.LuneArtworkImage
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePillBadge
import dev.luneserver.lune.core.ui.format.LuneFormat
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.FormActionRow
import kotlinx.coroutines.delay

internal enum class PlayerDrawerTab(val label: String) {
    INFO("Info"),
    CHAPTERS("Chapters"),
    MEDIA_INFO("Media Info"),
}

internal enum class PlayerMenuSheet {
    AUDIO,
    SUBTITLES,
    SUBTITLE_STYLE,
    QUALITY,
}

/**
 * Borderless translucent capsule for transport bar content badges (`4K`, `HDR`, `5.1`, `CC`),
 * matching lune-apple's `PlayerFormatPill`.
 */
@Composable
internal fun PlayerFormatPill(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(LuneRadius.pill))
            .background(Color(0xFF1C1C22).copy(alpha = 0.72f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = colors.ink,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.3.sp,
            style = LuneFont.tabular,
            maxLines = 1,
        )
    }
}

/**
 * Frameless swipe-down / D-pad-down info panel matching lune-apple's `AetherPlayerView.infoPanel`
 * (tab pills + Info / Chapters / Media Info with a uniform content height so focus changes never
 * jump the scrubber).
 */
@Composable
internal fun PlayerInfoPanel(
    availableTabs: List<PlayerDrawerTab>,
    activeTab: PlayerDrawerTab,
    onSelectTab: (PlayerDrawerTab) -> Unit,
    onCloseToScrubber: () -> Unit,
    firstTabFocusRequester: FocusRequester,
    detail: MediaItemDetailDTO?,
    plan: PlaybackPlan?,
    chapters: List<ChapterInfo>,
    selectedAudioIdx: Int?,
    selectedSubtitleId: String?,
    onSeekChapter: (Long) -> Unit,
) {
    val currentTab = if (activeTab in availableTabs) activeTab else (availableTabs.firstOrNull() ?: return)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Tab selector pills (moving focus switches the tab immediately; Up returns to scrubber)
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    onCloseToScrubber()
                    true
                } else {
                    false
                }
            },
        ) {
            availableTabs.forEachIndexed { index, tab ->
                LuneGlassButton(
                    text = tab.label,
                    active = tab == currentTab,
                    onClick = { onSelectTab(tab) },
                    modifier = Modifier
                        .then(if (index == 0) Modifier.focusRequester(firstTabFocusRequester) else Modifier)
                        .onFocusChanged { if (it.isFocused) onSelectTab(tab) },
                )
            }
        }

        // Uniform-height tab content so switching tabs never shifts the timeline bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp),
            contentAlignment = Alignment.TopStart,
        ) {
            when (currentTab) {
                PlayerDrawerTab.INFO -> detail?.let { PlayerInfoTabContent(it) }
                PlayerDrawerTab.CHAPTERS -> PlayerChaptersTabContent(
                    chapters = chapters,
                    onSeekChapter = onSeekChapter,
                )
                PlayerDrawerTab.MEDIA_INFO -> detail?.let {
                    PlayerMediaInfoTabContent(
                        detail = it,
                        plan = plan,
                        selectedAudioIdx = selectedAudioIdx,
                        selectedSubtitleId = selectedSubtitleId,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerInfoTabContent(detail: MediaItemDetailDTO) {
    val colors = LuneThemeTokens.colors
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.Top,
    ) {
        LuneArtworkImage(
            pathOrUrl = detail.posterUrl ?: detail.backdropUrl,
            contentDescription = detail.title,
            targetWidth = 92.dp,
            modifier = Modifier
                .width(92.dp)
                .height(138.dp)
                .clip(RoundedCornerShape(LuneRadius.md))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(LuneRadius.md)),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (detail.kind == "episode" && !detail.seriesTitle.isNullOrBlank()) {
                val code = LuneFormat.episodeCode(detail.seasonNumber, detail.episodeNumber, detail.absoluteEpisodeNumber)
                Text(
                    text = listOfNotNull(code, detail.seriesTitle).joinToString(" · "),
                    color = colors.inkSecondary,
                    style = LuneFont.pill,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = detail.title,
                color = colors.ink,
                style = LuneFont.sectionTitle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                detail.contentRating?.takeIf { it.isNotBlank() }?.let { LunePillBadge(it) }
                detail.year?.let {
                    Text(it.toString(), color = colors.inkSecondary, style = LuneFont.cardSubtitle)
                }
                LuneFormat.formatDuration(detail.durationMs).takeIf { it.isNotEmpty() }?.let {
                    Text(it, color = colors.inkSecondary, style = LuneFont.cardSubtitle)
                }
            }

            if (!detail.overview.isNullOrBlank()) {
                Text(
                    text = detail.overview!!,
                    color = colors.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlayerChaptersTabContent(
    chapters: List<ChapterInfo>,
    onSeekChapter: (Long) -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val hasThumbnails = chapters.any { !it.thumbnailUrl.isNullOrBlank() }

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(vertical = 6.dp, horizontal = 8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(chapters, key = { it.index }) { ch ->
            val chapterTitle = ch.title?.takeIf { it.isNotBlank() } ?: "Chapter ${ch.index + 1}"
            if (hasThumbnails && !ch.thumbnailUrl.isNullOrBlank()) {
                Card(
                    onClick = { onSeekChapter(ch.startMs) },
                    modifier = Modifier
                        .width(196.dp)
                        .height(110.dp),
                    shape = CardDefaults.shape(RoundedCornerShape(LuneRadius.md)),
                    scale = CardDefaults.scale(focusedScale = 1.05f),
                    border = CardDefaults.border(
                        border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))),
                        focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
                    ),
                    colors = CardDefaults.colors(containerColor = colors.surface),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LuneArtworkImage(
                            pathOrUrl = ch.thumbnailUrl,
                            contentDescription = chapterTitle,
                            targetWidth = 196.dp,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to Color.Transparent,
                                        0.42f to colors.scrimInk.copy(alpha = 0.34f),
                                        1.0f to colors.scrimInk.copy(alpha = 0.88f),
                                    )
                                ),
                        )
                        if (ch.isSkippable) {
                            LunePillBadge(
                                text = ch.kind.replaceFirstChar { it.uppercase() },
                                onArtwork = true,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp),
                            )
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = LuneFormat.formatTimecode(ch.startMs),
                                color = colors.inkSecondary,
                                style = LuneFont.pill,
                                maxLines = 1,
                            )
                            Text(
                                text = chapterTitle,
                                color = colors.ink,
                                style = LuneFont.cardTitle,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            } else {
                var isFocused by remember { mutableStateOf(false) }
                val fgTitle = if (isFocused) colors.onAccent else colors.ink
                val fgSub = if (isFocused) colors.onAccent.copy(alpha = 0.72f) else colors.inkSecondary
                Surface(
                    onClick = { onSeekChapter(ch.startMs) },
                    modifier = Modifier
                        .width(164.dp)
                        .height(78.dp)
                        .onFocusChanged { isFocused = it.isFocused },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(LuneRadius.md)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))),
                        focusedBorder = Border(BorderStroke(1.5.dp, colors.accent)),
                    ),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color(0xFF1A1A20).copy(alpha = 0.84f),
                        contentColor = colors.ink,
                        focusedContainerColor = colors.accent,
                        focusedContentColor = colors.onAccent,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = LuneFormat.formatTimecode(ch.startMs),
                                color = fgSub,
                                style = LuneFont.pill,
                                maxLines = 1,
                            )
                            if (ch.isSkippable && !isFocused) {
                                LunePillBadge(text = ch.kind.replaceFirstChar { it.uppercase() })
                            }
                        }
                        Text(
                            text = chapterTitle,
                            color = fgTitle,
                            style = LuneFont.cardTitle,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerMediaInfoTabContent(
    detail: MediaItemDetailDTO,
    plan: PlaybackPlan?,
    selectedAudioIdx: Int?,
    selectedSubtitleId: String?,
) {
    val colors = LuneThemeTokens.colors
    val primaryVideo = remember(detail.streams) { detail.streams.firstOrNull { it.type == "video" } }
    val audioTracks = remember(plan, detail) {
        if (!plan?.audioTracks.isNullOrEmpty()) plan!!.audioTracks else detail.audioTracks
    }
    val activeAudio = remember(audioTracks, selectedAudioIdx, plan) {
        val targetIdx = selectedAudioIdx ?: plan?.selectedAudioIndex
        audioTracks.firstOrNull { it.index == targetIdx }
            ?: audioTracks.firstOrNull { it.isDefault == true }
            ?: audioTracks.firstOrNull()
    }
    val subtitles = remember(plan, detail) {
        if (!plan?.subtitles.isNullOrEmpty()) plan!!.subtitles else detail.subtitles
    }
    val activeSub = remember(subtitles, selectedSubtitleId, plan) {
        when (selectedSubtitleId) {
            dev.luneserver.lune.tv.navigation.PlaybackLaunchRequest.SUBTITLES_OFF_ID -> null
            null -> plan?.selectedSubtitleIndex?.let { idx -> subtitles.firstOrNull { it.index == idx } }
            else -> subtitles.firstOrNull { it.index.toString() == selectedSubtitleId }
        }
    }

    val resolutionValue = remember(detail) {
        val label = LuneFormat.formatResolution(detail.videoWidth, detail.videoHeight)
        val w = detail.videoWidth ?: 0
        val h = detail.videoHeight ?: 0
        when {
            w > 0 && h > 0 && label != null -> "$label (${w}×${h})"
            w > 0 && h > 0 -> "${w}×${h}"
            else -> label ?: "—"
        }
    }

    val videoCodecValue = remember(primaryVideo, detail) {
        buildList {
            (primaryVideo?.codec ?: detail.videoCodec)?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
            primaryVideo?.profile?.takeIf { it.isNotBlank() }?.let { add(it) }
            LuneFormat.formatHdr(primaryVideo?.hdr ?: detail.videoHdr)?.let { add(it) }
        }.joinToString(" · ").ifEmpty { "—" }
    }

    val audioSummaryValue = remember(activeAudio, detail) {
        if (activeAudio != null) {
            LuneFormat.audioTrackLabel(activeAudio)
        } else {
            buildList {
                detail.audioCodec?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
                LuneFormat.formatChannels(detail.audioChannels)?.let { add(it) }
            }.joinToString(" · ").ifEmpty { "—" }
        }
    }

    val subtitleSummaryValue = remember(activeSub, plan) {
        if (activeSub == null) {
            "Off"
        } else {
            val base = LuneFormat.subtitleTrackLabel(activeSub)
            if (plan?.burnSubtitleStreamIndex != null || activeSub.requiresBurnIn == true) {
                "$base · Burn-in"
            } else {
                base
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (plan != null) {
            MediaInfoCard(eyebrow = "Playback", modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = plan.modeLabel,
                        color = if (plan.mode == "direct") colors.healthy else colors.telemetry,
                        style = LuneFont.cardTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    plan.hwAccel?.takeIf { it.isNotBlank() }?.let {
                        LunePillBadge(it.uppercase(), telemetry = true)
                    }
                }
                if (plan.mode != "direct") {
                    MediaInfoSpecRow("Video", if (plan.videoCopy) "Original (remuxed)" else "Transcoded")
                    MediaInfoSpecRow("Audio", if (plan.audioCopy) "Original" else "Transcoded")
                }
                if (plan.reason.isNotBlank()) {
                    Text(
                        text = plan.reason,
                        color = colors.inkMuted,
                        style = LuneFont.cardSubtitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        MediaInfoCard(eyebrow = "Video", modifier = Modifier.weight(1f)) {
            Text(
                text = resolutionValue,
                color = colors.ink,
                style = LuneFont.cardTitle.merge(LuneFont.tabular),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MediaInfoSpecRow("Codec", videoCodecValue)
            MediaInfoSpecRow("Container", detail.container?.uppercase() ?: "—")
            MediaInfoSpecRow("Bitrate", LuneFormat.formatBitrate(detail.bitrate).ifEmpty { "—" })
        }

        MediaInfoCard(eyebrow = "Audio & subtitles", modifier = Modifier.weight(1f)) {
            Text(
                text = audioSummaryValue,
                color = colors.ink,
                style = LuneFont.cardTitle.merge(LuneFont.tabular),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MediaInfoSpecRow("Subtitles", subtitleSummaryValue)
            MediaInfoSpecRow("Tracks", "${audioTracks.size} audio · ${subtitles.size} sub")
            val fileSize = LuneFormat.formatFileSize(detail.fileSize)
            if (fileSize.isNotEmpty()) {
                MediaInfoSpecRow("File Size", fileSize)
            } else if (!detail.releaseGroup.isNullOrBlank()) {
                MediaInfoSpecRow("Release", detail.releaseGroup!!)
            }
        }
    }
}

@Composable
private fun MediaInfoCard(
    eyebrow: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val shape = RoundedCornerShape(LuneRadius.md)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(shape)
            .background(Color(0xFF1A1A20).copy(alpha = 0.80f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = eyebrow,
            color = colors.inkSecondary,
            style = LuneFont.meta,
            maxLines = 1,
        )
        content()
        Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun MediaInfoSpecRow(label: String, value: String) {
    val colors = LuneThemeTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = colors.inkMuted,
            style = LuneFont.cardSubtitle,
            modifier = Modifier.width(62.dp),
            maxLines = 1,
        )
        Text(
            text = value,
            color = colors.inkSecondary,
            style = LuneFont.cardSubtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ── Native Android TV Picker Sheets for Audio, Subtitles, Subtitle Style & Quality ──

@Composable
internal fun PlayerAudioPickerDialog(
    tracks: List<AudioTrackDTO>,
    selectedIndex: Int?,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val initialIndex = tracks.indexOfFirst { it.index == selectedIndex }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (initialIndex - 2).coerceAtLeast(0))
    val initialFocus = remember { FocusRequester() }

    PlayerSheetDialog(title = "Audio", onDismiss = onDismiss) {
        LazyColumn(
            state = listState,
            modifier = Modifier.heightIn(max = 320.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(tracks.size) { idx ->
                val track = tracks[idx]
                val isSelected = track.index == selectedIndex
                FormActionRow(
                    title = LuneFormat.audioTrackLabel(track),
                    onClick = {
                        onDismiss()
                        onPick(track.index)
                    },
                    modifier = if (idx == initialIndex) Modifier.focusRequester(initialFocus) else Modifier,
                    icon = if (isSelected) Icons.Filled.Check else null,
                    iconTint = colors.accent,
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(50)
        runCatching { initialFocus.requestFocus() }
    }
}

@Composable
internal fun PlayerSubtitlePickerDialog(
    subtitles: List<SubtitleStreamDTO>,
    selectedSubtitleId: String?,
    subtitleStyle: SubtitleStyle,
    onPickOff: () -> Unit,
    onPickTrack: (SubtitleStreamDTO) -> Unit,
    onOpenStyle: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val isOff = selectedSubtitleId == dev.luneserver.lune.tv.navigation.PlaybackLaunchRequest.SUBTITLES_OFF_ID ||
        selectedSubtitleId == null
    val selectedTrackIdx = if (isOff) -1 else subtitles.indexOfFirst { it.index.toString() == selectedSubtitleId }
    val initialRowIndex = if (selectedTrackIdx >= 0) selectedTrackIdx + 1 else 0
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (initialRowIndex - 2).coerceAtLeast(0))
    val initialFocus = remember { FocusRequester() }

    PlayerSheetDialog(title = "Subtitles", onDismiss = onDismiss) {
        LazyColumn(
            state = listState,
            modifier = Modifier.heightIn(max = 320.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(key = "sub_off") {
                FormActionRow(
                    title = "Off",
                    onClick = {
                        onDismiss()
                        onPickOff()
                    },
                    modifier = if (initialRowIndex == 0) Modifier.focusRequester(initialFocus) else Modifier,
                    icon = if (isOff) Icons.Filled.Check else null,
                    iconTint = colors.accent,
                )
            }
            items(subtitles.size) { idx ->
                val sub = subtitles[idx]
                val isSelected = !isOff && sub.index.toString() == selectedSubtitleId
                val label = buildString {
                    append(LuneFormat.subtitleTrackLabel(sub))
                    if (sub.requiresBurnIn == true) append(" · Burn-in")
                }
                FormActionRow(
                    title = label,
                    onClick = {
                        onDismiss()
                        onPickTrack(sub)
                    },
                    modifier = if (initialRowIndex == idx + 1) Modifier.focusRequester(initialFocus) else Modifier,
                    icon = if (isSelected) Icons.Filled.Check else null,
                    iconTint = colors.accent,
                )
            }
            item(key = "sub_style_divider") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp, horizontal = 4.dp)
                        .height(1.dp)
                        .background(colors.hairline.copy(alpha = 0.7f)),
                )
            }
            item(key = "sub_style") {
                FormActionRow(
                    title = "Subtitle Style",
                    icon = Icons.Filled.FormatSize,
                    trailingText = "${subtitleStyle.size.displayName} · ${subtitleStyle.color.displayName}",
                    showChevron = true,
                    onClick = onOpenStyle,
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(50)
        runCatching { initialFocus.requestFocus() }
    }
}

@Composable
internal fun PlayerSubtitleStyleDialog(
    style: SubtitleStyle,
    onChangeStyle: (SubtitleStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val firstFocus = remember { FocusRequester() }

    PlayerSheetDialog(title = "Subtitle Style", onDismiss = onDismiss) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Compact live preview over cinema-dark canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(LuneRadius.md))
                    .background(Color(0xFF09090B))
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                val sampleColor = when (style.color) {
                    SubtitleStyle.Color.WHITE -> Color.White
                    SubtitleStyle.Color.YELLOW -> Color(0xFFFFE55C)
                    SubtitleStyle.Color.CYAN -> Color(0xFF64D2FF)
                    SubtitleStyle.Color.GREEN -> Color(0xFF64E88A)
                    SubtitleStyle.Color.MAGENTA -> Color(0xFFFF7AD9)
                }
                val sampleSize = when (style.size) {
                    SubtitleStyle.Size.SMALL -> 13.sp
                    SubtitleStyle.Size.MEDIUM -> 16.sp
                    SubtitleStyle.Size.LARGE -> 20.sp
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (style.background) Color.Black.copy(alpha = 0.72f) else Color.Transparent)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "The moon rises over the horizon.",
                        color = sampleColor,
                        fontSize = sampleSize,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }

            FormActionRow(
                title = "Size",
                trailingText = style.size.displayName,
                modifier = Modifier.focusRequester(firstFocus),
                onClick = {
                    val all = SubtitleStyle.Size.entries
                    onChangeStyle(style.copy(size = all[(all.indexOf(style.size) + 1) % all.size]))
                },
            )
            FormActionRow(
                title = "Colour",
                trailingText = style.color.displayName,
                onClick = {
                    val all = SubtitleStyle.Color.entries
                    onChangeStyle(style.copy(color = all[(all.indexOf(style.color) + 1) % all.size]))
                },
            )
            FormActionRow(
                title = "Background",
                trailingText = if (style.background) "On" else "Off",
                onClick = { onChangeStyle(style.copy(background = !style.background)) },
            )
            FormActionRow(
                title = "Outline",
                trailingText = if (style.outline) "On" else "Off",
                onClick = { onChangeStyle(style.copy(outline = !style.outline)) },
            )
        }
    }

    LaunchedEffect(Unit) {
        delay(50)
        runCatching { firstFocus.requestFocus() }
    }
}

@Composable
internal fun PlayerQualityPickerDialog(
    selection: QualitySelection,
    plan: PlaybackPlan?,
    sourceWidth: Int,
    sourceHeight: Int,
    sourceBitrate: Long?,
    onSelect: (QualitySelection) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val transcodingOff = plan != null && !plan.transcodeEnabled
    val availablePresets = remember(sourceWidth, sourceHeight, transcodingOff) {
        if (transcodingOff) listOf(AutoQuality.ORIGINAL_PRESET)
        else AutoQuality.presetsForSource(sourceWidth, sourceHeight)
    }
    val initialFocus = remember { FocusRequester() }
    val currentDesc = remember(plan, sourceHeight) { AutoQuality.describeCurrentQuality(plan, sourceHeight) }
    val serverLimitNote = remember(plan) { AutoQuality.serverLimitNote(plan) }

    val selectedRowIndex = when {
        transcodingOff -> 0
        selection is QualitySelection.Auto -> 0
        selection is QualitySelection.Manual -> {
            val idx = availablePresets.indexOfFirst { it.id == selection.preset.id }
            if (idx >= 0) idx + 1 else 0
        }
        else -> 0
    }

    PlayerSheetDialog(title = "Quality", onDismiss = onDismiss) {
        LazyColumn(
            modifier = Modifier.heightIn(max = 340.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (transcodingOff) {
                item(key = "original_only") {
                    FormActionRow(
                        title = AutoQuality.ORIGINAL_PRESET.label,
                        subtitle = "Transcoding is off on this server",
                        // Original is the only stream this server offers: nothing to switch, no reload.
                        onClick = onDismiss,
                        modifier = Modifier.focusRequester(initialFocus),
                        icon = Icons.Filled.Check,
                        iconTint = colors.accent,
                    )
                }
            } else {
                item(key = "quality_auto") {
                    val isAuto = selection is QualitySelection.Auto
                    FormActionRow(
                        title = if (isAuto) "Auto ($currentDesc)" else "Auto",
                        subtitle = if (isAuto) serverLimitNote else null,
                        onClick = {
                            onDismiss()
                            onSelect(QualitySelection.Auto)
                        },
                        modifier = if (selectedRowIndex == 0) Modifier.focusRequester(initialFocus) else Modifier,
                        icon = if (isAuto) Icons.Filled.Check else null,
                        iconTint = colors.accent,
                    )
                }

                items(availablePresets.size, key = { availablePresets[it].id }) { idx ->
                    val preset = availablePresets[idx]
                    val isSelected = selection is QualitySelection.Manual && selection.preset.id == preset.id
                    val sameAsOriginal = preset.maxBitrate != null &&
                        AutoQuality.presetMeansOriginal(preset, sourceBitrate, sourceHeight)
                    FormActionRow(
                        title = preset.label,
                        subtitle = when {
                            isSelected && serverLimitNote != null -> serverLimitNote
                            sameAsOriginal -> "Same as Original"
                            else -> null
                        },
                        onClick = {
                            onDismiss()
                            onSelect(QualitySelection.Manual(preset))
                        },
                        modifier = if (selectedRowIndex == idx + 1) Modifier.focusRequester(initialFocus) else Modifier,
                        icon = if (isSelected) Icons.Filled.Check else null,
                        iconTint = colors.accent,
                    )
                }
            }

            if (plan != null) {
                item(key = "quality_divider") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                            .height(1.dp)
                            .background(colors.hairline.copy(alpha = 0.7f)),
                    )
                }
                item(key = "quality_telemetry") {
                    val hwText = plan.hwAccel?.takeIf { it.isNotBlank() && it != "software" }?.let { " · ${it.uppercase()}" }.orEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${plan.modeLabel}$hwText",
                            color = if (plan.mode == "direct") colors.healthy else colors.telemetry,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(50)
        runCatching { initialFocus.requestFocus() }
    }
}

@Composable
private fun PlayerSheetDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val shape = RoundedCornerShape(LuneRadius.lg)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 300.dp, max = 380.dp)
                .clip(shape)
                .background(Color(0xFF141418).copy(alpha = 0.96f))
                .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
                .padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                color = colors.ink,
                style = LuneFont.sectionTitle,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
            content()
        }
    }
}
