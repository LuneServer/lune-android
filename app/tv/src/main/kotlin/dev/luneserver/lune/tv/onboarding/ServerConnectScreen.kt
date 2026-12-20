package dev.luneserver.lune.tv.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.ui.brand.LuneLockup
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.components.LuneSurfaceCard
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import kotlinx.coroutines.launch

@Composable
fun ServerConnectScreen(
    authSession: AuthSession,
    initialUrl: String,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    var urlInput by remember(initialUrl) { mutableStateOf(initialUrl.ifBlank { "http://" }) }
    var connecting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (connecting) return
        connecting = true
        errorMessage = null
        scope.launch {
            try {
                authSession.connectServer(urlInput)
            } catch (e: Throwable) {
                errorMessage = DevicePairingErrors.friendlyRawMessage(e.message)
            } finally {
                connecting = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        LuneSurfaceCard(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LuneLockup(markSize = 30.dp, showTagline = true)

                Text(
                    text = "Connect to your Lune server",
                    color = colors.inkStrong,
                    style = LuneFont.onboardingTitle,
                )
                Text(
                    text = "Enter your server address on the LAN, HTTPS domain, or Tailscale (e.g. http://192.168.1.10:5863). Away from home? Enter your server’s web address and you’ll get a pairing code step next.",
                    color = colors.inkSecondary,
                    style = LuneFont.body,
                )

                var urlFocused by remember { mutableStateOf(false) }
                val inputShape = RoundedCornerShape(LuneRadius.md)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(inputShape)
                        .background(if (urlFocused) colors.tone.copy(alpha = 0.08f) else colors.elevated)
                        .border(
                            width = if (urlFocused) 2.dp else 1.dp,
                            color = if (urlFocused) colors.tone else colors.hairline,
                            shape = inputShape,
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    BasicTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        singleLine = true,
                        textStyle = TextStyle(color = colors.ink, fontSize = 15.sp),
                        cursorBrush = SolidColor(colors.tone),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go,
                        ),
                        keyboardActions = KeyboardActions(onGo = { submit() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { urlFocused = it.isFocused },
                    )
                }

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
                        enabled = !connecting && urlInput.isNotBlank(),
                    )
                    if (connecting) {
                        CircularProgressIndicator(
                            color = colors.ink,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}
