package dev.luneserver.lune.tv.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.models.DeviceStartResponse
import dev.luneserver.lune.core.network.models.SystemInfo
import dev.luneserver.lune.core.ui.brand.LuneLockup
import dev.luneserver.lune.core.ui.components.LuneChip
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.components.LuneStatusDot
import dev.luneserver.lune.core.ui.components.LuneStatusTone
import dev.luneserver.lune.core.ui.components.LuneSurfaceCard
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import kotlinx.coroutines.delay
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Sentence-case error mapper for device pairing & sign-in (`lune-apple` PR #49 `DevicePairingView.swift`).
 * Raw lowercase server strings such as `"authentication required"` are translated into clear copy.
 */
internal object DevicePairingErrors {
    const val GENERIC_FAILURE = "Couldn't get a sign-in code. Try again, or sign in with your password."

    fun friendlyMessage(error: Throwable): String = when (error) {
        is LuneApiError.NetworkError -> "Couldn't reach the server. Check your network, then try again."
        is LuneApiError.RateLimited -> "Too many tries. Wait a moment, then get a new code."
        is LuneApiError.AirlockPendingApproval -> "This TV is waiting for the server owner to approve it."
        is LuneApiError.AirlockDeviceRevoked -> "This TV was removed from the server. Pair it again to continue."
        is LuneApiError.ExpiredToken -> "That code expired. Get a new one to sign in."
        is LuneApiError.AccessDenied -> "Sign-in was denied. Get a new code to try again."
        is LuneApiError.Unauthenticated -> "Your sign-in expired. Scan the code or sign in with your password."
        else -> {
            val raw = error.message?.trim().orEmpty()
            if (raw.lowercase().let { it.contains("authentication required") || it.contains("not signed in") }) {
                "Your sign-in expired. Scan the code or sign in with your password."
            } else {
                GENERIC_FAILURE
            }
        }
    }

    fun friendlyRawMessage(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return GENERIC_FAILURE
        val lowered = trimmed.lowercase()
        if (lowered.contains("authentication required") || lowered.contains("not signed in")) {
            return "Your sign-in expired. Scan the code or sign in with your password."
        }
        if (lowered.contains("failed to connect") || lowered.contains("unable to resolve host") || lowered.contains("timeout")) {
            return "Couldn't reach the server. Check the address and your network, then try again."
        }
        return trimmed.replaceFirstChar { it.uppercase() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    var isStarting by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    val pairingOrigin = remember(systemInfo, serverUrl) {
        systemInfo.canonicalPairingOrigin(serverUrl)
    }
    val displayHostUrl = remember(pairingOrigin) {
        "$pairingOrigin/pair"
            .removePrefix("https://")
            .removePrefix("http://")
    }
    val hostLabel = remember(serverUrl) {
        serverUrl.toHttpUrlOrNull()?.host?.takeIf { it.isNotBlank() } ?: serverUrl
    }

    // Auto-starts regardless of any stale notice or prior error (`lune-apple` PR #49).
    LaunchedEffect(reloadNonce) {
        isStarting = true
        errorMessage = null
        pairing = null
        try {
            val started = authSession.client.startDevicePairing(authSession.deviceClientName)
            isStarting = false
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
                } catch (e: LuneApiError.ExpiredToken) {
                    errorMessage = DevicePairingErrors.friendlyMessage(e)
                    return@LaunchedEffect
                } catch (e: LuneApiError.AccessDenied) {
                    errorMessage = DevicePairingErrors.friendlyMessage(e)
                    return@LaunchedEffect
                } catch (e: Throwable) {
                    errorMessage = DevicePairingErrors.friendlyMessage(e)
                    return@LaunchedEffect
                }
            }
            errorMessage = DevicePairingErrors.friendlyMessage(LuneApiError.ExpiredToken())
        } catch (e: Throwable) {
            isStarting = false
            errorMessage = DevicePairingErrors.friendlyMessage(e)
        }
    }

    val friendlyNotice = remember(notice) {
        notice?.takeIf { it.isNotBlank() }?.let { DevicePairingErrors.friendlyRawMessage(it) }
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

            LuneSurfaceCard(paddingHorizontal = 36.dp, paddingVertical = 32.dp) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(40.dp),
                ) {
                    // Left column: High-contrast QR code (matches lune-apple DevicePairingView)
                    val pairUrl = pairing?.userCode?.let { "$pairingOrigin/pair?code=$it" }
                    val qrBitmap = remember(pairUrl) { pairUrl?.let { QrCodeGenerator.generate(it, 320) } }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(210.dp)
                                .clip(RoundedCornerShape(LuneRadius.md))
                                .background(Color.White)
                                .padding(14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (qrBitmap != null) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "Pairing QR code",
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                CircularProgressIndicator(
                                    color = Color(0xFF0C0D12),
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                        Text(
                            text = "Scan with your phone",
                            color = colors.inkSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    // Right column: Verification URL, huge tabular code, live status & actions
                    Column(
                        modifier = Modifier.width(440.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Pair this TV",
                                color = colors.inkStrong,
                                style = LuneFont.onboardingTitle,
                            )
                            Text(
                                text = "Visit this address and enter the code:",
                                color = colors.inkSecondary,
                                style = LuneFont.body,
                            )
                            Text(
                                text = displayHostUrl,
                                color = colors.ink,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (friendlyNotice != null) {
                            Text(text = friendlyNotice, color = colors.inkSecondary, fontSize = 13.sp)
                        }

                        val code = pairing?.userCode
                        val isExpired = errorMessage != null || (code != null && remainingSec <= 0)
                        if (code != null && !isExpired) {
                            Text(
                                text = code,
                                color = colors.inkStrong,
                                style = LuneFont.pairingCode,
                            )
                            val mins = remainingSec / 60
                            val secs = remainingSec % 60
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                // Live Blue Rule: only the active approval wait pulses Lunar Blue.
                                LuneStatusDot(label = "Waiting for approval…", tone = LuneStatusTone.LIVE)
                                Text("·", color = colors.inkMuted, style = LuneFont.cardSubtitle)
                                Text(
                                    text = "Expires in %d:%02d".format(mins, secs),
                                    color = colors.inkSecondary,
                                    style = LuneFont.cardSubtitle,
                                )
                            }
                        } else if (isStarting) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = colors.ink,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text("Generating code…", color = colors.inkSecondary, fontSize = 15.sp)
                            }
                        } else {
                            Text(
                                text = "---- ----",
                                color = colors.inkMuted,
                                style = LuneFont.pairingCode,
                            )
                            if (code != null && remainingSec <= 0 && errorMessage == null) {
                                Text(
                                    text = "Code expired. Generate a new code to pair.",
                                    color = colors.warning,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        if (errorMessage != null) {
                            Text(text = errorMessage!!, color = colors.danger, fontSize = 13.sp)
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // Natural-width single-line pills that wrap cleanly when needed (`lune-apple` #49).
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (code == null || isExpired) {
                                LunePrimaryButton(
                                    text = if (isStarting) "Generating…" else "New code",
                                    enabled = !isStarting,
                                    onClick = { reloadNonce++ },
                                )
                            }
                            LuneGlassButton(
                                text = "Sign in with password",
                                onClick = onSwitchToPassword,
                            )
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
}
