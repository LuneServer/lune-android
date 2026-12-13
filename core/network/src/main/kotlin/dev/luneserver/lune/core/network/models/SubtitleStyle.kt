package dev.luneserver.lune.core.network.models

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * The user's synced subtitle appearance (`UserPreferences.subtitle_style` in `lune`).
 *
 * The server omits it until first saved, and a preferences PATCH that leaves it out keeps
 * the stored value. Clients render [SubtitleStyle.Default] when absent.
 */
@Serializable
data class SubtitleStyle(
    val size: Size = Size.MEDIUM,
    val color: Color = Color.WHITE,
    /** Dark translucent box behind each cue. */
    val background: Boolean = true,
    /** Thin black outline around the glyphs. */
    val outline: Boolean = false,
) {
    @Serializable(with = SizeSerializer::class)
    enum class Size(val wireValue: String, val displayName: String) {
        SMALL("small", "Small"),
        MEDIUM("medium", "Medium"),
        LARGE("large", "Large");

        companion object {
            fun fromServer(value: String?): Size =
                entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: MEDIUM
        }
    }

    @Serializable(with = ColorSerializer::class)
    enum class Color(val wireValue: String, val displayName: String) {
        WHITE("white", "White"),
        YELLOW("yellow", "Yellow"),
        CYAN("cyan", "Cyan"),
        GREEN("green", "Green"),
        MAGENTA("magenta", "Magenta");

        companion object {
            fun fromServer(value: String?): Color =
                entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: WHITE
        }
    }

    companion object {
        val Default = SubtitleStyle(size = Size.MEDIUM, color = Color.WHITE, background = true, outline = false)
    }
}

private object SizeSerializer : KSerializer<SubtitleStyle.Size> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("SubtitleStyle.Size", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: SubtitleStyle.Size) = encoder.encodeString(value.wireValue)
    override fun deserialize(decoder: Decoder): SubtitleStyle.Size = SubtitleStyle.Size.fromServer(decoder.decodeString())
}

private object ColorSerializer : KSerializer<SubtitleStyle.Color> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("SubtitleStyle.Color", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: SubtitleStyle.Color) = encoder.encodeString(value.wireValue)
    override fun deserialize(decoder: Decoder): SubtitleStyle.Color = SubtitleStyle.Color.fromServer(decoder.decodeString())
}
