package dev.luneserver.lune.tv.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.ui.brand.LuneLockup
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.components.LuneSurfaceCard
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.TvInputField
import kotlinx.coroutines.launch

/**
 * Shared onboarding backdrop matching `lune-apple` `OnboardingAmbientBackground`:
 * pure canvas with a subtle top-centered radial lunar glow.
 */
@Composable
internal fun OnboardingAmbientBackdrop(content: @Composable () -> Unit) {
    val colors = LuneThemeTokens.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.tone.copy(alpha = 0.045f),
                            colors.tone.copy(alpha = 0.015f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.10f),
                        radius = size.width * 0.36f,
                    ),
                )
            }
            .padding(44.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
fun ServerConnectScreen(
    authSession: AuthSession,
    initialUrl: String,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    var urlInput by remember(initialUrl) { mutableStateOf(initialUrl.trim()) }
    var connecting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val addressFocus = remember { FocusRequester() }
    val connectFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { addressFocus.requestFocus() }
    }

    fun submit() {
        if (connecting) return
        val trimmed = urlInput.trim()
        if (trimmed.isEmpty()) {
            errorMessage = "Please enter your server address."
            runCatching { addressFocus.requestFocus() }
            return
        }
        connecting = true
        errorMessage = null
        scope.launch {
            try {
                authSession.connectServer(trimmed)
            } catch (e: Throwable) {
                errorMessage = DevicePairingErrors.friendlyRawMessage(e.message)
            } finally {
                connecting = false
            }
        }
    }

    OnboardingAmbientBackdrop {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            LuneLockup(markSize = 34.dp, showTagline = true)

            LuneSurfaceCard(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Connect to Lune",
                            color = colors.inkStrong,
                            style = LuneFont.onboardingTitle,
                        )
                        Text(
                            text = "Enter your server's domain or local network address.",
                            color = colors.inkSecondary,
                            style = LuneFont.body,
                        )
                    }

                    TvInputField(
                        label = "Server address",
                        value = urlInput,
                        onValueChange = {
                            urlInput = it
                            if (it.isNotBlank()) errorMessage = null
                        },
                        placeholder = "lune.example.com",
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                        keyboardActions = KeyboardActions(onGo = { submit() }),
                        inputModifier = Modifier
                            .focusRequester(addressFocus)
                            .focusProperties { down = connectFocus },
                    )

                    Text(
                        text = "Uses HTTPS by default · Local: http://192.168.1.50:5863",
                        color = colors.inkMuted,
                        style = LuneFont.cardSubtitle,
                    )

                    if (errorMessage != null) {
                        Text(
                            text = errorMessage!!,
                            color = colors.danger,
                            fontSize = 13.sp,
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        LunePrimaryButton(
                            text = if (connecting) "Connecting…" else "Connect",
                            onClick = ::submit,
                            enabled = !connecting,
                            modifier = Modifier.focusRequester(connectFocus),
                        )
                        if (connecting) {
                            CircularProgressIndicator(
                                color = colors.inkSecondary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
