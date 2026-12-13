package dev.luneserver.lune.core.network.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Watch Together DTOs. Mirrors `internal/together` + `internal/api/together.go` in `lune`. Rooms are
// ephemeral and in-memory on the server; they own only a shared clock (item, play state, and the
// position at a server time). Every member negotiates their own playback through the normal endpoint.

/** The room's playback state. `lobby` waits for everyone to press Start; `waiting` holds until all are ready. */
@Serializable(with = TogetherPlaybackStateSerializer::class)
enum class TogetherPlaybackState(override val wireValue: String) : WireEnum {
    LOBBY("lobby"), PLAYING("playing"), PAUSED("paused"), WAITING("waiting"),
}

object TogetherPlaybackStateSerializer : LenientEnumSerializer<TogetherPlaybackState>(
    "TogetherPlaybackState", TogetherPlaybackState.entries.toTypedArray(), TogetherPlaybackState.PAUSED,
)

/** A member's status; `away` is derived by the server after 10 s without a heartbeat. */
@Serializable(with = TogetherMemberStatusSerializer::class)
enum class TogetherMemberStatus(override val wireValue: String) : WireEnum {
    LOADING("loading"), READY("ready"), BUFFERING("buffering"), AWAY("away"),
}

object TogetherMemberStatusSerializer : LenientEnumSerializer<TogetherMemberStatus>(
    "TogetherMemberStatus", TogetherMemberStatus.entries.toTypedArray(), TogetherMemberStatus.LOADING,
)

/** Status this client reports for its own player. */
@Serializable(with = TogetherLocalStatusSerializer::class)
enum class TogetherLocalStatus(override val wireValue: String) : WireEnum {
    LOADING("loading"), READY("ready"), BUFFERING("buffering"),
}

object TogetherLocalStatusSerializer : LenientEnumSerializer<TogetherLocalStatus>(
    "TogetherLocalStatus", TogetherLocalStatus.entries.toTypedArray(), TogetherLocalStatus.LOADING,
)

/** Who may play, pause, seek or change the item. */
@Serializable(with = TogetherControlModeSerializer::class)
enum class TogetherControlMode(override val wireValue: String) : WireEnum {
    EVERYONE("everyone"), HOST("host"),
}

object TogetherControlModeSerializer : LenientEnumSerializer<TogetherControlMode>(
    "TogetherControlMode", TogetherControlMode.entries.toTypedArray(), TogetherControlMode.EVERYONE,
)

/** Kinds of `last_action`. `stall` and `resume` are recorded by the server, never requested. */
@Serializable(with = TogetherActionKindSerializer::class)
enum class TogetherActionKind(override val wireValue: String) : WireEnum {
    PLAY("play"), PAUSE("pause"), SEEK("seek"), SET_ITEM("set_item"), STALL("stall"), RESUME("resume"),
    READY("ready"), UNREADY("unready"), START("start"), UNKNOWN("unknown"),
}

object TogetherActionKindSerializer : LenientEnumSerializer<TogetherActionKind>(
    "TogetherActionKind", TogetherActionKind.entries.toTypedArray(), TogetherActionKind.UNKNOWN,
)

/** Commands a member can send to `POST /api/v1/together/{id}/control`. */
@Serializable(with = TogetherControlActionSerializer::class)
enum class TogetherControlAction(override val wireValue: String) : WireEnum {
    PLAY("play"), PAUSE("pause"), SEEK("seek"), SET_ITEM("set_item"), READY("ready"), UNREADY("unready"), START("start"),
}

object TogetherControlActionSerializer : LenientEnumSerializer<TogetherControlAction>(
    "TogetherControlAction", TogetherControlAction.entries.toTypedArray(), TogetherControlAction.PAUSE,
)

/** Why a membership ended (`together.closed` reasons, plus client-side `error`). */
enum class TogetherCloseReason(val wireValue: String) {
    ROOM_ENDED("room_ended"), LEFT("left"), REMOVED("removed"), REPLACED("replaced"), ERROR("error");

    companion object {
        fun fromWire(value: String?): TogetherCloseReason =
            entries.firstOrNull { it.wireValue == value?.trim()?.lowercase() } ?: ROOM_ENDED
    }
}

@Serializable
data class TogetherMember(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("avatar_icon") val avatarIcon: String? = null,
    @SerialName("is_host") val isHost: Boolean = false,
    val status: TogetherMemberStatus = TogetherMemberStatus.LOADING,
    @SerialName("can_watch") val canWatch: Boolean = true,
    /** The member's lobby vote ("ready to start"). Cleared once playback begins. */
    @SerialName("start_ready") val startReady: Boolean = false,
    @SerialName("position_ms") val positionMs: Long = 0,
    @SerialName("joined_at") val joinedAt: String? = null,
)

/** The most recent change to the room's playback, for "Sam paused" toasts. */
@Serializable
data class TogetherAction(
    val kind: TogetherActionKind = TogetherActionKind.UNKNOWN,
    @SerialName("member_id") val memberId: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("position_ms") val positionMs: Long = 0,
    val at: String = "",
)

/** A pending invitee as room members see them. */
@Serializable
data class TogetherRoomInvitee(
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("avatar_icon") val avatarIcon: String? = null,
    @SerialName("invited_by") val invitedBy: String = "",
    @SerialName("invited_at") val invitedAt: String? = null,
)

/** A pending Watch Together invitation as the invitee sees it. */
@Serializable
data class TogetherInvite(
    @SerialName("room_id") val roomId: String,
    val code: String = "",
    @SerialName("item_id") val itemId: String,
    val state: TogetherPlaybackState = TogetherPlaybackState.LOBBY,
    @SerialName("from_user_id") val fromUserId: String = "",
    @SerialName("from_display_name") val fromDisplayName: String = "",
    @SerialName("from_avatar_url") val fromAvatarUrl: String? = null,
    @SerialName("from_avatar_icon") val fromAvatarIcon: String? = null,
    @SerialName("member_count") val memberCount: Int = 1,
    @SerialName("invited_at") val invitedAt: String? = null,
)

/**
 * Full room state. Every update carries a complete snapshot, so a missed one is corrected by the next.
 * While `state == PLAYING`, the expected position is `positionMs + max(0, serverNow − anchorServerTimeMs)`;
 * an anchor in the future is a synchronised start (hold at `positionMs` until then).
 */
@Serializable
data class TogetherRoom(
    val id: String,
    val code: String = "",
    /** Increments on every playback-state change. */
    val seq: Long = 0,
    /** Increments on every timeline discontinuity (seek, item change). */
    val epoch: Long = 0,
    @SerialName("item_id") val itemId: String,
    val state: TogetherPlaybackState = TogetherPlaybackState.PAUSED,
    @SerialName("position_ms") val positionMs: Long = 0,
    @SerialName("anchor_server_time_ms") val anchorServerTimeMs: Long = 0,
    @SerialName("server_time_ms") val serverTimeMs: Long = 0,
    @SerialName("duration_ms") val durationMs: Long? = null,
    @SerialName("control_mode") val controlMode: TogetherControlMode = TogetherControlMode.EVERYONE,
    @SerialName("wait_for_all") val waitForAll: Boolean = true,
    val locked: Boolean = false,
    @SerialName("host_member_id") val hostMemberId: String = "",
    @SerialName("max_participants") val maxParticipants: Int = 8,
    val members: List<TogetherMember> = emptyList(),
    /** People invited who haven't joined or declined yet. */
    val invited: List<TogetherRoomInvitee> = emptyList(),
    @SerialName("last_action") val lastAction: TogetherAction? = null,
    @SerialName("created_at") val createdAt: String? = null,
) {
    fun member(id: String): TogetherMember? = members.firstOrNull { it.id == id }

    /** Members holding the room up while it waits (can watch, not ready, not away). */
    val waitingOn: List<TogetherMember>
        get() = members.filter { it.canWatch && it.status != TogetherMemberStatus.READY && it.status != TogetherMemberStatus.AWAY }

    /** Lobby Start votes: how many eligible (can watch, not away) members have voted ready. */
    val lobbyVotes: Pair<Int, Int>
        get() {
            val eligible = members.filter { it.canWatch && it.status != TogetherMemberStatus.AWAY }
            return eligible.count { it.startReady } to eligible.size
        }
}

/** `POST /api/v1/together`, `/join` and `GET /api/v1/together/{id}` response. */
@Serializable
data class TogetherRoomResponse(
    val room: TogetherRoom,
    /** The caller's own membership in the room. */
    @SerialName("member_id") val memberId: String,
)

/** A joinable room hosted within the caller's household. */
@Serializable
data class TogetherRoomSummary(
    val id: String,
    val code: String = "",
    @SerialName("item_id") val itemId: String,
    val state: TogetherPlaybackState = TogetherPlaybackState.LOBBY,
    @SerialName("host_display_name") val hostDisplayName: String = "",
    @SerialName("member_count") val memberCount: Int = 1,
)

/** `GET /api/v1/together`: the room this session is in (if any), household rooms, and invites. */
@Serializable
data class TogetherOverview(
    val current: TogetherRoomResponse? = null,
    val joinable: List<TogetherRoomSummary> = emptyList(),
    val invites: List<TogetherInvite> = emptyList(),
)

/** Who may send Watch Together invites to this user. `nobody` blocks everyone, including household. */
@Serializable(with = TogetherInvitePolicySerializer::class)
enum class TogetherInvitePolicy(override val wireValue: String, val displayName: String) : WireEnum {
    EVERYONE("everyone", "Everyone"), FAVOURITES("favourites", "Favourites Only"), NOBODY("nobody", "Nobody"),
}

object TogetherInvitePolicySerializer : LenientEnumSerializer<TogetherInvitePolicy>(
    "TogetherInvitePolicy", TogetherInvitePolicy.entries.toTypedArray(), TogetherInvitePolicy.EVERYONE,
)

@Serializable
data class TogetherPerson(
    @SerialName("user_id") val userId: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("avatar_icon") val avatarIcon: String? = null,
    val favourite: Boolean = false,
    val household: Boolean = false,
    @SerialName("last_watched_at") val lastWatchedAt: String? = null,
)

@Serializable
data class TogetherGroup(
    val id: String,
    val name: String = "",
    val members: List<TogetherPerson> = emptyList(),
)

@Serializable
data class TogetherPeople(
    val people: List<TogetherPerson> = emptyList(),
    val groups: List<TogetherGroup> = emptyList(),
    @SerialName("invite_policy") val invitePolicy: TogetherInvitePolicy = TogetherInvitePolicy.EVERYONE,
)

@Serializable(with = TogetherInviteResultStatusSerializer::class)
enum class TogetherInviteResultStatus(override val wireValue: String) : WireEnum {
    INVITED("invited"), ALREADY_HERE("already_here"), CANT_WATCH("cant_watch"), UNAVAILABLE("unavailable"),
}

object TogetherInviteResultStatusSerializer : LenientEnumSerializer<TogetherInviteResultStatus>(
    "TogetherInviteResultStatus", TogetherInviteResultStatus.entries.toTypedArray(), TogetherInviteResultStatus.UNAVAILABLE,
)

@Serializable
data class TogetherInviteResult(
    val name: String = "",
    @SerialName("user_id") val userId: String? = null,
    val status: TogetherInviteResultStatus = TogetherInviteResultStatus.UNAVAILABLE,
)

@Serializable
data class TogetherInviteResponse(val results: List<TogetherInviteResult> = emptyList())

/** `POST /api/v1/together/{id}/heartbeat` response, for clock sync and spotting missed updates. */
@Serializable
data class TogetherHeartbeatAck(
    @SerialName("server_time_ms") val serverTimeMs: Long = 0,
    val seq: Long = 0,
    val epoch: Long = 0,
)

// ── Request bodies ───────────────────────────────────────────────────────────

@Serializable
data class CreateTogetherRoomRequest(
    @SerialName("item_id") val itemId: String,
    @SerialName("start_position_ms") val startPositionMs: Long,
    @SerialName("control_mode") val controlMode: TogetherControlMode? = null,
    @SerialName("wait_for_all") val waitForAll: Boolean? = null,
)

@Serializable
data class JoinTogetherRoomRequest(val code: String)

@Serializable
data class UpdateTogetherRoomRequest(
    @SerialName("control_mode") val controlMode: TogetherControlMode? = null,
    @SerialName("wait_for_all") val waitForAll: Boolean? = null,
    val locked: Boolean? = null,
)

@Serializable
data class TogetherControlRequest(
    val action: TogetherControlAction,
    @SerialName("position_ms") val positionMs: Long? = null,
    @SerialName("item_id") val itemId: String? = null,
    @SerialName("base_seq") val baseSeq: Long? = null,
)

@Serializable
data class TogetherHeartbeatRequest(
    val status: TogetherLocalStatus,
    @SerialName("position_ms") val positionMs: Long,
    val epoch: Long,
)

@Serializable
data class AddTogetherPersonRequest(val username: String)

@Serializable
data class SetTogetherFavouriteRequest(val favourite: Boolean)

@Serializable
data class SaveTogetherGroupRequest(
    val name: String,
    @SerialName("member_ids") val memberIds: List<String>,
)

@Serializable
data class UpdateTogetherGroupRequest(
    val name: String? = null,
    @SerialName("member_ids") val memberIds: List<String>? = null,
)

@Serializable
data class TogetherSettingsRequest(
    @SerialName("invite_policy") val invitePolicy: TogetherInvitePolicy,
)

@Serializable
data class TogetherInviteRequest(
    val usernames: List<String>? = null,
    @SerialName("user_ids") val userIds: List<String>? = null,
    @SerialName("group_ids") val groupIds: List<String>? = null,
)
