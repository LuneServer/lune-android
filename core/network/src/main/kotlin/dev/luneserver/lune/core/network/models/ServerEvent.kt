package dev.luneserver.lune.core.network.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A lightweight notification pushed by the server over `GET /api/v1/events` (SSE). */
@Serializable
data class ServerEvent(
    val type: String,
    @SerialName("library_id") val libraryId: String? = null,
    val added: Int? = null,
    val updated: Int? = null,
    val removed: Int? = null,
    val reason: String? = null,
) {
    companion object {
        const val LIBRARY_UPDATED = "library.updated"
        const val LIBRARY_CREATED = "library.created"
        const val LIBRARY_DELETED = "library.deleted"
        const val USER_STATE_CHANGED = "user.state_changed"
        const val TOGETHER_INVITES = "together.invites"
        const val USER_NOTIFICATIONS = "user.notifications"

        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Parses one SSE line: a decoded event for `data:` lines, null for comments, blank lines,
         * `event:` headers or unparseable payloads.
         */
        fun parseSseLine(line: String): ServerEvent? {
            if (!line.startsWith("data:")) return null
            val payload = line.substring(5).trim()
            if (payload.isEmpty()) return null
            return runCatching { json.decodeFromString(serializer(), payload) }.getOrNull()
        }
    }
}
