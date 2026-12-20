package dev.luneserver.lune.tv.player

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.view.Display
import android.view.WindowManager
import dev.luneserver.lune.core.network.models.ClientCapabilities

object AndroidTvCapabilities {
    fun probe(
        context: Context,
        audioStreamIndex: Int? = null,
        burnSubtitleStreamIndex: Int? = null,
        startPositionMs: Long? = null,
        maxBitrate: Long? = null,
        maxWidth: Int = 3840,
        maxHeight: Int = 2160,
        forceTranscode: Boolean? = null,
        qualityReason: String? = null,
    ): ClientCapabilities {
        val codecs = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos }
            .getOrDefault(emptyArray())

        val videoCodecs = linkedSetOf("h264")
        var supports10BitH264 = false
        var supports10BitHevc = false
        var supportsDoViCodec = false

        for (info in codecs) {
            if (info.isEncoder) continue
            for (type in info.supportedTypes) {
                when (type.lowercase()) {
                    MediaFormat.MIMETYPE_VIDEO_AVC -> {
                        val caps = runCatching { info.getCapabilitiesForType(type) }.getOrNull()
                        if (caps?.profileLevels?.any { it.profile == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10 } == true) {
                            supports10BitH264 = true
                        }
                    }
                    MediaFormat.MIMETYPE_VIDEO_HEVC -> {
                        videoCodecs.add("hevc")
                        val caps = runCatching { info.getCapabilitiesForType(type) }.getOrNull()
                        if (caps?.profileLevels?.any {
                                it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 ||
                                    it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10
                            } == true
                        ) {
                            supports10BitHevc = true
                        }
                    }
                    MediaFormat.MIMETYPE_VIDEO_VP9 -> videoCodecs.add("vp9")
                    MediaFormat.MIMETYPE_VIDEO_AV1 -> videoCodecs.add("av1")
                    MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION -> supportsDoViCodec = true
                }
            }
        }

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        @Suppress("DEPRECATION")
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) context.display else wm?.defaultDisplay
        val hdrTypes = display?.hdrCapabilities?.supportedHdrTypes?.toSet() ?: emptySet()
        val supportsHdr = hdrTypes.contains(Display.HdrCapabilities.HDR_TYPE_HDR10) ||
            hdrTypes.contains(Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS) ||
            hdrTypes.contains(Display.HdrCapabilities.HDR_TYPE_HLG)
        val supportsDoVi = supportsDoViCodec && hdrTypes.contains(Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION)

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val maxChannels = audioManager
            ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.filter { it.type == AudioDeviceInfo.TYPE_HDMI || it.type == AudioDeviceInfo.TYPE_HDMI_ARC || it.type == AudioDeviceInfo.TYPE_HDMI_EARC }
            ?.flatMap { it.channelCounts.toList() }
            ?.maxOrNull()
            ?.coerceAtLeast(2)
            ?: 6

        return ClientCapabilities(
            containers = listOf("mp4", "m4v", "mov", "mkv", "webm", "ts"),
            videoCodecs = videoCodecs.toList(),
            // Includes Jellyfin Media3 FFmpeg audio extension codecs for Direct Play
            audioCodecs = listOf("aac", "ac3", "eac3", "flac", "mp3", "opus", "vorbis", "dts", "truehd"),
            supports10BitH264 = supports10BitH264,
            supports10BitHevc = supports10BitHevc,
            supportsHdr = supportsHdr,
            supportsDoVi = supportsDoVi,
            maxAudioChannels = maxChannels,
            maxBitrate = maxBitrate,
            maxWidth = maxWidth,
            maxHeight = maxHeight,
            audioStreamIndex = audioStreamIndex,
            burnSubtitleStreamIndex = burnSubtitleStreamIndex,
            startPositionMs = startPositionMs,
            forceTranscode = forceTranscode,
            clientName = "${Build.MANUFACTURER} ${Build.MODEL} (Android TV)".trim(),
            qualityReason = qualityReason,
        )
    }
}
