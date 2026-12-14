package dev.luneserver.lune.core.network

import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.auth.AuthState
import dev.luneserver.lune.core.network.auth.InMemoryTokenStore
import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.airlock.Airlock
import dev.luneserver.lune.core.network.airlock.AirlockCode
import dev.luneserver.lune.core.network.airlock.AirlockPollSchedule
import dev.luneserver.lune.core.network.models.AirlockAdmission
import dev.luneserver.lune.core.network.models.AirlockDeviceCredential
import dev.luneserver.lune.core.network.models.StoredCredentials
import dev.luneserver.lune.core.network.client.eventStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit

class AirlockTests {
    private lateinit var server: MockWebServer
    private lateinit var routes: Routes
    private lateinit var store: InMemoryTokenStore
    private var clockMs = 1_000_000L

    @Before
    fun setUp() {
        routes = Routes()
        server = MockWebServer().apply { dispatcher = routes; start() }
        store = InMemoryTokenStore()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val baseUrl get() = server.url("/").toString().trimEnd('/')
    private val origin get() = Airlock.originOf(baseUrl)!!

    // No silent retries, so a dropped connection is seen exactly once.
    private val http = OkHttpClient.Builder().retryOnConnectionFailure(false).build()

    private fun newClient(url: String = baseUrl) = LuneClient(url, store, baseHttpClient = http, nowMs = { clockMs })

    private val sessionSleeps = mutableListOf<Long>()

    private fun newSession(client: LuneClient = newClient()) =
        AuthSession(client, airlockDeviceNameProvider = { "Living Room TV" }, delayFn = { sessionSleeps += it })

    private suspend fun pairedDevice(token: String = TOKEN, pendingCode: String? = null) =
        AirlockDeviceCredential(origin, "dev1", token, "Living Room TV", pendingSignInCode = pendingCode)
            .also { store.saveAirlockDevice(it) }

    private fun takeAll(): List<RecordedRequest> = buildList {
        while (true) add(server.takeRequest(0, TimeUnit.MILLISECONDS) ?: break)
    }

    // ── Pairing code rules ──────────────────────────────────────────────────

    @Test
    fun pairingCodeNormalizationMatchesServer() {
        assertEquals("ABCDEFGH", AirlockCode.normalize("abcd-efgh"))
        assertEquals("ABCDEFGH", AirlockCode.normalize("  ab cd – ef\tgh "))
        assertEquals("B23", AirlockCode.normalize("ä b_2.3")) // non-ASCII letters are dropped, as on the server
        assertEquals("ABCD-EFGH", AirlockCode.format("abcdefgh"))
        assertTrue(AirlockCode.isPlausible("abcd efgh"))
        assertTrue(!AirlockCode.isPlausible("ab-c"))
    }

    @Test
    fun pollScheduleIsGentleAndBacksOffWhenOffline() {
        assertEquals(5_000L, AirlockPollSchedule.delayMs(0, 0))
        assertEquals(6_250L, AirlockPollSchedule.delayMs(1, 0))
        assertEquals(10_000L, AirlockPollSchedule.delayMs(50, 0))
        assertEquals(5_000L, AirlockPollSchedule.delayMs(3, 1))
        assertEquals(10_000L, AirlockPollSchedule.delayMs(3, 2))
        assertEquals(30_000L, AirlockPollSchedule.delayMs(3, 9))
    }

    @Test
    fun airlockStatusesKeyOnStatusAndHeader() {
        val pendingBody = """{"error":"pending_approval","detail":"waiting for server admin approval"}"""
        assertTrue(LuneApiError.fromHttp(403, "", airlockErrorHeader = "pending_approval") is LuneApiError.AirlockPendingApproval)
        assertTrue("body fallback", LuneApiError.fromHttp(403, pendingBody) is LuneApiError.AirlockPendingApproval)
        assertTrue(LuneApiError.fromHttp(410, "", airlockErrorHeader = "device_revoked") is LuneApiError.AirlockDeviceRevoked)
        // Lune's own stream-authorisation 410 is plain text with no Airlock header: not a revocation.
        assertTrue(LuneApiError.fromHttp(410, "stream access is no longer allowed\n") is LuneApiError.HttpError)
        // The Airlock never uses 401 any more: a 401 is always Lune's session.
        assertTrue(LuneApiError.fromHttp(401, "", airlockErrorHeader = "device_revoked") !is LuneApiError.AirlockDeviceRevoked)
    }

    @Test
    fun redeemErrorsKeyOnPairErrorHeaderNotDetail() {
        assertTrue(LuneApiError.fromHttp(400, "{}", pairErrorHeader = "pair_ticket_invalid") is LuneApiError.PairTicketInvalid)
        assertTrue(LuneApiError.fromHttp(403, "{}", pairErrorHeader = "pair_ticket_wrong_device") is LuneApiError.PairTicketWrongDevice)
        val disabled = LuneApiError.fromHttp(403, """{"status":403,"detail":"This account is disabled."}""", pairErrorHeader = "account_disabled")
        assertTrue(disabled is LuneApiError.AccountDisabled)
        // detail is human text that may change: it is never matched.
        assertTrue(LuneApiError.fromHttp(400, """{"status":400,"detail":"pair_ticket_invalid"}""") is LuneApiError.HttpError)
        assertTrue(LuneApiError.fromHttp(403, """{"status":403,"detail":"account is disabled"}""") is LuneApiError.HttpError)
    }

    // ── Header injection ────────────────────────────────────────────────────

    @Test
    fun airlockTokenReachesApiImagesAndEventStreamsButNotStreamPasses() = runBlocking {
        pairedDevice()
        val client = newClient()
        client.loadStoredCredentials()
        routes.any { MockResponse().setResponseCode(200).setBody("{}") }

        // Coil and the SSE streams build their clients from httpClient.newBuilder().
        val derived = client.httpClient.newBuilder().build()
        derived.newCall(Request.Builder().url("$baseUrl/api/v1/items/abc/image?kind=poster").build()).execute().close()
        derived.newCall(Request.Builder().url("$baseUrl/api/v1/events").build()).execute().close()
        client.httpClient.newCall(Request.Builder().url("$baseUrl/_airlock/s/dev1.9999999999.mac/stream/hls/tok/main.m3u8").build()).execute().close()

        val reqs = takeAll()
        assertEquals(TOKEN, reqs[0].getHeader(Airlock.TOKEN_HEADER))
        assertEquals(TOKEN, reqs[1].getHeader(Airlock.TOKEN_HEADER))
        assertNull("stream passes must not depend on the header", reqs[2].getHeader(Airlock.TOKEN_HEADER))
    }

    @Test
    fun airlockTokenNeverLeavesItsOrigin() = runBlocking {
        val other = MockWebServer().apply { start() }
        try {
            other.enqueue(MockResponse().setBody("x"))
            pairedDevice()
            val client = newClient()
            client.loadStoredCredentials()
            // Even a header set by hand (e.g. a cross-origin redirect hop) is stripped.
            client.httpClient.newCall(
                Request.Builder().url(other.url("/artwork.jpg")).header(Airlock.TOKEN_HEADER, "leak").build()
            ).execute().close()
            assertNull(other.takeRequest(1, TimeUnit.SECONDS)!!.getHeader(Airlock.TOKEN_HEADER))
        } finally {
            other.shutdown()
        }
    }

    @Test
    fun noTokenMeansNoHeader() = runBlocking {
        routes.any { MockResponse().setBody("{}") }
        val client = newClient()
        client.loadStoredCredentials()
        client.httpClient.newCall(Request.Builder().url("$baseUrl/api/v1/system/info").build()).execute().close()
        assertNull(server.takeRequest().getHeader(Airlock.TOKEN_HEADER))
    }

    @Test
    fun tokenRefreshAndApiCallsCarryAirlockToken() = runBlocking {
        pairedDevice()
        store.save(StoredCredentials(baseUrl, "s1", "old", "refresh1", expiresAtEpochMs = 0L))
        routes.on("/api/v1/auth/refresh") { MockResponse().setBody(tokenJson("new", "refresh2")) }
        routes.on("/api/v1/auth/me") { MockResponse().setBody(ME_JSON) }
        val client = newClient()
        client.loadStoredCredentials()

        client.me()

        val reqs = takeAll()
        assertEquals(listOf("/api/v1/auth/refresh", "/api/v1/auth/me"), reqs.map { it.path })
        reqs.forEach { assertEquals(TOKEN, it.getHeader(Airlock.TOKEN_HEADER)) }
        assertEquals("Bearer new", reqs[1].getHeader("Authorization"))
    }

    // ── Pair / redeem decoding ──────────────────────────────────────────────

    @Test
    fun pairPostsJsonAndStoresDeviceToken() = runBlocking {
        routes.on("/_airlock/pair") {
            MockResponse().setResponseCode(201)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"device_id":"dev9","device_token":"tok9","label":"Living Room TV","pending":false}""")
        }
        val client = newClient()

        val res = client.airlockPair("ABCDEFGH", "Living Room TV")

        assertEquals("tok9", res.deviceToken)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertTrue(req.getHeader("Content-Type")!!.startsWith("application/json"))
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals("ABCDEFGH", body["code"]!!.jsonPrimitive.content)
        assertEquals("Living Room TV", body["device_name"]!!.jsonPrimitive.content)
        val stored = store.loadAirlockDevice(origin)!!
        assertEquals("tok9", stored.deviceToken)
        assertEquals("ABCDEFGH", stored.pendingSignInCode)
        assertEquals(stored, client.airlockDevice)
    }

    @Test
    fun pairFailuresMapToFriendlyErrors() = runBlocking {
        val client = newClient()
        val cases = listOf(
            MockResponse().setResponseCode(404).setBody("404 page not found\n") to LuneApiError.AirlockCodeRejected::class,
            MockResponse().setResponseCode(403).setHeader("Content-Type", "application/json")
                .setBody("""{"error":"maximum admitted devices reached"}""") to LuneApiError.AirlockDeviceLimit::class,
            MockResponse().setResponseCode(503).setBody("state storage unavailable") to LuneApiError.AirlockUnavailable::class,
        )
        for ((response, expected) in cases) {
            routes.on("/_airlock/pair") { response }
            try {
                client.airlockPair("ABCDEFGH", "TV")
                fail("expected $expected")
            } catch (e: LuneApiError) {
                assertEquals(expected, e::class)
            }
        }
        assertNull(store.loadAirlockDevice(origin))
    }

    @Test
    fun oneCodePairAndRedeemSignsInWithoutPassword() = runBlocking {
        routes.on("/_airlock/pair") {
            MockResponse().setResponseCode(201)
                .setBody("""{"device_id":"dev1","device_token":"$TOKEN","label":"Living Room TV","pending":false}""")
        }
        routes.on("/api/v1/auth/pair/redeem") { MockResponse().setBody(tokenJson("access1", "refresh1")) }
        routes.on("/api/v1/system/info") { MockResponse().setBody(SYSTEM_INFO_JSON) }
        routes.on("/api/v1/auth/me") { MockResponse().setBody(ME_JSON) }
        val session = newSession()
        session.client.setBaseUrl(baseUrl)

        session.pairWithCode("abcd-efgh")

        val state = session.state.value
        assertTrue("got $state", state is AuthState.Authenticated)
        assertEquals("access1", session.client.currentCredentials()!!.accessToken)
        assertNull("code is dropped after sign-in", store.loadAirlockDevice(origin)!!.pendingSignInCode)

        val redeem = takeAll().first { it.path == "/api/v1/auth/pair/redeem" }
        assertEquals(TOKEN, redeem.getHeader(Airlock.TOKEN_HEADER))
        val body = Json.parseToJsonElement(redeem.body.readUtf8()).jsonObject
        assertEquals("ABCDEFGH", body["code"]!!.jsonPrimitive.content)
        assertEquals("app", body["client_kind"]!!.jsonPrimitive.content)
        assertEquals("Living Room TV", body["client_name"]!!.jsonPrimitive.content)
    }

    @Test
    fun failedRedeemFallsBackToSignInAndKeepsAirlockToken() = runBlocking {
        routes.on("/_airlock/pair") {
            MockResponse().setResponseCode(201).setBody("""{"device_id":"dev1","device_token":"$TOKEN","pending":false}""")
        }
        routes.on("/api/v1/auth/pair/redeem") { pairError(400, "pair_ticket_invalid", "This pairing code is invalid or has expired.") }
        routes.on("/api/v1/system/info") { MockResponse().setBody(SYSTEM_INFO_JSON) }
        val session = newSession()
        session.client.setBaseUrl(baseUrl)

        session.pairWithCode("ABCD-EFGH")

        val state = session.state.value as AuthState.NeedsAuth
        assertNotNull(state.notice)
        assertEquals(TOKEN, store.loadAirlockDevice(origin)!!.deviceToken)
        assertNull(session.client.currentCredentials())
    }

    // ── Pending approval ────────────────────────────────────────────────────

    @Test
    fun pendingDevicePollsGentlyThenSignsInAutomatically() = runBlocking {
        routes.on("/_airlock/pair") {
            MockResponse().setResponseCode(201).setBody(
                """{"device_id":"dev1","device_token":"$TOKEN","label":"Living Room TV","pending":true,"message":"Device paired — waiting for server admin approval."}"""
            )
        }
        routes.sequence(
            "/api/v1/system/info",
            pendingApproval(), pendingApproval(),
            MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST),
            MockResponse().setBody(SYSTEM_INFO_JSON),
        )
        routes.on("/api/v1/auth/pair/redeem") { MockResponse().setBody(tokenJson("access1", "refresh1")) }
        routes.on("/api/v1/auth/me") { MockResponse().setBody(ME_JSON) }
        val session = newSession()
        session.client.setBaseUrl(baseUrl)

        session.pairWithCode("ABCDEFGH")
        assertEquals(AuthState.AwaitingAirlockApproval(baseUrl, "Living Room TV"), session.state.value)
        assertTrue(store.loadAirlockDevice(origin)!!.pending)

        val sleeps = mutableListOf<Long>()
        session.awaitAirlockApproval(sleep = { sleeps += it })

        assertEquals(listOf(5_000L, 6_250L, 7_500L, 5_000L), sleeps)
        assertTrue(session.state.value is AuthState.Authenticated)
        val device = store.loadAirlockDevice(origin)!!
        assertTrue(!device.pending)
        assertNull(device.pendingSignInCode)
    }

    @Test
    fun rejectedWhilePendingReturnsToPairing() = runBlocking {
        pairedDevice(pendingCode = "ABCDEFGH")
        routes.on("/api/v1/system/info") { MockResponse().setResponseCode(404).setBody("404 page not found\n") }
        val session = newSession()
        session.client.loadStoredCredentials()

        session.awaitAirlockApproval(sleep = {})

        assertEquals(AuthState.NeedsAirlockPairing(baseUrl, deviceRemoved = true), session.state.value)
        assertNull(store.loadAirlockDevice(origin))
    }

    // ── Removal vs network failure ──────────────────────────────────────────

    @Test
    fun unknownTokenAfterServerResetGoesBackToPairingOnLaunch() = runBlocking {
        pairedDevice()
        store.save(StoredCredentials(baseUrl, "s1", "access", "refresh", expiresAtEpochMs = Long.MAX_VALUE))
        routes.any { MockResponse().setResponseCode(404).setBody("404 page not found\n") }
        val session = newSession()

        session.bootstrap()

        assertEquals(AuthState.NeedsAirlockPairing(baseUrl, deviceRemoved = true), session.state.value)
        assertNull(store.loadAirlockDevice(origin))
        assertNotNull("the session is kept for after re-pairing", store.load())
    }

    @Test
    fun unreachableServerIsNotRemoval() = runBlocking {
        pairedDevice()
        store.save(StoredCredentials(baseUrl, "s1", "access", "refresh", expiresAtEpochMs = Long.MAX_VALUE))
        val url = baseUrl
        server.shutdown()
        val session = newSession(newClient(url))

        session.bootstrap()

        assertEquals(AuthState.NeedsServer(url), session.state.value)
        assertEquals(TOKEN, store.loadAirlockDevice(Airlock.originOf(url)!!)!!.deviceToken)
    }

    @Test
    fun unknownServerBehindAirlockAsksForPairingCode() = runBlocking {
        routes.any { MockResponse().setResponseCode(404).setBody("404 page not found\n") }
        val session = newSession()

        val state = session.connectServer(baseUrl)

        assertEquals(AuthState.NeedsAirlockPairing(baseUrl, deviceRemoved = false), state)
    }

    @Test
    fun stray404IsConfirmedOnCoreEndpointBeforeRemoval() = runBlocking {
        pairedDevice()
        val client = newClient()
        client.loadStoredCredentials()
        val removed = CompletableDeferred<Unit>()
        client.onAirlockDeviceRemoved = { removed.complete(Unit) }
        val infoProbes = ConcurrentLinkedQueue<String>()
        routes.on("/api/v1/items/x/image") { MockResponse().setResponseCode(404).setBody("404 page not found\n") }
        routes.on("/api/v1/system/info") {
            infoProbes += "probe"
            MockResponse().setBody(SYSTEM_INFO_JSON)
        }

        // A missing image: the probe finds the device admitted, so nothing happens.
        client.httpClient.newCall(Request.Builder().url("$baseUrl/api/v1/items/x/image").build()).execute().close()
        waitUntil { infoProbes.size == 1 }
        Thread.sleep(100)
        assertEquals(TOKEN, client.airlockDevice?.deviceToken)

        // Repeated 404s inside the debounce window do not hammer the server.
        client.httpClient.newCall(Request.Builder().url("$baseUrl/api/v1/items/x/image").build()).execute().close()
        Thread.sleep(100)
        assertEquals(1, infoProbes.size)

        // Now the device really is revoked: everything 404s, including the core endpoint.
        clockMs += LuneClient.AIRLOCK_PROBE_MIN_INTERVAL_MS
        routes.on("/api/v1/system/info") { MockResponse().setResponseCode(404).setBody("404 page not found\n") }
        client.httpClient.newCall(Request.Builder().url("$baseUrl/api/v1/items/x/image").build()).execute().close()
        withTimeout(5_000) { removed.await() }
        assertNull(client.airlockDevice)
        assertNull(store.loadAirlockDevice(origin))
    }

    @Test
    fun admissionCheckDistinguishesStates() = runBlocking {
        pairedDevice()
        val client = newClient()
        client.loadStoredCredentials()
        routes.sequence(
            "/api/v1/system/info",
            MockResponse().setBody(SYSTEM_INFO_JSON),
            pendingApproval(),
            MockResponse().setResponseCode(404).setBody("404 page not found\n"),
            revoked(),
            MockResponse().setResponseCode(502),
            MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST),
        )
        assertEquals(AirlockAdmission.ADMITTED, client.airlockAdmission())
        assertEquals(AirlockAdmission.PENDING, client.airlockAdmission())
        assertEquals(AirlockAdmission.REJECTED, client.airlockAdmission())
        // Re-pair the token the revocation just cleared, so the next checks still carry one.
        pairedDevice()
        client.loadAirlockDevice()
        assertEquals(AirlockAdmission.REVOKED, client.airlockAdmission())
        assertEquals(AirlockAdmission.UNKNOWN, client.airlockAdmission())
        try {
            client.airlockAdmission()
            fail("a dropped connection must surface as a network error")
        } catch (_: LuneApiError.NetworkError) {
        }
    }

    // ── Sign-out vs Forget Server ───────────────────────────────────────────

    @Test
    fun signOutKeepsDeviceTokenButForgetServerRemovesIt() = runBlocking {
        pairedDevice()
        store.save(StoredCredentials(baseUrl, "s1", "access", "refresh", expiresAtEpochMs = Long.MAX_VALUE))
        routes.on("/api/v1/system/info") { MockResponse().setBody(SYSTEM_INFO_JSON) }
        routes.on("/api/v1/auth/me") { MockResponse().setBody(ME_JSON) }
        routes.on("/api/v1/auth/logout") { MockResponse().setBody("""{"revoked":true}""") }
        val session = newSession()
        session.bootstrap()
        assertTrue(session.state.value is AuthState.Authenticated)

        session.signOut()
        assertNull(store.load())
        assertEquals(TOKEN, store.loadAirlockDevice(origin)!!.deviceToken)

        takeAll()
        session.bootstrap() // still paired, signed out → NeedsAuth
        store.save(StoredCredentials(baseUrl, "s2", "access", "refresh", expiresAtEpochMs = Long.MAX_VALUE))
        session.client.loadStoredCredentials()
        routes.on("/_airlock/device") { MockResponse().setResponseCode(204) }
        takeAll()

        session.forgetServer()

        assertNull(store.loadAirlockDevice(origin))
        assertNull(store.load())
        assertEquals(AuthState.NeedsServer(""), session.state.value)
        // Sign out first while still admitted, then remove the device at the Airlock with its token.
        val reqs = takeAll()
        assertEquals(listOf("POST /api/v1/auth/logout", "DELETE /_airlock/device"), reqs.map { "${it.method} ${it.path}" })
        reqs.forEach { assertEquals(TOKEN, it.getHeader(Airlock.TOKEN_HEADER)) }
    }

    @Test
    fun forgetServerStillForgetsLocallyWhenAirlockAlreadyDroppedDevice() = runBlocking {
        pairedDevice()
        routes.on("/_airlock/device") { MockResponse().setResponseCode(404).setBody("404 page not found\n") }
        val session = newSession()
        session.client.loadStoredCredentials()

        session.forgetServer()

        assertNull(store.loadAirlockDevice(origin))
        assertEquals(listOf("DELETE /_airlock/device"), takeAll().map { "${it.method} ${it.path}" })
    }

    // ── device_revoked (410 + X-Lune-Airlock-Error from Airlock) ─────────────────

    @Test
    fun deviceRevokedIsRemovalNotSessionExpiry() = runBlocking {
        pairedDevice()
        store.save(StoredCredentials(baseUrl, "s1", "access", "refresh", expiresAtEpochMs = Long.MAX_VALUE))
        routes.any { revoked() }
        val client = newClient()
        client.loadStoredCredentials()
        val removed = CompletableDeferred<Unit>()
        var sessionInvalidated = false
        client.onAirlockDeviceRemoved = { removed.complete(Unit) }
        client.onSessionInvalidated = { sessionInvalidated = true }

        try {
            client.me()
            fail("expected AirlockDeviceRevoked")
        } catch (_: LuneApiError.AirlockDeviceRevoked) {
        }
        withTimeout(5_000) { removed.await() }

        assertEquals("no refresh on an Airlock revocation", listOf("/api/v1/auth/me"), takeAll().map { it.path })
        assertNull(client.airlockDevice)
        assertNull(store.loadAirlockDevice(origin))
        assertNotNull("the Lune session is kept", store.load())
        assertTrue(!sessionInvalidated)
    }

    @Test
    fun deviceRevokedDuringRefreshKeepsSession() = runBlocking {
        pairedDevice()
        store.save(StoredCredentials(baseUrl, "s1", "old", "refresh1", expiresAtEpochMs = 0L))
        routes.any { revoked() }
        val client = newClient()
        client.loadStoredCredentials()
        var sessionInvalidated = false
        client.onSessionInvalidated = { sessionInvalidated = true }

        try {
            client.me()
            fail("expected AirlockDeviceRevoked")
        } catch (_: LuneApiError.AirlockDeviceRevoked) {
        }

        assertEquals(listOf("/api/v1/auth/refresh"), takeAll().map { it.path })
        assertNotNull(client.currentCredentials())
        assertTrue(!sessionInvalidated)
    }

    @Test
    fun revokedDeviceGoesBackToPairingOnLaunch() = runBlocking {
        pairedDevice()
        store.save(StoredCredentials(baseUrl, "s1", "access", "refresh", expiresAtEpochMs = Long.MAX_VALUE))
        routes.any { revoked() }
        val session = newSession()

        session.bootstrap()

        assertEquals(AuthState.NeedsAirlockPairing(baseUrl, deviceRemoved = true), session.state.value)
        assertNull(store.loadAirlockDevice(origin))
        assertNotNull(store.load())
    }

    @Test
    fun revokedWhileSignedInReturnsToPairing() = runBlocking {
        pairedDevice()
        store.save(StoredCredentials(baseUrl, "s1", "access", "refresh", expiresAtEpochMs = Long.MAX_VALUE))
        routes.on("/api/v1/system/info") { MockResponse().setBody(SYSTEM_INFO_JSON) }
        routes.on("/api/v1/auth/me") { MockResponse().setBody(ME_JSON) }
        val session = newSession()
        session.bootstrap()
        assertTrue(session.state.value is AuthState.Authenticated)
        var leftSession = false
        session.willEndServerSession = { leftSession = true }

        // The admin removes the TV; the next artwork load is the first to find out.
        routes.any { revoked() }
        routes.on("/api/v1/system/info") { revoked() }
        session.client.httpClient.newCall(Request.Builder().url("$baseUrl/api/v1/items/x/image").build()).execute().close()

        waitUntil { session.state.value is AuthState.NeedsAirlockPairing }
        assertEquals(AuthState.NeedsAirlockPairing(baseUrl, deviceRemoved = true), session.state.value)
        assertTrue(leftSession)
    }

    @Test
    fun eventStreamStopsOnDeviceRevokedWithoutRefreshing() = runBlocking {
        pairedDevice()
        store.save(StoredCredentials(baseUrl, "s1", "access", "refresh", expiresAtEpochMs = Long.MAX_VALUE))
        routes.any { revoked() }
        val client = newClient()
        client.loadStoredCredentials()

        val events = withTimeout(5_000) { client.eventStream().toList() }

        assertTrue(events.isEmpty())
        assertEquals(listOf("/api/v1/events"), takeAll().map { it.path })
    }

    @Test
    fun adminRejectingPendingDeviceReturnsToPairing() = runBlocking {
        pairedDevice(pendingCode = "ABCDEFGH")
        routes.on("/api/v1/system/info") { revoked() }
        val session = newSession()
        session.client.loadStoredCredentials()

        session.awaitAirlockApproval(sleep = {})

        assertEquals(AuthState.NeedsAirlockPairing(baseUrl, deviceRemoved = true), session.state.value)
        assertNull(store.loadAirlockDevice(origin))
    }

    // ── Redeem errors, device limit, labels ─────────────────────────────────

    @Test
    fun redeemWrongDeviceFallsBackWithNotice() = runBlocking {
        routes.on("/_airlock/pair") { paired(pending = false) }
        routes.on("/api/v1/auth/pair/redeem") { pairError(403, "pair_ticket_wrong_device", "Another device used this code.") }
        routes.on("/api/v1/system/info") { MockResponse().setBody(SYSTEM_INFO_JSON) }
        val session = newSession()
        session.client.setBaseUrl(baseUrl)

        session.pairWithCode("ABCDEFGH")

        val state = session.state.value as AuthState.NeedsAuth
        assertTrue(state.notice!!.contains("another device"))
        assertEquals(TOKEN, store.loadAirlockDevice(origin)!!.deviceToken)
    }

    @Test
    fun redeemForDisabledAccountFallsBackWithNotice() = runBlocking {
        routes.on("/_airlock/pair") { paired(pending = false) }
        routes.on("/api/v1/auth/pair/redeem") { pairError(403, "account_disabled", "This account is disabled.") }
        routes.on("/api/v1/system/info") { MockResponse().setBody(SYSTEM_INFO_JSON) }
        val session = newSession()
        session.client.setBaseUrl(baseUrl)

        session.pairWithCode("ABCDEFGH")

        val state = session.state.value as AuthState.NeedsAuth
        assertTrue(state.notice!!.contains("disabled"))
        assertEquals(TOKEN, store.loadAirlockDevice(origin)!!.deviceToken)
    }

    @Test
    fun lune401OnPairedServerStillRefreshesSession() = runBlocking {
        pairedDevice()
        store.save(StoredCredentials(baseUrl, "s1", "stale", "refresh1", expiresAtEpochMs = Long.MAX_VALUE))
        routes.sequence(
            "/api/v1/auth/me",
            MockResponse().setResponseCode(401).setBody("""{"status":401,"detail":"session expired"}"""),
            MockResponse().setBody(ME_JSON),
        )
        routes.on("/api/v1/auth/refresh") { MockResponse().setBody(tokenJson("fresh", "refresh2")) }
        val client = newClient()
        client.loadStoredCredentials()

        client.me()

        assertEquals(listOf("/api/v1/auth/me", "/api/v1/auth/refresh", "/api/v1/auth/me"), takeAll().map { it.path })
        assertEquals("fresh", client.currentCredentials()!!.accessToken)
        assertEquals(TOKEN, client.airlockDevice?.deviceToken)
    }

    @Test
    fun plain410WithoutAirlockHeaderIsNotRevocation() = runBlocking {
        pairedDevice()
        routes.any { MockResponse().setResponseCode(410).setBody("stream access is no longer allowed\n") }
        val client = newClient()
        client.loadStoredCredentials()

        client.httpClient.newCall(Request.Builder().url("$baseUrl/api/v1/items/x/subtitles/1").build()).execute().close()
        Thread.sleep(100)

        assertEquals(TOKEN, client.airlockDevice?.deviceToken)
        assertEquals(TOKEN, store.loadAirlockDevice(origin)?.deviceToken)
    }

    @Test
    fun forgetServerRetriesWhenAirlockCannotSave() = runBlocking {
        pairedDevice()
        routes.sequence(
            "/_airlock/device",
            MockResponse().setResponseCode(503).setBody("state storage unavailable"),
            MockResponse().setResponseCode(204),
        )
        val session = newSession()
        session.client.loadStoredCredentials()

        session.forgetServer()

        assertEquals(listOf(1_000L), sessionSleeps)
        assertEquals(listOf("DELETE /_airlock/device", "DELETE /_airlock/device"), takeAll().map { "${it.method} ${it.path}" })
        assertNull(store.loadAirlockDevice(origin))
    }

    @Test
    fun redeemHonoursRetryAfter() = runBlocking {
        routes.on("/_airlock/pair") { paired(pending = false) }
        routes.sequence(
            "/api/v1/auth/pair/redeem",
            MockResponse().setResponseCode(429).setHeader("Retry-After", "7").setBody("""{"status":429,"detail":"too many attempts"}"""),
            MockResponse().setBody(tokenJson("access1", "refresh1")),
        )
        routes.on("/api/v1/system/info") { MockResponse().setBody(SYSTEM_INFO_JSON) }
        routes.on("/api/v1/auth/me") { MockResponse().setBody(ME_JSON) }
        val session = newSession()
        session.client.setBaseUrl(baseUrl)

        session.pairWithCode("ABCDEFGH")

        assertEquals(listOf(7_000L), sessionSleeps)
        assertTrue(session.state.value is AuthState.Authenticated)
    }

    @Test
    fun deviceLimitKeepsCodeUsableForRetry() = runBlocking {
        routes.sequence(
            "/_airlock/pair",
            MockResponse().setResponseCode(403).setHeader("Content-Type", "application/json")
                .setBody("""{"error":"maximum admitted devices reached"}"""),
            paired(pending = true),
        )
        val session = newSession()
        session.client.setBaseUrl(baseUrl)

        try {
            session.pairWithCode("ABCD-EFGH")
            fail("expected AirlockDeviceLimit")
        } catch (e: LuneApiError.AirlockDeviceLimit) {
            assertTrue(e.message!!.contains("same code"))
        }
        assertNull(store.loadAirlockDevice(origin))

        session.pairWithCode("ABCD-EFGH") // a slot was freed on the phone
        assertTrue(session.state.value is AuthState.AwaitingAirlockApproval)
    }

    @Test
    fun labelFromThePhoneWinsOverDeviceName() = runBlocking {
        routes.on("/_airlock/pair") {
            MockResponse().setResponseCode(201)
                .setBody("""{"device_id":"dev1","device_token":"$TOKEN","label":"Grandma's TV","pending":true}""")
        }
        val session = newSession()
        session.client.setBaseUrl(baseUrl)

        session.pairWithCode("ABCDEFGH")

        assertEquals(AuthState.AwaitingAirlockApproval(baseUrl, "Grandma's TV"), session.state.value)
        assertEquals("Grandma's TV", store.loadAirlockDevice(origin)!!.label)
        val sent = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("Living Room TV", sent["device_name"]!!.jsonPrimitive.content)
    }

    @Test
    fun airlockTokenGoesToDeviceEndpointButNotPairEndpoint() = runBlocking {
        pairedDevice()
        routes.any { MockResponse().setResponseCode(204) }
        val client = newClient()
        client.loadStoredCredentials()
        client.httpClient.newCall(Request.Builder().url("$baseUrl/_airlock/device").delete().build()).execute().close()
        client.httpClient.newCall(Request.Builder().url("$baseUrl/_airlock/pair").post("{}".toRequestBody()).build()).execute().close()
        val reqs = takeAll()
        assertEquals(TOKEN, reqs[0].getHeader(Airlock.TOKEN_HEADER))
        assertNull(reqs[1].getHeader(Airlock.TOKEN_HEADER))
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) fail("timed out")
            Thread.sleep(10)
        }
    }

    /** Path-based MockWebServer dispatcher; unmatched paths answer with the stealth 404. */
    private class Routes : Dispatcher() {
        private val handlers = java.util.concurrent.ConcurrentHashMap<String, () -> MockResponse>()
        private val sequences = java.util.concurrent.ConcurrentHashMap<String, ConcurrentLinkedQueue<MockResponse>>()
        @Volatile private var fallback: (() -> MockResponse)? = null

        fun on(path: String, response: () -> MockResponse) {
            sequences.remove(path)
            handlers[path] = response
        }

        fun sequence(path: String, vararg responses: MockResponse) {
            handlers.remove(path)
            sequences[path] = ConcurrentLinkedQueue(responses.toList())
        }

        fun any(response: () -> MockResponse) {
            fallback = response
        }

        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.requestUrl?.encodedPath ?: ""
            sequences[path]?.let { queue ->
                // The last response repeats once the sequence runs out.
                val next = if (queue.size > 1) queue.poll() else queue.peek()
                if (next != null) return next
            }
            handlers[path]?.let { return it() }
            return fallback?.invoke() ?: MockResponse().setResponseCode(404).setBody("404 page not found\n")
        }
    }

    private fun revoked() = MockResponse().setResponseCode(410)
        .setHeader("Content-Type", "application/json")
        .setHeader(Airlock.AIRLOCK_ERROR_HEADER, "device_revoked")
        .setBody("""{"error":"device_revoked","detail":"this device was removed from the server; pair it again"}""")

    private fun pendingApproval() = MockResponse().setResponseCode(403)
        .setHeader("Content-Type", "application/json")
        .setHeader(Airlock.AIRLOCK_ERROR_HEADER, "pending_approval")
        .setBody("""{"error":"pending_approval","detail":"waiting for server admin approval"}""")

    /** A redeem failure: stable code in `X-Lune-Pair-Error`, human text in `detail`. */
    private fun pairError(status: Int, code: String, detail: String = "Something went wrong.") =
        MockResponse().setResponseCode(status)
            .setHeader("Content-Type", "application/problem+json")
            .setHeader(Airlock.PAIR_ERROR_HEADER, code)
            .setBody("""{"status":$status,"title":"Error","detail":"$detail"}""")

    private fun paired(pending: Boolean) = MockResponse().setResponseCode(201)
        .setBody("""{"device_id":"dev1","device_token":"$TOKEN","label":"Living Room TV","pending":$pending}""")

    private companion object {
        const val TOKEN = "airlock-device-token"
        const val SYSTEM_INFO_JSON = """{"brand":"Lune","version":"1.0.0"}"""
        const val USER_JSON = """{"id":"u1","username":"mum","display_name":"Mum"}"""
        const val ME_JSON = """{"user":$USER_JSON,"session":{"id":"s1"}}"""

        fun tokenJson(access: String, refresh: String) =
            """{"user":$USER_JSON,"session_id":"s1","access_token":"$access","refresh_token":"$refresh","expires_at":"2099-01-01T00:00:00Z"}"""
    }
}
