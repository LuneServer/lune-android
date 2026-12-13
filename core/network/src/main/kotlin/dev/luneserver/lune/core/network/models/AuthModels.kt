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
    /** Rating sources shown on hero banners and detail pages. Null = default (`[imdb]`); `[]` hides all. */
    @Serializable(with = RatingSourceListSerializer::class)
    @SerialName("rating_sources") val ratingSources: List<RatingSource>? = null,
    /** In-app notifications shown and recorded for this user (null = default true). */
    @SerialName("notifications_enabled") val notificationsEnabled: Boolean? = null,
) {
    val effectiveSubtitleStyle: SubtitleStyle
        get() = subtitleStyle ?: SubtitleStyle.Default

    val effectiveRatingSources: List<RatingSource>
        get() = ratingSources ?: RatingSource.DefaultSources

    val isNotificationsEnabled: Boolean
        get() = notificationsEnabled ?: true
}

@Serializable
data class UserDTO(
    val id: String,
    val username: String,
    @SerialName("display_name") val displayName: String,
    val role: String = "user",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("avatar_icon") val avatarIcon: String? = null,
    @SerialName("all_libraries") val allLibraries: Boolean = false,
    @SerialName("can_request") val canRequest: Boolean = false,
    @SerialName("auto_approve_requests") val autoApproveRequests: Boolean = false,
    @SerialName("totp_enabled") val totpEnabled: Boolean = false,
    @SerialName("totp_required") val totpRequired: Boolean = false,
    @SerialName("max_content_rating") val maxContentRating: String? = null,
    @SerialName("is_kids") val isKids: Boolean = false,
    @SerialName("has_pin") val hasPin: Boolean = false,
    @SerialName("is_managed") val isManaged: Boolean = false,
    @SerialName("household_visible") val householdVisible: Boolean = false,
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
    @SerialName("avatar_icon") val avatarIcon: String? = null,
    @SerialName("all_libraries") val allLibraries: Boolean = false,
    @SerialName("can_request") val canRequest: Boolean = false,
    @SerialName("auto_approve_requests") val autoApproveRequests: Boolean = false,
    @SerialName("totp_enabled") val totpEnabled: Boolean = false,
    @SerialName("totp_required") val totpRequired: Boolean = false,
    @SerialName("max_content_rating") val maxContentRating: String? = null,
    @SerialName("is_kids") val isKids: Boolean = false,
    @SerialName("has_pin") val hasPin: Boolean = false,
    @SerialName("is_managed") val isManaged: Boolean = false,
    @SerialName("household_visible") val householdVisible: Boolean = false,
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
        avatarIcon = avatarIcon,
        allLibraries = allLibraries,
        canRequest = canRequest,
        autoApproveRequests = autoApproveRequests,
        totpEnabled = totpEnabled,
        totpRequired = totpRequired,
        maxContentRating = maxContentRating,
        isKids = isKids,
        hasPin = hasPin,
        isManaged = isManaged,
        householdVisible = householdVisible,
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

/** `PATCH /api/v1/users/me`. */
@Serializable
data class UpdateProfileRequest(
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_icon") val avatarIcon: String? = null,
    val preferences: UserPreferences? = null,
)

// ── Household profiles ───────────────────────────────────────────────────────

/** What switching to a profile needs (`switch_requires`). */
enum class ProfileSwitchRequirement(val wireValue: String) {
    PIN("pin"),
    OWNER_PIN("owner_pin"),
    OWNER_PASSWORD("owner_password");

    companion object {
        fun fromWire(value: String?): ProfileSwitchRequirement? =
            entries.firstOrNull { it.wireValue == value?.trim()?.lowercase() }
    }
}

@Serializable
data class ProfileSummaryDTO(
    val id: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("avatar_icon") val avatarIcon: String? = null,
    @SerialName("is_kids") val isKids: Boolean = false,
    @SerialName("has_pin") val hasPin: Boolean = false,
    @SerialName("is_managed") val isManaged: Boolean = false,
    @SerialName("max_content_rating") val maxContentRating: String? = null,
    val current: Boolean = false,
    /** Raw `switch_requires`; unknown future values resolve to null via [switchRequires]. */
    @SerialName("switch_requires") val rawSwitchRequires: String? = null,
) {
    val switchRequires: ProfileSwitchRequirement?
        get() = ProfileSwitchRequirement.fromWire(rawSwitchRequires)

    /** The prompt a card opens: the server's `switch_requires`, else `has_pin` for older servers. */
    val effectiveSwitchRequirement: ProfileSwitchRequirement?
        get() = switchRequires ?: if (hasPin) ProfileSwitchRequirement.PIN else null
}

@Serializable
data class ProfilesListResponse(val profiles: List<ProfileSummaryDTO> = emptyList())

/** `POST /api/v1/profiles`. */
@Serializable
data class CreateProfileRequest(
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_icon") val avatarIcon: String? = null,
    @SerialName("is_kids") val isKids: Boolean? = null,
    @SerialName("max_content_rating") val maxContentRating: String? = null,
    val pin: String? = null,
    @SerialName("all_libraries") val allLibraries: Boolean? = null,
    @SerialName("library_ids") val libraryIds: List<String>? = null,
)

/** `PATCH /api/v1/profiles/{id}`. */
@Serializable
data class UpdateManagedProfileRequest(
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_icon") val avatarIcon: String? = null,
    @SerialName("is_kids") val isKids: Boolean? = null,
    @SerialName("max_content_rating") val maxContentRating: String? = null,
    val pin: String? = null,
    @SerialName("all_libraries") val allLibraries: Boolean? = null,
    @SerialName("library_ids") val libraryIds: List<String>? = null,
)

/** `POST /api/v1/profiles/switch`; the response is a [TokenResponse] for the new profile. */
@Serializable
data class SwitchProfileRequest(
    @SerialName("profile_id") val profileId: String,
    val pin: String? = null,
    val password: String? = null,
    @SerialName("client_kind") val clientKind: String = "app",
    @SerialName("client_name") val clientName: String? = null,
)

/** `PUT /api/v1/users/me/pin`. */
@Serializable
data class SetPinRequest(
    val pin: String,
    @SerialName("current_password") val currentPassword: String? = null,
    @SerialName("current_pin") val currentPin: String? = null,
)

@Serializable
data class SetPinResponse(@SerialName("has_pin") val hasPin: Boolean = false)

@Serializable
data class StoredCredentials(
    val serverUrl: String,
    val sessionId: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
)
