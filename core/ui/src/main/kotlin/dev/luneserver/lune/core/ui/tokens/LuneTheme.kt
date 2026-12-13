package dev.luneserver.lune.core.ui.tokens

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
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

@Immutable
data class LuneColors(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val elevated: Color,
    val hairline: Color,
    val tone: Color,
    val inkStrong: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val telemetry: Color,
    val healthy: Color,
    val warning: Color,
    val danger: Color,
    val horizonStart: Color,
    val horizonMid: Color,
    val horizonEnd: Color,
) {
    // Fixed tokens — never adapt (artwork overlays, scrims, player, focused white platter)
    val accent: Color get() = Color(0xFFFFFFFF)
    val onAccent: Color get() = Color(0xFF09090B)
    val dangerOnLight: Color get() = Color(0xFFC80014)
}

val LuneDarkColors = LuneColors(
    isDark = true,
    canvas = Color(0xFF09090B),
    surface = Color(0xFF141417),
    elevated = Color(0xFF1E1E22),
    hairline = Color(0xFF2C2C31),
    tone = Color(0xFFFFFFFF),
    inkStrong = Color(0xFFFFFFFF),
    ink = Color(0xFFF5F5F7),
    inkSecondary = Color(0xFFA1A1A6),
    inkMuted = Color(0xFF7C7C82),
    telemetry = Color(0xFF64D2FF),
    healthy = Color(0xFF30D158),
    warning = Color(0xFFF5C451),
    danger = Color(0xFFFF6961),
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
    ink = Color(0xFF1D1D1F),
    inkSecondary = Color(0xFF515154),
    inkMuted = Color(0xFF6E6E73),
    telemetry = Color(0xFF0071E3),
    healthy = Color(0xFF1D8F44),
    warning = Color(0xFFB27000),
    danger = Color(0xFFD93025),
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
            onError = luneColors.onAccent,
        )
    } else {
        lightColorScheme(
            primary = luneColors.inkStrong,
            onPrimary = luneColors.surface,
            secondary = luneColors.telemetry,
            onSecondary = luneColors.surface,
            background = luneColors.canvas,
            onBackground = luneColors.ink,
            surface = luneColors.surface,
            onSurface = luneColors.ink,
            surfaceVariant = luneColors.elevated,
            onSurfaceVariant = luneColors.inkSecondary,
            border = luneColors.hairline,
            error = luneColors.danger,
            onError = luneColors.surface,
        )
    }

    CompositionLocalProvider(LocalLuneColors provides luneColors) {
        MaterialTheme(colorScheme = tvColorScheme, content = content)
    }
}
