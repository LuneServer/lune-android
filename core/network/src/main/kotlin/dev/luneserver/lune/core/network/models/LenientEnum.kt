package dev.luneserver.lune.core.network.models

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** A server enum with a stable wire string. */
interface WireEnum {
    val wireValue: String
}

/**
 * Serializes a [WireEnum] by its wire string and decodes unknown (future) values to [fallback]
 * instead of failing the whole payload.
 */
abstract class LenientEnumSerializer<T>(
    name: String,
    private val values: Array<T>,
    private val fallback: T,
) : KSerializer<T> where T : Enum<T>, T : WireEnum {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor(name, PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: T) = encoder.encodeString(value.wireValue)
    override fun deserialize(decoder: Decoder): T {
        val raw = decoder.decodeString().trim().lowercase()
        return values.firstOrNull { it.wireValue == raw } ?: fallback
    }
}
