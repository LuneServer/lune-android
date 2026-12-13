package dev.luneserver.lune.tv.notifications

import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.UserNotificationDTO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant

/**
 * App-wide per-user in-app notifications inbox, kept live by `user.notifications` SSE events.
 * Port of lune-apple's `NotificationsStore`: optimistic mutations, a generation counter so a slow
 * list response never overwrites a newer local change, and `isSupported = false` on older servers.
 */
class NotificationsStore(private val client: LuneClient) {
    data class State(
        val items: List<UserNotificationDTO> = emptyList(),
        val unreadCount: Int = 0,
        val isLoading: Boolean = false,
        val isSupported: Boolean = true,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile
    private var mutationGeneration = 0

    /** Loads the newest notifications; clears local state when [enabled] is false. */
    suspend fun refresh(enabled: Boolean, limit: Int = 30) {
        if (!enabled) {
            mutationGeneration++
            _state.update { it.copy(items = emptyList(), unreadCount = 0, isLoading = false) }
            return
        }
        if (!_state.value.isSupported) return
        val started = mutationGeneration
        _state.update { it.copy(isLoading = true) }
        try {
            val response = client.listUserNotifications(limit)
            if (mutationGeneration == started) {
                _state.update { it.copy(items = response.notifications, unreadCount = response.unreadCount) }
            }
        } catch (e: LuneApiError) {
            if (e.httpStatus == 404 && mutationGeneration == started) {
                _state.update { it.copy(isSupported = false, items = emptyList(), unreadCount = 0) }
            }
        } catch (_: Exception) {
            // Keep existing items on transient failure.
        } finally {
            if (mutationGeneration == started) _state.update { it.copy(isLoading = false) }
        }
    }

    suspend fun markRead(id: String) {
        val now = Instant.now().toString()
        _state.update { s ->
            val target = s.items.firstOrNull { it.id == id }
            val decrement = target != null && !target.read
            s.copy(
                items = s.items.map { if (it.id == id) it.markingRead(now) else it },
                unreadCount = if (decrement) maxOf(0, s.unreadCount - 1) else s.unreadCount,
            )
        }
        mutationGeneration++
        runCatching { client.markUserNotificationRead(id) }.onSuccess { count -> _state.update { it.copy(unreadCount = count) } }
    }

    suspend fun markAllRead() {
        val now = Instant.now().toString()
        _state.update { s -> s.copy(items = s.items.map { it.markingRead(now) }, unreadCount = 0) }
        mutationGeneration++
        runCatching { client.markAllUserNotificationsRead() }.onSuccess { count -> _state.update { it.copy(unreadCount = count) } }
    }

    suspend fun dismiss(id: String) {
        _state.update { s ->
            val target = s.items.firstOrNull { it.id == id }
            s.copy(
                items = s.items.filterNot { it.id == id },
                unreadCount = if (target != null && !target.read) maxOf(0, s.unreadCount - 1) else s.unreadCount,
            )
        }
        mutationGeneration++
        runCatching { client.deleteUserNotification(id) }
    }

    suspend fun clearAll() {
        _state.update { it.copy(items = emptyList(), unreadCount = 0) }
        mutationGeneration++
        runCatching { client.clearUserNotifications(all = true) }
    }

    /** Resets per-account state on sign-out, server switch or profile switch. */
    fun resetForAccountChange() {
        mutationGeneration++
        _state.value = State()
    }
}
