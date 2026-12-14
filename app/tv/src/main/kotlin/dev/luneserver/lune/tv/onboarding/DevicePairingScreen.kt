package dev.luneserver.lune.tv.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.models.DeviceStartResponse
import dev.luneserver.lune.core.network.models.SystemInfo
import dev.luneserver.lune.core.ui.brand.LuneLockup
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import kotlinx.coroutines.delay

@Composable
fun DevicePairingScreen(
    authSession: AuthSession,
    serverUrl: String,
    systemInfo: SystemInfo,
    notice: String? = null,
    onSwitchToPassword: () -> Unit,
    onSwitchServer: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    var pairing by remember { mutableStateOf<DeviceStartResponse?>(null) }
    var remainingSec by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    val pairingOrigin = remember(systemInfo, serverUrl) {
        systemInfo.canonicalPairingOrigin(serverUrl)
    }

    LaunchedEffect(reloadNonce) {
        errorMessage = null
        pairing = null
        try {
            val started = authSession.client.startDevicePairing(authSession.deviceClientName)
            pairing = started
            remainingSec = started.expiresIn
            var intervalMs = (started.interval.coerceAtLeast(3)) * 1_000L
            while (remainingSec > 0) {
                delay(intervalMs)
                remainingSec = (remainingSec - (intervalMs / 1000).toInt()).coerceAtLeast(0)
                try {
                    val token = authSession.client.pollDeviceToken(started.deviceCode)
                    authSession.completeAuthentication(token)
                    return@LaunchedEffect
                } catch (_: LuneApiError.AuthorizationPending) {
                    // keep polling
                } catch (_: LuneApiError.SlowDown) {
                    intervalMs += 2_000L
                } catch (_: LuneApiError.ExpiredToken) {
                    errorMessage = "Pairing code expired. Request a new code."
                    return@LaunchedEffect
                } catch (e: Throwable) {
                    errorMessage = e.message ?: "Pairing interrupted"
                    return@LaunchedEffect
                }
            }
            errorMessage = "Pairing code expired. Request a new code."
        } catch (e: Throwable) {
            errorMessage = e.message ?: "Failed to start device pairing"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(LuneRadius.lg))
                .background(colors.surface)
                .border(1.dp, colors.hairline, RoundedCornerShape(LuneRadius.lg))
                .padding(36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(40.dp),
        ) {
            Column(
                modifier = Modifier.width(420.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LuneLockup(markSize = 28.dp)
                Text(
                    text = "Sign in on your phone or computer",
                    color = colors.ink,
                    style = LuneFont.sectionTitle,
                )
                if (notice != null) {
                    Text(text = notice, color = colors.telemetry, fontSize = 13.sp)
                }
                Text(
                    text = "Scan the QR code or visit $pairingOrigin/pair and enter this code:",
                    color = colors.inkSecondary,
                    style = LuneFont.body,
                )

                val code = pairing?.userCode
                if (code != null) {
                    Text(
                        text = code,
                        color = colors.telemetry,
                        style = LuneFont.pairingCode,
                    )
                    val mins = remainingSec / 60
                    val secs = remainingSec % 60
                    Text(
                        text = "Expires in %d:%02d".format(mins, secs),
                        color = colors.inkMuted,
                        style = LuneFont.cardSubtitle,
                    )
                } else if (errorMessage == null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            color = colors.ink,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                        )
                        Text("Generating pairing code…", color = colors.inkSecondary, fontSize = 14.sp)
                    }
                }

                if (errorMessage != null) {
                    Text(text = errorMessage!!, color = colors.danger, fontSize = 13.sp)
                    LunePrimaryButton(
                        text = "New Pairing Code",
                        onClick = { reloadNonce++ },
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LuneGlassButton(
                        text = "Sign in with Password",
                        onClick = onSwitchToPassword,
                    )
                    LuneGlassButton(
                        text = "Change Server",
                        onClick = onSwitchServer,
                    )
                }
            }

            // QR Code container
            val pairUrl = pairing?.userCode?.let { "$pairingOrigin/pair?code=$it" }
            val qrBitmap = remember(pairUrl) { pairUrl?.let { QrCodeGenerator.generate(it, 320) } }
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .clip(RoundedCornerShape(LuneRadius.md))
                    .background(Color.White)
                    .padding(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "Pairing QR Code",
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = "QR",
                        color = Color(0xFF09090B),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
