package dev.luneserver.lune.core.ui.tokens

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme

enum class LuneAppearance(val wireValue: String, val displayName: String) {
    SYSTEM("system", "Match Android TV"),
    DARK("dark", "Dark"),
    LIGHT("light", "Light");

    companion object {
        fun fromStored(value: String?): LuneAppearance =
            entries.firstOrNull { it.wireValue == value } ?: SYSTEM
    }
}

/**
 * Brand colour tokens for rating source chips (`lune` #121, `lune-apple` `LuneRatingBadges`).
 * Fixed brand fills with high-contrast dark ink in both themes.
 */
object LuneRatingColors {
    val imdbBg = Color(0xFFF5C518)
    val imdbFg = Color(0xFF09090B)
    val tmdbFrom = Color(0xFF90CEA1)
    val tmdbTo = Color(0xFF01B4E4)
    val tmdbFg = Color(0xFF0D253F)
    val rtFresh = Color(0xFFFA320A)
    val rtRotten = Color(0xFF6CC24A)
    val mcHigh = Color(0xFF66CC33)
    val mcMid = Color(0xFFFFCC33)
    val mcLow = Color(0xFFFF0000)
}

/**
 * Exact sRGB colour tokens from `lune-brand` v3.0 ("The Screen-Lit Room", `tokens.json` / `tokens.css`),
 * matching `lune-apple` (`LuneColor.swift`).
 *
 * The Live Blue Rule: [telemetry] (`#64D2FF` dark / `#0071E3` light) is reserved strictly for
 * live server activity (downloading request, active Watch Together room/invite, unread badge,
 * pairing approval wait, active transcode telemetry). Never static content.
 */
@Immutable
data class LuneColors(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val elevated: Color,
    val hairline: Color,
    val tone: Color,
    val inkStrong: Color,
    val onInkStrong: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val telemetry: Color,
    val healthy: Color,
    val warning: Color,
    val danger: Color,
    val textOnDanger: Color,
    val horizonStart: Color,
    val horizonMid: Color,
    val horizonEnd: Color,
) {
    // Fixed tokens — never adapt (artwork overlays, scrims, player, bright focused white platter)
    val accent: Color get() = Color(0xFFFFFFFF)
    val onAccent: Color get() = Color(0xFF0C0D12)
    val pillHover: Color get() = Color(0xFFE5E5EA)
    val scrimInk: Color get() = Color(0xFF06070E)
    val onMedia: Color get() = Color(0xFFF5F5F7)
    val onMediaLive: Color get() = Color(0xFF64D2FF)
    val onMediaWarning: Color get() = Color(0xFFF5C451)
    val dangerOnLight: Color get() = Color(0xFFD93025)
}

val LuneDarkColors = LuneColors(
    isDark = true,
    canvas = Color(0xFF09090B),
    surface = Color(0xFF141417),
    elevated = Color(0xFF1E1E22),
    hairline = Color(0xFF2C2C31),
    tone = Color(0xFFFFFFFF),
    inkStrong = Color(0xFFFFFFFF),
    onInkStrong = Color(0xFF09090B),
    ink = Color(0xFFF5F5F7),
    inkSecondary = Color(0xFFA1A1A6),
    inkMuted = Color(0xFF7C7C82),
    telemetry = Color(0xFF64D2FF),
    healthy = Color(0xFF30D158),
    warning = Color(0xFFF5C451),
    danger = Color(0xFFFF6961),
    textOnDanger = Color(0xFF0C0D12),
    horizonStart = Color(0xFFFFFFFF),
    horizonMid = Color(0xFFE5E5EA),
    horizonEnd = Color(0xFF9A9AA3),
)

val LuneLightColors = LuneColors(
    isDark = false,
    canvas = Color(0xFFF5F5F7),
    surface = Color(0xFFFFFFFF),
    elevated = Color(0xFFE8E8ED),
    hairline = Color(0xFFD2D2D7),
    tone = Color(0xFF1D1D1F),
    inkStrong = Color(0xFF1D1D1F),
    onInkStrong = Color(0xFFFFFFFF),
    ink = Color(0xFF1D1D1F),
    inkSecondary = Color(0xFF515154),
    inkMuted = Color(0xFF6E6E73),
    telemetry = Color(0xFF0071E3),
    healthy = Color(0xFF157A37),
    warning = Color(0xFF945800),
    danger = Color(0xFFD93025),
    textOnDanger = Color(0xFFFFFFFF),
    horizonStart = Color(0xFF1D1D1F),
    horizonMid = Color(0xFF3A3A3E),
    horizonEnd = Color(0xFF6E6E73),
)

val LocalLuneColors = staticCompositionLocalOf { LuneDarkColors }

object LuneThemeTokens {
    val colors: LuneColors
        @Composable
        get() = LocalLuneColors.current
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LuneTheme(
    appearance: LuneAppearance = LuneAppearance.SYSTEM,
    forceDark: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when {
        forceDark -> true
        appearance == LuneAppearance.DARK -> true
        appearance == LuneAppearance.LIGHT -> false
        else -> isSystemInDarkTheme()
    }
    val luneColors = if (dark) LuneDarkColors else LuneLightColors
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    val tvColorScheme = if (dark) {
        darkColorScheme(
            primary = luneColors.accent,
            onPrimary = luneColors.onAccent,
            secondary = luneColors.telemetry,
            onSecondary = luneColors.onAccent,
            background = luneColors.canvas,
            onBackground = luneColors.ink,
            surface = luneColors.surface,
            onSurface = luneColors.ink,
            surfaceVariant = luneColors.elevated,
            onSurfaceVariant = luneColors.inkSecondary,
            border = luneColors.hairline,
            error = luneColors.danger,
            onError = luneColors.textOnDanger,
        )
    } else {
        lightColorScheme(
            primary = luneColors.inkStrong,
            onPrimary = luneColors.onInkStrong,
            secondary = luneColors.telemetry,
            onSecondary = luneColors.onInkStrong,
            background = luneColors.canvas,
            onBackground = luneColors.ink,
            surface = luneColors.surface,
            onSurface = luneColors.ink,
            surfaceVariant = luneColors.elevated,
            onSurfaceVariant = luneColors.inkSecondary,
            border = luneColors.hairline,
            error = luneColors.danger,
            onError = luneColors.textOnDanger,
        )
    }

    CompositionLocalProvider(
        LocalLuneColors provides luneColors,
        LocalReduceMotion provides reduceMotion,
    ) {
        MaterialTheme(colorScheme = tvColorScheme, content = content)
    }
}
