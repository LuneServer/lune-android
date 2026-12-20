package dev.luneserver.lune.core.network.client

import dev.luneserver.lune.core.network.airlock.Airlock
import dev.luneserver.lune.core.network.airlock.AirlockInterceptor
import dev.luneserver.lune.core.network.airlock.AirlockSignal
import dev.luneserver.lune.core.network.artwork.ArtworkSizing
import dev.luneserver.lune.core.network.auth.TokenStore
import dev.luneserver.lune.core.network.models.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import dev.luneserver.lune.core.network.playback.AutoQuality
import dev.luneserver.lune.core.network.playback.NetworkProbe
import dev.luneserver.lune.core.network.playback.NetworkProbeCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class LuneClient(
    initialBaseUrl: String,
    private val tokenStore: TokenStore,
    baseHttpClient: OkHttpClient? = null,
    /** Runs Airlock removal checks raised by background traffic (images, SSE). */
    private val backgroundScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    @Volatile
    var baseUrl: String = normalizeBaseUrl(initialBaseUrl)
        private set

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    /**
     * This device's Airlock admission for [baseUrl]'s origin, or null (LAN, Tailscale, or a server
     * without Airlock). [AirlockInterceptor] only ever sends it to that exact origin.
     */
    @Volatile
    var airlockDevice: AirlockDeviceCredential? = null
        private set

    /** The Airlock removed this device (`410 device_revoked`, or a confirmed stealth 404). Token already cleared. */
    @Volatile
    var onAirlockDeviceRemoved: (suspend () -> Unit)? = null

    /** Confirmed: this device is waiting for admin approval. */
    @Volatile
    var onAirlockPendingApproval: (suspend () -> Unit)? = null

    private val airlockLock = Any()
    private val airlockProbeRunning = AtomicBoolean(false)
    @Volatile
    private var lastAirlockProbeAtMs = Long.MIN_VALUE / 2

    /**
     * OkHttp client configured with origin-scoped redirect handling so `Authorization`
     * headers are never leaked across host/port redirects. Every consumer (API, SSE, Coil,
     * Watch Next artwork, Media3) derives from it, so the Airlock interceptor covers them all.
     */
    val httpClient: OkHttpClient = (baseHttpClient ?: OkHttpClient.Builder().build())
        .newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor { chain ->
            val request = chain.request()
            var response = chain.proceed(request)
            var redirects = 0
            while (response.isRedirect && redirects < 5) {
                val location = response.header("Location") ?: break
                val targetUrl = request.url.resolve(location) ?: break
                val sameOrigin = request.url.scheme.equals(targetUrl.scheme, ignoreCase = true) &&
                    request.url.host.equals(targetUrl.host, ignoreCase = true) &&
                    request.url.port == targetUrl.port
                response.close()
                val nextReq = request.newBuilder()
                    .url(targetUrl)
                    .apply { if (!sameOrigin) removeHeader("Authorization") }
                    .build()
                response = chain.proceed(nextReq)
                redirects++
            }
            response
        }
        // Inside the redirect loop, so each hop is checked against the paired origin.
        .addInterceptor(AirlockInterceptor(device = { airlockDevice }, onSignal = ::onAirlockSignal))
        .build()

    private val authMutex = Mutex()
    @Volatile
    private var credentials: StoredCredentials? = null
    private var inFlightRefresh: Deferred<TokenResponse>? = null

    @Volatile
    var onSessionInvalidated: (() -> Unit)? = null

    fun setBaseUrl(url: String) {
        baseUrl = normalizeBaseUrl(url)
    }

    suspend fun loadStoredCredentials(): StoredCredentials? {
        val stored = tokenStore.load()
        if (stored != null) {
            credentials = stored
            baseUrl = normalizeBaseUrl(stored.serverUrl)
            loadAirlockDevice()
            return stored
        }
        tokenStore.loadServerUrl()?.let { baseUrl = normalizeBaseUrl(it) }
        loadAirlockDevice()
        return null
    }

    // ── 0. Lune Airlock (lune-airlock) ───────────────────────────────────────

    /** Loads the stored Airlock device for the current [baseUrl] origin (null when none). */
    suspend fun loadAirlockDevice(): AirlockDeviceCredential? {
        val origin = Airlock.originOf(baseUrl)
        airlockDevice = origin?.let { tokenStore.loadAirlockDevice(it) }
        return airlockDevice
    }

    /**
     * Forget Server, step 2 (after signing out while still admitted): `DELETE /_airlock/device` frees
     * the slot in the user's device limit. Does not delete the local token; the caller does that
     * once it stops retrying. Null when there is no token.
     */
    suspend fun removeAirlockDevice(): AirlockRemoval? {
        if (airlockDevice == null) return null
        val raw = try {
            executeRaw("DELETE", Airlock.DEVICE_PATH, emptyList(), null, null, quietAirlock = true)
        } catch (_: LuneApiError.NetworkError) {
            return AirlockRemoval.UNREACHABLE
        }
        return when {
            raw.status in 200..299 -> AirlockRemoval.REMOVED
            raw.status == 404 -> AirlockRemoval.ALREADY_GONE
            // Revoked meanwhile: just as gone (the interceptor has already cleared the token).
            Airlock.isDeviceRevoked(raw.status, raw.airlockError, raw.body) -> AirlockRemoval.ALREADY_GONE
            else -> AirlockRemoval.RETRY
        }
    }

    /** Removes this device's Airlock token for the current server (Forget Server, or confirmed removal). */
    suspend fun forgetAirlockDevice() {
        val origin = airlockDevice?.origin ?: Airlock.originOf(baseUrl)
        airlockDevice = null
        origin?.let { tokenStore.clearAirlockDevice(it) }
    }

    suspend fun updateAirlockDevice(transform: (AirlockDeviceCredential) -> AirlockDeviceCredential) {
        val current = airlockDevice ?: return
        val next = transform(current)
        airlockDevice = next
        tokenStore.saveAirlockDevice(next)
    }

    /**
     * Admits this device at the Airlock with a pairing code (`POST {base}/_airlock/pair`). The token is
     * stored, together with [code] for the one-code sign-in that follows.
     */
    suspend fun airlockPair(code: String, deviceName: String): AirlockPairResponse {
        val origin = Airlock.originOf(baseUrl) ?: throw LuneApiError.InvalidServerUrl(baseUrl)
        val bodyStr = json.encodeToString(AirlockPairRequest(code = code, deviceName = deviceName.take(64)))
        val raw = executeRaw("POST", Airlock.PAIR_PATH, emptyList(), bodyStr, null)
        when {
            raw.status == 404 -> throw LuneApiError.AirlockCodeRejected()
            raw.status == 403 -> throw LuneApiError.AirlockDeviceLimit()
            raw.status == 503 -> throw LuneApiError.AirlockUnavailable()
            raw.status !in 200..299 -> throw LuneApiError.fromHttp(raw.status, raw.body)
        }
        val res = runCatching { json.decodeFromString<AirlockPairResponse>(raw.body) }
            .getOrElse { throw LuneApiError.DecodingError(it.message ?: "unknown") }
        if (res.deviceToken.isBlank()) throw LuneApiError.DecodingError("missing device_token")
        val device = AirlockDeviceCredential(
            origin = origin,
            deviceId = res.deviceId,
            deviceToken = res.deviceToken,
            label = res.label,
            pending = res.pending,
            pendingSignInCode = code,
            pairedAtEpochMs = nowMs(),
        )
        tokenStore.saveAirlockDevice(device)
        airlockDevice = device
        return res
    }

    /**
     * Checks this device's admission with `GET /api/v1/system/info`. Throws
     * [LuneApiError.NetworkError] when the server cannot be reached, so a dropped connection is never
     * mistaken for a removed device.
     */
    suspend fun airlockAdmission(): AirlockAdmission {
        val raw = executeRaw("GET", "/api/v1/system/info", emptyList(), null, null, quietAirlock = true)
        return when {
            raw.status in 200..299 -> AirlockAdmission.ADMITTED
            Airlock.isDeviceRevoked(raw.status, raw.airlockError, raw.body) -> AirlockAdmission.REVOKED
            raw.status == 404 -> AirlockAdmission.REJECTED
            Airlock.isPendingApproval(raw.status, raw.airlockError, raw.body) -> AirlockAdmission.PENDING
            else -> AirlockAdmission.UNKNOWN
        }
    }

    /**
     * One-code sign-in: exchanges the pairing code this device paired with for a Lune session.
     * Fails with [LuneApiError.PairTicketInvalid], [LuneApiError.PairTicketWrongDevice],
     * [LuneApiError.AccountDisabled] (from `X-Lune-Pair-Error`) or [LuneApiError.RateLimited].
     */
    suspend fun redeemPairCode(code: String, clientName: String?): TokenResponse {
        val token: TokenResponse = send(
            method = "POST",
            path = "/api/v1/auth/pair/redeem",
            body = PairRedeemRequest(code = code, clientKind = "app", clientName = clientName?.take(64)),
            authenticated = false,
        )
        applyTokenResponse(token)
        return token
    }

    private fun onAirlockSignal(signal: AirlockSignal, device: AirlockDeviceCredential) {
        when (signal) {
            AirlockSignal.DEVICE_REVOKED -> onAirlockDeviceRevoked(device)
            // Confirmed against a core endpoint first: a stray plain-text 404 from an image or an
            // expired stream pass must never unpair the TV.
            AirlockSignal.SUSPECT_REMOVED, AirlockSignal.PENDING_APPROVAL -> scheduleAirlockProbe()
        }
    }

    /**
     * Definitive removal. The token is dropped from memory at once (so no further request carries
     * it) and only if it is still the current one, so a freshly re-paired token is never touched.
     */
    private fun onAirlockDeviceRevoked(device: AirlockDeviceCredential) {
        val cleared = synchronized(airlockLock) {
            if (airlockDevice?.deviceToken == device.deviceToken) {
                airlockDevice = null
                true
            } else {
                false
            }
        }
        if (!cleared) return
        backgroundScope.launch {
            if (airlockDevice == null) tokenStore.clearAirlockDevice(device.origin)
            onAirlockDeviceRemoved?.invoke()
        }
    }

    private fun scheduleAirlockProbe() {
        val device = airlockDevice ?: return
        val now = nowMs()
        if (now - lastAirlockProbeAtMs < AIRLOCK_PROBE_MIN_INTERVAL_MS) return
        if (!airlockProbeRunning.compareAndSet(false, true)) return
        lastAirlockProbeAtMs = now
        backgroundScope.launch {
            try {
                val admission = try {
                    airlockAdmission()
                } catch (_: LuneApiError.NetworkError) {
                    return@launch
                }
                // Re-paired or forgotten meanwhile: this answer is about a token we no longer use.
                if (airlockDevice?.deviceToken != device.deviceToken) return@launch
                when (admission) {
                    // REVOKED was already handled by the interceptor (it acts even on quiet checks).
                    AirlockAdmission.REVOKED -> Unit
                    AirlockAdmission.REJECTED -> {
                        forgetAirlockDevice()
                        onAirlockDeviceRemoved?.invoke()
                    }
                    AirlockAdmission.PENDING -> onAirlockPendingApproval?.invoke()
                    AirlockAdmission.ADMITTED, AirlockAdmission.UNKNOWN -> Unit
                }
            } finally {
                airlockProbeRunning.set(false)
            }
        }
    }

    suspend fun saveServerUrl(url: String) {
        val normalized = normalizeBaseUrl(url)
        baseUrl = normalized
        tokenStore.saveServerUrl(normalized)
    }

    fun currentCredentials(): StoredCredentials? = credentials

    suspend fun setCredentials(creds: StoredCredentials?) {
        credentials = creds
        if (creds != null) {
            baseUrl = normalizeBaseUrl(creds.serverUrl)
            tokenStore.save(creds)
        } else {
            tokenStore.clear()
        }
    }

    fun resolveUrl(pathOrUrl: String?): String? {
        val trimmed = pathOrUrl?.trim() ?: return null
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        val normalizedPath = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return baseUrl + normalizedPath
    }

    /**
     * Resolves [pathOrUrl] against [baseUrl] and appends `?w=<bucket>` when the resolved URL is
     * on this server's origin and targets a resizable Lune artwork endpoint.
     */
    fun resolveArtworkUrl(pathOrUrl: String?, widthBucket: Int): String? {
        val resolved = resolveUrl(pathOrUrl) ?: return null
        if (!isSameOrigin(resolved)) return resolved
        return ArtworkSizing.withWidth(resolved, widthBucket)
    }

    /** Plain `http` to a public (non-private, non-loopback) host: warn before sending a password. */
    fun isCleartextToPublicHost(url: String = baseUrl): Boolean = Companion.isCleartextToPublicHost(url)

    fun isSameOrigin(url: String): Boolean {
        val target = url.toHttpUrlOrNull() ?: return false
        val base = baseUrl.toHttpUrlOrNull() ?: return false
        return target.scheme.equals(base.scheme, ignoreCase = true) &&
            target.host.equals(base.host, ignoreCase = true) &&
            target.port == base.port
    }

    suspend fun validAccessToken(forceRefresh: Boolean = false): String {
        val creds = credentials ?: throw LuneApiError.Unauthenticated()
        val nowMs = System.currentTimeMillis()
        if (forceRefresh || creds.expiresAtEpochMs - nowMs < 120_000L) {
            val refreshed = performCoalescedRefresh(creds.refreshToken)
            return refreshed.accessToken
        }
        return creds.accessToken
    }

    // ── 1. System & Health ───────────────────────────────────────────────────

    suspend fun health(): HealthStatus =
        send("GET", "/healthz", authenticated = false)

    suspend fun systemInfo(): SystemInfo {
        val info: SystemInfo = send("GET", "/api/v1/system/info", authenticated = false)
        if (info.brand != "Lune") throw LuneApiError.NotLuneServer(info.brand)
        return info
    }

    // ── 2. Authentication & Sessions ─────────────────────────────────────────

    suspend fun startDevicePairing(clientName: String? = null): DeviceStartResponse =
        send("POST", "/api/v1/auth/device", body = DeviceStartRequest(clientName), authenticated = false)

    suspend fun pollDeviceToken(deviceCode: String): TokenResponse {
        val token: TokenResponse = send(
            method = "POST",
            path = "/api/v1/auth/device/token",
            body = DeviceTokenRequest(deviceCode),
            authenticated = false,
            isDeviceTokenPoll = true,
        )
        applyTokenResponse(token)
        return token
    }

    suspend fun login(
        username: String,
        password: String,
        totpCode: String? = null,
        clientName: String? = null,
    ): TokenResponse {
        val token: TokenResponse = send(
            method = "POST",
            path = "/api/v1/auth/login",
            body = LoginRequest(
                username = username,
                password = password,
                totpCode = totpCode,
                clientKind = "app",
                clientName = clientName,
            ),
            authenticated = false,
        )
        applyTokenResponse(token)
        return token
    }

    suspend fun logout(): LogoutResponse {
        val res: LogoutResponse = send("POST", "/api/v1/auth/logout", authenticated = true)
        setCredentials(null)
        return res
    }

    suspend fun me(): MeResponse = send("GET", "/api/v1/auth/me", authenticated = true)

    suspend fun sessions(): List<SessionDTO> =
        send<SessionsResponse>("GET", "/api/v1/auth/sessions", authenticated = true).sessions

    suspend fun revokeSession(id: String) {
        sendNoContent("DELETE", "/api/v1/auth/sessions/${encodeSegment(id)}", authenticated = true)
    }

    suspend fun revokeOtherSessions(): Long =
        send<RevokeSessionsResponse>("POST", "/api/v1/auth/sessions/revoke-others", authenticated = true).revokedCount

    // ── 3. Libraries & Items ─────────────────────────────────────────────────

    suspend fun libraries(): List<LibraryDTO> =
        send<LibrariesListResponse>("GET", "/api/v1/libraries", authenticated = true).libraries

    suspend fun libraryFacets(libraryId: String): LibraryFacets =
        send("GET", "/api/v1/libraries/${encodeSegment(libraryId)}/facets", authenticated = true)

    suspend fun items(query: MediaListQuery = MediaListQuery()): ListItemsResponse =
        send("GET", "/api/v1/items", queryParams = query.toQueryParams(), authenticated = true)

    suspend fun itemDetail(id: String): MediaItemDetailDTO =
        send("GET", "/api/v1/items/${encodeSegment(id)}", authenticated = true)

    suspend fun similarItems(id: String, limit: Int = 12): SimilarItemsResponse =
        send(
            "GET",
            "/api/v1/items/${encodeSegment(id)}/similar",
            queryParams = listOf("limit" to limit.coerceIn(1, 24).toString()),
            authenticated = true,
        )

    /**
     * A library's Recently Added cards (`GET /api/v1/libraries/{id}/recent`), newest first: a lone new
     * episode as that episode, two or more episodes of a series added within 24 h as the series.
     */
    suspend fun recentlyAdded(libraryId: String, limit: Int = 20): List<RecentlyAddedEntryDTO> =
        send<RecentlyAddedResponse>(
            "GET",
            "/api/v1/libraries/${encodeSegment(libraryId)}/recent",
            queryParams = listOf("limit" to limit.coerceIn(1, 50).toString()),
            authenticated = true,
        ).items

    // ── 4. Series ────────────────────────────────────────────────────────────

    suspend fun series(query: SeriesListQuery = SeriesListQuery()): List<SeriesSummaryDTO> =
        send<ListSeriesResponse>("GET", "/api/v1/series", queryParams = query.toQueryParams(), authenticated = true).series

    suspend fun seriesDetail(libraryId: String? = null, title: String): SeriesDetailDTO {
        val params = buildList {
            add("title" to title)
            if (!libraryId.isNullOrEmpty()) add("library_id" to libraryId)
        }
        return send("GET", "/api/v1/series/detail", queryParams = params, authenticated = true)
    }

    suspend fun markSeriesWatched(
        libraryId: String,
        title: String,
        seasonNumber: Int? = null,
        completed: Boolean,
    ): SeriesBulkResponse = send(
        "POST",
        "/api/v1/series/watched",
        body = SeriesWatchedRequest(libraryId, title, seasonNumber, completed),
        authenticated = true,
    )

    // ── 5. Continue Watching, Next Up, Watchlist & Favorites ─────────────────

    suspend fun continueWatching(limit: Int = 20): List<ContinueWatchingItemDTO> =
        send<ContinueWatchingResponse>(
            "GET",
            "/api/v1/playback/continue",
            queryParams = listOf("limit" to limit.coerceIn(1, 50).toString()),
            authenticated = true,
        ).items

    suspend fun nextUp(limit: Int = 20): List<NextUpItemDTO> =
        send<NextUpResponse>(
            "GET",
            "/api/v1/playback/next-up",
            queryParams = listOf("limit" to limit.coerceIn(1, 50).toString()),
            authenticated = true,
        ).items

    suspend fun watchlist(limit: Int = 50, offset: Int = 0): ListItemsResponse =
        send(
            "GET",
            "/api/v1/users/me/watchlist",
            queryParams = listOf("limit" to limit.coerceIn(1, 200).toString(), "offset" to maxOf(0, offset).toString()),
            authenticated = true,
        )

    suspend fun addToWatchlist(itemId: String): UserMarkResponse =
        send("PUT", "/api/v1/users/me/watchlist/${encodeSegment(itemId)}", authenticated = true)

    suspend fun removeFromWatchlist(itemId: String) {
        sendNoContent("DELETE", "/api/v1/users/me/watchlist/${encodeSegment(itemId)}", authenticated = true)
    }

    suspend fun favorites(limit: Int = 50, offset: Int = 0): ListItemsResponse =
        send(
            "GET",
            "/api/v1/users/me/favorites",
            queryParams = listOf("limit" to limit.coerceIn(1, 200).toString(), "offset" to maxOf(0, offset).toString()),
            authenticated = true,
        )

    suspend fun addToFavorites(itemId: String): UserMarkResponse =
        send("PUT", "/api/v1/users/me/favorites/${encodeSegment(itemId)}", authenticated = true)

    suspend fun removeFromFavorites(itemId: String) {
        sendNoContent("DELETE", "/api/v1/users/me/favorites/${encodeSegment(itemId)}", authenticated = true)
    }

    // ── 6. Search & Local Discover ───────────────────────────────────────────

    enum class LocalDiscoverKind { GENRE, PERSON, STUDIO }

    suspend fun search(
        query: String,
        libraryId: String? = null,
        limit: Int = 50,
    ): Pair<List<SeriesSummaryDTO>, List<MediaItemSummaryDTO>> = coroutineScope {
        val seriesDeferred = async { series(SeriesListQuery(libraryId = libraryId, query = query)) }
        val itemsDeferred = async { items(MediaListQuery(libraryId = libraryId, query = query, limit = limit)) }
        val foundSeries = seriesDeferred.await()
        val foundItems = itemsDeferred.await().items
        val seriesKeys = foundSeries.map { "${it.libraryId}::${it.title.lowercase()}" }.toSet()
        val filteredItems = foundItems.filter { item ->
            if (item.kind == "episode" && !item.seriesTitle.isNullOrEmpty()) {
                "${item.libraryId}::${item.seriesTitle.lowercase()}" !in seriesKeys
            } else {
                true
            }
        }
        foundSeries to filteredItems
    }

    suspend fun discoverLocal(
        kind: LocalDiscoverKind,
        value: String,
        sort: String = "title",
        limit: Int = 50,
    ): Pair<List<SeriesSummaryDTO>, List<MediaItemSummaryDTO>> = coroutineScope {
        val seriesQuery = when (kind) {
            LocalDiscoverKind.GENRE -> SeriesListQuery(genre = value, sort = sort)
            LocalDiscoverKind.PERSON -> SeriesListQuery(person = value, sort = sort)
            LocalDiscoverKind.STUDIO -> SeriesListQuery(studio = value, sort = sort)
        }
        val itemQuery = when (kind) {
            LocalDiscoverKind.GENRE -> MediaListQuery(genre = value, sort = sort, limit = limit)
            LocalDiscoverKind.PERSON -> MediaListQuery(person = value, sort = sort, limit = limit)
            LocalDiscoverKind.STUDIO -> MediaListQuery(studio = value, sort = sort, limit = limit)
        }
        val seriesDeferred = async { series(seriesQuery) }
        val itemsDeferred = async { items(itemQuery) }
        val foundSeries = seriesDeferred.await()
        val foundItems = itemsDeferred.await().items
        val seriesKeys = foundSeries.map { "${it.libraryId}::${it.title.lowercase()}" }.toSet()
        val filteredItems = foundItems.filter { item ->
            if (item.kind == "episode") {
                val st = item.seriesTitle
                !st.isNullOrEmpty() && "${item.libraryId}::${st.lowercase()}" !in seriesKeys
            } else {
                true
            }
        }
        foundSeries to filteredItems
    }

    // ── 7. User Profile & Preferences ────────────────────────────────────────

    suspend fun userProfile(): UserProfileDTO = send("GET", "/api/v1/users/me", authenticated = true)

    suspend fun updateProfile(
        displayName: String? = null,
        avatarIcon: String? = null,
        preferences: UserPreferences? = null,
    ): UserProfileDTO = send(
        "PATCH",
        "/api/v1/users/me",
        body = UpdateProfileRequest(displayName = displayName, avatarIcon = avatarIcon, preferences = preferences),
        authenticated = true,
    )

    suspend fun updateMyAvatarIcon(icon: String): UserProfileDTO = updateProfile(avatarIcon = icon)

    // ── 8. Playback ──────────────────────────────────────────────────────────

    suspend fun negotiatePlayback(itemId: String, capabilities: ClientCapabilities): PlaybackPlan =
        send("POST", "/api/v1/items/${encodeSegment(itemId)}/playback", body = capabilities, authenticated = true)

    /**
     * Probes `GET /api/v1/playback/probe` to determine whether this client is LAN or remote, and
     * measures throughput (bits/s) for remote sessions (`LuneServer/lune` PR #123).
     *
     * Uses [httpClient] so Airlock headers apply automatically. Never throws: returns `null` when
     * the server predates the probe or the request fails/times out, falling back to server limits.
     */
    suspend fun playbackProbe(timeoutMs: Long = AutoQuality.PROBE_TIMEOUT_MS): NetworkProbe? {
        val origin = baseUrl ?: return null
        NetworkProbeCache.get(origin)?.let { return it }

        val url = resolveUrl("/api/v1/playback/probe") ?: return null
        val token = runCatching { validAccessToken() }.getOrNull() ?: return null
        val probeClient = httpClient.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer $token")
            .header("Cache-Control", "no-store")
            .header("Accept-Encoding", "identity")
            .build()

        return withContext(Dispatchers.IO) {
            val startedNs = System.nanoTime()
            runCatching {
                probeClient.newCall(request).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val network = res.header("X-Lune-Network")?.trim()?.lowercase()
                    if (network == "lan") {
                        val lan = NetworkProbe(remote = false)
                        NetworkProbeCache.put(origin, lan)
                        return@use lan
                    }
                    if (network != "remote") return@use null

                    var firstNs = 0L
                    var bytesAfterFirst = 0L
                    var totalBytes = 0L
                    val buf = ByteArray(16 * 1024)
                    val stream = res.body?.byteStream()
                    if (stream != null) {
                        runCatching {
                            while (true) {
                                val read = stream.read(buf)
                                if (read <= 0) break
                                val nowNs = System.nanoTime()
                                totalBytes += read
                                if (firstNs == 0L) {
                                    firstNs = nowNs
                                } else {
                                    bytesAfterFirst += read
                                }
                                if ((nowNs - startedNs) / 1_000_000L >= timeoutMs) break
                            }
                        }
                    }
                    val endNs = System.nanoTime()
                    val bodyMs = if (firstNs > 0L) (endNs - firstNs) / 1_000_000.0 else 0.0
                    val totalMs = (endNs - startedNs) / 1_000_000.0
                    val bps: Double? = when {
                        bodyMs >= 100.0 && bytesAfterFirst >= 64L * 1024L ->
                            (bytesAfterFirst * 8.0) / (bodyMs / 1000.0)
                        totalBytes >= 64L * 1024L && totalMs > 0.0 ->
                            (totalBytes * 8.0) / (totalMs / 1000.0)
                        else -> null
                    }
                    val remoteProbe = NetworkProbe(remote = true, throughputBps = bps)
                    NetworkProbeCache.put(origin, remoteProbe)
                    remoteProbe
                }
            }.getOrNull()
        }
    }

    suspend fun getProgress(itemId: String): ProgressDTO =
        send("GET", "/api/v1/items/${encodeSegment(itemId)}/progress", authenticated = true)

    suspend fun updateProgress(
        itemId: String,
        positionMs: Long,
        completed: Boolean? = null,
        sessionId: String? = null,
    ): ProgressDTO = send(
        "PUT",
        "/api/v1/items/${encodeSegment(itemId)}/progress",
        body = UpdateProgressRequest(maxOf(0L, positionMs), completed, sessionId),
        authenticated = true,
    )

    suspend fun clearProgress(itemId: String) {
        sendNoContent("DELETE", "/api/v1/items/${encodeSegment(itemId)}/progress", authenticated = true)
    }

    suspend fun hideNextUp(itemId: String) {
        sendNoContent("DELETE", "/api/v1/playback/next-up/${encodeSegment(itemId)}", authenticated = true)
    }

    suspend fun nextEpisode(itemId: String): MediaItemSummaryDTO? =
        send<NextEpisodeResponse>("GET", "/api/v1/items/${encodeSegment(itemId)}/next", authenticated = true).nextItem

    suspend fun stopPlaybackSession(sessionId: String) {
        sendNoContent("DELETE", "/api/v1/playback/sessions/${encodeSegment(sessionId)}", authenticated = true)
    }

    // ── 9. Media Requests ────────────────────────────────────────────────────

    suspend fun discoverRequests(query: DiscoverQuery = DiscoverQuery()): DiscoverResult =
        send("GET", "/api/v1/requests/discover", queryParams = query.toQueryParams(), authenticated = true)

    suspend fun listRequests(scope: String? = null, status: String? = null, limit: Int = 100): ListRequestsResponse {
        val params = buildList {
            add("limit" to limit.coerceIn(1, 200).toString())
            if (!scope.isNullOrEmpty()) add("scope" to scope)
            if (!status.isNullOrEmpty()) add("status" to status)
        }
        return send("GET", "/api/v1/requests", queryParams = params, authenticated = true)
    }

    suspend fun createRequest(mediaType: String, tmdbId: Int, isAnime: Boolean? = null): MediaRequestDTO =
        send("POST", "/api/v1/requests", body = CreateRequestPayload(mediaType, tmdbId, isAnime), authenticated = true)

    suspend fun deleteRequest(id: String) {
        sendNoContent("DELETE", "/api/v1/requests/${encodeSegment(id)}", authenticated = true)
    }

    // ── 10. Collections ──────────────────────────────────────────────────────

    suspend fun listCollections(query: String? = null, limit: Int = 50, offset: Int = 0): ListCollectionsResponse {
        val params = buildList {
            add("limit" to limit.coerceIn(1, 200).toString())
            add("offset" to maxOf(0, offset).toString())
            if (!query.isNullOrEmpty()) add("q" to query)
        }
        return send("GET", "/api/v1/collections", queryParams = params, authenticated = true)
    }

    suspend fun getCollection(id: String): CollectionDetailDTO =
        send("GET", "/api/v1/collections/${encodeSegment(id)}", authenticated = true)

    // ── 11. Household Profiles & PIN ─────────────────────────────────────────

    suspend fun listProfiles(): List<ProfileSummaryDTO> =
        send<ProfilesListResponse>("GET", "/api/v1/profiles", authenticated = true).profiles

    suspend fun createProfile(request: CreateProfileRequest): ProfileSummaryDTO =
        send("POST", "/api/v1/profiles", body = request, authenticated = true)

    suspend fun updateManagedProfile(id: String, request: UpdateManagedProfileRequest): ProfileSummaryDTO =
        send("PATCH", "/api/v1/profiles/${encodeSegment(id)}", body = request, authenticated = true)

    suspend fun deleteProfile(id: String) {
        sendNoContent("DELETE", "/api/v1/profiles/${encodeSegment(id)}", authenticated = true)
    }

    /**
     * Switches this session to another household profile, rotating the stored tokens. PIN /
     * owner-approval 401s surface as [LuneApiError.ProfileAuth] and never trigger a token refresh.
     */
    suspend fun switchProfile(
        profileId: String,
        pin: String? = null,
        password: String? = null,
        clientName: String? = null,
    ): TokenResponse {
        val token: TokenResponse = send(
            "POST",
            "/api/v1/profiles/switch",
            body = SwitchProfileRequest(profileId = profileId, pin = pin, password = password, clientName = clientName),
            authenticated = true,
        )
        applyTokenResponse(token)
        return token
    }

    suspend fun setPin(pin: String, currentPassword: String? = null, currentPin: String? = null): SetPinResponse =
        send("PUT", "/api/v1/users/me/pin", body = SetPinRequest(pin, currentPassword, currentPin), authenticated = true)

    // ── 12. Watch Together ───────────────────────────────────────────────────

    suspend fun togetherOverview(): TogetherOverview = send("GET", "/api/v1/together", authenticated = true)

    /** Starts a room for [itemId] in the lobby at [startPositionMs], with this session as host. */
    suspend fun createTogetherRoom(
        itemId: String,
        startPositionMs: Long = 0,
        controlMode: TogetherControlMode? = null,
        waitForAll: Boolean? = null,
    ): TogetherRoomResponse = send(
        "POST",
        "/api/v1/together",
        body = CreateTogetherRoomRequest(itemId, maxOf(0L, startPositionMs), controlMode, waitForAll),
        authenticated = true,
    )

    /** Joins by code; the code is normalised (`abc-def` → `ABCDEF`) first. */
    suspend fun joinTogetherRoom(code: String): TogetherRoomResponse =
        send("POST", "/api/v1/together/join", body = JoinTogetherRoomRequest(TogetherCode.normalize(code)), authenticated = true)

    suspend fun togetherRoom(id: String): TogetherRoomResponse =
        send("GET", "/api/v1/together/${encodeSegment(id)}", authenticated = true)

    suspend fun updateTogetherRoom(
        id: String,
        controlMode: TogetherControlMode? = null,
        waitForAll: Boolean? = null,
        locked: Boolean? = null,
    ): TogetherRoom = send(
        "PATCH",
        "/api/v1/together/${encodeSegment(id)}",
        body = UpdateTogetherRoomRequest(controlMode, waitForAll, locked),
        authenticated = true,
    )

    suspend fun controlTogetherRoom(
        id: String,
        action: TogetherControlAction,
        positionMs: Long? = null,
        itemId: String? = null,
        baseSeq: Long? = null,
    ): TogetherRoom = send(
        "POST",
        "/api/v1/together/${encodeSegment(id)}/control",
        body = TogetherControlRequest(action, positionMs?.let { maxOf(0L, it) }, itemId, baseSeq),
        authenticated = true,
    )

    suspend fun togetherHeartbeat(id: String, status: TogetherLocalStatus, positionMs: Long, epoch: Long): TogetherHeartbeatAck =
        send(
            "POST",
            "/api/v1/together/${encodeSegment(id)}/heartbeat",
            body = TogetherHeartbeatRequest(status, maxOf(0L, positionMs), epoch),
            authenticated = true,
        )

    /** `"me"` leaves; another member ID removes that member (host only). */
    suspend fun removeTogetherMember(roomId: String, memberId: String = "me") {
        sendNoContent("DELETE", "/api/v1/together/${encodeSegment(roomId)}/members/${encodeSegment(memberId)}", authenticated = true)
    }

    suspend fun togetherPeople(): TogetherPeople = send("GET", "/api/v1/together/people", authenticated = true)

    suspend fun addTogetherPerson(username: String): TogetherPerson =
        send("POST", "/api/v1/together/people", body = AddTogetherPersonRequest(username), authenticated = true)

    suspend fun setTogetherFavourite(userId: String, favourite: Boolean) {
        sendNoContent("PUT", "/api/v1/together/people/${encodeSegment(userId)}", bodyJson = json.encodeToString(SetTogetherFavouriteRequest(favourite)), authenticated = true)
    }

    suspend fun createTogetherGroup(name: String, memberIds: List<String>): TogetherGroup =
        send("POST", "/api/v1/together/groups", body = SaveTogetherGroupRequest(name, memberIds), authenticated = true)

    suspend fun updateTogetherGroup(id: String, name: String? = null, memberIds: List<String>? = null): TogetherGroup =
        send("PATCH", "/api/v1/together/groups/${encodeSegment(id)}", body = UpdateTogetherGroupRequest(name, memberIds), authenticated = true)

    suspend fun deleteTogetherGroup(id: String) {
        sendNoContent("DELETE", "/api/v1/together/groups/${encodeSegment(id)}", authenticated = true)
    }

    suspend fun setTogetherInvitePolicy(policy: TogetherInvitePolicy) {
        sendNoContent("PUT", "/api/v1/together/settings", bodyJson = json.encodeToString(TogetherSettingsRequest(policy)), authenticated = true)
    }

    suspend fun inviteToTogetherRoom(
        roomId: String,
        usernames: List<String>? = null,
        userIds: List<String>? = null,
        groupIds: List<String>? = null,
    ): List<TogetherInviteResult> = send<TogetherInviteRequest, TogetherInviteResponse>(
        "POST",
        "/api/v1/together/${encodeSegment(roomId)}/invites",
        body = TogetherInviteRequest(usernames, userIds, groupIds),
        authenticated = true,
    ).results

    suspend fun acceptTogetherInvite(roomId: String): TogetherRoomResponse =
        send("POST", "/api/v1/together/invites/${encodeSegment(roomId)}/accept", authenticated = true)

    suspend fun declineTogetherInvite(roomId: String) {
        sendNoContent("DELETE", "/api/v1/together/invites/${encodeSegment(roomId)}", authenticated = true)
    }

    // ── 13. In-App Notifications ─────────────────────────────────────────────

    suspend fun listUserNotifications(limit: Int = 30): UserNotificationsListResponse =
        send("GET", "/api/v1/notifications", queryParams = listOf("limit" to limit.coerceIn(1, 50).toString()), authenticated = true)

    /** Marks one notification read; returns the remaining unread count. */
    suspend fun markUserNotificationRead(id: String): Int =
        send<NotificationUnreadCountResponse>("POST", "/api/v1/notifications/${encodeSegment(id)}/read", authenticated = true).unreadCount

    suspend fun markAllUserNotificationsRead(): Int =
        send<NotificationUnreadCountResponse>("POST", "/api/v1/notifications/read-all", authenticated = true).unreadCount

    suspend fun deleteUserNotification(id: String) {
        sendNoContent("DELETE", "/api/v1/notifications/${encodeSegment(id)}", authenticated = true)
    }

    /** Clears read notifications, or every notification when [all] is true. */
    suspend fun clearUserNotifications(all: Boolean = false) {
        sendNoContent("DELETE", "/api/v1/notifications", queryParams = if (all) listOf("all" to "true") else emptyList(), authenticated = true)
    }

    // ── Private HTTP Pipeline & Coalesced Refresh ────────────────────────────

    private suspend fun applyTokenResponse(token: TokenResponse) {
        val expiresAtMs = runCatching { Instant.parse(token.expiresAt).toEpochMilli() }
            .getOrElse { System.currentTimeMillis() + 3600_000L }
        setCredentials(
            StoredCredentials(
                serverUrl = baseUrl,
                sessionId = token.sessionId,
                accessToken = token.accessToken,
                refreshToken = token.refreshToken,
                expiresAtEpochMs = expiresAtMs,
            )
        )
    }

    private suspend fun performCoalescedRefresh(expectedRefreshToken: String): TokenResponse = coroutineScope {
        val deferred = authMutex.withLock {
            inFlightRefresh ?: async(Dispatchers.IO) {
                val res = sendUnauthenticatedRefresh(expectedRefreshToken)
                applyTokenResponse(res)
                res
            }.also { inFlightRefresh = it }
        }
        try {
            deferred.await()
        } catch (t: Throwable) {
            // Only Lune answers 401 (the Airlock revokes with 410), so a 401 here is the session.
            if (t is LuneApiError && t.httpStatus == 401) {
                setCredentials(null)
                onSessionInvalidated?.invoke()
            }
            throw t
        } finally {
            authMutex.withLock {
                if (inFlightRefresh === deferred) inFlightRefresh = null
            }
        }
    }

    private suspend fun sendUnauthenticatedRefresh(refreshToken: String): TokenResponse {
        val bodyStr = json.encodeToString(RefreshRequest(refreshToken))
        val raw = executeRaw("POST", "/api/v1/auth/refresh", emptyList(), bodyStr, null)
        if (raw.status !in 200..299) {
            throw LuneApiError.fromHttp(
                raw.status, raw.body, totpRequiredHeader = raw.totpRequired, retryAfterHeader = raw.retryAfter,
                airlockErrorHeader = raw.airlockError,
            )
        }
        return runCatching { json.decodeFromString<TokenResponse>(raw.body) }
            .getOrElse { throw LuneApiError.DecodingError(it.message ?: "unknown") }
    }

    private suspend inline fun <reified Res> send(
        method: String,
        path: String,
        queryParams: List<Pair<String, String>> = emptyList(),
        authenticated: Boolean,
        isDeviceTokenPoll: Boolean = false,
    ): Res {
        val respBody = performRequest(method, path, queryParams, null, authenticated, isDeviceTokenPoll)
        return runCatching { json.decodeFromString<Res>(respBody) }
            .getOrElse { throw LuneApiError.DecodingError(it.message ?: "unknown") }
    }

    private suspend inline fun <reified Req, reified Res> send(
        method: String,
        path: String,
        queryParams: List<Pair<String, String>> = emptyList(),
        body: Req,
        authenticated: Boolean,
        isDeviceTokenPoll: Boolean = false,
    ): Res {
        val bodyStr = json.encodeToString(body)
        val respBody = performRequest(method, path, queryParams, bodyStr, authenticated, isDeviceTokenPoll)
        return runCatching { json.decodeFromString<Res>(respBody) }
            .getOrElse { throw LuneApiError.DecodingError(it.message ?: "unknown") }
    }

    private suspend fun sendNoContent(
        method: String,
        path: String,
        queryParams: List<Pair<String, String>> = emptyList(),
        bodyJson: String? = null,
        authenticated: Boolean,
    ) {
        performRequest(method, path, queryParams, bodyJson, authenticated, false)
    }

    private suspend fun performRequest(
        method: String,
        path: String,
        queryParams: List<Pair<String, String>>,
        bodyJson: String?,
        authenticated: Boolean,
        isDeviceTokenPoll: Boolean,
    ): String {
        val bearer = if (authenticated) validAccessToken(forceRefresh = false) else null
        var raw = executeRaw(method, path, queryParams, bodyJson, bearer)
        // A PIN / owner-approval 401 is answered by the user, not by refreshing tokens.
        val isPinChallenge = raw.status == 401 && (raw.profileAuthError != null || raw.pinRequired)
        // The Airlock never answers 401 (revocation is 410), so any other 401 is an expired session.
        if (authenticated && raw.status == 401 && !isPinChallenge && credentials != null) {
            val freshToken = validAccessToken(forceRefresh = true)
            raw = executeRaw(method, path, queryParams, bodyJson, freshToken)
        }
        if (raw.status !in 200..299) {
            throw LuneApiError.fromHttp(
                raw.status, raw.body, isDeviceTokenPoll, raw.totpRequired, raw.profileAuthError, raw.pinRequired, raw.retryAfter,
                airlockErrorHeader = raw.airlockError,
                pairErrorHeader = raw.pairError,
            )
        }
        return raw.body
    }

    private data class RawResponse(
        val status: Int,
        val body: String,
        val totpRequired: Boolean,
        val profileAuthError: String? = null,
        val pinRequired: Boolean = false,
        val retryAfter: String? = null,
        val airlockError: String? = null,
        val pairError: String? = null,
    )

    private suspend fun executeRaw(
        method: String,
        path: String,
        queryParams: List<Pair<String, String>>,
        bodyJson: String?,
        bearerToken: String?,
        quietAirlock: Boolean = false,
    ): RawResponse = withContext(Dispatchers.IO) {
        val parsedBase = baseUrl.toHttpUrlOrNull() ?: throw LuneApiError.InvalidServerUrl(baseUrl)
        val urlBuilder: HttpUrl.Builder = parsedBase.newBuilder()
            .encodedPath(path)
        for ((k, v) in queryParams) {
            urlBuilder.addQueryParameter(k, v)
        }
        val reqBody = when {
            bodyJson != null -> bodyJson.toRequestBody(jsonMediaType)
            method == "POST" || method == "PUT" || method == "PATCH" -> "".toRequestBody(jsonMediaType)
            else -> null
        }
        val request = Request.Builder()
            .url(urlBuilder.build())
            .method(method, reqBody)
            .header("Accept", "application/json")
            .apply {
                if (bearerToken != null) header("Authorization", "Bearer $bearerToken")
                if (quietAirlock) tag(AirlockInterceptor.Quiet::class.java, AirlockInterceptor.Quiet)
            }
            .build()
        try {
            httpClient.newCall(request).execute().use { response ->
                val totpHeader = response.header("X-Lune-TOTP-Required")
                    ?.trim()
                    .equals("true", ignoreCase = true)
                RawResponse(
                    status = response.code,
                    body = response.body?.string() ?: "",
                    totpRequired = totpHeader,
                    profileAuthError = response.header("X-Lune-Profile-Auth-Error")?.trim()?.takeIf { it.isNotEmpty() },
                    pinRequired = response.header("X-Lune-PIN-Required")?.trim().equals("true", ignoreCase = true),
                    retryAfter = response.header("Retry-After"),
                    airlockError = response.header(Airlock.AIRLOCK_ERROR_HEADER)?.trim()?.takeIf { it.isNotEmpty() },
                    pairError = response.header(Airlock.PAIR_ERROR_HEADER)?.trim()?.takeIf { it.isNotEmpty() },
                )
            }
        } catch (e: IOException) {
            throw LuneApiError.NetworkError(e)
        }
    }

    companion object {
        /** At most one background admission check per 30 s, however many requests 404. */
        const val AIRLOCK_PROBE_MIN_INTERVAL_MS = 30_000L

        fun normalizeBaseUrl(raw: String): String = raw.trim().trimEnd('/')

        fun parseServerUrl(rawInput: String): String {
            var trimmed = rawInput.trim()
            if (trimmed.isEmpty()) throw LuneApiError.InvalidServerUrl(rawInput)
            if (!trimmed.contains("://")) trimmed = "https://$trimmed"
            trimmed = trimmed.trimEnd('/')
            val parsed = trimmed.toHttpUrlOrNull() ?: throw LuneApiError.InvalidServerUrl(rawInput)
            if (parsed.scheme != "http" && parsed.scheme != "https") {
                throw LuneApiError.InvalidServerUrl(rawInput)
            }
            return trimmed
        }

        fun combineContinueWatching(
            continueItems: List<ContinueWatchingItemDTO>,
            nextUpItems: List<NextUpItemDTO>,
        ): List<HomeUpNextItem> {
            val seenItemIds = HashSet<String>()
            val seenSeriesKeys = HashSet<String>()
            val merged = mutableListOf<HomeUpNextItem>()

            for (entry in continueItems) {
                if (!seenItemIds.add(entry.item.id)) continue
                val st = entry.item.seriesTitle
                if (!st.isNullOrEmpty()) {
                    seenSeriesKeys.add("${entry.item.libraryId}::${st.lowercase()}")
                }
                merged.add(
                    HomeUpNextItem(
                        item = entry.item,
                        progress = entry.progress,
                        lastPlayedAt = entry.progress.lastPlayedAt ?: entry.item.createdAt,
                        isNextUp = false,
                    )
                )
            }

            for (entry in nextUpItems) {
                if (!seenItemIds.add(entry.item.id)) continue
                val st = entry.item.seriesTitle
                if (!st.isNullOrEmpty()) {
                    if (!seenSeriesKeys.add("${entry.item.libraryId}::${st.lowercase()}")) continue
                }
                merged.add(
                    HomeUpNextItem(
                        item = entry.item,
                        progress = null,
                        lastPlayedAt = entry.lastPlayedAt,
                        isNextUp = true,
                        activityAt = entry.sortDate,
                    )
                )
            }

            merged.sortByDescending { parseInstantMs(it.activityAt) }
            return merged
        }

        /** Plain `http` to a public (non-private, non-loopback) host. Matches lune-apple. */
        fun isCleartextToPublicHost(url: String): Boolean {
            val parsed = url.toHttpUrlOrNull() ?: return false
            if (!parsed.scheme.equals("http", ignoreCase = true)) return false
            val host = parsed.host.lowercase().trim('[', ']')
            if (host.isEmpty()) return false
            ipv4Octets(host)?.let { return isPublicIpv4(it) }
            if (host.contains(":")) {
                if (host == "::1") return false
                if (host.startsWith("fe8") || host.startsWith("fe9") || host.startsWith("fea") || host.startsWith("feb")) return false
                if (host.startsWith("fc") || host.startsWith("fd")) return false
                if (host.startsWith("::ffff:")) ipv4Octets(host.removePrefix("::ffff:"))?.let { return isPublicIpv4(it) }
                return true
            }
            if (host == "localhost" || !host.contains(".")) return false
            val localSuffixes = listOf(".local", ".lan", ".home", ".home.arpa", ".internal", ".localdomain", ".localhost", ".ts.net")
            return localSuffixes.none { host.endsWith(it) }
        }

        private fun isPublicIpv4(o: IntArray): Boolean = when {
            o[0] == 0 || o[0] == 10 || o[0] == 127 -> false
            o[0] == 169 && o[1] == 254 -> false
            o[0] == 192 && o[1] == 168 -> false
            o[0] == 172 && o[1] in 16..31 -> false
            o[0] == 100 && o[1] in 64..127 -> false // Tailscale / CGNAT
            else -> true
        }

        private fun ipv4Octets(host: String): IntArray? {
            val parts = host.split(".")
            if (parts.size != 4) return null
            val octets = parts.map { it.toIntOrNull()?.takeIf { v -> v in 0..255 } ?: return null }
            return octets.toIntArray()
        }

        private fun parseInstantMs(iso: String): Long =
            runCatching { Instant.parse(iso).toEpochMilli() }.getOrElse {
                runCatching { java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrDefault(0L)
            }

        fun encodeSegment(segment: String): String =
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }
}
