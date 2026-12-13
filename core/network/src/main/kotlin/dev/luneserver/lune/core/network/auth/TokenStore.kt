package dev.luneserver.lune.core.network.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dev.luneserver.lune.core.network.models.StoredCredentials
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface TokenStore {
    suspend fun load(): StoredCredentials?
    suspend fun save(credentials: StoredCredentials)
    suspend fun clear()
    suspend fun loadServerUrl(): String?
    suspend fun saveServerUrl(url: String)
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

    companion object {
        private const val PREFS_NAME = "lune_secure_credentials"
        private const val PREFS_NAME_FALLBACK = "lune_credentials_fallback"
        private const val KEY_CREDENTIALS = "credentials_json"
        private const val KEY_SERVER_URL = "server_url"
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
}
