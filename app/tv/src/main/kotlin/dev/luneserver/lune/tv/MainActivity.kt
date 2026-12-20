package dev.luneserver.lune.tv

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.luneserver.lune.core.network.auth.AuthState
import dev.luneserver.lune.core.ui.components.LocalLuneArtworkContext
import dev.luneserver.lune.core.ui.tokens.LuneTheme
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.navigation.AppRouter
import dev.luneserver.lune.tv.navigation.SignedInShell
import dev.luneserver.lune.tv.onboarding.DevicePairingScreen
import dev.luneserver.lune.tv.onboarding.AirlockApprovalScreen
import dev.luneserver.lune.tv.onboarding.AirlockPairingScreen
import dev.luneserver.lune.tv.onboarding.PasswordLoginScreen
import dev.luneserver.lune.tv.onboarding.ServerConnectScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as LuneTvApplication).container
        if (savedInstanceState == null) container.handleDeepLink(intent?.data)
        setContent {
            LuneTvRoot(container = container)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        (application as LuneTvApplication).container.handleDeepLink(intent.data)
    }
}

@Composable
private fun LuneTvRoot(container: AppContainer) {
    val appearance by container.appearance.collectAsState()
    val authState by container.authSession.state.collectAsState()
    val router = remember { AppRouter() }

    LaunchedEffect(Unit) {
        container.authSession.bootstrap()
    }

    // Signed out or disconnected: the Watch Next row must not keep the last account's titles.
    LaunchedEffect(authState::class) {
        if (authState !is AuthState.Authenticated && authState !is AuthState.Loading) container.watchNext.clear()
    }

    // Refresh stale screens whenever returning to foreground (matching lune-apple scenePhase).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        router.refreshIfStale(5_000L)
    }

    LuneTheme(appearance = appearance) {
        CompositionLocalProvider(LocalLuneArtworkContext provides container.artworkContext) {
            val colors = LuneThemeTokens.colors
            when (val state = authState) {
                AuthState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.canvas),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = colors.ink)
                    }
                }
                is AuthState.NeedsServer -> {
                    ServerConnectScreen(
                        authSession = container.authSession,
                        initialUrl = state.lastServerUrl,
                    )
                }
                is AuthState.NeedsAirlockPairing -> {
                    AirlockPairingScreen(
                        authSession = container.authSession,
                        serverUrl = state.serverUrl,
                        deviceRemoved = state.deviceRemoved,
                        onChangeServer = { container.authSession.cancelAirlockPairing() },
                    )
                }
                is AuthState.AwaitingAirlockApproval -> {
                    AirlockApprovalScreen(
                        authSession = container.authSession,
                        serverUrl = state.serverUrl,
                        deviceLabel = state.deviceLabel,
                        onChangeServer = { container.authSession.cancelAirlockPairing() },
                    )
                }
                is AuthState.NeedsAuth -> {
                    var usePassword by remember(state.serverUrl) { mutableStateOf(false) }
                    if (usePassword) {
                        PasswordLoginScreen(
                            authSession = container.authSession,
                            serverUrl = state.serverUrl,
                            onBackToPairing = { usePassword = false },
                            onSwitchServer = { container.authSession.switchServer() },
                        )
                    } else {
                        DevicePairingScreen(
                            authSession = container.authSession,
                            serverUrl = state.serverUrl,
                            systemInfo = state.systemInfo,
                            notice = state.notice,
                            onSwitchToPassword = { usePassword = true },
                            onSwitchServer = { container.authSession.switchServer() },
                        )
                    }
                }
                is AuthState.Authenticated -> {
                    SignedInShell(
                        container = container,
                        authSession = container.authSession,
                        authenticated = state,
                        router = router,
                    )
                }
            }
        }
    }
}
