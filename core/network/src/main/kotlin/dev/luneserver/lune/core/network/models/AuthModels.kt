package dev.luneserver.lune.core.network.models

import dev.luneserver.lune.core.network.playback.AutoSkipMode
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
enum class PosterBadge(val wireValue: String, val displayName: String) {
    @SerialName("resolution") RESOLUTION("resolution", "Resolution"),
    @SerialName("hdr") HDR("hdr", "HDR / Dolby Vision"),
    @SerialName("dual_audio") DUAL_AUDIO("dual_audio", "Dual Audio"),
    @SerialName("seasons") SEASONS("seasons", "Season Count"),
    @SerialName("rating") RATING("rating", "Rating"),
}

@Serializable(with = AnimeAudioModeSerializer::class)
enum class AnimeAudioMode(val wireValue: String, val displayName: String) {
    SUBBED("subbed", "Subbed (Japanese · Subtitles)"),
    DUBBED("dubbed", "Dubbed (Your Language · Signs/Songs)");

    companion object {
        val Default: AnimeAudioMode = SUBBED
        fun fromServer(value: String?): AnimeAudioMode =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: Default
    }
}

private object AnimeAudioModeSerializer : KSerializer<AnimeAudioMode> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("AnimeAudioMode", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: AnimeAudioMode) = encoder.encodeString(value.wireValue)
    override fun deserialize(decoder: Decoder): AnimeAudioMode = AnimeAudioMode.fromServer(decoder.decodeString())
}

@Serializable
data class UserPreferences(
    @SerialName("audio_language") val audioLanguage: String? = null,
    @SerialName("subtitle_language") val subtitleLanguage: String? = null,
    @SerialName("subtitles_enabled") val subtitlesEnabled: Boolean = false,
    @SerialName("autoplay_next") val autoplayNext: Boolean = true,
    @SerialName("combine_next_up") val combineNextUp: Boolean = true,
    @SerialName("poster_badges") val posterBadges: List<PosterBadge>? = null,
    @SerialName("max_bitrate") val maxBitrate: Long? = null,
    @SerialName("show_chapter_markers") val showChapterMarkers: Boolean = true,
    @SerialName("auto_skip_intro") val autoSkipIntro: AutoSkipMode = AutoSkipMode.DefaultIntro,
    @SerialName("auto_skip_recap") val autoSkipRecap: AutoSkipMode = AutoSkipMode.DefaultRecap,
    @SerialName("auto_skip_credits") val autoSkipCredits: AutoSkipMode = AutoSkipMode.DefaultCredits,
    @SerialName("subtitle_style") val subtitleStyle: SubtitleStyle? = null,
    @SerialName("anime_audio") val animeAudio: AnimeAudioMode = AnimeAudioMode.Default,
) {
    val effectiveSubtitleStyle: SubtitleStyle
        get() = subtitleStyle ?: SubtitleStyle.Default
}

@Serializable
data class UserDTO(
    val id: String,
    val username: String,
    @SerialName("display_name") val displayName: String,
    val role: String = "user",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("all_libraries") val allLibraries: Boolean = false,
    @SerialName("can_request") val canRequest: Boolean = false,
    @SerialName("auto_approve_requests") val autoApproveRequests: Boolean = false,
    @SerialName("totp_enabled") val totpEnabled: Boolean = false,
    @SerialName("totp_required") val totpRequired: Boolean = false,
    val preferences: UserPreferences = UserPreferences(),
) {
    val isAdmin: Boolean get() = role == "admin"
    val needsTotpEnrollment: Boolean get() = totpRequired && !totpEnabled
}

@Serializable
data class UserProfileDTO(
    val id: String,
    val username: String,
    @SerialName("display_name") val displayName: String,
    val role: String = "user",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("all_libraries") val allLibraries: Boolean = false,
    @SerialName("can_request") val canRequest: Boolean = false,
    @SerialName("auto_approve_requests") val autoApproveRequests: Boolean = false,
    @SerialName("totp_enabled") val totpEnabled: Boolean = false,
    @SerialName("totp_required") val totpRequired: Boolean = false,
    @SerialName("library_ids") val libraryIds: List<String> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    @SerialName("active_sessions") val activeSessions: Int = 0,
    @SerialName("last_login_at") val lastLoginAt: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
) {
    fun asUserDto(): UserDTO = UserDTO(
        id = id,
        username = username,
        displayName = displayName,
        role = role,
        avatarUrl = avatarUrl,
        allLibraries = allLibraries,
        canRequest = canRequest,
        autoApproveRequests = autoApproveRequests,
        totpEnabled = totpEnabled,
        totpRequired = totpRequired,
        preferences = preferences,
    )
}

@Serializable
data class SessionDTO(
    val id: String,
    @SerialName("client_name") val clientName: String = "",
    @SerialName("client_kind") val clientKind: String = "",
    @SerialName("ip_address") val ipAddress: String = "",
    @SerialName("expires_at") val expiresAt: String = "",
    @SerialName("last_seen_at") val lastSeenAt: String = "",
    val current: Boolean = false,
)

@Serializable
data class TokenResponse(
    val user: UserDTO,
    @SerialName("session_id") val sessionId: String,
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_at") val expiresAt: String,
)

@Serializable
data class MeResponse(
    val user: UserDTO,
    val session: SessionDTO,
)

@Serializable
data class DeviceStartResponse(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("expires_in") val expiresIn: Int,
    val interval: Int = 5,
)

@Serializable
data class LogoutResponse(val revoked: Boolean = true)

@Serializable
data class SessionsResponse(val sessions: List<SessionDTO> = emptyList())

@Serializable
data class RevokeSessionsResponse(@SerialName("revoked_count") val revokedCount: Long = 0)

@Serializable
data class LoginRequest(
    val username: String,
    val password: String,
    @SerialName("totp_code") val totpCode: String? = null,
    @SerialName("client_kind") val clientKind: String = "app",
    @SerialName("client_name") val clientName: String? = null,
)

@Serializable
data class RefreshRequest(
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
data class DeviceStartRequest(
    @SerialName("client_name") val clientName: String? = null,
)

@Serializable
data class DeviceTokenRequest(
    @SerialName("device_code") val deviceCode: String,
)

@Serializable
data class UpdateProfileRequest(
    @SerialName("display_name") val displayName: String? = null,
    val preferences: UserPreferences? = null,
)

@Serializable
data class StoredCredentials(
    val serverUrl: String,
    val sessionId: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
)
