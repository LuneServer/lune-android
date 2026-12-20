package dev.luneserver.lune.tv.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.auth.AuthState
import dev.luneserver.lune.core.network.models.AnimeAudioMode
import dev.luneserver.lune.core.network.models.PosterBadge
import dev.luneserver.lune.core.network.models.RatingSource
import dev.luneserver.lune.core.network.models.SubtitleStyle
import dev.luneserver.lune.core.network.models.TogetherInvitePolicy
import dev.luneserver.lune.core.network.models.UserPreferences
import dev.luneserver.lune.core.network.playback.AutoSkipMode
import dev.luneserver.lune.core.ui.tokens.LuneAppearance
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.AppContainer
import dev.luneserver.lune.tv.BuildConfig
import dev.luneserver.lune.tv.common.AlertAction
import dev.luneserver.lune.tv.common.FormActionRow
import dev.luneserver.lune.tv.common.LuneAlert
import dev.luneserver.lune.tv.common.LunePickerDialog
import dev.luneserver.lune.tv.common.PickerOption
import dev.luneserver.lune.tv.common.SettingsGroup
import dev.luneserver.lune.tv.navigation.AppRouter
import dev.luneserver.lune.tv.profiles.AvatarPickerPanel
import dev.luneserver.lune.tv.profiles.ProfileAvatar
import dev.luneserver.lune.tv.profiles.ProfileIcon
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import dev.luneserver.lune.tv.together.WatchTogetherJoinScreen
import dev.luneserver.lune.tv.together.WatchTogetherPeopleScreen
import dev.luneserver.lune.tv.together.WatchTogetherSession
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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

private enum class SettingsCategory(val title: String, val icon: ImageVector) {
    DISPLAY("Display", Icons.Filled.Tune),
    PLAYBACK("Playback", Icons.Filled.PlayArrow),
    SUBTITLES("Subtitles", Icons.Filled.ClosedCaption),
    RATINGS("Ratings", Icons.Filled.Star),
    WATCH_TOGETHER("Watch Together", Icons.Filled.Group),
    ACCOUNT("Account", Icons.Filled.AccountCircle),
}

private enum class SettingsPicker {
    AUDIO_LANGUAGE,
    SUBTITLE_LANGUAGE,
    INVITE_POLICY,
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
    val firstCategoryFocus = remember { FocusRequester() }

    val watchTogetherEnabled = authSession.watchTogetherEnabled
    val categories = remember(watchTogetherEnabled) {
        SettingsCategory.entries.filter { it != SettingsCategory.WATCH_TOGETHER || watchTogetherEnabled }
    }
    var selectedCategory by remember { mutableStateOf(SettingsCategory.DISPLAY) }
    var subScreen by remember { mutableStateOf<SettingsSubScreen?>(null) }
    var activePicker by remember { mutableStateOf<SettingsPicker?>(null) }
    var showAbout by remember { mutableStateOf(false) }
    var confirmForgetServer by remember { mutableStateOf(false) }
    var invitePolicy by remember { mutableStateOf<TogetherInvitePolicy?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(watchTogetherEnabled) {
        if (!watchTogetherEnabled && selectedCategory == SettingsCategory.WATCH_TOGETHER) {
            selectedCategory = SettingsCategory.DISPLAY
        }
    }

    LaunchedEffect(focusTrigger, subScreen) {
        if (subScreen == null) runCatching { firstCategoryFocus.requestFocus() }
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

    // Native two-pane TV Settings: category rail on the left, focused FormActionRow groups on the right.
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = LuneSpacing.screenHorizontal, vertical = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        // ── Left Category Rail ───────────────────────────────────────────────
        Column(
            modifier = Modifier
                .width(232.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text("Settings", color = colors.inkStrong, style = LuneFont.heroTitle)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                categories.forEachIndexed { idx, cat ->
                    val isSelected = cat == selectedCategory
                    FormActionRow(
                        title = cat.title,
                        icon = cat.icon,
                        iconTint = if (isSelected) colors.inkStrong else colors.inkSecondary,
                        emphasized = isSelected,
                        showChevron = isSelected,
                        modifier = Modifier
                            .then(if (idx == 0) Modifier.focusRequester(firstCategoryFocus) else Modifier)
                            .onFocusChanged { if (it.isFocused) selectedCategory = cat },
                        onClick = { selectedCategory = cat },
                    )
                }
            }
        }

        // ── Right Detail Pane (constrained width, uniform full-width rows) ───
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .widthIn(max = 580.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (errorMessage != null) {
                item(key = "error") {
                    Text(errorMessage.orEmpty(), color = colors.danger, fontSize = 13.sp)
                }
            }

            when (selectedCategory) {
                SettingsCategory.DISPLAY -> {
                    item(key = "display_group") {
                        SettingsGroup(title = "Display") {
                            FormActionRow(
                                title = "Appearance",
                                subtitle = "Playback always stays dark.",
                                trailingText = appearance.displayName,
                                onClick = {
                                    val all = LuneAppearance.entries
                                    container.setAppearance(all[(all.indexOf(appearance) + 1) % all.size])
                                },
                            )
                            FormActionRow(
                                title = "Combine Continue watching & Next up",
                                subtitle = "Merge both into a single Home shelf sorted by last played.",
                                trailingText = if (prefs.combineNextUp) "On" else "Off",
                                onClick = { updatePrefs { it.copy(combineNextUp = !it.combineNextUp) } },
                            )
                        }
                    }

                    item(key = "poster_badges_group") {
                        SettingsGroup(
                            title = "Poster badges",
                            footer = "Badges are off by default so artwork stays clean. Turn on any metadata you want shown on poster corners.",
                        ) {
                            PosterBadge.entries.forEach { badge ->
                                val enabled = badge in (prefs.posterBadges ?: emptyList())
                                FormActionRow(
                                    title = badge.displayName,
                                    trailingText = if (enabled) "Shown" else "Hidden",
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

                    item(key = "notifications_group") {
                        SettingsGroup(
                            title = "Notifications",
                            footer = "Show Notifications in the sidebar for Watch Together invites, request updates, and alerts.",
                        ) {
                            FormActionRow(
                                title = "Show notifications",
                                trailingText = if (prefs.isNotificationsEnabled) "On" else "Off",
                                onClick = { updatePrefs { it.copy(notificationsEnabled = !it.isNotificationsEnabled) } },
                            )
                        }
                    }
                }

                SettingsCategory.PLAYBACK -> {
                    item(key = "playback_group") {
                        SettingsGroup(title = "Playback & languages") {
                            FormActionRow(
                                title = "Anime audio & subtitles",
                                subtitle = "Only for anime libraries. Movies, TV and everything else follow your audio and subtitle languages.",
                                trailingText = prefs.animeAudio.displayName,
                                onClick = {
                                    val next = if (prefs.animeAudio == AnimeAudioMode.SUBBED) AnimeAudioMode.DUBBED else AnimeAudioMode.SUBBED
                                    updatePrefs { it.copy(animeAudio = next) }
                                },
                            )
                            FormActionRow(
                                title = "Audio language",
                                subtitle = "Plays this language when a file has it, otherwise the file's default track.",
                                trailingText = audioLanguageLabel(prefs.audioLanguage),
                                showChevron = true,
                                onClick = { activePicker = SettingsPicker.AUDIO_LANGUAGE },
                            )
                            FormActionRow(
                                title = "Subtitle language",
                                subtitle = "Your language: subtitles in it turn on whenever the audio is in another language.",
                                trailingText = subtitleLanguageLabel(prefs.subtitleLanguage),
                                showChevron = true,
                                onClick = { activePicker = SettingsPicker.SUBTITLE_LANGUAGE },
                            )
                            FormActionRow(
                                title = "Always show subtitles",
                                subtitle = "When off, subtitles still appear for foreign-language audio.",
                                trailingText = if (prefs.subtitlesEnabled) "On" else "Off",
                                onClick = { updatePrefs { it.copy(subtitlesEnabled = !it.subtitlesEnabled) } },
                            )
                            FormActionRow(
                                title = "Autoplay next episode",
                                subtitle = "Shows Up Next when closing credits begin.",
                                trailingText = if (prefs.autoplayNext) "On" else "Off",
                                onClick = { updatePrefs { it.copy(autoplayNext = !it.autoplayNext) } },
                            )
                            FormActionRow(
                                title = "Show chapter markers",
                                subtitle = "Display chapter ticks on the player scrubber.",
                                trailingText = if (prefs.showChapterMarkers) "On" else "Off",
                                onClick = { updatePrefs { it.copy(showChapterMarkers = !it.showChapterMarkers) } },
                            )
                        }
                    }

                    item(key = "skip_group") {
                        SettingsGroup(title = "Skip intros & credits") {
                            val modes = AutoSkipMode.entries
                            FormActionRow(
                                title = "Skip intro",
                                trailingText = prefs.autoSkipIntro.displayName,
                                onClick = {
                                    updatePrefs { it.copy(autoSkipIntro = modes[(modes.indexOf(it.autoSkipIntro) + 1) % modes.size]) }
                                },
                            )
                            FormActionRow(
                                title = "Skip recap",
                                trailingText = prefs.autoSkipRecap.displayName,
                                onClick = {
                                    updatePrefs { it.copy(autoSkipRecap = modes[(modes.indexOf(it.autoSkipRecap) + 1) % modes.size]) }
                                },
                            )
                            FormActionRow(
                                title = "Skip credits",
                                subtitle = "Episodes only; movie credits are never auto-skipped.",
                                trailingText = prefs.autoSkipCredits.displayName,
                                onClick = {
                                    updatePrefs { it.copy(autoSkipCredits = modes[(modes.indexOf(it.autoSkipCredits) + 1) % modes.size]) }
                                },
                            )
                        }
                    }
                }

                SettingsCategory.SUBTITLES -> {
                    item(key = "sub_style_group") {
                        SettingsGroup(
                            title = "Subtitle style",
                            footer = "Synced with your Lune account across TV and web.",
                        ) {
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

                            FormActionRow(
                                title = "Size",
                                trailingText = subStyle.size.displayName,
                                onClick = {
                                    val sizes = SubtitleStyle.Size.entries
                                    val next = sizes[(sizes.indexOf(subStyle.size) + 1) % sizes.size]
                                    updatePrefs { it.copy(subtitleStyle = subStyle.copy(size = next)) }
                                },
                            )
                            FormActionRow(
                                title = "Colour",
                                trailingText = subStyle.color.displayName,
                                onClick = {
                                    val cols = SubtitleStyle.Color.entries
                                    val next = cols[(cols.indexOf(subStyle.color) + 1) % cols.size]
                                    updatePrefs { it.copy(subtitleStyle = subStyle.copy(color = next)) }
                                },
                            )
                            FormActionRow(
                                title = "Background box",
                                trailingText = if (subStyle.background) "On" else "Off",
                                onClick = {
                                    updatePrefs { it.copy(subtitleStyle = subStyle.copy(background = !subStyle.background)) }
                                },
                            )
                            FormActionRow(
                                title = "Glyph outline",
                                trailingText = if (subStyle.outline) "On" else "Off",
                                onClick = {
                                    updatePrefs { it.copy(subtitleStyle = subStyle.copy(outline = !subStyle.outline)) }
                                },
                            )
                        }
                    }
                }

                SettingsCategory.RATINGS -> {
                    item(key = "ratings_group") {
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
                                FormActionRow(
                                    title = source.displayName,
                                    subtitle = source.exampleText,
                                    trailingText = if (enabled) "On" else "Off",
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
                }

                SettingsCategory.WATCH_TOGETHER -> {
                    item(key = "together_group") {
                        SettingsGroup(
                            title = "Watch Together",
                            footer = "Start a room from any movie or episode page. Profiles in your own household can invite you unless you choose Nobody.",
                        ) {
                            val inviteCount = container.together.invites.collectAsState().value.size
                            FormActionRow(
                                title = "Join a room",
                                icon = Icons.Filled.Group,
                                trailingText = if (inviteCount > 0) {
                                    if (inviteCount == 1) "1 invite" else "$inviteCount invites"
                                } else {
                                    "Enter code"
                                },
                                showChevron = true,
                                onClick = { subScreen = SettingsSubScreen.JoinTogether },
                            )
                            FormActionRow(
                                title = "Who can invite you",
                                icon = Icons.Filled.PersonAdd,
                                trailingText = (invitePolicy ?: TogetherInvitePolicy.EVERYONE).displayName,
                                showChevron = true,
                                onClick = { activePicker = SettingsPicker.INVITE_POLICY },
                            )
                            FormActionRow(
                                title = "People & groups",
                                icon = Icons.Filled.Groups,
                                trailingText = "Manage",
                                showChevron = true,
                                onClick = { subScreen = SettingsSubScreen.TogetherPeople },
                            )
                        }
                    }
                }

                SettingsCategory.ACCOUNT -> {
                    item(key = "account_group") {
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
                                title = "Switch profile",
                                trailingText = authenticated?.user?.displayName,
                                showChevron = true,
                                leading = {
                                    ProfileAvatar(authenticated?.user?.avatarUrl, authenticated?.user?.avatarIcon, size = 22.dp)
                                },
                                onClick = onOpenProfiles,
                            )
                            FormActionRow(
                                title = "Profile avatar",
                                trailingText = ProfileIcon.resolve(authenticated?.user?.avatarIcon).label,
                                showChevron = true,
                                leading = { ProfileAvatar(null, authenticated?.user?.avatarIcon, size = 22.dp) },
                                onClick = { subScreen = SettingsSubScreen.AvatarPicker },
                            )
                            FormActionRow(
                                title = "Switch server",
                                onClick = { scope.launch { authSession.signOutAndSwitchServer() } },
                            )
                            FormActionRow(
                                title = "Sign out",
                                titleColor = colors.danger,
                                onClick = { scope.launch { authSession.signOut() } },
                            )
                        }
                    }

                    item(key = "server_group") {
                        val host = authenticated?.serverUrl?.let(::serverHost).orEmpty()
                        SettingsGroup(
                            title = "Server",
                            footer = if (authSession.isAirlockPaired) {
                                "Signing out keeps this TV paired. Forgetting the server removes the pairing, so you’d need a new code to come back."
                            } else {
                                null
                            },
                        ) {
                            if (authSession.isAirlockPaired) {
                                FormActionRow(
                                    title = "This device is paired with $host",
                                    subtitle = "Secured by Lune Airlock",
                                    icon = Icons.Filled.Lock,
                                    enabled = false,
                                    onClick = {},
                                )
                            }
                            FormActionRow(
                                title = "Forget this server",
                                titleColor = colors.danger,
                                onClick = { confirmForgetServer = true },
                            )
                        }
                    }

                    item(key = "about_group") {
                        SettingsGroup(title = "About") {
                            FormActionRow(
                                title = "About Lune",
                                trailingText = appVersionLabel(),
                                showChevron = true,
                                onClick = { showAbout = true },
                            )
                        }
                    }
                }
            }
        }
    }

    when (activePicker) {
        SettingsPicker.AUDIO_LANGUAGE -> {
            val current = prefs.audioLanguage?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            LunePickerDialog(
                title = "Audio language",
                options = AUDIO_LANGUAGE_OPTIONS.map { (code, label) ->
                    PickerOption(label = label, selected = code == current) {
                        updatePrefs { it.copy(audioLanguage = code) }
                    }
                },
                onDismiss = { activePicker = null },
            )
        }
        SettingsPicker.SUBTITLE_LANGUAGE -> {
            val current = prefs.subtitleLanguage?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "en"
            LunePickerDialog(
                title = "Subtitle language",
                options = PREFERENCE_LANGUAGES.map { (code, label) ->
                    PickerOption(label = label, selected = code == current) {
                        updatePrefs { it.copy(subtitleLanguage = code) }
                    }
                },
                onDismiss = { activePicker = null },
            )
        }
        SettingsPicker.INVITE_POLICY -> {
            val current = invitePolicy ?: TogetherInvitePolicy.EVERYONE
            LunePickerDialog(
                title = "Who can invite you",
                options = TogetherInvitePolicy.entries.map { policy ->
                    PickerOption(label = policy.displayName, selected = policy == current) {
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
                onDismiss = { activePicker = null },
            )
        }
        null -> Unit
    }

    if (confirmForgetServer) {
        val host = authenticated?.serverUrl?.let(::serverHost) ?: "this server"
        val paired = authSession.isAirlockPaired
        LuneAlert(
            title = "Forget $host?",
            message = if (paired) {
                "This TV will sign out and remove its pairing. To use $host again, you’ll need a new pairing code from your phone."
            } else {
                "This TV will sign out and forget the server address."
            },
            onDismiss = { confirmForgetServer = false },
            actions = listOf(
                AlertAction("Cancel", primary = true) { confirmForgetServer = false },
                AlertAction("Forget Server", destructive = true) {
                    confirmForgetServer = false
                    scope.launch { authSession.forgetServer() }
                },
            ),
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

private fun serverHost(url: String): String =
    url.toHttpUrlOrNull()?.host?.takeIf { it.isNotBlank() } ?: url

private fun appVersionLabel(): String = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
