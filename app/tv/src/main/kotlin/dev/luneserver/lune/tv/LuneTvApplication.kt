package dev.luneserver.lune.tv

import android.app.Application
import android.content.Context
import android.provider.Settings
import coil3.ImageLoader
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.auth.EncryptedTokenStore
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.ui.components.LuneArtworkContext
import dev.luneserver.lune.core.ui.components.buildLuneImageLoader
import dev.luneserver.lune.core.ui.tokens.LuneAppearance
import dev.luneserver.lune.tv.notifications.NotificationsStore
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import dev.luneserver.lune.tv.watchnext.WatchNextSync
import android.net.Uri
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
    // Airlock pairs this TV under its own name ("Living Room TV"), set in Android TV's Device Preferences.
    val authSession = AuthSession(client, airlockDeviceNameProvider = {
        runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }
            .getOrNull().orEmpty()
    })
    val notifications = NotificationsStore(client)
    val together = WatchTogetherCoordinator(client)
    val watchNext = WatchNextSync(context, client)
    val imageLoader: ImageLoader = buildLuneImageLoader(context, client)
    val artworkContext = LuneArtworkContext(
        resolveUrl = { client.resolveUrl(it) },
        resolveArtworkUrl = { pathOrUrl, widthBucket -> client.resolveArtworkUrl(pathOrUrl, widthBucket) },
        imageLoader = imageLoader,
    )

    init {
        // Leave any Watch Together room and drop per-account inbox state before the server
        // session ends (sign-out, server switch, profile switch).
        authSession.willEndServerSession = {
            together.resetForAccountChange()
            notifications.resetForAccountChange()
            watchNext.clear()
        }
    }

    // ── Deep links (Watch Next row): held until the signed-in shell can act on them ──
    private val _pendingDeepLink = MutableStateFlow<DeepLink?>(null)
    val pendingDeepLink: StateFlow<DeepLink?> = _pendingDeepLink.asStateFlow()

    fun handleDeepLink(uri: Uri?) {
        DeepLink.parse(uri)?.let { _pendingDeepLink.value = it }
    }

    fun consumeDeepLink(): DeepLink? = _pendingDeepLink.value.also { _pendingDeepLink.value = null }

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

/** `lune://play?id=…` and `lune://item?id=…`, opened from the home screen's Watch Next row. */
sealed interface DeepLink {
    data class Play(val itemId: String) : DeepLink
    data class Item(val itemId: String) : DeepLink

    companion object {
        fun parse(uri: Uri?): DeepLink? {
            if (uri == null || !uri.scheme.equals("lune", ignoreCase = true)) return null
            val id = uri.getQueryParameter("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return when (uri.host?.lowercase()) {
                "play" -> Play(id)
                "item" -> Item(id)
                else -> null
            }
        }
    }
}
