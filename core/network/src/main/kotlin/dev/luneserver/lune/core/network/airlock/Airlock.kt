package dev.luneserver.lune.core.network.airlock

import dev.luneserver.lune.core.network.models.AirlockDeviceCredential
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.util.Locale

/** Lune Airlock (`lune-airlock`) wire constants and helpers shared by every client surface. */
object Airlock {
    const val TOKEN_HEADER = "X-Lune-Airlock-Token"
    const val PAIR_PATH = "/_airlock/pair"

    /** `DELETE` with the token: removes this device at the Airlock (Forget Server). */
    const val DEVICE_PATH = "/_airlock/device"

    /** Signed, header-free stream passes. Never sent the token so playback cannot depend on it. */
    private const val STREAM_PASS_PREFIX = "/_airlock/s/"

    /** Machine-readable Airlock status on responses to token holders (`device_revoked`, `pending_approval`). */
    const val AIRLOCK_ERROR_HEADER = "X-Lune-Airlock-Error"

    /** Stable one-code sign-in failure code on `POST /api/v1/auth/pair/redeem`. */
    const val PAIR_ERROR_HEADER = "X-Lune-Pair-Error"

    /** `403` + `X-Lune-Airlock-Error: pending_approval`: paired, waiting for the server owner. */
    const val PENDING_APPROVAL_ERROR = "pending_approval"

    /** `410` + `X-Lune-Airlock-Error: device_revoked`: the Airlock removed this device. */
    const val DEVICE_REVOKED_ERROR = "device_revoked"

    /** `scheme://host:port`, lowercased, with the default port made explicit. */
    fun originOf(url: String): String? = url.toHttpUrlOrNull()?.let(::originOf)

    fun originOf(url: HttpUrl): String = "${url.scheme}://${url.host.lowercase(Locale.ROOT)}:${url.port}"

    /** Whether a request to [url] should carry [device]'s token. */
    fun shouldAttach(device: AirlockDeviceCredential?, url: HttpUrl): Boolean =
        device != null &&
            device.deviceToken.isNotBlank() &&
            originOf(url) == device.origin &&
            !url.encodedPath.startsWith(STREAM_PASS_PREFIX) &&
            url.encodedPath != PAIR_PATH &&
            !url.encodedPath.startsWith("$PAIR_PATH/")

    /**
     * The Airlock's `410` device revocation. Keyed on the header (or the Airlock's `error` body field):
     * Lune's own stream authorisation also answers `410`, which is not a revocation.
     */
    fun isDeviceRevoked(response: Response): Boolean =
        response.code == 410 && airlockErrorIs(response, DEVICE_REVOKED_ERROR)

    fun isDeviceRevoked(status: Int, airlockErrorHeader: String?, body: String): Boolean =
        status == 410 && airlockErrorIs(airlockErrorHeader, body, DEVICE_REVOKED_ERROR)

    fun isPendingApproval(response: Response): Boolean =
        response.code == 403 && airlockErrorIs(response, PENDING_APPROVAL_ERROR)

    fun isPendingApproval(status: Int, airlockErrorHeader: String?, body: String): Boolean =
        status == 403 && airlockErrorIs(airlockErrorHeader, body, PENDING_APPROVAL_ERROR)

    private fun airlockErrorIs(response: Response, error: String): Boolean {
        if (response.header(AIRLOCK_ERROR_HEADER)?.trim().equals(error, ignoreCase = true)) return true
        if (response.header("Content-Type")?.contains("json", ignoreCase = true) != true) return false
        val peek = runCatching { response.peekBody(2048).string() }.getOrNull() ?: return false
        return bodyErrorIs(peek, error)
    }

    private fun airlockErrorIs(header: String?, body: String, error: String): Boolean =
        header?.trim().equals(error, ignoreCase = true) || bodyErrorIs(body, error)

    /** The Airlock's `{"error":"…"}` body (the fallback the contract allows when the header is missing). */
    private fun bodyErrorIs(body: String, error: String): Boolean =
        Regex("\"error\"\\s*:\\s*\"${Regex.escape(error)}\"").containsMatchIn(body)
}

/**
 * Pairing-code rules, matching `airlock.NormalizePairingCode`: case-insensitive, and anything that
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

/** Signals the Airlock interceptor raises from responses to token-bearing requests. */
enum class AirlockSignal {
    /** `410` + `X-Lune-Airlock-Error: device_revoked`: definitive, the device was removed. */
    DEVICE_REVOKED,
    /**
     * A plain (non-JSON) `404` came back: an unknown token (e.g. server data reset) or just a
     * missing resource. Confirm on a core endpoint before acting.
     */
    SUSPECT_REMOVED,
    /** `403` + `X-Lune-Airlock-Error: pending_approval`: the device is waiting for admin approval. */
    PENDING_APPROVAL,
}

/**
 * Adds `X-Lune-Airlock-Token` to every request for the paired origin (API, SSE, artwork, subtitles,
 * token refresh) and strips it everywhere else, so the token never leaves its server. Stream
 * passes (`/_airlock/s/…`) are left untouched: they carry their own signature and must keep working
 * for players that cannot send headers.
 */
class AirlockInterceptor(
    private val device: () -> AirlockDeviceCredential?,
    /** Called with the credential the response was about, so a re-paired token is never cleared. */
    private val onSignal: (AirlockSignal, AirlockDeviceCredential) -> Unit = { _, _ -> },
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
        if (attach) {
            // Revocation is definitive, so it is acted on even for the client's own checks.
            if (Airlock.isDeviceRevoked(response)) {
                onSignal(AirlockSignal.DEVICE_REVOKED, cred!!)
            } else if (original.tag(Quiet::class.java) == null) {
                when (response.code) {
                    404 -> if (!isJson(response)) onSignal(AirlockSignal.SUSPECT_REMOVED, cred!!)
                    403 -> if (Airlock.isPendingApproval(response)) onSignal(AirlockSignal.PENDING_APPROVAL, cred!!)
                }
            }
        }
        return response
    }

    /** Request tag for the client's own admission checks, which interpret the response themselves. */
    object Quiet

    private fun isJson(response: Response): Boolean =
        response.header("Content-Type")?.contains("json", ignoreCase = true) == true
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
