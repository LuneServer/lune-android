package dev.luneserver.lune.core.network.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `POST {base}/_gate/pair` (JSON). */
@Serializable
data class GatePairRequest(
    val code: String,
    @SerialName("device_name") val deviceName: String,
)

/** `201` from `POST /_gate/pair`. [pending] means an admin must approve the device first. */
@Serializable
data class GatePairResponse(
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_token") val deviceToken: String,
    val label: String = "",
    val pending: Boolean = false,
    val message: String? = null,
)

/** `POST /api/v1/auth/pair/redeem`: the same pairing code, exchanged for a Lune session. */
@Serializable
data class PairRedeemRequest(
    val code: String,
    @SerialName("client_kind") val clientKind: String = "app",
    @SerialName("client_name") val clientName: String? = null,
)

/**
 * This device's Airlock admission for one server origin (`scheme://host:port`). A device
 * credential, not a user session: sign-out keeps it, forgetting the server removes it.
 */
@Serializable
data class GateDeviceCredential(
    val origin: String,
    val deviceId: String,
    val deviceToken: String,
    val label: String = "",
    val pending: Boolean = false,
    /** The pairing code, kept only until the one-code sign-in has been attempted. */
    val pendingSignInCode: String? = null,
    val pairedAtEpochMs: Long = 0L,
)

/** What `GET /api/v1/system/info` says about this device's admission. */
enum class GateAdmission {
    /** The request reached Lune (no gate, or an admitted device). */
    ADMITTED,
    /** `403 pending_approval`: paired, waiting for the server admin. */
    PENDING,
    /** `401 {"error":"device_revoked"}`: removed (admin, user disabled, self-forget, 400 idle days). */
    REVOKED,
    /** Stealth `404`: unknown token (never paired, or the server's gate data was reset). */
    REJECTED,
    /** Any other status (5xx, proxies): no conclusion. */
    UNKNOWN,
}
