package dev.luneserver.lune.core.network.client

import dev.luneserver.lune.core.network.airlock.Airlock
import dev.luneserver.lune.core.network.models.ProfileSwitchRequirement
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A profile PIN / owner-approval challenge from `X-Lune-Profile-Auth-Error`. */
enum class ProfileAuthChallenge(val wireValue: String) {
    PIN_REQUIRED("pin_required"),
    INVALID_PIN("invalid_pin"),
    OWNER_PIN_REQUIRED("owner_pin_required"),
    OWNER_PASSWORD_REQUIRED("owner_password_required"),
    INVALID_OWNER_PASSWORD("invalid_owner_password"),
    CURRENT_PIN_REQUIRED("current_pin_required"),
    INVALID_CURRENT_PASSWORD("invalid_current_password");

    /** The prompt a switch needs next, when this challenge asks for one. */
    val switchRequirement: ProfileSwitchRequirement?
        get() = when (this) {
            PIN_REQUIRED -> ProfileSwitchRequirement.PIN
            OWNER_PIN_REQUIRED -> ProfileSwitchRequirement.OWNER_PIN
            OWNER_PASSWORD_REQUIRED -> ProfileSwitchRequirement.OWNER_PASSWORD
            else -> null
        }

    companion object {
        /** Parses the header; an unknown non-empty value means the PIN was wrong. */
        fun fromHeader(raw: String?): ProfileAuthChallenge? {
            val v = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
            return entries.firstOrNull { it.wireValue == v } ?: INVALID_PIN
        }
    }
}

sealed class LuneApiError(message: String, val httpStatus: Int? = null) : Exception(message) {
    /** The PIN / owner challenge carried by this error, if any. */
    val profileAuthChallenge: ProfileAuthChallenge?
        get() = (this as? ProfileAuth)?.challenge

    /** The server asked for (or rejected) a PIN. */
    val isPinChallenge: Boolean
        get() = this is PinRequired || (this is ProfileAuth && (challenge == ProfileAuthChallenge.PIN_REQUIRED || challenge == ProfileAuthChallenge.OWNER_PIN_REQUIRED))

    class InvalidServerUrl(raw: String) : LuneApiError("Invalid server URL: $raw")
    class NotLuneServer(brand: String) : LuneApiError("Server is not a Lune instance (brand=$brand)")
    class Unauthenticated : LuneApiError("Not signed in", 401)
    class TotpRequired : LuneApiError("Two-factor authentication code required", 401)
    class AuthorizationPending : LuneApiError("Waiting for approval", 428)
    class SlowDown : LuneApiError("Polling too fast", 429)
    class ExpiredToken : LuneApiError("Pairing code expired", 410)
    class AccessDenied : LuneApiError("Sign-in was denied", 403)
    /** Older servers without `X-Lune-Profile-Auth-Error`: `X-Lune-PIN-Required: true`. */
    class PinRequired(detail: String) : LuneApiError(detail, 401)
    class ProfileAuth(val challenge: ProfileAuthChallenge, detail: String) : LuneApiError(detail, 401)
    class HttpError(status: Int, val code: String?, message: String) : LuneApiError(message, status)
    class NetworkError(cause: Throwable) : LuneApiError(cause.message ?: "Network error")

    // ── Lune Airlock (lune-airlock) ──────────────────────────────────────────
    /**
     * `POST /_airlock/pair` → 404: wrong, expired (10 min), already used, or this network is locked out
     * for 10 minutes after 10 wrong codes. The Airlock makes these indistinguishable on purpose.
     */
    class AirlockCodeRejected : LuneApiError(
        "That code didn’t work. Check it, or get a new one on your phone: codes last 10 minutes and work once. After several wrong tries, wait 10 minutes.",
        404,
    )
    /** `POST /_airlock/pair` → 403: device limit. The code is not used up, so it can be retried. */
    class AirlockDeviceLimit : LuneApiError(
        "This account has reached its device limit. Remove an old device in Lune on your phone, then try this same code again.",
        403,
    )
    /** `POST /_airlock/pair` → 503: the Airlock could not save the new device. */
    class AirlockUnavailable : LuneApiError("The server couldn’t add this TV right now. Try again in a moment.", 503)
    /** `403` + `X-Lune-Airlock-Error: pending_approval`: paired, waiting for the server admin. */
    class AirlockPendingApproval : LuneApiError("Waiting for the server owner to approve this TV.", 403)
    /** `410` + `X-Lune-Airlock-Error: device_revoked`: the Airlock removed this device. */
    class AirlockDeviceRevoked : LuneApiError("This TV was removed from the server. Pair it again with a new code.", 410)
    /** Redeem `X-Lune-Pair-Error: pair_ticket_invalid` (400): unknown, expired or already used. */
    class PairTicketInvalid : LuneApiError("That pairing code can’t sign you in anymore.", 400)
    /** Redeem `X-Lune-Pair-Error: pair_ticket_wrong_device` (403): another device used this code. */
    class PairTicketWrongDevice : LuneApiError("That pairing code was used by another device.", 403)
    /** Redeem `X-Lune-Pair-Error: account_disabled` (403). */
    class AccountDisabled(detail: String) : LuneApiError(detail.ifBlank { "This account is disabled." }, 403)
    /** `429`: honour [retryAfterSeconds] before trying again. */
    class RateLimited(val retryAfterSeconds: Long?) : LuneApiError(
        if (retryAfterSeconds != null) "Too many attempts. Try again in $retryAfterSeconds seconds." else "Too many attempts. Try again shortly.",
        429,
    )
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
            profileAuthHeader: String? = null,
            pinRequiredHeader: Boolean = false,
            retryAfterHeader: String? = null,
            airlockErrorHeader: String? = null,
            pairErrorHeader: String? = null,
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
                        return AccessDenied()
                    }
                }
                when (code?.lowercase()) {
                    "authorization_pending" -> return AuthorizationPending()
                    "slow_down" -> return SlowDown()
                    "expired_token" -> return ExpiredToken()
                    "access_denied" -> return AccessDenied()
                }
            }
            // Airlock statuses first (header, or the Airlock's `error` body field): they are never about the session.
            if (Airlock.isPendingApproval(status, airlockErrorHeader, body)) return AirlockPendingApproval()
            if (Airlock.isDeviceRevoked(status, airlockErrorHeader, body)) return AirlockDeviceRevoked()
            when (pairErrorHeader?.trim()?.lowercase()) {
                "pair_ticket_invalid" -> return PairTicketInvalid()
                "pair_ticket_wrong_device" -> return PairTicketWrongDevice()
                "account_disabled" -> return AccountDisabled(env?.detail.orEmpty())
            }
            if (status == 429) return RateLimited(retryAfterHeader?.trim()?.toLongOrNull()?.coerceAtLeast(0))
            if (status == 401) {
                ProfileAuthChallenge.fromHeader(profileAuthHeader)?.let { return ProfileAuth(it, msg) }
                if (pinRequiredHeader) return PinRequired(msg)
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
