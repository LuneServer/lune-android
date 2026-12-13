package dev.luneserver.lune.core.network.client

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

sealed class LuneApiError(message: String, val httpStatus: Int? = null) : Exception(message) {
    class InvalidServerUrl(raw: String) : LuneApiError("Invalid server URL: $raw")
    class NotLuneServer(brand: String) : LuneApiError("Server is not a Lune instance (brand=$brand)")
    class Unauthenticated : LuneApiError("Not signed in", 401)
    class TotpRequired : LuneApiError("Two-factor authentication code required", 401)
    class AuthorizationPending : LuneApiError("Waiting for approval", 428)
    class SlowDown : LuneApiError("Polling too fast", 429)
    class ExpiredToken : LuneApiError("Pairing code expired", 410)
    class HttpError(status: Int, val code: String?, message: String) : LuneApiError(message, status)
    class NetworkError(cause: Throwable) : LuneApiError(cause.message ?: "Network error")
    class DecodingError(detail: String) : LuneApiError("Failed to parse server response: $detail")

    companion object {
        @Serializable
        private data class ErrorEnvelope(
            val error: String? = null,
            val code: String? = null,
            val title: String? = null,
            val detail: String? = null,
            val message: String? = null,
        )

        private val lenientJson = Json { ignoreUnknownKeys = true }

        fun fromHttp(
            status: Int,
            body: String,
            isDeviceTokenPoll: Boolean = false,
            totpRequiredHeader: Boolean = false,
        ): LuneApiError {
            val env = runCatching { lenientJson.decodeFromString<ErrorEnvelope>(body) }.getOrNull()
            val code = env?.code ?: env?.error
            val msg = env?.detail?.takeIf { it.isNotBlank() }
                ?: env?.message?.takeIf { it.isNotBlank() }
                ?: env?.title?.takeIf { it.isNotBlank() }
                ?: env?.error?.takeIf { it.isNotBlank() }
                ?: "HTTP $status"

            if (isDeviceTokenPoll) {
                when (status) {
                    428 -> return AuthorizationPending()
                    410 -> return ExpiredToken()
                    429 -> return SlowDown()
                    403 -> if (msg.contains("access_denied", ignoreCase = true) || code.equals("access_denied", ignoreCase = true)) {
                        return ExpiredToken()
                    }
                }
                when (code?.lowercase()) {
                    "authorization_pending" -> return AuthorizationPending()
                    "slow_down" -> return SlowDown()
                    "expired_token", "access_denied" -> return ExpiredToken()
                }
            }
            if (totpRequiredHeader ||
                code.equals("totp_required", ignoreCase = true) ||
                msg.contains("totp", ignoreCase = true) ||
                msg.contains("two-factor", ignoreCase = true)
            ) {
                return TotpRequired()
            }
            return HttpError(status, code, msg)
        }
    }
}
