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
import dev.luneserver.lune.tv.common.SettingRow
import dev.luneserver.lune.tv.common.SettingsGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.luneserver.lune.core.network.models.RatingSource
import dev.luneserver.lune.core.network.models.TogetherInvitePolicy
import dev.luneserver.lune.tv.BuildConfig
import dev.luneserver.lune.tv.common.AlertAction
import dev.luneserver.lune.tv.common.FormActionRow
import dev.luneserver.lune.tv.common.LuneAlert
import dev.luneserver.lune.tv.navigation.AppRouter
import dev.luneserver.lune.tv.profiles.AvatarPickerPanel
import dev.luneserver.lune.tv.profiles.ProfileAvatar
import dev.luneserver.lune.tv.profiles.ProfileIcon
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import dev.luneserver.lune.tv.together.WatchTogetherJoinScreen
import dev.luneserver.lune.tv.together.WatchTogetherPeopleScreen
import dev.luneserver.lune.tv.together.WatchTogetherSession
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
    router: AppRouter,
    focusTrigger: Int = 0,
    onOpenProfiles: () -> Unit = {},
    onJoinedTogether: (WatchTogetherSession) -> Unit = {},
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val appearance by container.appearance.collectAsState()
    val authState by authSession.state.collectAsState()
    val authenticated = authState as? AuthState.Authenticated
    val prefs = authenticated?.user?.preferences ?: UserPreferences()
    val subStyle = prefs.effectiveSubtitleStyle
    val firstControlFocus = remember { FocusRequester() }
    var subScreen by remember { mutableStateOf<SettingsSubScreen?>(null) }
    var showAbout by remember { mutableStateOf(false) }
    var showPolicyPicker by remember { mutableStateOf(false) }
    var invitePolicy by remember { mutableStateOf<TogetherInvitePolicy?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val watchTogetherEnabled = authSession.watchTogetherEnabled

    LaunchedEffect(focusTrigger, subScreen) {
        if (subScreen == null) runCatching { firstControlFocus.requestFocus() }
    }

    LaunchedEffect(watchTogetherEnabled, authenticated?.user?.id) {
        if (watchTogetherEnabled) {
            invitePolicy = runCatching { authSession.client.togetherPeople().invitePolicy }.getOrNull() ?: TogetherInvitePolicy.EVERYONE
        }
    }

    fun updatePrefs(transform: (UserPreferences) -> UserPreferences) {
        scope.launch {
            try {
                authSession.updatePreferences(transform)
                errorMessage = null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = e.message ?: "Couldn't save settings."
            }
        }
    }

    when (subScreen) {
        SettingsSubScreen.JoinTogether -> {
            WatchTogetherJoinScreen(
                together = container.together,
                onJoined = { membership ->
                    subScreen = null
                    onJoinedTogether(membership)
                },
                onCancel = { subScreen = null },
            )
            return
        }
        SettingsSubScreen.TogetherPeople -> {
            WatchTogetherPeopleScreen(client = authSession.client, onDone = { subScreen = null })
            return
        }
        SettingsSubScreen.AvatarPicker -> {
            Box(modifier = Modifier.fillMaxSize().background(colors.canvas)) {
                AvatarPickerPanel(
                    current = authenticated?.user?.avatarIcon,
                    onPick = { icon ->
                        authSession.updateAvatarIcon(icon.key)
                        subScreen = null
                    },
                    onCancel = { subScreen = null },
                )
            }
            return
        }
        null -> Unit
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

        if (errorMessage != null) {
            item {
                Text(errorMessage.orEmpty(), color = colors.danger, fontSize = 13.sp)
            }
        }

        // ── Notifications ────────────────────────────────────────────────────
        item {
            SettingsGroup(
                title = "Notifications",
                footer = "Show Notifications in the sidebar for Watch Together invites, request updates, and alerts.",
            ) {
                SettingRow(
                    label = "Show Notifications",
                    subtitle = null,
                    valueLabel = if (prefs.isNotificationsEnabled) "On" else "Off",
                    onClick = { updatePrefs { it.copy(notificationsEnabled = !it.isNotificationsEnabled) } },
                )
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

        // ── Ratings ──────────────────────────────────────────────────────────
        item {
            val available = authSession.availableRatingSources
            val active = RatingSource.active(prefs.effectiveRatingSources, available)
            val fallbackNoteSource = active.firstOrNull()?.takeIf { RatingSource.TMDB !in active }
            SettingsGroup(
                title = "Ratings",
                footer = buildString {
                    append("Choose which ratings appear on the Home banner and media pages.")
                    if (fallbackNoteSource != null) {
                        append("\n\nNew titles often have no score from your sources yet. Their TMDB score is shown instead once enough people have rated it (50 votes, or 10 for an episode), and your source takes over as soon as it has one. Filters and Top Rated use ${fallbackNoteSource.displayName} only.")
                    }
                },
            ) {
                available.forEach { source ->
                    val enabled = source in prefs.effectiveRatingSources
                    SettingRow(
                        label = source.displayName,
                        subtitle = source.exampleText,
                        valueLabel = if (enabled) "On" else "Off",
                        onClick = {
                            updatePrefs { current ->
                                val next = current.effectiveRatingSources.toMutableList()
                                if (source in next) next.remove(source) else next.add(source)
                                current.copy(ratingSources = next)
                            }
                        },
                    )
                }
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

        // ── Watch Together ───────────────────────────────────────────────────
        if (watchTogetherEnabled) {
            item {
                SettingsGroup(
                    title = "Watch Together",
                    footer = "Start a room from any movie or episode page. Profiles in your own household can invite you unless you choose Nobody.",
                ) {
                    val inviteCount = container.together.invites.collectAsState().value.size
                    FormActionRow(
                        title = "Join a Room",
                        icon = Icons.Filled.Group,
                        trailingText = if (inviteCount > 0) {
                            if (inviteCount == 1) "1 Invite" else "$inviteCount Invites"
                        } else {
                            "Enter Code"
                        },
                        showChevron = true,
                        onClick = { subScreen = SettingsSubScreen.JoinTogether },
                    )
                    FormActionRow(
                        title = "Who Can Invite You",
                        icon = Icons.Filled.PersonAdd,
                        trailingText = (invitePolicy ?: TogetherInvitePolicy.EVERYONE).displayName,
                        showChevron = true,
                        onClick = { showPolicyPicker = true },
                    )
                    FormActionRow(
                        title = "People & Groups",
                        icon = Icons.Filled.Groups,
                        trailingText = "Manage",
                        showChevron = true,
                        onClick = { subScreen = SettingsSubScreen.TogetherPeople },
                    )
                }
            }
        }

        // ── Account ──────────────────────────────────────────────────────────
        item {
            SettingsGroup(title = "Account") {
                if (authenticated != null) {
                    Text(
                        text = "${authenticated.user.displayName} (@${authenticated.user.username}) · ${authenticated.serverUrl}",
                        color = colors.inkSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
                FormActionRow(
                    title = "Switch Profile",
                    trailingText = authenticated?.user?.displayName,
                    showChevron = true,
                    leading = {
                        ProfileAvatar(authenticated?.user?.avatarUrl, authenticated?.user?.avatarIcon, size = 22.dp)
                    },
                    onClick = onOpenProfiles,
                )
                FormActionRow(
                    title = "Profile Avatar",
                    trailingText = ProfileIcon.resolve(authenticated?.user?.avatarIcon).label,
                    showChevron = true,
                    leading = { ProfileAvatar(null, authenticated?.user?.avatarIcon, size = 22.dp) },
                    onClick = { subScreen = SettingsSubScreen.AvatarPicker },
                )
                FormActionRow(
                    title = "Switch Server",
                    onClick = { scope.launch { authSession.signOutAndSwitchServer() } },
                )
                FormActionRow(
                    title = "Sign Out",
                    titleColor = colors.danger,
                    onClick = { scope.launch { authSession.signOut() } },
                )
            }
        }

        // ── About ────────────────────────────────────────────────────────────
        item {
            SettingsGroup(title = "About") {
                FormActionRow(
                    title = "About Lune",
                    trailingText = appVersionLabel(),
                    onClick = { showAbout = true },
                )
            }
        }
    }

    if (showPolicyPicker) {
        LuneAlert(
            title = "Who Can Invite You",
            message = "Profiles in your own household can invite you unless you choose Nobody.",
            onDismiss = { showPolicyPicker = false },
            actions = TogetherInvitePolicy.entries.map { policy ->
                AlertAction(policy.displayName, primary = policy == invitePolicy) {
                    showPolicyPicker = false
                    val previous = invitePolicy
                    invitePolicy = policy
                    scope.launch {
                        try {
                            authSession.client.setTogetherInvitePolicy(policy)
                            errorMessage = null
                        } catch (e: Exception) {
                            invitePolicy = previous
                            errorMessage = WatchTogetherCoordinator.message(e, "Couldn’t update Watch Together setting.")
                        }
                    }
                }
            },
        )
    }

    if (showAbout) {
        val tagline = authenticated?.systemInfo?.tagline?.takeIf { it.isNotBlank() } ?: "Your universe. Your media."
        LuneAlert(
            title = "Lune",
            message = "$tagline\n${appVersionLabel()}\n\nThis product uses the TMDB API but is not endorsed or certified by TMDB.\n\nInformation courtesy of IMDb (https://www.imdb.com). Used with permission.",
            onDismiss = { showAbout = false },
            actions = listOf(AlertAction("Done", primary = true) { showAbout = false }),
        )
    }
}

private enum class SettingsSubScreen { JoinTogether, TogetherPeople, AvatarPicker }

private fun appVersionLabel(): String = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
