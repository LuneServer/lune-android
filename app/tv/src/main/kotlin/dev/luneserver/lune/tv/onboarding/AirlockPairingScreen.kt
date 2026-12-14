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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Icon
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.airlock.AirlockCode
import dev.luneserver.lune.core.ui.brand.LuneLockup
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Longest code the field accepts; server codes are 8 characters (`XXXX-XXXX`). */
private const val CODE_INPUT_MAX = 16

/**
 * Lune Airlock: the server only answers devices it has admitted, so this TV pairs with a short
 * code from the user's phone. The same code also signs in, so the family types one code, once.
 */
@Composable
fun AirlockPairingScreen(
    authSession: AuthSession,
    serverUrl: String,
    deviceRemoved: Boolean,
    onChangeServer: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val host = remember(serverUrl) { displayHost(serverUrl) }
    var code by remember { mutableStateOf("") }
    var pairing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val codeFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { codeFocus.requestFocus() } }

    fun submit() {
        if (pairing || !AirlockCode.isPlausible(code)) return
        pairing = true
        errorMessage = null
        scope.launch {
            try {
                authSession.pairWithCode(code)
            } catch (e: CancellationException) {
                throw e
            } catch (e: LuneApiError.NetworkError) {
                errorMessage = "Couldn’t reach $host. Check this TV’s internet connection and try again."
            } catch (e: Throwable) {
                errorMessage = e.message ?: "Pairing failed. Try again."
                if (e is LuneApiError.AirlockCodeRejected) code = ""
            } finally {
                pairing = false
            }
        }
    }

    OnboardingCard {
        LuneLockup(markSize = 28.dp)
        Text(text = "Enter pairing code", color = colors.ink, style = LuneFont.sectionTitle)
        if (deviceRemoved) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = colors.warning, modifier = Modifier.size(16.dp))
                Text(
                    text = "This TV was removed from $host, or hasn’t been used for a long time. Enter a new code to reconnect.",
                    color = colors.warning,
                    fontSize = 13.sp,
                )
            }
        }
        Text(
            text = "On your phone, open Lune → Pair a device to get a code for $host.",
            color = colors.inkSecondary,
            style = LuneFont.body,
        )

        var fieldFocused by remember { mutableStateOf(false) }
        val shape = RoundedCornerShape(LuneRadius.md)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (fieldFocused) colors.tone.copy(alpha = 0.08f) else colors.elevated)
                .border(
                    width = if (fieldFocused) 2.dp else 1.dp,
                    color = if (fieldFocused) colors.tone else colors.hairline,
                    shape = shape,
                )
                .padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (code.isEmpty()) {
                Text(
                    text = "XXXX-XXXX",
                    color = colors.inkMuted.copy(alpha = 0.5f),
                    style = LuneFont.pairingCode,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            BasicTextField(
                value = code,
                onValueChange = { code = AirlockCode.normalize(it).take(CODE_INPUT_MAX) },
                singleLine = true,
                enabled = !pairing,
                textStyle = LuneFont.pairingCode.copy(color = colors.telemetry, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(colors.tone),
                visualTransformation = PairingCodeTransformation,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(codeFocus)
                    .onFocusChanged { fieldFocused = it.isFocused },
            )
        }

        if (errorMessage != null) {
            Text(text = errorMessage!!, color = colors.danger, fontSize = 13.sp)
        }

        Spacer(modifier = Modifier.height(2.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LunePrimaryButton(
                text = if (pairing) "Pairing…" else "Pair This TV",
                onClick = ::submit,
                enabled = !pairing && AirlockCode.isPlausible(code),
            )
            LuneGlassButton(text = "Change Server", onClick = onChangeServer)
            if (pairing) {
                CircularProgressIndicator(color = colors.ink, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            }
        }
        Text(
            text = "At home on the same Wi-Fi? You can also use your server’s local address, like http://192.168.1.10:5863.",
            color = colors.inkMuted,
            fontSize = 12.sp,
        )
    }
}

/** Paired with a code, but the server owner has to approve this TV first. Polls while visible. */
@Composable
fun AirlockApprovalScreen(
    authSession: AuthSession,
    serverUrl: String,
    deviceLabel: String,
    onChangeServer: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val host = remember(serverUrl) { displayHost(serverUrl) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var retryNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(lifecycle, retryNonce) {
        errorMessage = null
        try {
            // Only while the screen is on: backgrounding the app pauses polling.
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                authSession.awaitAirlockApproval()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            errorMessage = e.message ?: "Something went wrong while waiting for approval."
        }
    }

    OnboardingCard {
        LuneLockup(markSize = 28.dp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (errorMessage == null) {
                CircularProgressIndicator(color = colors.ink, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            }
            Text(
                text = "Waiting for the server owner to approve this TV",
                color = colors.ink,
                style = LuneFont.sectionTitle,
            )
        }
        val name = deviceLabel.ifBlank { "This TV" }
        Text(
            text = "$name is paired with $host. Lune will continue on its own as soon as it’s approved, so you can leave this screen on.",
            color = colors.inkSecondary,
            style = LuneFont.body,
        )
        Text(
            text = "Server owner: approve it in Lune → Console → Network.",
            color = colors.inkMuted,
            fontSize = 13.sp,
        )
        if (errorMessage != null) {
            Text(text = errorMessage!!, color = colors.danger, fontSize = 13.sp)
        }
        Spacer(modifier = Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (errorMessage != null) {
                LunePrimaryButton(text = "Try Again", onClick = { retryNonce++ })
            }
            LuneGlassButton(
                text = "Use a Different Code",
                onClick = { scope.launch { authSession.restartAirlockPairing() } },
            )
            LuneGlassButton(text = "Change Server", onClick = onChangeServer)
        }
    }
}

@Composable
private fun OnboardingCard(content: @Composable () -> Unit) {
    val colors = LuneThemeTokens.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = 48.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Scrolls only if it would not fit the 540 dp canvas (e.g. with the "removed" notice).
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(LuneRadius.lg))
                .background(colors.surface)
                .border(1.dp, colors.hairline, RoundedCornerShape(LuneRadius.lg))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
        }
    }
}

private fun displayHost(serverUrl: String): String =
    serverUrl.toHttpUrlOrNull()?.host?.takeIf { it.isNotBlank() } ?: serverUrl

/** Shows the normalized code grouped in fours (`ABCD-EFGH`) while the field holds only A–Z/0–9. */
private object PairingCodeTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val out = raw.chunked(4).joinToString("-")
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                if (offset <= 0) 0 else (offset + (offset - 1) / 4).coerceAtMost(out.length)

            override fun transformedToOriginal(offset: Int): Int =
                (offset - offset / 5).coerceIn(0, raw.length)
        }
        return TransformedText(AnnotatedString(out), mapping)
    }
}
