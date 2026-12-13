package dev.luneserver.lune.core.network.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class HealthStatus(
    val status: String,
    val version: String,
    @SerialName("edge_mode") val edgeMode: String = "",
    @SerialName("database_ok") val databaseOk: Boolean = true,
    @SerialName("uptime_seconds") val uptimeSeconds: Long = 0,
)

@Serializable
data class SystemInfo(
    val brand: String,
    val tagline: String = "",
    val version: String = "",
    @SerialName("edge_mode") val edgeMode: String = "",
    @SerialName("public_url") val publicUrl: String? = null,
    @SerialName("setup_required") val setupRequired: Boolean = false,
    @SerialName("requests_enabled") val requestsEnabled: Boolean = false,
    @SerialName("collections_enabled") val collectionsEnabled: Boolean = false,
    /** Watch Together is available; servers that predate it omit the flag (and its routes). */
    @SerialName("watch_together_enabled") val watchTogetherEnabled: Boolean = false,
    @Serializable(with = RatingSourceListSerializer::class)
    @SerialName("available_rating_sources") val availableRatingSources: List<RatingSource> = RatingSource.DefaultAvailableSources,
    @SerialName("auth_methods") val authMethods: List<String> = emptyList(),
    @SerialName("device_approval_lookup") val deviceApprovalLookup: Boolean = false,
) {
    /** Returns the canonical pairing origin URL (`publicUrl` if non-empty, otherwise fallback server URL). */
    fun canonicalPairingOrigin(fallbackServerUrl: String): String {
        val candidate = publicUrl?.trim()?.trimEnd('/')
        if (!candidate.isNullOrEmpty() && (candidate.startsWith("http://") || candidate.startsWith("https://"))) {
            return candidate
        }
        return fallbackServerUrl.trim().trimEnd('/')
    }
}
