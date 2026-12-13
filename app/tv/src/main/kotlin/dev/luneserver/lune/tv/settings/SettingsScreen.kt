package dev.luneserver.lune.tv.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.auth.AuthState
import dev.luneserver.lune.core.network.models.AnimeAudioMode
import dev.luneserver.lune.core.network.models.PosterBadge
import dev.luneserver.lune.core.network.models.SubtitleStyle
import dev.luneserver.lune.core.network.models.UserPreferences
import dev.luneserver.lune.core.network.playback.AutoSkipMode
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.tokens.LuneAppearance
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.AppContainer
import kotlinx.coroutines.launch

// Exact ISO 639-1 language codes & labels matching `lune`, `lune-web`, and `lune-apple` (`PreferenceLanguage`).
private val PREFERENCE_LANGUAGES: List<Pair<String, String>> = listOf(
    "ja" to "Japanese (日本語)",
    "en" to "English",
    "es" to "Spanish",
    "fr" to "French",
    "de" to "German",
    "ko" to "Korean",
    "zh" to "Chinese",
    "pt" to "Portuguese",
    "it" to "Italian",
)

private val AUDIO_LANGUAGE_OPTIONS: List<Pair<String?, String>> =
    listOf(null to "File's Default Track") + PREFERENCE_LANGUAGES

private fun audioLanguageLabel(code: String?): String {
    val norm = code?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return "File's Default Track"
    return PREFERENCE_LANGUAGES.firstOrNull { it.first == norm }?.second
        ?: java.util.Locale.forLanguageTag(norm).getDisplayLanguage(java.util.Locale.ENGLISH)
            .takeIf { it.isNotBlank() && !it.equals(norm, ignoreCase = true) }
        ?: norm.uppercase()
}

private fun subtitleLanguageLabel(code: String?): String {
    val norm = code?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "en"
    return PREFERENCE_LANGUAGES.firstOrNull { it.first == norm }?.second
        ?: java.util.Locale.forLanguageTag(norm).getDisplayLanguage(java.util.Locale.ENGLISH)
            .takeIf { it.isNotBlank() && !it.equals(norm, ignoreCase = true) }
        ?: norm.uppercase()
}

@Composable
fun SettingsScreen(
    container: AppContainer,
    authSession: AuthSession,
    focusTrigger: Int = 0,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val appearance by container.appearance.collectAsState()
    val authState by authSession.state.collectAsState()
    val authenticated = authState as? AuthState.Authenticated
    val prefs = authenticated?.user?.preferences ?: UserPreferences()
    val subStyle = prefs.effectiveSubtitleStyle
    val firstControlFocus = remember { FocusRequester() }

    LaunchedEffect(focusTrigger) {
        runCatching { firstControlFocus.requestFocus() }
    }

    fun updatePrefs(transform: (UserPreferences) -> UserPreferences) {
        scope.launch { runCatching { authSession.updatePreferences(transform) } }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(
            horizontal = LuneSpacing.screenHorizontal,
            vertical = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item {
            Text("Settings", color = colors.inkStrong, style = LuneFont.heroTitle)
        }

        // ── Display & Appearance ─────────────────────────────────────────────
        item {
            SettingsGroup(title = "Display") {
                SettingRow(
                    label = "Appearance",
                    subtitle = "Playback always stays cinema-dark.",
                    valueLabel = appearance.displayName,
                    buttonModifier = Modifier.focusRequester(firstControlFocus),
                    onClick = {
                        val all = LuneAppearance.entries
                        container.setAppearance(all[(all.indexOf(appearance) + 1) % all.size])
                    },
                )
                SettingRow(
                    label = "Combine Continue Watching & Next Up",
                    subtitle = "Merge both into a single Home shelf sorted by last played.",
                    valueLabel = if (prefs.combineNextUp) "On" else "Off",
                    onClick = { updatePrefs { it.copy(combineNextUp = !it.combineNextUp) } },
                )
                PosterBadge.entries.forEach { badge ->
                    val enabled = badge in (prefs.posterBadges ?: emptyList())
                    SettingRow(
                        label = "Poster Badge: ${badge.displayName}",
                        subtitle = null,
                        valueLabel = if (enabled) "Shown" else "Hidden",
                        onClick = {
                            updatePrefs { current ->
                                val next = (current.posterBadges ?: emptyList()).toMutableList()
                                if (badge in next) next.remove(badge) else next.add(badge)
                                current.copy(posterBadges = next)
                            }
                        },
                    )
                }
            }
        }

        // ── Playback & Languages ─────────────────────────────────────────────
        item {
            SettingsGroup(title = "Playback & Languages") {
                SettingRow(
                    label = "Anime Audio & Subtitles",
                    subtitle = "Applied to Anime libraries only.",
                    valueLabel = prefs.animeAudio.displayName,
                    onClick = {
                        val next = if (prefs.animeAudio == AnimeAudioMode.SUBBED) AnimeAudioMode.DUBBED else AnimeAudioMode.SUBBED
                        updatePrefs { it.copy(animeAudio = next) }
                    },
                )
                SettingRow(
                    label = "Audio Language",
                    subtitle = "Default track for non-anime libraries.",
                    valueLabel = audioLanguageLabel(prefs.audioLanguage),
                    onClick = {
                        val current = prefs.audioLanguage?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                        val idx = AUDIO_LANGUAGE_OPTIONS.indexOfFirst { it.first == current }.coerceAtLeast(0)
                        val next = AUDIO_LANGUAGE_OPTIONS[(idx + 1) % AUDIO_LANGUAGE_OPTIONS.size].first
                        updatePrefs { it.copy(audioLanguage = next) }
                    },
                )
                SettingRow(
                    label = "Subtitle Language",
                    subtitle = null,
                    valueLabel = subtitleLanguageLabel(prefs.subtitleLanguage),
                    onClick = {
                        val current = prefs.subtitleLanguage?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "en"
                        val idx = PREFERENCE_LANGUAGES.indexOfFirst { it.first == current }.coerceAtLeast(0)
                        val next = PREFERENCE_LANGUAGES[(idx + 1) % PREFERENCE_LANGUAGES.size].first
                        updatePrefs { it.copy(subtitleLanguage = next) }
                    },
                )
                SettingRow(
                    label = "Always Show Subtitles",
                    subtitle = "When off, subtitles still appear for foreign-language audio.",
                    valueLabel = if (prefs.subtitlesEnabled) "On" else "Off",
                    onClick = { updatePrefs { it.copy(subtitlesEnabled = !it.subtitlesEnabled) } },
                )
                SettingRow(
                    label = "Autoplay Next Episode",
                    subtitle = "Shows Up Next when closing credits begin.",
                    valueLabel = if (prefs.autoplayNext) "On" else "Off",
                    onClick = { updatePrefs { it.copy(autoplayNext = !it.autoplayNext) } },
                )
                SettingRow(
                    label = "Show Chapter Markers",
                    subtitle = "Display chapter ticks on the player scrubber.",
                    valueLabel = if (prefs.showChapterMarkers) "On" else "Off",
                    onClick = { updatePrefs { it.copy(showChapterMarkers = !it.showChapterMarkers) } },
                )
            }
        }

        // ── Skip Intros & Credits ────────────────────────────────────────────
        item {
            SettingsGroup(title = "Skip Intros & Credits") {
                val modes = AutoSkipMode.entries
                SettingRow(
                    label = "Skip Intro",
                    subtitle = null,
                    valueLabel = prefs.autoSkipIntro.displayName,
                    onClick = {
                        updatePrefs { it.copy(autoSkipIntro = modes[(modes.indexOf(it.autoSkipIntro) + 1) % modes.size]) }
                    },
                )
                SettingRow(
                    label = "Skip Recap",
                    subtitle = null,
                    valueLabel = prefs.autoSkipRecap.displayName,
                    onClick = {
                        updatePrefs { it.copy(autoSkipRecap = modes[(modes.indexOf(it.autoSkipRecap) + 1) % modes.size]) }
                    },
                )
                SettingRow(
                    label = "Skip Credits",
                    subtitle = "Episodes only; movie credits are never auto-skipped.",
                    valueLabel = prefs.autoSkipCredits.displayName,
                    onClick = {
                        updatePrefs { it.copy(autoSkipCredits = modes[(modes.indexOf(it.autoSkipCredits) + 1) % modes.size]) }
                    },
                )
            }
        }

        // ── Subtitle Style (synced with lune-web & lune-apple) ───────────────
        item {
            SettingsGroup(title = "Subtitle Style") {
                // Live dark preview sample
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(LuneRadius.md))
                        .background(Color(0xFF09090B))
                        .padding(vertical = 22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val sampleColor = when (subStyle.color) {
                        SubtitleStyle.Color.WHITE -> Color.White
                        SubtitleStyle.Color.YELLOW -> Color(0xFFFFE55C)
                        SubtitleStyle.Color.CYAN -> Color(0xFF64D2FF)
                        SubtitleStyle.Color.GREEN -> Color(0xFF64E88A)
                        SubtitleStyle.Color.MAGENTA -> Color(0xFFFF7AD9)
                    }
                    val sampleSize = when (subStyle.size) {
                        SubtitleStyle.Size.SMALL -> 15.sp
                        SubtitleStyle.Size.MEDIUM -> 19.sp
                        SubtitleStyle.Size.LARGE -> 24.sp
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (subStyle.background) Color.Black.copy(alpha = 0.72f) else Color.Transparent)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "The moon rises over the horizon.",
                            color = sampleColor,
                            fontSize = sampleSize,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                SettingRow(
                    label = "Size",
                    subtitle = null,
                    valueLabel = subStyle.size.displayName,
                    onClick = {
                        val sizes = SubtitleStyle.Size.entries
                        val next = sizes[(sizes.indexOf(subStyle.size) + 1) % sizes.size]
                        updatePrefs { it.copy(subtitleStyle = subStyle.copy(size = next)) }
                    },
                )
                SettingRow(
                    label = "Colour",
                    subtitle = null,
                    valueLabel = subStyle.color.displayName,
                    onClick = {
                        val cols = SubtitleStyle.Color.entries
                        val next = cols[(cols.indexOf(subStyle.color) + 1) % cols.size]
                        updatePrefs { it.copy(subtitleStyle = subStyle.copy(color = next)) }
                    },
                )
                SettingRow(
                    label = "Background Box",
                    subtitle = null,
                    valueLabel = if (subStyle.background) "On" else "Off",
                    onClick = {
                        updatePrefs { it.copy(subtitleStyle = subStyle.copy(background = !subStyle.background)) }
                    },
                )
                SettingRow(
                    label = "Glyph Outline",
                    subtitle = null,
                    valueLabel = if (subStyle.outline) "On" else "Off",
                    onClick = {
                        updatePrefs { it.copy(subtitleStyle = subStyle.copy(outline = !subStyle.outline)) }
                    },
                )
            }
        }

        // ── Account & Server ─────────────────────────────────────────────────
        item {
            SettingsGroup(title = "Account & Server") {
                if (authenticated != null) {
                    Text(
                        text = "${authenticated.user.displayName} (@${authenticated.user.username}) · ${authenticated.serverUrl}",
                        color = colors.inkSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LuneGlassButton(
                        text = "Sign Out",
                        tintOverride = colors.danger,
                        onClick = { scope.launch { authSession.signOut() } },
                    )
                    LuneGlassButton(
                        text = "Switch Server",
                        onClick = { authSession.switchServer() },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title.uppercase(),
            color = colors.inkSecondary,
            style = LuneFont.pill,
            modifier = Modifier.padding(start = 4.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(LuneRadius.lg))
                .background(colors.surface)
                .border(1.dp, colors.hairline, RoundedCornerShape(LuneRadius.lg))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun SettingRow(
    label: String,
    subtitle: String?,
    valueLabel: String,
    onClick: () -> Unit,
    buttonModifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = label, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, color = colors.inkMuted, fontSize = 12.sp)
            }
        }
        LuneGlassButton(text = valueLabel, onClick = onClick, modifier = buttonModifier)
    }
}
