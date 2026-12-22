package dev.luneserver.lune.core.ui.format

import dev.luneserver.lune.core.network.models.AudioTrackDTO
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.ProgressDTO
import dev.luneserver.lune.core.network.models.SeriesSummaryDTO
import dev.luneserver.lune.core.network.models.SubtitleStreamDTO
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Shared formatting helpers mirroring `lune-apple` (`LuneShellFormat.swift`) and `lune` web
 * (`posterCaption.ts` / PR #125). Whole minutes rounded down, sentence case, and zero ratings
 * inside poster captions.
 */
object LuneFormat {
    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalMin = (durationMs / 60_000L).toInt()
        if (totalMin < 1) {
            val sec = (durationMs / 1_000L).toInt().coerceAtLeast(1)
            return "${sec}s"
        }
        val hours = totalMin / 60
        val mins = totalMin % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}h ${mins}m"
            hours > 0 -> "${hours}h"
            else -> "${totalMin}m"
        }
    }

    fun formatRemaining(progress: ProgressDTO?, durationMs: Long): String {
        val total = if (progress != null && progress.durationMs > 0) progress.durationMs else durationMs
        if (progress == null || progress.positionMs <= 0 || progress.completed || total <= 0) {
            return formatDuration(total)
        }
        val remaining = (total - progress.positionMs).coerceAtLeast(0L)
        if (remaining <= 0L) return ""
        return "${formatDuration(remaining)} left"
    }

    fun formatTimecode(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val totalSec = clamped / 1_000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    fun episodeCode(seasonNumber: Int?, episodeNumber: Int?): String? {
        val ep = episodeNumber ?: return null
        return if (seasonNumber != null) {
            "S$seasonNumber E$ep"
        } else {
            "E$ep"
        }
    }

    /** `S1 E5`, `E5`, or `EP 5` (absolute numbering), matching `LuneShellFormat.episodeCode`. */
    fun episodeCode(seasonNumber: Int?, episodeNumber: Int?, absolute: Int?): String? =
        episodeCode(seasonNumber, episodeNumber) ?: absolute?.let { "EP $it" }

    private val leadingZeros = Regex("(?<![0-9])0+(?=[0-9])")

    /**
     * Whether an episode title only repeats [code] (the server names untitled episodes `S01E02`),
     * ignoring case, spaces, punctuation and leading zeros. `E05` also repeats `EP 5`.
     */
    private fun titleRepeatsCode(title: String, code: String): Boolean {
        fun key(text: String) = text.lowercase(Locale.US).replace(leadingZeros, "").filter { it.isLetterOrDigit() }
        val titleKey = key(title)
        val codeKey = key(code)
        return titleKey == codeKey || (codeKey.startsWith("ep") && titleKey == "e" + codeKey.removePrefix("ep"))
    }

    /** Poster subtitle: episode code or year, then runtime (`2019 · 2h 3m`, `S5 E8 · 42m`). */
    fun cardSubtitle(item: MediaItemSummaryDTO): String? {
        val parts = mutableListOf<String>()
        val code = if (item.kind == "episode") episodeCode(item.seasonNumber, item.episodeNumber, item.absoluteEpisodeNumber) else null
        when {
            code != null -> parts += code
            (item.year ?: 0) > 0 -> parts += item.year.toString()
        }
        formatDuration(item.durationMs).takeIf { it.isNotEmpty() }?.let { parts += it }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** Series poster subtitle: year, then season or episode count (sentence case). */
    fun cardSubtitle(series: SeriesSummaryDTO): String? {
        val parts = mutableListOf<String>()
        if ((series.year ?: 0) > 0) parts += series.year.toString()
        when {
            series.seasonCount > 1 -> parts += "${series.seasonCount} seasons"
            series.episodeCount > 0 -> parts += if (series.episodeCount == 1) "1 episode" else "${series.episodeCount} episodes"
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** Poster title: the series name for episodes, else the item title. */
    fun cardTitle(item: MediaItemSummaryDTO): String =
        if (item.kind == "episode" && !item.seriesTitle.isNullOrEmpty()) item.seriesTitle!! else item.title

    /** Recently Added episode subtitle: `S1 E5 · Title` (or just the code if the title repeats it). */
    fun recentCardSubtitle(item: MediaItemSummaryDTO): String? {
        if (item.kind != "episode") return cardSubtitle(item)
        val code = episodeCode(item.seasonNumber, item.episodeNumber, item.absoluteEpisodeNumber) ?: return cardSubtitle(item)
        val title = item.title.trim()
        return if (title.isEmpty() || titleRepeatsCode(title, code)) code else "$code · $title"
    }

    fun newEpisodesSubtitle(count: Int): String = if (count == 1) "1 new episode" else "$count new episodes"

    fun episodeSubtitle(item: MediaItemSummaryDTO): String {
        val code = episodeCode(item.seasonNumber, item.episodeNumber, item.absoluteEpisodeNumber)
        return when {
            code != null && item.title.isNotBlank() && !titleRepeatsCode(item.title, code) -> "$code · ${item.title}"
            code != null -> code
            else -> item.title
        }
    }

    fun formatResolution(width: Int?, height: Int?): String? {
        val w = width ?: 0
        val h = height ?: 0
        return when {
            w >= 3800 || h >= 2100 -> "4K"
            w >= 2500 || h >= 1400 -> "1440p"
            w >= 1900 || h >= 1000 -> "1080p"
            w >= 1200 || h >= 700 -> "720p"
            h > 0 -> "${h}p"
            else -> null
        }
    }

    fun formatHdr(videoHdr: String?): String? {
        val v = videoHdr?.trim()?.lowercase() ?: return null
        return when {
            v.isEmpty() || v == "sdr" || v == "none" -> null
            v.contains("dovi") || v.contains("dolby") -> "DV"
            v.contains("hdr10+") -> "HDR10+"
            v.contains("hlg") -> "HLG"
            v.contains("hdr") || v.contains("pq") -> "HDR"
            else -> videoHdr.uppercase()
        }
    }

    fun formatChannels(channels: Int?): String? = when (channels) {
        null, 0 -> null
        1 -> "Mono"
        2 -> "2.0"
        6 -> "5.1"
        8 -> "7.1"
        else -> "${channels}ch"
    }

    fun formatBitrate(bps: Long): String {
        if (bps <= 0) return ""
        return if (bps >= 1_000_000L) {
            String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0)
        } else {
            "${(bps / 1_000.0).roundToInt()} kbps"
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0) return ""
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb)
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.0f MB", mb)
    }

    fun languageDisplayName(code: String?): String? {
        val raw = code?.trim()?.lowercase() ?: return null
        if (raw.isEmpty() || raw == "und" || raw == "unk") return null
        val locale = Locale.forLanguageTag(
            when (raw) {
                "eng" -> "en"
                "jpn" -> "ja"
                "spa" -> "es"
                "fra", "fre" -> "fr"
                "deu", "ger" -> "de"
                "ita" -> "it"
                "por" -> "pt"
                "kor" -> "ko"
                "zho", "chi" -> "zh"
                "rus" -> "ru"
                "ara" -> "ar"
                "hin" -> "hi"
                "nld", "dut" -> "nl"
                "pol" -> "pl"
                "swe" -> "sv"
                "nor" -> "no"
                "dan" -> "da"
                "fin" -> "fi"
                "tur" -> "tr"
                else -> raw
            }
        )
        return locale.getDisplayLanguage(Locale.ENGLISH)
            .takeIf { it.isNotBlank() && !it.equals(raw, ignoreCase = true) }
            ?: raw.uppercase()
    }

    private val codecOnlyTitles = setOf("pgs", "hdmv_pgs_subtitle", "srt", "subrip", "ass", "ssa", "vtt", "webvtt", "dvbsub", "dvdsub")

    /** Language-first audio track label matching `lune-apple`. */
    fun audioTrackLabel(track: AudioTrackDTO): String {
        val lang = languageDisplayName(track.language)
        val cleanTitle = track.title?.trim()?.takeIf { it.isNotEmpty() && !it.equals(lang, ignoreCase = true) }
        val channels = formatChannels(track.channels)
        val codec = track.codec.uppercase()
        val parts = buildList {
            if (lang != null) add(lang)
            if (cleanTitle != null) add(cleanTitle)
            if (channels != null) add(channels)
            add(codec)
        }
        return parts.joinToString(" · ").ifBlank { "Track ${track.index + 1}" }
    }

    /** Language-first subtitle track label, dropping codec-only container names like PGS/SRT. */
    fun subtitleTrackLabel(track: SubtitleStreamDTO): String {
        val lang = languageDisplayName(track.language)
        val rawLabel = track.label.trim()
        val cleanLabel = rawLabel.takeIf {
            it.isNotEmpty() &&
                it.lowercase() !in codecOnlyTitles &&
                !it.equals(lang, ignoreCase = true)
        }
        val parts = buildList {
            if (lang != null) add(lang)
            if (cleanLabel != null) add(cleanLabel)
            if (track.forced == true && (cleanLabel == null || !cleanLabel.contains("forced", ignoreCase = true))) {
                add("Forced")
            }
            track.format?.uppercase()?.takeIf { it.isNotBlank() && it != "SUBRIP" }?.let { fmt ->
                if (cleanLabel == null || !cleanLabel.contains(fmt, ignoreCase = true)) add(fmt)
            }
        }
        return parts.joinToString(" · ").ifBlank { rawLabel.ifBlank { "Track ${track.index + 1}" } }
    }
}
