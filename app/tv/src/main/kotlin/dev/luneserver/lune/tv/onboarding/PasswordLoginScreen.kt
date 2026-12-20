package dev.luneserver.lune.tv.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
 * - Matches `PasswordLoginView.swift` copy verbatim (`"Sign in to Lune"`, `"Sign in with your Lune account credentials."`,
 *   `"Pair with QR code"`, `"Switch server"`).
 * - Next on the Username keyboard moves focus to Password.
 * - Down from Password (or TOTP) ALWAYS lands on **Sign in**, never "Pair with QR code".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PasswordLoginScreen(
    authSession: AuthSession,
    serverUrl: String,
    onBackToPairing: () -> Unit,
    onSwitchServer: () -> Unit,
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
        val trimmedUser = username.trim()
        val trimmedCode = totpCode.trim()
        if (needsTotp) {
            if (trimmedCode.isEmpty()) {
                errorMessage = "Please enter your verification or recovery code."
                runCatching { totpFocus.requestFocus() }
                return
            }
        } else {
            if (trimmedUser.isEmpty()) {
                errorMessage = "Please enter your username."
                runCatching { usernameFocus.requestFocus() }
                return
            }
            if (password.isEmpty()) {
                errorMessage = "Please enter your password."
                runCatching { passwordFocus.requestFocus() }
                return
            }
        }
        signingIn = true
        errorMessage = null
        scope.launch {
            try {
                authSession.loginWithPassword(
                    username = trimmedUser,
                    password = password,
                    totpCode = if (needsTotp) trimmedCode else null,
                )
            } catch (_: LuneApiError.TotpRequired) {
                needsTotp = true
                errorMessage = null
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

    OnboardingAmbientBackdrop {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LuneLockup(markSize = 28.dp)
                LuneChip(text = hostLabel, foregroundColor = colors.inkSecondary)
            }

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
                            text = if (needsTotp) "Two-factor verification" else "Sign in to Lune",
                            color = colors.inkStrong,
                            style = LuneFont.onboardingTitle,
                        )
                        Text(
                            text = if (needsTotp) {
                                "Enter the 6-digit code from your authenticator app or a one-time recovery code."
                            } else {
                                "Sign in with your Lune account credentials."
                            },
                            color = colors.inkSecondary,
                            style = LuneFont.body,
                        )
                    }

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

                    if (!needsTotp) {
                        TvInputField(
                            label = "Username",
                            value = username,
                            onValueChange = {
                                username = it
                                if (errorMessage != null) errorMessage = null
                            },
                            placeholder = "Username",
                            imeAction = ImeAction.Next,
                            keyboardActions = KeyboardActions(onNext = { runCatching { passwordFocus.requestFocus() } }),
                            inputModifier = Modifier
                                .focusRequester(usernameFocus)
                                .focusProperties { down = passwordFocus },
                        )
                        TvInputField(
                            label = "Password",
                            value = password,
                            onValueChange = {
                                password = it
                                if (errorMessage != null) errorMessage = null
                            },
                            placeholder = "Password",
                            isPassword = true,
                            imeAction = ImeAction.Go,
                            keyboardActions = KeyboardActions(onGo = { submit() }),
                            inputModifier = Modifier
                                .focusRequester(passwordFocus)
                                .focusProperties {
                                    up = usernameFocus
                                    down = signInFocus
                                },
                        )
                    } else {
                        TvInputField(
                            label = "Authenticator or recovery code",
                            value = totpCode,
                            onValueChange = {
                                totpCode = it
                                if (errorMessage != null) errorMessage = null
                            },
                            placeholder = "123456",
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Go,
                            keyboardActions = KeyboardActions(onGo = { submit() }),
                            inputModifier = Modifier
                                .focusRequester(totpFocus)
                                .focusProperties { down = signInFocus },
                        )
                    }

                    if (errorMessage != null) {
                        Text(
                            text = errorMessage!!,
                            color = colors.danger,
                            fontSize = 13.sp,
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LunePrimaryButton(
                            text = when {
                                signingIn -> "Signing in…"
                                needsTotp -> "Verify & sign in"
                                else -> "Sign in"
                            },
                            onClick = ::submit,
                            enabled = !signingIn,
                            modifier = Modifier.focusRequester(signInFocus),
                        )
                        if (needsTotp) {
                            LuneGlassButton(
                                text = "Back",
                                onClick = {
                                    needsTotp = false
                                    totpCode = ""
                                    errorMessage = null
                                    runCatching { usernameFocus.requestFocus() }
                                },
                            )
                        } else {
                            LuneGlassButton(
                                text = "Pair with QR code",
                                onClick = onBackToPairing,
                            )
                        }
                        LuneGlassButton(
                            text = "Switch server",
                            onClick = onSwitchServer,
                        )
                    }
                }
            }
        }
    }
}
