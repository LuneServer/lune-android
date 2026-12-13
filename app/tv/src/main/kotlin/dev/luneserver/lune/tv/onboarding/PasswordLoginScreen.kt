package dev.luneserver.lune.tv.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.ui.brand.LuneLockup
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import kotlinx.coroutines.launch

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

    fun submit() {
        if (signingIn) return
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
                errorMessage = e.message ?: "Sign-in failed"
            } finally {
                signingIn = false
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
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(LuneRadius.lg))
                .background(colors.surface)
                .border(1.dp, colors.hairline, RoundedCornerShape(LuneRadius.lg))
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LuneLockup(markSize = 26.dp)
            Text(text = "Sign in to $serverUrl", color = colors.ink, style = LuneFont.sectionTitle)

            TvInputField(
                label = "Username",
                value = username,
                onValueChange = { username = it },
            )
            TvInputField(
                label = "Password",
                value = password,
                onValueChange = { password = it },
                isPassword = true,
            )
            if (needsTotp) {
                TvInputField(
                    label = "Two-Factor Code",
                    value = totpCode,
                    onValueChange = { totpCode = it },
                    keyboardType = KeyboardType.Number,
                )
            }

            if (errorMessage != null) {
                Text(
                    text = errorMessage!!,
                    color = if (needsTotp) colors.telemetry else colors.danger,
                    fontSize = 13.sp,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LunePrimaryButton(
                    text = if (signingIn) "Signing in…" else "Sign In",
                    onClick = ::submit,
                    enabled = !signingIn && username.isNotBlank() && password.isNotEmpty(),
                )
                LuneGlassButton(
                    text = "Back to QR Pairing",
                    onClick = onBackToPairing,
                )
            }
        }
    }
}

@Composable
private fun TvInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val colors = LuneThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, color = colors.inkSecondary, fontSize = 12.sp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(LuneRadius.md))
                .background(colors.elevated)
                .border(1.dp, colors.hairline, RoundedCornerShape(LuneRadius.md))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = colors.ink, fontSize = 14.sp),
                cursorBrush = SolidColor(colors.accent),
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
