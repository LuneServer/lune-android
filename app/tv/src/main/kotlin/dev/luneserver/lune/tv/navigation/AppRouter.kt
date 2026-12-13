package dev.luneserver.lune.tv.navigation

import dev.luneserver.lune.core.network.client.LuneClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AppDestination {
    data class ItemDetail(val itemId: String) : AppDestination
    data class SeriesDetail(val libraryId: String?, val title: String) : AppDestination
    data class RecentLibrary(val libraryId: String, val libraryName: String, val libraryKind: String? = null) : AppDestination
    data class Discover(
        val kind: LuneClient.LocalDiscoverKind,
        val value: String,
    ) : AppDestination
    data class CollectionDetail(val collectionId: String) : AppDestination
}

data class PlaybackLaunchRequest(
    val itemId: String,
    val startPositionMs: Long? = null,
    val audioStreamIndex: Int? = null,
    val subtitleId: String? = null,
) {
    companion object {
        const val SUBTITLES_OFF_ID = "off"
    }
}

sealed interface NavTab {
    data object Home : NavTab
    data class Library(val libraryId: String, val name: String, val kind: String) : NavTab
    data object MyList : NavTab
    data object Search : NavTab
    data object Collections : NavTab
    data object Requests : NavTab
    data object Notifications : NavTab
    data object Settings : NavTab
    data object Profiles : NavTab
}

class AppRouter {
    private val _selectedTab = MutableStateFlow<NavTab>(NavTab.Home)
    val selectedTab: StateFlow<NavTab> = _selectedTab.asStateFlow()

    private val _backStack = MutableStateFlow<List<AppDestination>>(emptyList())
    val backStack: StateFlow<List<AppDestination>> = _backStack.asStateFlow()

    private val _activePlayback = MutableStateFlow<PlaybackLaunchRequest?>(null)
    val activePlayback: StateFlow<PlaybackLaunchRequest?> = _activePlayback.asStateFlow()

    private val _libraryRefreshEpoch = MutableStateFlow(0L)
    val libraryRefreshEpoch: StateFlow<Long> = _libraryRefreshEpoch.asStateFlow()

    private var lastRefreshTimeMs: Long = System.currentTimeMillis()

    fun selectTab(tab: NavTab) {
        val isSameTab = _selectedTab.value == tab
        _selectedTab.value = tab
        _backStack.value = emptyList()
        if (isSameTab || tab == NavTab.Home) {
            refreshIfStale(30_000L)
        }
    }

    /**
     * Navigation goes back, not deeper (matching `lune-apple`'s `luneNavigate`):
     * if [destination] is already in the stack, pop back to it instead of pushing a duplicate.
     */
    fun navigate(destination: AppDestination) {
        val current = _backStack.value
        val existingIdx = current.indexOf(destination)
        _backStack.value = if (existingIdx >= 0) {
            current.subList(0, existingIdx + 1)
        } else {
            current + destination
        }
    }

    /** Shows [destination] on top of Home (notification routes, deep links). */
    fun openFromHome(destination: AppDestination) {
        _selectedTab.value = NavTab.Home
        _backStack.value = listOf(destination)
    }

    /** Back to a fresh Home (after a profile switch or accepting an invite). */
    fun resetToHome() {
        _selectedTab.value = NavTab.Home
        _backStack.value = emptyList()
    }

    fun popBack(): Boolean {
        val current = _backStack.value
        if (current.isEmpty()) return false
        _backStack.value = current.dropLast(1)
        return true
    }

    fun startPlayback(request: PlaybackLaunchRequest) {
        _activePlayback.value = request
    }

    fun dismissPlayback() {
        _activePlayback.value = null
        notifyLibraryMutation()
    }

    fun notifyLibraryMutation() {
        lastRefreshTimeMs = System.currentTimeMillis()
        _libraryRefreshEpoch.value = _libraryRefreshEpoch.value + 1
    }

    fun refreshIfStale(minimumIntervalMs: Long = 5_000L) {
        if (_activePlayback.value != null) return
        val now = System.currentTimeMillis()
        if (now - lastRefreshTimeMs >= minimumIntervalMs) {
            lastRefreshTimeMs = now
            _libraryRefreshEpoch.value = _libraryRefreshEpoch.value + 1
        }
    }
}
