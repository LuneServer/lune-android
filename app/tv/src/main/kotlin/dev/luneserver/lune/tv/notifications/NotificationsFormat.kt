package dev.luneserver.lune.tv.notifications

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import dev.luneserver.lune.core.network.models.NotificationSeverity
import dev.luneserver.lune.core.network.models.UserNotificationDTO
import dev.luneserver.lune.core.ui.tokens.LuneColors
import java.net.URLDecoder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** An in-app destination resolved from a notification's `action_path`. */
sealed interface NotificationRoute {
    data object Requests : NotificationRoute
    data object MyList : NotificationRoute
    data object Collections : NotificationRoute
    data class Library(val id: String) : NotificationRoute
    data class Item(val id: String) : NotificationRoute
    data class Series(val libraryId: String, val title: String) : NotificationRoute
    data class Collection(val id: String) : NotificationRoute

    companion object {
        /**
         * Maps a same-origin lune-web SPA route to a native destination when one exists. Admin-only
         * console routes without a native screen return null (selecting them just marks them read).
         */
        fun resolve(
            actionPath: String?,
            canAccessRequests: Boolean,
            collectionsEnabled: Boolean,
            libraryIds: Set<String>,
        ): NotificationRoute? {
            val raw = actionPath?.trim() ?: return null
            if (!raw.startsWith("/") || raw.startsWith("//")) return null
            val pathOnly = raw.substringBefore('?').substringBefore('#')
            // Split before decoding so an escaped `/` (`%2F`) inside a title stays in its segment.
            val segments = pathOnly.split('/').filter { it.isNotEmpty() }
                .map { runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrDefault(it) }
            val first = segments.firstOrNull()?.lowercase() ?: return null
            return when (first) {
                "requests" -> if (canAccessRequests) Requests else null
                "console" -> if (segments.getOrNull(1)?.lowercase() == "requests" && canAccessRequests) Requests else null
                "watchlist", "my-list", "mylist" -> MyList
                "collections" -> when {
                    !collectionsEnabled -> null
                    !segments.getOrNull(1).isNullOrEmpty() -> Collection(segments[1])
                    else -> Collections
                }
                "library", "libraries" -> segments.getOrNull(1)?.takeIf { it in libraryIds }?.let { Library(it) }
                "series" -> {
                    if (segments.size < 3 || segments[1] !in libraryIds) return null
                    val title = segments.drop(2).joinToString("/")
                    if (title.isEmpty()) null else Series(segments[1], title)
                }
                "item", "items" -> segments.getOrNull(1)?.takeIf { it.isNotEmpty() }?.let { Item(it) }
                else -> null
            }
        }
    }
}

/** Shared visual & copy formatting for notifications (matching lune-web's `NotificationsMenu`). */
object NotificationsFormat {
    fun icon(item: UserNotificationDTO): ImageVector {
        if (item.kind == "security.ip_banned") return Icons.Filled.GppMaybe
        if (item.kind.startsWith("request.")) {
            return when (item.severity) {
                NotificationSeverity.SUCCESS -> Icons.Filled.CheckCircle
                NotificationSeverity.WARNING, NotificationSeverity.ERROR -> Icons.Filled.Warning
                NotificationSeverity.INFO -> Icons.Filled.AddToQueue
            }
        }
        return when (item.severity) {
            NotificationSeverity.ERROR, NotificationSeverity.WARNING -> Icons.Filled.Warning
            NotificationSeverity.SUCCESS -> Icons.Filled.CheckCircle
            NotificationSeverity.INFO -> Icons.Filled.Notifications
        }
    }

    fun iconColor(item: UserNotificationDTO, colors: LuneColors): Color {
        if (item.kind == "security.ip_banned") return colors.warning
        return when (item.severity) {
            NotificationSeverity.SUCCESS -> colors.healthy
            NotificationSeverity.WARNING -> colors.warning
            NotificationSeverity.ERROR -> colors.danger
            NotificationSeverity.INFO -> colors.telemetry
        }
    }

    /** `Just now`, `5m ago`, `2h ago`, `3d ago`, or a short date. */
    fun relativeTime(iso: String, nowMs: Long = System.currentTimeMillis()): String {
        val thenMs = runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull() ?: return ""
        val diff = maxOf(0L, (nowMs - thenMs) / 1000)
        return when {
            diff < 60 -> "Just now"
            diff < 3600 -> "${diff / 60}m ago"
            diff < 86400 -> "${diff / 3600}h ago"
            diff < 604800 -> "${diff / 86400}d ago"
            else -> DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
                .format(Instant.ofEpochMilli(thenMs).atZone(ZoneId.systemDefault()))
        }
    }

    fun badgeLabel(count: Int): String = if (count > 99) "99+" else "$count"
}
