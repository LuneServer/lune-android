package dev.luneserver.lune.core.network.gate

import dev.luneserver.lune.core.network.models.GateDeviceCredential
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.util.Locale

/** Lune Airlock (`lune-gate`) wire constants and helpers shared by every client surface. */
object Airlock {
    const val TOKEN_HEADER = "X-Lune-Gate-Token"
    const val PAIR_PATH = "/_gate/pair"

    /** `/_gate/s/…` stream passes and `/_gate/pair` never need (or get) the device token. */
    private const val GATE_PATH_PREFIX = "/_gate/"

    const val PENDING_APPROVAL_ERROR = "pending_approval"

    /** `scheme://host:port`, lowercased, with the default port made explicit. */
    fun originOf(url: String): String? = url.toHttpUrlOrNull()?.let(::originOf)

    fun originOf(url: HttpUrl): String = "${url.scheme}://${url.host.lowercase(Locale.ROOT)}:${url.port}"

    /** Whether a request to [url] should carry [device]'s token. */
    fun shouldAttach(device: GateDeviceCredential?, url: HttpUrl): Boolean =
        device != null &&
            device.deviceToken.isNotBlank() &&
            originOf(url) == device.origin &&
            !url.encodedPath.startsWith(GATE_PATH_PREFIX)
}

/**
 * Pairing-code rules, matching `gate.NormalizePairingCode`: case-insensitive, and anything that
 * is not an ASCII letter or digit (spaces, dashes) is ignored.
 */
object AirlockCode {
    /** Server codes are `XXXX-XXXX` from `ABCDEFGHJKMNPQRSTUVWXYZ23456789`. */
    const val TYPICAL_LENGTH = 8
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 32

    fun normalize(raw: String): String = buildString {
        for (c in raw.trim().uppercase(Locale.ROOT)) {
            if (c in 'A'..'Z' || c in '0'..'9') append(c)
        }
    }

    fun isPlausible(raw: String): Boolean = normalize(raw).length in MIN_LENGTH..MAX_LENGTH

    /** `ABCD-EFGH` for display; shorter or longer codes are grouped in fours. */
    fun format(raw: String): String = normalize(raw).chunked(4).joinToString("-")
}

/** Signals the gate interceptor raises from responses to token-bearing requests. */
enum class GateSignal {
    /** A plain (non-JSON) `404` came back: the device may have been revoked. Confirm before acting. */
    SUSPECT_REMOVED,
    /** `403 {"error":"pending_approval"}`: the device is waiting for admin approval. */
    PENDING_APPROVAL,
}

/**
 * Adds `X-Lune-Gate-Token` to every request for the paired origin (API, SSE, artwork, subtitles,
 * token refresh) and strips it everywhere else, so the token never leaves its server. Stream
 * passes (`/_gate/s/…`) are left untouched: they carry their own signature and must keep working
 * for players that cannot send headers.
 */
class AirlockInterceptor(
    private val device: () -> GateDeviceCredential?,
    private val onSignal: (GateSignal) -> Unit = {},
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val cred = device()
        val attach = Airlock.shouldAttach(cred, original.url)
        val request = original.newBuilder()
            .removeHeader(Airlock.TOKEN_HEADER)
            .apply { if (attach) header(Airlock.TOKEN_HEADER, cred!!.deviceToken) }
            .build()
        val response = chain.proceed(request)
        if (attach && original.tag(Quiet::class.java) == null) {
            when (response.code) {
                404 -> if (!isJson(response)) onSignal(GateSignal.SUSPECT_REMOVED)
                403 -> if (isPendingApproval(response)) onSignal(GateSignal.PENDING_APPROVAL)
            }
        }
        return response
    }

    /** Request tag for the client's own admission checks, which interpret the response themselves. */
    object Quiet

    private fun isJson(response: Response): Boolean =
        response.header("Content-Type")?.contains("json", ignoreCase = true) == true

    private fun isPendingApproval(response: Response): Boolean {
        if (!isJson(response)) return false
        val peek = runCatching { response.peekBody(2048).string() }.getOrNull() ?: return false
        return peek.contains("\"${Airlock.PENDING_APPROVAL_ERROR}\"")
    }
}

/** Gentle polling while a paired device waits for admin approval. */
object AirlockPollSchedule {
    const val INITIAL_MS = 5_000L
    const val PENDING_MAX_MS = 10_000L
    const val NETWORK_MAX_MS = 30_000L

    /**
     * Delay before the next check: 5 s growing to 10 s while pending, and up to 30 s while the
     * server cannot be reached.
     */
    fun delayMs(pendingChecks: Int, consecutiveFailures: Int): Long {
        if (consecutiveFailures > 0) {
            val exp = (consecutiveFailures - 1).coerceAtMost(4)
            return (INITIAL_MS shl exp).coerceAtMost(NETWORK_MAX_MS)
        }
        val grown = INITIAL_MS + pendingChecks.coerceAtLeast(0) * 1_250L
        return grown.coerceAtMost(PENDING_MAX_MS)
    }
}
