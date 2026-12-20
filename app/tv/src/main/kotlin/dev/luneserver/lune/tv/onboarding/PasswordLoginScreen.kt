package dev.luneserver.lune.tv.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LockOpen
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.ui.brand.LuneLockup
import dev.luneserver.lune.core.ui.components.LuneChip
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.components.LuneSurfaceCard
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.TvInputField
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Password sign-in screen (`lune-apple` PR #46 & #52 parity):
 * - Opaque `LuneSurfaceCard` + `LuneFont.onboardingTitle`.
 * - Next on the Username keyboard moves focus to Password.
 * - Down from Password (or TOTP) ALWAYS lands on **Sign in**, never "Sign in with QR code".
 */
@Composable
fun PasswordLoginScreen(
    authSession: AuthSession,
    serverUrl: String,
    onBackToPairing: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var totpCode by remember { mutableStateOf("") }
    var needsTotp by remember { mutableStateOf(false) }
    var signingIn by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val usernameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val totpFocus = remember { FocusRequester() }
    val signInFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { usernameFocus.requestFocus() }
    }
    LaunchedEffect(needsTotp) {
        if (needsTotp) runCatching { totpFocus.requestFocus() }
    }

    fun submit() {
        if (signingIn) return
        if (username.isBlank() || password.isEmpty()) {
            errorMessage = "Enter your username and password."
            return
        }
        signingIn = true
        errorMessage = null
        scope.launch {
            try {
                authSession.loginWithPassword(
                    username = username.trim(),
                    password = password,
                    totpCode = totpCode.trim().takeIf { it.isNotEmpty() },
                )
            } catch (_: LuneApiError.TotpRequired) {
                needsTotp = true
                errorMessage = "Enter your 6-digit authenticator code (or recovery code)."
            } catch (e: Throwable) {
                errorMessage = DevicePairingErrors.friendlyRawMessage(e.message)
            } finally {
                signingIn = false
            }
        }
    }

    val hostLabel = remember(serverUrl) {
        serverUrl.toHttpUrlOrNull()?.host?.takeIf { it.isNotBlank() } ?: serverUrl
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
                .widthIn(max = 480.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LuneLockup(markSize = 26.dp)
                    LuneChip(text = hostLabel, foregroundColor = colors.inkSecondary)
                }
                Text(text = "Sign in", color = colors.inkStrong, style = LuneFont.onboardingTitle)
                if (authSession.client.isCleartextToPublicHost()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Filled.LockOpen, contentDescription = null, tint = colors.warning, modifier = Modifier.size(16.dp))
                        Text(
                            text = "This connection isn't encrypted. Your password can be read by anyone between you and the server. Use an https:// address if your server has one.",
                            color = colors.warning,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                TvInputField(
                    label = "Username",
                    value = username,
                    onValueChange = { username = it },
                    imeAction = ImeAction.Next,
                    keyboardActions = KeyboardActions(onNext = { runCatching { passwordFocus.requestFocus() } }),
                    inputModifier = Modifier
                        .focusRequester(usernameFocus)
                        .focusProperties { down = passwordFocus },
                )
                TvInputField(
                    label = "Password",
                    value = password,
                    onValueChange = { password = it },
                    isPassword = true,
                    imeAction = if (needsTotp) ImeAction.Next else ImeAction.Done,
                    keyboardActions = KeyboardActions(
                        onNext = { runCatching { totpFocus.requestFocus() } },
                        onDone = { submit() },
                    ),
                    inputModifier = Modifier
                        .focusRequester(passwordFocus)
                        .focusProperties {
                            up = usernameFocus
                            down = if (needsTotp) totpFocus else signInFocus
                        },
                )
                if (needsTotp) {
                    TvInputField(
                        label = "Authenticator or recovery code",
                        value = totpCode,
                        onValueChange = { totpCode = it },
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        inputModifier = Modifier
                            .focusRequester(totpFocus)
                            .focusProperties {
                                up = passwordFocus
                                down = signInFocus
                            },
                    )
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        color = if (needsTotp) colors.inkSecondary else colors.danger,
                        fontSize = 13.sp,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LunePrimaryButton(
                        text = if (signingIn) "Signing in…" else "Sign in",
                        onClick = ::submit,
                        enabled = !signingIn,
                        modifier = Modifier.focusRequester(signInFocus),
                    )
                    LuneGlassButton(
                        text = "Sign in with QR code",
                        onClick = onBackToPairing,
                    )
                }
            }
        }
    }
}
