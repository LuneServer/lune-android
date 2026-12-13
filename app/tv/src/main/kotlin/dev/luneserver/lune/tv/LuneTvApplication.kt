package dev.luneserver.lune.tv

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.auth.EncryptedTokenStore
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.ui.components.LuneArtworkContext
import dev.luneserver.lune.core.ui.components.buildLuneImageLoader
import dev.luneserver.lune.core.ui.tokens.LuneAppearance
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LuneTvApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
    }
}

class AppContainer(context: Context) {
    private val prefs = context.getSharedPreferences("lune_tv_settings", Context.MODE_PRIVATE)

    val tokenStore = EncryptedTokenStore(context)
    val client = LuneClient(initialBaseUrl = "http://localhost:5863", tokenStore = tokenStore)
    val authSession = AuthSession(client)
    val imageLoader: ImageLoader = buildLuneImageLoader(context, client)
    val artworkContext = LuneArtworkContext(
        resolveUrl = { client.resolveUrl(it) },
        imageLoader = imageLoader,
    )

    private val _appearance = MutableStateFlow(
        LuneAppearance.fromStored(prefs.getString(KEY_APPEARANCE, null))
    )
    val appearance: StateFlow<LuneAppearance> = _appearance.asStateFlow()

    fun setAppearance(value: LuneAppearance) {
        prefs.edit().putString(KEY_APPEARANCE, value.wireValue).apply()
        _appearance.value = value
    }

    companion object {
        private const val KEY_APPEARANCE = "lune_tv_appearance"
    }
}
