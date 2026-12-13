package dev.luneserver.lune.core.network.client

import dev.luneserver.lune.core.network.auth.TokenStore
import dev.luneserver.lune.core.network.models.*
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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

class LuneClient(
    initialBaseUrl: String,
    private val tokenStore: TokenStore,
    baseHttpClient: OkHttpClient? = null,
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
     * OkHttp client configured with origin-scoped redirect handling so `Authorization`
     * headers are never leaked across host/port redirects.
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
            return stored
        }
        tokenStore.loadServerUrl()?.let { baseUrl = normalizeBaseUrl(it) }
        return null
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
        preferences: UserPreferences? = null,
    ): UserProfileDTO = send(
        "PATCH",
        "/api/v1/users/me",
        body = UpdateProfileRequest(displayName = displayName, preferences = preferences),
        authenticated = true,
    )

    // ── 8. Playback ──────────────────────────────────────────────────────────

    suspend fun negotiatePlayback(itemId: String, capabilities: ClientCapabilities): PlaybackPlan =
        send("POST", "/api/v1/items/${encodeSegment(itemId)}/playback", body = capabilities, authenticated = true)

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
        if (raw.status !in 200..299) throw LuneApiError.fromHttp(raw.status, raw.body, totpRequiredHeader = raw.totpRequired)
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
        authenticated: Boolean,
    ) {
        performRequest(method, path, queryParams, null, authenticated, false)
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
        if (authenticated && raw.status == 401 && credentials != null) {
            val freshToken = validAccessToken(forceRefresh = true)
            raw = executeRaw(method, path, queryParams, bodyJson, freshToken)
        }
        if (raw.status !in 200..299) {
            throw LuneApiError.fromHttp(raw.status, raw.body, isDeviceTokenPoll, raw.totpRequired)
        }
        return raw.body
    }

    private data class RawResponse(val status: Int, val body: String, val totpRequired: Boolean)

    private suspend fun executeRaw(
        method: String,
        path: String,
        queryParams: List<Pair<String, String>>,
        bodyJson: String?,
        bearerToken: String?,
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
            }
            .build()
        try {
            httpClient.newCall(request).execute().use { response ->
                val totpHeader = response.header("X-Lune-TOTP-Required")
                    ?.trim()
                    .equals("true", ignoreCase = true)
                RawResponse(response.code, response.body?.string() ?: "", totpHeader)
            }
        } catch (e: IOException) {
            throw LuneApiError.NetworkError(e)
        }
    }

    companion object {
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
                    )
                )
            }

            merged.sortByDescending { it.lastPlayedAt }
            return merged
        }

        private fun encodeSegment(segment: String): String =
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }
}
