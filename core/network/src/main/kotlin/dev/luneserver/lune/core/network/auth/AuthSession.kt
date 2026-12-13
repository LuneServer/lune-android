package dev.luneserver.lune.core.network.auth

import android.os.Build
import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AuthState {
    data object Loading : AuthState
    data class NeedsServer(val lastServerUrl: String = "") : AuthState
    data class NeedsAuth(val serverUrl: String, val systemInfo: SystemInfo) : AuthState
    data class Authenticated(
        val serverUrl: String,
        val systemInfo: SystemInfo,
        val user: UserDTO,
        val session: SessionDTO? = null,
    ) : AuthState
}

class AuthSession(val client: LuneClient) {
    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    val currentUser: UserDTO?
        get() = (_state.value as? AuthState.Authenticated)?.user

    val currentSystemInfo: SystemInfo?
        get() = when (val s = _state.value) {
            is AuthState.Authenticated -> s.systemInfo
            is AuthState.NeedsAuth -> s.systemInfo
            else -> null
        }

    val canAccessRequests: Boolean
        get() {
            val info = currentSystemInfo ?: return false
            val user = currentUser ?: return false
            if (!info.requestsEnabled) return false
            if (user.isKids && !user.canRequest) return false
            return user.isAdmin || user.canRequest
        }

    val collectionsEnabled: Boolean get() = currentSystemInfo?.collectionsEnabled ?: false

    val watchTogetherEnabled: Boolean get() = currentSystemInfo?.watchTogetherEnabled ?: false

    /** In-app notifications enabled in the current user's preferences (default true). */
    val notificationsEnabled: Boolean get() = currentUser?.preferences?.isNotificationsEnabled ?: true

    val availableRatingSources: List<RatingSource>
        get() = currentSystemInfo?.availableRatingSources ?: RatingSource.DefaultAvailableSources

    /** Ordered rating sources both offered by the server and enabled by the user. */
    val activeRatingSources: List<RatingSource>
        get() = RatingSource.active(
            enabled = currentUser?.preferences?.effectiveRatingSources ?: RatingSource.DefaultSources,
            available = availableRatingSources,
        )

    /** The only source the server's min-rating filter and rating sort use. */
    val primaryRatingSource: RatingSource get() = activeRatingSources.firstOrNull() ?: RatingSource.TMDB

    /**
     * Runs before this session's server identity changes (sign-out, profile switch) so app-wide
     * state such as Watch Together membership can leave cleanly first.
     */
    @Volatile
    var willEndServerSession: (suspend () -> Unit)? = null

    val deviceClientName: String
        get() = "${Build.MANUFACTURER} ${Build.MODEL} (Android TV)".trim()

    init {
        client.onSessionInvalidated = {
            val info = currentSystemInfo
            val url = client.baseUrl
            _state.value = if (info != null) AuthState.NeedsAuth(url, info) else AuthState.NeedsServer(url)
        }
    }

    suspend fun bootstrap() {
        _state.value = AuthState.Loading
        val creds = client.loadStoredCredentials()
        val storedUrl = client.baseUrl
        if (creds == null) {
            _state.value = AuthState.NeedsServer(if (storedUrl.startsWith("http")) storedUrl else "")
            return
        }
        try {
            val info = client.systemInfo()
            val me = client.me()
            _state.value = AuthState.Authenticated(client.baseUrl, info, me.user, me.session)
        } catch (e: LuneApiError) {
            if (e.httpStatus == 401 || e is LuneApiError.Unauthenticated) {
                client.setCredentials(null)
                val info = runCatching { client.systemInfo() }.getOrNull()
                _state.value = if (info != null) {
                    AuthState.NeedsAuth(client.baseUrl, info)
                } else {
                    AuthState.NeedsServer(client.baseUrl)
                }
            } else {
                _state.value = AuthState.NeedsServer(client.baseUrl)
            }
        } catch (_: Throwable) {
            _state.value = AuthState.NeedsServer(client.baseUrl)
        }
    }

    suspend fun connectServer(rawUrl: String): SystemInfo {
        val parsed = LuneClient.parseServerUrl(rawUrl)
        client.setBaseUrl(parsed)
        val info = client.systemInfo()
        client.saveServerUrl(parsed)
        _state.value = AuthState.NeedsAuth(parsed, info)
        return info
    }

    suspend fun completeAuthentication(token: TokenResponse) {
        val info = currentSystemInfo ?: client.systemInfo()
        val me = runCatching { client.me() }.getOrNull()
        _state.value = AuthState.Authenticated(
            serverUrl = client.baseUrl,
            systemInfo = info,
            user = me?.user ?: token.user,
            session = me?.session,
        )
    }

    suspend fun loginWithPassword(username: String, password: String, totpCode: String? = null) {
        val token = client.login(username, password, totpCode, deviceClientName)
        completeAuthentication(token)
    }

    suspend fun refreshUser() {
        val current = _state.value as? AuthState.Authenticated ?: return
        runCatching {
            val me = client.me()
            _state.value = current.copy(user = me.user, session = me.session)
        }
    }

    suspend fun updatePreferences(transform: (UserPreferences) -> UserPreferences): UserDTO? {
        val current = _state.value as? AuthState.Authenticated ?: return null
        val updatedPrefs = transform(current.user.preferences)
        val profile = client.updateProfile(preferences = updatedPrefs)
        val updatedUser = profile.asUserDto()
        _state.value = current.copy(user = updatedUser)
        return updatedUser
    }

    suspend fun refreshSystemInfo() {
        val info = runCatching { client.systemInfo() }.getOrNull() ?: return
        val current = _state.value
        if (current is AuthState.Authenticated) _state.value = current.copy(systemInfo = info)
    }

    /**
     * Switches the active household profile and rotates the stored tokens. Throws
     * [LuneApiError.ProfileAuth] when a PIN or the owner's approval is needed.
     */
    suspend fun switchProfile(profileId: String, pin: String? = null, password: String? = null): UserDTO {
        val current = _state.value as? AuthState.Authenticated ?: throw LuneApiError.Unauthenticated()
        willEndServerSession?.invoke()
        val token = client.switchProfile(profileId, pin = pin, password = password, clientName = deviceClientName)
        val me = runCatching { client.me() }.getOrNull()
        val user = me?.user ?: token.user
        _state.value = current.copy(user = user, session = me?.session)
        return user
    }

    suspend fun updateAvatarIcon(icon: String): UserDTO? {
        val current = _state.value as? AuthState.Authenticated ?: return null
        val updated = client.updateMyAvatarIcon(icon).asUserDto()
        _state.value = current.copy(user = updated)
        return updated
    }

    suspend fun saveSubtitleStyle(style: SubtitleStyle) {
        updatePreferences { it.copy(subtitleStyle = style) }
    }

    suspend fun signOut() {
        runCatching { willEndServerSession?.invoke() }
        runCatching { client.logout() }
        client.setCredentials(null)
        val info = currentSystemInfo
        _state.value = if (info != null) {
            AuthState.NeedsAuth(client.baseUrl, info)
        } else {
            AuthState.NeedsServer(client.baseUrl)
        }
    }

    fun switchServer() {
        _state.value = AuthState.NeedsServer(client.baseUrl)
    }

    /** Signed in → server picker: leaves any room, revokes this session, then forgets the server. */
    suspend fun signOutAndSwitchServer() {
        signOut()
        switchServer()
    }
}
