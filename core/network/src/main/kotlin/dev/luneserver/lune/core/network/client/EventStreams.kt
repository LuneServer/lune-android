package dev.luneserver.lune.core.network.client

import dev.luneserver.lune.core.network.airlock.Airlock
import dev.luneserver.lune.core.network.models.ServerEvent
import dev.luneserver.lune.core.network.models.TogetherCloseReason
import dev.luneserver.lune.core.network.models.TogetherRoom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * A minimal Server-Sent Events parser that keeps the `event:` name. Feed it lines without their
 * terminator; a blank line dispatches the message.
 */
class SseMessageParser {
    data class Message(val event: String, val data: String)

    private var eventName = ""
    private val dataLines = mutableListOf<String>()

    fun feed(line: String): Message? {
        if (line.isEmpty()) {
            val message = if (dataLines.isEmpty()) null else Message(eventName.ifEmpty { "message" }, dataLines.joinToString("\n"))
            eventName = ""
            dataLines.clear()
            return message
        }
        if (line.startsWith(":")) return null
        val colon = line.indexOf(':')
        val field = if (colon >= 0) line.substring(0, colon) else line
        var value = if (colon >= 0) line.substring(colon + 1) else ""
        if (value.startsWith(" ")) value = value.substring(1)
        when (field) {
            "event" -> eventName = value
            "data" -> dataLines.add(value)
        }
        return null
    }
}

/** An update from `GET /api/v1/together/{id}/events`. */
sealed interface TogetherStreamEvent {
    /** The stream is open. */
    data object Connected : TogetherStreamEvent

    /** `together.state`: the full room snapshot. */
    data class State(val room: TogetherRoom) : TogetherStreamEvent

    /** `together.closed`: this membership's stream ended for good. */
    data class Closed(val reason: TogetherCloseReason) : TogetherStreamEvent

    /** The server refused the stream (403 not a member / 404 room gone). The stream finishes. */
    data class Refused(val status: Int) : TogetherStreamEvent

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        @Serializable
        private data class ClosedPayload(val reason: String? = null)

        /** Decodes one SSE message; null for unknown events or malformed payloads. */
        fun decode(message: SseMessageParser.Message): TogetherStreamEvent? = when (message.event) {
            "together.state" -> runCatching { json.decodeFromString(TogetherRoom.serializer(), message.data) }
                .getOrNull()?.let { State(it) }
            "together.closed" -> {
                val raw = runCatching { json.decodeFromString(ClosedPayload.serializer(), message.data) }.getOrNull()?.reason
                val reason = TogetherCloseReason.entries.firstOrNull { it.wireValue == raw }
                Closed(
                    if (reason == TogetherCloseReason.LEFT || reason == TogetherCloseReason.REMOVED || reason == TogetherCloseReason.REPLACED) {
                        reason
                    } else {
                        TogetherCloseReason.ROOM_ENDED
                    },
                )
            }
            else -> null
        }
    }
}

private sealed interface StreamOutcome {
    data object Finished : StreamOutcome
    data object Retry : StreamOutcome
    data object RetryWithRefresh : StreamOutcome
}

/**
 * Reconnecting stream over `GET /api/v1/events`. Stops cleanly on `404` (older servers) and after a
 * second `401`; otherwise backs off 1 s → 30 s between reconnects. Cancelling the collector tears down
 * the HTTP stream.
 */
fun LuneClient.eventStream(): Flow<ServerEvent> = flow {
    // Heartbeats arrive every 25 s; a 90 s read timeout catches silent Wi-Fi/NAT drops.
    val client = httpClient.newBuilder().readTimeout(90, TimeUnit.SECONDS).build()
    var backoffMs = 1_000L
    var forceRefresh = false
    while (currentCoroutineContext().isActive) {
        val outcome = try {
            val request = sseRequest("/api/v1/events", forceRefresh)
            val call = client.newCall(request)
            runCall(call) { response ->
                when {
                    response.code == 404 -> StreamOutcome.Finished
                    // 410 device_revoked: the Airlock removed this device; reconnecting cannot help.
                    Airlock.isDeviceRevoked(response) -> StreamOutcome.Finished
                    response.code == 401 -> if (forceRefresh) StreamOutcome.Finished else StreamOutcome.RetryWithRefresh
                    !response.isSuccessful -> StreamOutcome.Retry
                    else -> {
                        forceRefresh = false
                        backoffMs = 1_000L
                        val source = response.body?.source() ?: return@runCall StreamOutcome.Retry
                        while (currentCoroutineContext().isActive) {
                            val line = source.readUtf8Line() ?: break
                            ServerEvent.parseSseLine(line)?.let { emit(it) }
                        }
                        StreamOutcome.Retry
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: LuneApiError.Unauthenticated) {
            StreamOutcome.Finished
        } catch (_: LuneApiError.AirlockDeviceRevoked) {
            StreamOutcome.Finished
        } catch (_: Exception) {
            StreamOutcome.Retry
        }
        when (outcome) {
            StreamOutcome.Finished -> return@flow
            StreamOutcome.RetryWithRefresh -> { forceRefresh = true; continue }
            StreamOutcome.Retry -> Unit
        }
        delay(backoffMs)
        backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
    }
}.flowOn(Dispatchers.IO)

/**
 * The room's SSE stream (`GET /api/v1/together/{id}/events`), reconnecting after drops (1 s → 8 s).
 * Finishes after `together.closed`, a 403 / 404 refusal, or cancellation. A reconnect may miss
 * snapshots; the session's heartbeat ack (`seq`) spots that and refetches the room.
 */
fun LuneClient.togetherEvents(roomId: String): Flow<TogetherStreamEvent> = flow {
    // Keepalives arrive every 25 s; a silent 60 s means the connection is gone.
    val client = httpClient.newBuilder().readTimeout(60, TimeUnit.SECONDS).build()
    var backoffMs = 1_000L
    var forceRefresh = false
    var finished = false
    while (currentCoroutineContext().isActive && !finished) {
        val outcome = try {
            val request = sseRequest("/api/v1/together/${LuneClient.encodeSegment(roomId)}/events", forceRefresh)
            runCall(client.newCall(request)) { response ->
                if (Airlock.isDeviceRevoked(response)) {
                    emit(TogetherStreamEvent.Refused(response.code))
                    return@runCall StreamOutcome.Finished
                }
                if (response.code == 401 && !forceRefresh) return@runCall StreamOutcome.RetryWithRefresh
                forceRefresh = false
                if (response.code == 401 || response.code == 403 || response.code == 404) {
                    emit(TogetherStreamEvent.Refused(response.code))
                    return@runCall StreamOutcome.Finished
                }
                if (!response.isSuccessful) return@runCall StreamOutcome.Retry
                backoffMs = 1_000L
                emit(TogetherStreamEvent.Connected)
                val parser = SseMessageParser()
                val source = response.body?.source() ?: return@runCall StreamOutcome.Retry
                while (currentCoroutineContext().isActive) {
                    val line = source.readUtf8Line() ?: break
                    val message = parser.feed(line.removeSuffix("\r")) ?: continue
                    val event = TogetherStreamEvent.decode(message) ?: continue
                    emit(event)
                    if (event is TogetherStreamEvent.Closed) return@runCall StreamOutcome.Finished
                }
                StreamOutcome.Retry
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            StreamOutcome.Retry
        }
        when (outcome) {
            StreamOutcome.Finished -> finished = true
            StreamOutcome.RetryWithRefresh -> forceRefresh = true
            StreamOutcome.Retry -> {
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(8_000L)
            }
        }
    }
}.flowOn(Dispatchers.IO)

private suspend fun LuneClient.sseRequest(path: String, forceRefresh: Boolean): Request {
    val base = baseUrl.toHttpUrlOrNull() ?: throw LuneApiError.InvalidServerUrl(baseUrl)
    val token = validAccessToken(forceRefresh)
    return Request.Builder()
        .url(base.newBuilder().encodedPath(path).build())
        .get()
        .header("Authorization", "Bearer $token")
        .header("Accept", "text/event-stream")
        .header("Cache-Control", "no-cache")
        .build()
}

/** Executes a blocking call, cancelling it if the collecting coroutine is cancelled. */
private suspend fun <T> runCall(call: Call, block: suspend (okhttp3.Response) -> T): T {
    val job = currentCoroutineContext()[kotlinx.coroutines.Job]
    val handle = job?.invokeOnCompletion { call.cancel() }
    try {
        val response = try {
            call.execute()
        } catch (e: IOException) {
            if (job?.isCancelled == true) throw CancellationException("stream cancelled")
            throw e
        }
        return response.use { block(it) }
    } finally {
        handle?.dispose()
    }
}
