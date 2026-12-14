package dev.luneserver.lune.core.network.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dev.luneserver.lune.core.network.models.GateDeviceCredential
import dev.luneserver.lune.core.network.models.StoredCredentials
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface TokenStore {
    suspend fun load(): StoredCredentials?
    suspend fun save(credentials: StoredCredentials)
    suspend fun clear()
    suspend fun loadServerUrl(): String?
    suspend fun saveServerUrl(url: String)

    /** Airlock device token for [origin] (`scheme://host:port`). Survives [clear] (sign-out). */
    suspend fun loadGateDevice(origin: String): GateDeviceCredential?
    suspend fun saveGateDevice(device: GateDeviceCredential)
    suspend fun clearGateDevice(origin: String)
}

class EncryptedTokenStore(context: Context) : TokenStore {
    private val json = Json { ignoreUnknownKeys = true }

    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse {
        // Fallback on TV emulators/devices without hardware Keystore backing.
        context.getSharedPreferences(PREFS_NAME_FALLBACK, Context.MODE_PRIVATE)
    }

    override suspend fun load(): StoredCredentials? {
        val raw = prefs.getString(KEY_CREDENTIALS, null) ?: return null
        return runCatching { json.decodeFromString<StoredCredentials>(raw) }.getOrNull()
    }

    override suspend fun save(credentials: StoredCredentials) {
        prefs.edit()
            .putString(KEY_CREDENTIALS, json.encodeToString(credentials))
            .putString(KEY_SERVER_URL, credentials.serverUrl)
            .apply()
    }

    override suspend fun clear() {
        prefs.edit().remove(KEY_CREDENTIALS).apply()
    }

    override suspend fun loadServerUrl(): String? = prefs.getString(KEY_SERVER_URL, null)

    override suspend fun saveServerUrl(url: String) {
        prefs.edit().putString(KEY_SERVER_URL, url).apply()
    }

    override suspend fun loadGateDevice(origin: String): GateDeviceCredential? {
        val raw = prefs.getString(gateKey(origin), null) ?: return null
        return runCatching { json.decodeFromString<GateDeviceCredential>(raw) }.getOrNull()
            ?.takeIf { it.origin == origin }
    }

    override suspend fun saveGateDevice(device: GateDeviceCredential) {
        // commit(): the token is minted once and the pairing code is single-use, so it must not be lost.
        prefs.edit().putString(gateKey(device.origin), json.encodeToString(device)).commit()
    }

    override suspend fun clearGateDevice(origin: String) {
        prefs.edit().remove(gateKey(origin)).commit()
    }

    private fun gateKey(origin: String) = KEY_GATE_PREFIX + origin

    companion object {
        private const val PREFS_NAME = "lune_secure_credentials"
        private const val PREFS_NAME_FALLBACK = "lune_credentials_fallback"
        private const val KEY_CREDENTIALS = "credentials_json"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_GATE_PREFIX = "gate_device::"
    }
}

class InMemoryTokenStore : TokenStore {
    private var credentials: StoredCredentials? = null
    private var serverUrl: String? = null

    override suspend fun load(): StoredCredentials? = credentials
    override suspend fun save(credentials: StoredCredentials) {
        this.credentials = credentials
        this.serverUrl = credentials.serverUrl
    }
    override suspend fun clear() {
        credentials = null
    }
    override suspend fun loadServerUrl(): String? = serverUrl
    override suspend fun saveServerUrl(url: String) {
        serverUrl = url
    }

    private val gateDevices = mutableMapOf<String, GateDeviceCredential>()

    override suspend fun loadGateDevice(origin: String): GateDeviceCredential? = gateDevices[origin]
    override suspend fun saveGateDevice(device: GateDeviceCredential) {
        gateDevices[device.origin] = device
    }
    override suspend fun clearGateDevice(origin: String) {
        gateDevices.remove(origin)
    }
}
