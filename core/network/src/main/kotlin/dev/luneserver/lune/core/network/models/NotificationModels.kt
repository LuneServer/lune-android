package dev.luneserver.lune.core.network.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable(with = NotificationSeveritySerializer::class)
enum class NotificationSeverity(override val wireValue: String) : WireEnum {
    INFO("info"), SUCCESS("success"), WARNING("warning"), ERROR("error"),
}

object NotificationSeveritySerializer :
    LenientEnumSerializer<NotificationSeverity>("NotificationSeverity", NotificationSeverity.entries.toTypedArray(), NotificationSeverity.INFO)

/** A persistent per-user inbox notification (`GET /api/v1/notifications`). */
@Serializable
data class UserNotificationDTO(
    val id: String,
    val kind: String = "",
    val title: String,
    @SerialName("body") val rawBody: String? = null,
    val severity: NotificationSeverity = NotificationSeverity.INFO,
    @SerialName("action_path") val rawActionPath: String? = null,
    @SerialName("read") val rawRead: Boolean? = null,
    @SerialName("read_at") val readAt: String? = null,
    @SerialName("created_at") val createdAt: String = "",
) {
    val body: String? get() = rawBody?.takeIf { it.isNotEmpty() }
    val actionPath: String? get() = rawActionPath?.takeIf { it.isNotEmpty() }
    val read: Boolean get() = rawRead ?: (readAt != null)

    /** A copy marked read (optimistic UI). */
    fun markingRead(nowIso: String): UserNotificationDTO =
        if (read) this else copy(rawRead = true, readAt = readAt ?: nowIso)
}

@Serializable
data class UserNotificationsListResponse(
    val notifications: List<UserNotificationDTO> = emptyList(),
    @SerialName("unread_count") val unreadCount: Int = 0,
)

/** `POST /api/v1/notifications/{id}/read` and `/read-all`. */
@Serializable
data class NotificationUnreadCountResponse(
    @SerialName("unread_count") val unreadCount: Int = 0,
)
