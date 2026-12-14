package dev.luneserver.lune.core.network.auth

import android.os.Build
import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.airlock.AirlockCode
import dev.luneserver.lune.core.network.airlock.AirlockPollSchedule
import dev.luneserver.lune.core.network.models.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AuthState {
    data object Loading : AuthState
    data class NeedsServer(val lastServerUrl: String = "") : AuthState

    /**
     * The server answered with Airlock's stealth `404`: this device must be admitted with a pairing
     * code first. [deviceRemoved] means a token that used to work was revoked or expired.
     */
    data class NeedsAirlockPairing(val serverUrl: String, val deviceRemoved: Boolean = false) : AuthState

    /** Paired at the Airlock; the server admin still has to approve this device. */
    data class AwaitingAirlockApproval(val serverUrl: String, val deviceLabel: String) : AuthState

    /** [notice] explains why a one-code sign-in fell back to the normal sign-in screens. */
    data class NeedsAuth(val serverUrl: String, val systemInfo: SystemInfo, val notice: String? = null) : AuthState
    data class Authenticated(
        val serverUrl: String,
        val systemInfo: SystemInfo,
        val user: UserDTO,
        val session: SessionDTO? = null,
    ) : AuthState
}

private const val MAX_REDEEM_RATE_LIMIT_WAITS = 2
private val FORGET_RETRY_DELAYS_MS = longArrayOf(1_000L, 3_000L)

class AuthSession(
    val client: LuneClient,
    /** The name this device pairs under at the Airlock (e.g. the TV's own "Living Room TV" name). */
    private val airlockDeviceNameProvider: (() -> String)? = null,
    /** Waits out a redeem `Retry-After`; replaceable in tests. */
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
) {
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

    val airlockDeviceName: String
        get() = (airlockDeviceNameProvider?.invoke()?.trim()?.takeIf { it.isNotEmpty() } ?: deviceClientName).take(64)

    /** True while this device reaches its server through Airlock with a stored device token. */
    val isAirlockPaired: Boolean get() = client.airlockDevice != null

    init {
        client.onSessionInvalidated = {
            val info = currentSystemInfo
            val url = client.baseUrl
            _state.value = if (info != null) AuthState.NeedsAuth(url, info) else AuthState.NeedsServer(url)
        }
        client.onAirlockDeviceRemoved = { handleAirlockDeviceRemoved() }
        client.onAirlockPendingApproval = {
            val label = client.airlockDevice?.label.orEmpty()
            if (_state.value !is AuthState.AwaitingAirlockApproval) {
                if (_state.value is AuthState.Authenticated) runCatching { willEndServerSession?.invoke() }
                _state.value = AuthState.AwaitingAirlockApproval(client.baseUrl, label)
            }
        }
    }

    suspend fun bootstrap() {
        _state.value = AuthState.Loading
        val creds = client.loadStoredCredentials()
        val storedUrl = client.baseUrl
        if (creds == null) {
            if (client.airlockDevice != null) {
                // Paired at the Airlock but not signed in yet (e.g. restarted while awaiting approval).
                try {
                    resolveServerAccess(storedUrl)
                } catch (_: Throwable) {
                    _state.value = AuthState.NeedsServer(storedUrl)
                }
                return
            }
            _state.value = AuthState.NeedsServer(if (storedUrl.startsWith("http")) storedUrl else "")
            return
        }
        // Captured first: a background removal check may clear the token while this runs.
        val hadAirlockToken = client.airlockDevice != null
        try {
            val info = client.systemInfo()
            val me = client.me()
            _state.value = AuthState.Authenticated(client.baseUrl, info, me.user, me.session)
        } catch (_: LuneApiError.AirlockPendingApproval) {
            _state.value = AuthState.AwaitingAirlockApproval(client.baseUrl, client.airlockDevice?.label.orEmpty())
        } catch (_: LuneApiError.AirlockDeviceRevoked) {
            // The session may be fine; the device is not. Keep the session for after re-pairing.
            _state.value = airlockPairingState(client.baseUrl, hadToken = true)
        } catch (e: LuneApiError) {
            if (isAirlockStealth404(e)) {
                // Keep the session: once re-paired it may still be valid.
                _state.value = airlockPairingState(client.baseUrl, hadAirlockToken)
            } else if (e.httpStatus == 401 || e is LuneApiError.Unauthenticated) {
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

    /**
     * Connects to [rawUrl]. A plain `404` here means Airlock has not admitted this device (or has
     * removed it), so the next state is the pairing-code screen.
     */
    suspend fun connectServer(rawUrl: String): AuthState {
        val parsed = LuneClient.parseServerUrl(rawUrl)
        client.setBaseUrl(parsed)
        client.loadAirlockDevice()
        resolveServerAccess(parsed)
        return _state.value
    }

    private suspend fun resolveServerAccess(url: String) {
        val hadAirlockToken = client.airlockDevice != null
        try {
            val info = client.systemInfo()
            client.saveServerUrl(url)
            val device = client.airlockDevice
            if (device?.pendingSignInCode != null) {
                if (device.pending) client.updateAirlockDevice { it.copy(pending = false) }
                finishAirlockSignIn(info)
            } else {
                _state.value = AuthState.NeedsAuth(url, info)
            }
        } catch (_: LuneApiError.AirlockPendingApproval) {
            client.saveServerUrl(url)
            _state.value = AuthState.AwaitingAirlockApproval(url, client.airlockDevice?.label.orEmpty())
        } catch (_: LuneApiError.AirlockDeviceRevoked) {
            client.saveServerUrl(url)
            _state.value = airlockPairingState(url, hadToken = true)
        } catch (e: LuneApiError) {
            if (!isAirlockStealth404(e)) throw e
            client.saveServerUrl(url)
            _state.value = airlockPairingState(url, hadAirlockToken)
        }
    }

    /** A clean HTTP 404 from a core endpoint (never a network error): Airlock is in the way. */
    private fun isAirlockStealth404(e: LuneApiError): Boolean =
        e.httpStatus == 404 && e !is LuneApiError.NetworkError

    /** After a stealth 404: a stored token that stopped working means this device was removed. */
    private suspend fun airlockPairingState(url: String, hadToken: Boolean): AuthState.NeedsAirlockPairing {
        if (hadToken) client.forgetAirlockDevice()
        return AuthState.NeedsAirlockPairing(url, deviceRemoved = hadToken)
    }

    /**
     * Pairs this device at the Airlock with [rawCode], then signs in with the same code. Throws
     * [LuneApiError.AirlockCodeRejected], [LuneApiError.AirlockDeviceLimit], [LuneApiError.AirlockUnavailable]
     * or [LuneApiError.NetworkError] for the screen to show.
     */
    suspend fun pairWithCode(rawCode: String) {
        val code = AirlockCode.normalize(rawCode)
        if (code.length !in AirlockCode.MIN_LENGTH..AirlockCode.MAX_LENGTH) throw LuneApiError.AirlockCodeRejected()
        val url = client.baseUrl
        val existing = client.airlockDevice
        if (existing != null && existing.pendingSignInCode == code) {
            // Already admitted with this code (the sign-in step dropped): the code is spent at the
            // Airlock, so resume instead of pairing again.
            resolveServerAccess(url)
            return
        }
        val res = client.airlockPair(code, airlockDeviceName)
        if (res.pending) {
            _state.value = AuthState.AwaitingAirlockApproval(url, res.label)
        } else {
            finishAirlockSignIn(info = null)
        }
    }

    /**
     * Polls gently (5 → 10 s, backing off to 30 s while offline) until the admin approves this
     * device, then signs in with the stored pairing code. Run it only while the waiting screen is
     * visible; cancelling stops polling.
     */
    suspend fun awaitAirlockApproval(sleep: suspend (Long) -> Unit = { delay(it) }) {
        var pendingChecks = 0
        var failures = 0
        while (true) {
            sleep(AirlockPollSchedule.delayMs(pendingChecks, failures))
            if (client.airlockDevice == null) {
                _state.value = AuthState.NeedsAirlockPairing(client.baseUrl, deviceRemoved = false)
                return
            }
            val admission = try {
                client.airlockAdmission()
            } catch (_: LuneApiError.NetworkError) {
                null
            }
            when (admission) {
                AirlockAdmission.ADMITTED -> {
                    client.updateAirlockDevice { it.copy(pending = false) }
                    try {
                        finishAirlockSignIn(info = null)
                        return
                    } catch (_: LuneApiError.NetworkError) {
                        failures++ // approved, but the sign-in call dropped: try again
                    }
                }
                AirlockAdmission.PENDING -> {
                    pendingChecks++
                    failures = 0
                }
                AirlockAdmission.REVOKED, AirlockAdmission.REJECTED -> {
                    // Rejected by the admin (revoked) or unknown to the Airlock: pair again.
                    client.forgetAirlockDevice()
                    _state.value = AuthState.NeedsAirlockPairing(client.baseUrl, deviceRemoved = true)
                    return
                }
                AirlockAdmission.UNKNOWN, null -> failures++
            }
        }
    }

    /**
     * Completes the one-code sign-in after Airlock admission. When redeeming fails (expired ticket,
     * server restart, older server) the device token is kept and the user lands on the normal
     * sign-in screens, or straight back in if an earlier session is still valid.
     */
    private suspend fun finishAirlockSignIn(info: SystemInfo?) {
        val url = client.baseUrl
        val code = client.airlockDevice?.pendingSignInCode
        var notice: String? = null
        var rateLimitWaits = 0
        while (code != null) {
            try {
                val token = client.redeemPairCode(code, airlockDeviceName)
                client.updateAirlockDevice { it.copy(pendingSignInCode = null) }
                completeAuthentication(token)
                return
            } catch (e: LuneApiError.NetworkError) {
                throw e // keep the code for another try
            } catch (_: LuneApiError.AirlockDeviceRevoked) {
                // Removed between pairing and sign-in.
                _state.value = airlockPairingState(url, hadToken = true)
                return
            } catch (e: LuneApiError.RateLimited) {
                if (rateLimitWaits < MAX_REDEEM_RATE_LIMIT_WAITS) {
                    rateLimitWaits++
                    delayFn((e.retryAfterSeconds ?: 5L).coerceIn(1L, 60L) * 1_000L)
                    continue
                }
                throw e // keep the code: pressing Pair again resumes the sign-in
            } catch (e: LuneApiError) {
                // pair_ticket_invalid / wrong device / disabled account: keep the device token and
                // fall back to the normal sign-in screens.
                client.updateAirlockDevice { it.copy(pendingSignInCode = null) }
                notice = redeemFallbackNotice(e)
                break
            }
        }
        val resolvedInfo = info ?: client.systemInfo()
        if (client.currentCredentials() != null) {
            try {
                val me = client.me()
                _state.value = AuthState.Authenticated(url, resolvedInfo, me.user, me.session)
                return
            } catch (e: LuneApiError) {
                if (e is LuneApiError.NetworkError) throw e
                client.setCredentials(null)
            }
        }
        _state.value = AuthState.NeedsAuth(url, resolvedInfo, notice)
    }

    private fun redeemFallbackNotice(e: LuneApiError): String = when {
        e is LuneApiError.PairTicketWrongDevice ->
            "That code was already used by another device. This TV is connected, so finish signing in below."
        e is LuneApiError.AccountDisabled ->
            "That Lune account is disabled. Sign in with a different account below."
        else -> "This TV is connected. Finish signing in below."
    }

    /** Leaves the Airlock pairing / approval screens without forgetting anything. */
    fun cancelAirlockPairing() {
        _state.value = AuthState.NeedsServer(client.baseUrl)
    }

    /** Drops a pending admission (e.g. the wrong code was used) and returns to the code screen. */
    suspend fun restartAirlockPairing() {
        client.forgetAirlockDevice()
        _state.value = AuthState.NeedsAirlockPairing(client.baseUrl)
    }

    private suspend fun handleAirlockDeviceRemoved() {
        if (_state.value is AuthState.NeedsAirlockPairing) return
        if (_state.value is AuthState.Authenticated) runCatching { willEndServerSession?.invoke() }
        _state.value = AuthState.NeedsAirlockPairing(client.baseUrl, deviceRemoved = true)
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

    /**
     * Removes this server from the device: signs out first (while the device is still admitted),
     * then removes the device at the Airlock (`DELETE /_airlock/device`, freeing its slot) and deletes the
     * token and the saved address. Re-adding it needs a new pairing code.
     */
    suspend fun forgetServer() {
        if (client.currentCredentials() != null) {
            signOut()
        } else {
            runCatching { willEndServerSession?.invoke() }
        }
        // 503 means the Airlock could not save the change: retry a little, then forget locally anyway.
        var attempt = 0
        while (client.removeAirlockDevice() == AirlockRemoval.RETRY && attempt < FORGET_RETRY_DELAYS_MS.size) {
            delayFn(FORGET_RETRY_DELAYS_MS[attempt++])
        }
        client.forgetAirlockDevice()
        client.saveServerUrl("")
        _state.value = AuthState.NeedsServer("")
    }
}
