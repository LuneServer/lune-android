package dev.luneserver.lune.core.network

import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.auth.AuthState
import dev.luneserver.lune.core.network.auth.InMemoryTokenStore
import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.gate.Airlock
import dev.luneserver.lune.core.network.gate.AirlockCode
import dev.luneserver.lune.core.network.gate.AirlockPollSchedule
import dev.luneserver.lune.core.network.models.GateAdmission
import dev.luneserver.lune.core.network.models.GateDeviceCredential
import dev.luneserver.lune.core.network.models.StoredCredentials
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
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

    private fun newSession(client: LuneClient = newClient()) =
        AuthSession(client, gateDeviceNameProvider = { "Living Room TV" })

    private suspend fun pairedDevice(token: String = TOKEN, pendingCode: String? = null) =
        GateDeviceCredential(origin, "dev1", token, "Living Room TV", pendingSignInCode = pendingCode)
            .also { store.saveGateDevice(it) }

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
    fun pendingApprovalBodyMapsToTypedError() {
        val e = LuneApiError.fromHttp(403, """{"error":"pending_approval","detail":"waiting for server admin approval"}""")
        assertTrue(e is LuneApiError.GatePendingApproval)
    }

    // ── Header injection ────────────────────────────────────────────────────

    @Test
    fun gateTokenReachesApiImagesAndEventStreamsButNotStreamPasses() = runBlocking {
        pairedDevice()
        val client = newClient()
        client.loadStoredCredentials()
        routes.any { MockResponse().setResponseCode(200).setBody("{}") }

        // Coil and the SSE streams build their clients from httpClient.newBuilder().
        val derived = client.httpClient.newBuilder().build()
        derived.newCall(Request.Builder().url("$baseUrl/api/v1/items/abc/image?kind=poster").build()).execute().close()
        derived.newCall(Request.Builder().url("$baseUrl/api/v1/events").build()).execute().close()
        client.httpClient.newCall(Request.Builder().url("$baseUrl/_gate/s/dev1.9999999999.mac/stream/hls/tok/main.m3u8").build()).execute().close()

        val reqs = takeAll()
        assertEquals(TOKEN, reqs[0].getHeader(Airlock.TOKEN_HEADER))
        assertEquals(TOKEN, reqs[1].getHeader(Airlock.TOKEN_HEADER))
        assertNull("stream passes must not depend on the header", reqs[2].getHeader(Airlock.TOKEN_HEADER))
    }

    @Test
    fun gateTokenNeverLeavesItsOrigin() = runBlocking {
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
    fun tokenRefreshAndApiCallsCarryGateToken() = runBlocking {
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
        routes.on("/_gate/pair") {
            MockResponse().setResponseCode(201)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"device_id":"dev9","device_token":"tok9","label":"Living Room TV","pending":false}""")
        }
        val client = newClient()

        val res = client.gatePair("ABCDEFGH", "Living Room TV")

        assertEquals("tok9", res.deviceToken)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertTrue(req.getHeader("Content-Type")!!.startsWith("application/json"))
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals("ABCDEFGH", body["code"]!!.jsonPrimitive.content)
        assertEquals("Living Room TV", body["device_name"]!!.jsonPrimitive.content)
        val stored = store.loadGateDevice(origin)!!
        assertEquals("tok9", stored.deviceToken)
        assertEquals("ABCDEFGH", stored.pendingSignInCode)
        assertEquals(stored, client.gateDevice)
    }

    @Test
    fun pairFailuresMapToFriendlyErrors() = runBlocking {
        val client = newClient()
        val cases = listOf(
            MockResponse().setResponseCode(404).setBody("404 page not found\n") to LuneApiError.GateCodeRejected::class,
            MockResponse().setResponseCode(403).setHeader("Content-Type", "application/json")
                .setBody("""{"error":"maximum admitted devices reached"}""") to LuneApiError.GateDeviceLimit::class,
            MockResponse().setResponseCode(503).setBody("state storage unavailable") to LuneApiError.GateUnavailable::class,
        )
        for ((response, expected) in cases) {
            routes.on("/_gate/pair") { response }
            try {
                client.gatePair("ABCDEFGH", "TV")
                fail("expected $expected")
            } catch (e: LuneApiError) {
                assertEquals(expected, e::class)
            }
        }
        assertNull(store.loadGateDevice(origin))
    }

    @Test
    fun oneCodePairAndRedeemSignsInWithoutPassword() = runBlocking {
        routes.on("/_gate/pair") {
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
        assertNull("code is dropped after sign-in", store.loadGateDevice(origin)!!.pendingSignInCode)

        val redeem = takeAll().first { it.path == "/api/v1/auth/pair/redeem" }
        assertEquals(TOKEN, redeem.getHeader(Airlock.TOKEN_HEADER))
        val body = Json.parseToJsonElement(redeem.body.readUtf8()).jsonObject
        assertEquals("ABCDEFGH", body["code"]!!.jsonPrimitive.content)
        assertEquals("app", body["client_kind"]!!.jsonPrimitive.content)
        assertEquals("Living Room TV", body["client_name"]!!.jsonPrimitive.content)
    }

    @Test
    fun failedRedeemFallsBackToSignInAndKeepsGateToken() = runBlocking {
        routes.on("/_gate/pair") {
            MockResponse().setResponseCode(201).setBody("""{"device_id":"dev1","device_token":"$TOKEN","pending":false}""")
        }
        routes.on("/api/v1/auth/pair/redeem") {
            MockResponse().setResponseCode(401).setBody("""{"status":401,"detail":"invalid username or password"}""")
        }
        routes.on("/api/v1/system/info") { MockResponse().setBody(SYSTEM_INFO_JSON) }
        val session = newSession()
        session.client.setBaseUrl(baseUrl)

        session.pairWithCode("ABCD-EFGH")

        val state = session.state.value as AuthState.NeedsAuth
        assertNotNull(state.notice)
        assertEquals(TOKEN, store.loadGateDevice(origin)!!.deviceToken)
        assertNull(session.client.currentCredentials())
    }

    // ── Pending approval ────────────────────────────────────────────────────

    @Test
    fun pendingDevicePollsGentlyThenSignsInAutomatically() = runBlocking {
        routes.on("/_gate/pair") {
            MockResponse().setResponseCode(201).setBody(
                """{"device_id":"dev1","device_token":"$TOKEN","label":"Living Room TV","pending":true,"message":"Device paired — waiting for server admin approval."}"""
            )
        }
        val pending = MockResponse().setResponseCode(403).setHeader("Content-Type", "application/json")
            .setBody("""{"error":"pending_approval","detail":"waiting for server admin approval"}""")
        routes.sequence(
            "/api/v1/system/info",
            pending, pending,
            MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST),
            MockResponse().setBody(SYSTEM_INFO_JSON),
        )
        routes.on("/api/v1/auth/pair/redeem") { MockResponse().setBody(tokenJson("access1", "refresh1")) }
        routes.on("/api/v1/auth/me") { MockResponse().setBody(ME_JSON) }
        val session = newSession()
        session.client.setBaseUrl(baseUrl)

        session.pairWithCode("ABCDEFGH")
        assertEquals(AuthState.AwaitingGateApproval(baseUrl, "Living Room TV"), session.state.value)
        assertTrue(store.loadGateDevice(origin)!!.pending)

        val sleeps = mutableListOf<Long>()
        session.awaitGateApproval(sleep = { sleeps += it })

        assertEquals(listOf(5_000L, 6_250L, 7_500L, 5_000L), sleeps)
        assertTrue(session.state.value is AuthState.Authenticated)
        val device = store.loadGateDevice(origin)!!
        assertTrue(!device.pending)
        assertNull(device.pendingSignInCode)
    }

    @Test
    fun rejectedWhilePendingReturnsToPairing() = runBlocking {
        pairedDevice(pendingCode = "ABCDEFGH")
        routes.on("/api/v1/system/info") { MockResponse().setResponseCode(404).setBody("404 page not found\n") }
        val session = newSession()
        session.client.loadStoredCredentials()

        session.awaitGateApproval(sleep = {})

        assertEquals(AuthState.NeedsGatePairing(baseUrl, deviceRemoved = true), session.state.value)
        assertNull(store.loadGateDevice(origin))
    }

    // ── Removal vs network failure ──────────────────────────────────────────

    @Test
    fun revokedDeviceGoesBackToPairingOnLaunch() = runBlocking {
        pairedDevice()
        store.save(StoredCredentials(baseUrl, "s1", "access", "refresh", expiresAtEpochMs = Long.MAX_VALUE))
        routes.any { MockResponse().setResponseCode(404).setBody("404 page not found\n") }
        val session = newSession()

        session.bootstrap()

        assertEquals(AuthState.NeedsGatePairing(baseUrl, deviceRemoved = true), session.state.value)
        assertNull(store.loadGateDevice(origin))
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
        assertEquals(TOKEN, store.loadGateDevice(Airlock.originOf(url)!!)!!.deviceToken)
    }

    @Test
    fun unknownServerBehindGateAsksForPairingCode() = runBlocking {
        routes.any { MockResponse().setResponseCode(404).setBody("404 page not found\n") }
        val session = newSession()

        val state = session.connectServer(baseUrl)

        assertEquals(AuthState.NeedsGatePairing(baseUrl, deviceRemoved = false), state)
    }

    @Test
    fun stray404IsConfirmedOnCoreEndpointBeforeRemoval() = runBlocking {
        pairedDevice()
        val client = newClient()
        client.loadStoredCredentials()
        val removed = CompletableDeferred<Unit>()
        client.onGateDeviceRemoved = { removed.complete(Unit) }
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
        assertEquals(TOKEN, client.gateDevice?.deviceToken)

        // Repeated 404s inside the debounce window do not hammer the server.
        client.httpClient.newCall(Request.Builder().url("$baseUrl/api/v1/items/x/image").build()).execute().close()
        Thread.sleep(100)
        assertEquals(1, infoProbes.size)

        // Now the device really is revoked: everything 404s, including the core endpoint.
        clockMs += LuneClient.GATE_PROBE_MIN_INTERVAL_MS
        routes.on("/api/v1/system/info") { MockResponse().setResponseCode(404).setBody("404 page not found\n") }
        client.httpClient.newCall(Request.Builder().url("$baseUrl/api/v1/items/x/image").build()).execute().close()
        withTimeout(5_000) { removed.await() }
        assertNull(client.gateDevice)
        assertNull(store.loadGateDevice(origin))
    }

    @Test
    fun admissionCheckDistinguishesStates() = runBlocking {
        pairedDevice()
        val client = newClient()
        client.loadStoredCredentials()
        routes.sequence(
            "/api/v1/system/info",
            MockResponse().setBody(SYSTEM_INFO_JSON),
            MockResponse().setResponseCode(403).setHeader("Content-Type", "application/json")
                .setBody("""{"error":"pending_approval","detail":"waiting for server admin approval"}"""),
            MockResponse().setResponseCode(404).setBody("404 page not found\n"),
            MockResponse().setResponseCode(502),
            MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST),
        )
        assertEquals(GateAdmission.ADMITTED, client.gateAdmission())
        assertEquals(GateAdmission.PENDING, client.gateAdmission())
        assertEquals(GateAdmission.REJECTED, client.gateAdmission())
        assertEquals(GateAdmission.UNKNOWN, client.gateAdmission())
        try {
            client.gateAdmission()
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
        assertEquals(TOKEN, store.loadGateDevice(origin)!!.deviceToken)

        session.forgetServer()
        assertNull(store.loadGateDevice(origin))
        assertEquals(AuthState.NeedsServer(""), session.state.value)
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

    private companion object {
        const val TOKEN = "gate-device-token"
        const val SYSTEM_INFO_JSON = """{"brand":"Lune","version":"1.0.0"}"""
        const val USER_JSON = """{"id":"u1","username":"mum","display_name":"Mum"}"""
        const val ME_JSON = """{"user":$USER_JSON,"session":{"id":"s1"}}"""

        fun tokenJson(access: String, refresh: String) =
            """{"user":$USER_JSON,"session_id":"s1","access_token":"$access","refresh_token":"$refresh","expires_at":"2099-01-01T00:00:00Z"}"""
    }
}
