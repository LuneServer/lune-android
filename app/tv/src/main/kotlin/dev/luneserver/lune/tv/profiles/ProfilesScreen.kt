package dev.luneserver.lune.tv.profiles

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.models.CreateProfileRequest
import dev.luneserver.lune.core.network.models.ProfileSummaryDTO
import dev.luneserver.lune.core.network.models.ProfileSwitchRequirement
import dev.luneserver.lune.core.network.models.UserDTO
import dev.luneserver.lune.core.ui.brand.LuneHorizonMark
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePillBadge
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.AlertAction
import dev.luneserver.lune.tv.common.FormActionRow
import dev.luneserver.lune.tv.common.LuneAlert
import dev.luneserver.lune.tv.common.SettingRow
import dev.luneserver.lune.tv.common.SettingsGroup
import dev.luneserver.lune.tv.common.TvInputField
import dev.luneserver.lune.tv.navigation.AppRouter
import kotlinx.coroutines.launch

/** Household profile rules shared by the switcher and Create Profile (lune-apple `ProfileRules`). */
object ProfileRules {
    const val MAX_MANAGED_PROFILES = 10
    const val KIDS_DEFAULT_RATING = "PG"
    val contentRatings = listOf("G", "PG", "PG-13", "R", "NC-17")
    const val MAX_NAME_LENGTH = 64

    fun canAddProfile(currentUser: UserDTO?, profiles: List<ProfileSummaryDTO>): Boolean {
        val user = currentUser ?: return false
        if (user.isManaged || user.isKids) return false
        return profiles.count { it.isManaged } < MAX_MANAGED_PROFILES
    }

    fun ratingLabel(maxRating: String?, isKids: Boolean): String =
        maxRating ?: if (isKids) "$KIDS_DEFAULT_RATING (Kids default)" else "No Limit"

    fun switcherSubtitle(profileCount: Int, isLoading: Boolean, canAddProfile: Boolean): String {
        if (profileCount != 1 || isLoading) return "Select a profile in your household."
        return if (canAddProfile) "Add a profile for everyone who watches." else "This is the only profile in your household."
    }
}

private sealed interface ProfileOverlay {
    data class Pin(val profile: ProfileSummaryDTO, val asksOwner: Boolean) : ProfileOverlay
    data class OwnerPassword(val profile: ProfileSummaryDTO) : ProfileOverlay
    data object AvatarPicker : ProfileOverlay
    data object CreateProfile : ProfileOverlay
}

/**
 * "Who's Watching?" (tvOS `ProfileSwitcherView`, embedded as the sidebar profile tab): household
 * profile cards, PIN / owner PIN keypad and owner password prompts, Customize Avatar, and Add Profile.
 */
@Composable
fun ProfilesScreen(
    authSession: AuthSession,
    router: AppRouter,
    onSwitched: () -> Unit,
    focusTrigger: Int = 0,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val epoch by router.libraryRefreshEpoch.collectAsState()
    val authState by authSession.state.collectAsState()
    val currentUser = authSession.currentUser

    var profiles by remember { mutableStateOf<List<ProfileSummaryDTO>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var switching by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf<ProfileOverlay?>(null) }
    var promptError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    val firstCardFocus = remember { FocusRequester() }

    LaunchedEffect(epoch, reloadNonce, authState) {
        loading = true
        errorMessage = null
        try {
            profiles = authSession.client.listProfiles()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            errorMessage = e.message
        }
        loading = false
    }

    LaunchedEffect(focusTrigger, profiles.isNotEmpty(), overlay) {
        if (overlay == null && profiles.isNotEmpty()) runCatching { firstCardFocus.requestFocus() }
    }

    val canAddProfile = !loading && ProfileRules.canAddProfile(currentUser, profiles)

    fun openPrompt(profile: ProfileSummaryDTO, requirement: ProfileSwitchRequirement) {
        promptError = null
        overlay = when (requirement) {
            ProfileSwitchRequirement.OWNER_PASSWORD -> ProfileOverlay.OwnerPassword(profile)
            ProfileSwitchRequirement.PIN -> ProfileOverlay.Pin(profile, asksOwner = false)
            ProfileSwitchRequirement.OWNER_PIN -> ProfileOverlay.Pin(profile, asksOwner = true)
        }
    }

    fun currentRequirement(): ProfileSwitchRequirement? = when (val o = overlay) {
        is ProfileOverlay.Pin -> if (o.asksOwner) ProfileSwitchRequirement.OWNER_PIN else ProfileSwitchRequirement.PIN
        is ProfileOverlay.OwnerPassword -> ProfileSwitchRequirement.OWNER_PASSWORD
        else -> null
    }

    fun performSwitch(profile: ProfileSummaryDTO, pin: String? = null, password: String? = null) {
        if (switching) return
        switching = true
        errorMessage = null
        promptError = null
        scope.launch {
            try {
                authSession.switchProfile(profile.id, pin = pin, password = password)
                overlay = null
                router.dismissPlayback()
                router.notifyLibraryMutation()
                onSwitched()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: LuneApiError) {
                val requirement = e.profileAuthChallenge?.switchRequirement
                    ?: if (e is LuneApiError.PinRequired) ProfileSwitchRequirement.PIN else null
                when {
                    requirement != null && currentRequirement() != requirement -> openPrompt(profile, requirement)
                    currentRequirement() != null -> promptError = e.message
                    else -> errorMessage = e.message
                }
            } catch (e: Exception) {
                if (currentRequirement() != null) promptError = e.message else errorMessage = e.message
            } finally {
                switching = false
            }
        }
    }

    fun select(profile: ProfileSummaryDTO, isCurrent: Boolean) {
        errorMessage = null
        if (isCurrent) {
            onSwitched()
            return
        }
        val requirement = profile.effectiveSwitchRequirement
        if (requirement != null) openPrompt(profile, requirement) else performSwitch(profile)
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.canvas)) {
        when (val o = overlay) {
            is ProfileOverlay.Pin -> PinEntryPanel(
                profile = o.profile,
                asksOwner = o.asksOwner,
                isSubmitting = switching,
                errorMessage = promptError,
                onSubmit = { performSwitch(o.profile, pin = it) },
                onCancel = { overlay = null; promptError = null },
            )
            is ProfileOverlay.OwnerPassword -> OwnerPasswordPanel(
                profile = o.profile,
                isSubmitting = switching,
                errorMessage = promptError,
                onSubmit = { performSwitch(o.profile, password = it) },
                onCancel = { overlay = null; promptError = null },
            )
            ProfileOverlay.AvatarPicker -> AvatarPickerPanel(
                current = currentUser?.avatarIcon,
                onPick = { icon ->
                    authSession.updateAvatarIcon(icon.key)
                    profiles = profiles.map { if (it.id == currentUser?.id) it.copy(avatarIcon = icon.key) else it }
                    overlay = null
                },
                onCancel = { overlay = null },
            )
            ProfileOverlay.CreateProfile -> CreateProfilePanel(
                authSession = authSession,
                onCreated = { created ->
                    profiles = profiles + created
                    overlay = null
                    reloadNonce++
                },
                onCancel = { overlay = null },
            )
            null -> Column(
                modifier = Modifier.fillMaxSize().padding(vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LuneHorizonMark(size = 30.dp, includeClearspace = false)
                    Text("Who's Watching?", color = colors.inkStrong, style = LuneFont.heroTitle)
                    Text(
                        ProfileRules.switcherSubtitle(profiles.size, loading, canAddProfile),
                        color = colors.inkSecondary,
                        style = LuneFont.body,
                    )
                }
                when {
                    loading && profiles.isEmpty() -> CircularProgressIndicator(color = colors.inkSecondary)
                    errorMessage != null && profiles.isEmpty() -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(errorMessage.orEmpty(), color = colors.danger, style = LuneFont.body)
                        LuneGlassButton(text = "Try Again", onClick = { reloadNonce++ })
                    }
                    profiles.isEmpty() -> Text(
                        "No other household profiles are available.\nAsk the account owner to add household profiles.",
                        color = colors.inkSecondary,
                        textAlign = TextAlign.Center,
                    )
                    else -> LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 40.dp, vertical = 10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(profiles, key = { it.id }) { profile ->
                            val isCurrent = profile.current || profile.id == currentUser?.id
                            val icon = if (isCurrent) currentUser?.avatarIcon ?: profile.avatarIcon else profile.avatarIcon
                            ProfileCard(
                                profile = profile,
                                avatarIcon = icon,
                                isCurrent = isCurrent,
                                enabled = !switching,
                                modifier = if (profile == profiles.first()) Modifier.focusRequester(firstCardFocus) else Modifier,
                                onClick = { select(profile, isCurrent) },
                            )
                        }
                        if (canAddProfile) {
                            item(key = "add") {
                                AddProfileCard(enabled = !switching, onClick = { overlay = ProfileOverlay.CreateProfile })
                            }
                        }
                    }
                }
                if (errorMessage != null && profiles.isNotEmpty()) {
                    Text(errorMessage.orEmpty(), color = colors.danger, fontSize = 13.sp)
                }
                if (switching) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = colors.inkSecondary, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Switching profile…", color = colors.inkSecondary, fontSize = 13.sp)
                    }
                } else {
                    LuneGlassButton(
                        text = "Customize Avatar",
                        icon = Icons.Filled.Face,
                        onClick = { overlay = ProfileOverlay.AvatarPicker },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ProfileCard(
    profile: ProfileSummaryDTO,
    avatarIcon: String?,
    isCurrent: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    Column(
        modifier = Modifier.width(120.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box {
            Surface(
                onClick = onClick,
                enabled = enabled,
                modifier = modifier.size(96.dp),
                shape = ClickableSurfaceDefaults.shape(CircleShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
                border = ClickableSurfaceDefaults.border(
                    border = Border(BorderStroke(1.5.dp, colors.tone.copy(alpha = if (isCurrent) 0.45f else 0.18f)), shape = CircleShape),
                    focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = CircleShape),
                ),
                colors = ClickableSurfaceDefaults.colors(containerColor = colors.surface, focusedContainerColor = colors.surface),
            ) {
                ProfileAvatar(profile.avatarUrl, avatarIcon, size = 96.dp)
            }
            profile.effectiveSwitchRequirement?.let { requirement ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp, y = 2.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(colors.elevated)
                        .border(1.dp, colors.tone.copy(alpha = 0.24f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (requirement == ProfileSwitchRequirement.PIN) Icons.Filled.Lock else Icons.Filled.Key,
                        contentDescription = "Locked",
                        tint = colors.ink,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
        Text(
            profile.displayName,
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (isCurrent) LunePillBadge(text = "Current")
            if (profile.isKids) LunePillBadge(text = "Kids")
            profile.maxContentRating?.takeIf { it.isNotEmpty() }?.let { LunePillBadge(text = it) }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AddProfileCard(enabled: Boolean, onClick: () -> Unit) {
    val colors = LuneThemeTokens.colors
    Column(
        modifier = Modifier.width(120.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(96.dp),
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.5.dp, colors.tone.copy(alpha = 0.18f)), shape = CircleShape),
                focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = CircleShape),
            ),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = colors.tone.copy(alpha = 0.08f),
                focusedContainerColor = colors.tone.copy(alpha = 0.16f),
            ),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Add, contentDescription = null, tint = colors.ink, modifier = Modifier.size(34.dp))
            }
        }
        Text("Add Profile", color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ── PIN / owner prompts ──────────────────────────────────────────────────────

private const val MIN_PIN_LENGTH = 4
private const val MAX_PIN_LENGTH = 8
private val KEYPAD_ROWS = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("clear", "0", "delete"))

@Composable
private fun PromptHeader(profile: ProfileSummaryDTO, message: String) {
    val colors = LuneThemeTokens.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ProfileAvatar(profile.avatarUrl, profile.avatarIcon, size = 64.dp)
        Text(profile.displayName, color = colors.inkStrong, style = LuneFont.sectionTitle)
        Text(message, color = colors.inkSecondary, style = LuneFont.body, textAlign = TextAlign.Center)
    }
}

@Composable
private fun PinEntryPanel(
    profile: ProfileSummaryDTO,
    asksOwner: Boolean,
    isSubmitting: Boolean,
    errorMessage: String?,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    var pin by remember(profile.id, asksOwner) { mutableStateOf("") }
    val firstKey = remember { FocusRequester() }
    LaunchedEffect(profile.id, asksOwner) { runCatching { firstKey.requestFocus() } }
    // A rejected PIN clears the entry so the next attempt starts fresh.
    LaunchedEffect(errorMessage) { if (errorMessage != null) pin = "" }
    androidx.activity.compose.BackHandler(onBack = onCancel)

    fun submit() {
        if (pin.length >= MIN_PIN_LENGTH && !isSubmitting) onSubmit(pin)
    }

    Row(
        modifier = Modifier.fillMaxSize().padding(40.dp),
        horizontalArrangement = Arrangement.spacedBy(56.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 340.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PromptHeader(
                profile,
                if (asksOwner) "Ask the account owner to enter their PIN." else "Enter the PIN for this profile.",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val slots = maxOf(MIN_PIN_LENGTH, minOf(MAX_PIN_LENGTH, pin.length))
                repeat(slots) { index ->
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(if (index < pin.length) colors.ink else Color.Transparent)
                            .border(1.5.dp, colors.inkSecondary, CircleShape),
                    )
                }
            }
            if (errorMessage != null) Text(errorMessage, color = colors.danger, fontSize = 13.sp, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LunePrimaryButton(
                    text = if (isSubmitting) "Checking…" else "Continue",
                    enabled = pin.length >= MIN_PIN_LENGTH && !isSubmitting,
                    onClick = ::submit,
                )
                LuneGlassButton(text = "Back", icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = onCancel)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            KEYPAD_ROWS.forEachIndexed { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEachIndexed { colIndex, key ->
                        KeypadButton(
                            key = key,
                            enabled = !isSubmitting,
                            modifier = if (rowIndex == 0 && colIndex == 0) Modifier.focusRequester(firstKey) else Modifier,
                            onClick = {
                                when (key) {
                                    "clear" -> pin = ""
                                    "delete" -> pin = pin.dropLast(1)
                                    else -> if (pin.length < MAX_PIN_LENGTH) {
                                        pin += key
                                        if (pin.length == MAX_PIN_LENGTH) submit()
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun KeypadButton(key: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LuneThemeTokens.colors
    val focusedBg = if (colors.isDark) colors.accent else colors.inkStrong
    val focusedFg = if (colors.isDark) colors.onAccent else colors.surface
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(width = 72.dp, height = 52.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(LuneRadius.md)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.tone.copy(alpha = 0.08f),
            contentColor = colors.ink,
            focusedContainerColor = focusedBg,
            focusedContentColor = focusedFg,
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when (key) {
                "clear" -> Text("Clear", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                "delete" -> Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                else -> Text(key, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun OwnerPasswordPanel(
    profile: ProfileSummaryDTO,
    isSubmitting: Boolean,
    errorMessage: String?,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    var password by remember(profile.id) { mutableStateOf("") }
    androidx.activity.compose.BackHandler(onBack = onCancel)
    Column(
        modifier = Modifier.fillMaxSize().padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        PromptHeader(profile, "Ask the account owner to enter their password.")
        TvInputField(
            label = "Owner Password",
            value = password,
            onValueChange = { password = it },
            isPassword = true,
            modifier = Modifier.widthIn(max = 380.dp),
        )
        if (errorMessage != null) Text(errorMessage, color = colors.danger, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LunePrimaryButton(
                text = if (isSubmitting) "Checking…" else "Continue",
                enabled = password.isNotEmpty() && !isSubmitting,
                onClick = { if (password.isNotEmpty()) onSubmit(password) },
            )
            LuneGlassButton(text = "Back", icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = onCancel)
        }
    }
}

// ── Avatar picker ────────────────────────────────────────────────────────────

/** Grid of the 10 bundled avatars; [onPick] saves (or, for Create Profile, just selects) one. */
@Composable
internal fun AvatarPickerPanel(
    current: String?,
    onPick: suspend (ProfileIcon) -> Unit,
    onCancel: () -> Unit,
    title: String = "Choose Profile Avatar",
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val selected = ProfileIcon.resolve(current)
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
    androidx.activity.compose.BackHandler(onBack = onCancel)

    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
    ) {
        Text(title, color = colors.inkStrong, style = LuneFont.sectionTitle)
        ProfileIcon.entries.chunked(5).forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEachIndexed { colIndex, icon ->
                    AvatarTile(
                        icon = icon,
                        isSelected = icon == selected,
                        enabled = !saving,
                        modifier = if (rowIndex == 0 && colIndex == 0) Modifier.focusRequester(firstFocus) else Modifier,
                        onClick = {
                            saving = true
                            error = null
                            scope.launch {
                                try {
                                    onPick(icon)
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    error = e.message
                                } finally {
                                    saving = false
                                }
                            }
                        },
                    )
                }
            }
        }
        if (error != null) Text(error.orEmpty(), color = colors.danger, fontSize = 13.sp)
        if (saving) {
            Text("Saving avatar…", color = colors.inkSecondary, fontSize = 13.sp)
        } else {
            LuneGlassButton(text = "Cancel", icon = Icons.Filled.Close, onClick = onCancel)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AvatarTile(icon: ProfileIcon, isSelected: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LuneThemeTokens.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box {
            Surface(
                onClick = onClick,
                enabled = enabled,
                modifier = modifier.size(80.dp),
                shape = ClickableSurfaceDefaults.shape(CircleShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
                border = ClickableSurfaceDefaults.border(
                    border = Border(
                        BorderStroke(if (isSelected) 2.5.dp else 1.dp, if (isSelected) colors.accent else colors.tone.copy(alpha = 0.18f)),
                        shape = CircleShape,
                    ),
                    focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = CircleShape),
                ),
                colors = ClickableSurfaceDefaults.colors(containerColor = colors.surface, focusedContainerColor = colors.surface),
            ) {
                ProfileAvatar(null, icon.key, size = 80.dp)
            }
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(colors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Check, contentDescription = "Selected", tint = colors.onAccent, modifier = Modifier.size(14.dp))
                }
            }
        }
        Text(icon.label, color = colors.inkSecondary, fontSize = 12.sp)
    }
}

// ── Create Profile ───────────────────────────────────────────────────────────

@Composable
private fun CreateProfilePanel(
    authSession: AuthSession,
    onCreated: (ProfileSummaryDTO) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf(ProfileIcon.Default) }
    var isKids by remember { mutableStateOf(false) }
    var maxRating by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pickingIcon by remember { mutableStateOf(false) }
    var pickingRating by remember { mutableStateOf(false) }
    val trimmed = name.trim()
    val canCreate = trimmed.isNotEmpty() && trimmed.length <= ProfileRules.MAX_NAME_LENGTH && !saving

    if (pickingIcon) {
        AvatarPickerPanel(
            current = icon.key,
            title = "Choose an Avatar",
            onPick = { icon = it; pickingIcon = false },
            onCancel = { pickingIcon = false },
        )
        return
    }
    androidx.activity.compose.BackHandler(enabled = !saving, onBack = onCancel)

    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.width(220.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProfileAvatar(null, icon.key, size = 112.dp)
            Text(
                if (trimmed.isEmpty()) "New Profile" else trimmed,
                color = colors.inkStrong,
                style = LuneFont.sectionTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (error != null) Text(error.orEmpty(), color = colors.danger, fontSize = 13.sp, textAlign = TextAlign.Center)
            if (saving) Text("Creating profile…", color = colors.inkSecondary, fontSize = 13.sp)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            SettingsGroup(title = "Add Profile") {
                TvInputField(label = "Name", value = name, onValueChange = { name = it.take(ProfileRules.MAX_NAME_LENGTH) })
                FormActionRow(title = "Avatar", trailingText = icon.label, showChevron = true, onClick = { pickingIcon = true })
            }
            SettingsGroup(
                title = "Parental Controls",
                footer = "Profiles have no password and share your libraries. Add a PIN or limit libraries in the Lune web app.",
            ) {
                SettingRow(
                    label = "Kids Profile",
                    subtitle = null,
                    valueLabel = if (isKids) "On" else "Off",
                    onClick = { isKids = !isKids },
                )
                FormActionRow(
                    title = "Maximum Rating",
                    trailingText = ProfileRules.ratingLabel(maxRating, isKids),
                    showChevron = true,
                    onClick = { pickingRating = true },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LunePrimaryButton(
                    text = if (saving) "Creating…" else "Create Profile",
                    icon = Icons.Filled.Add,
                    enabled = canCreate,
                    onClick = {
                        if (!canCreate) return@LunePrimaryButton
                        saving = true
                        error = null
                        scope.launch {
                            try {
                                val created = authSession.client.createProfile(
                                    CreateProfileRequest(
                                        displayName = trimmed,
                                        avatarIcon = icon.key,
                                        isKids = isKids,
                                        maxContentRating = maxRating,
                                    ),
                                )
                                onCreated(created)
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = e.message
                            } finally {
                                saving = false
                            }
                        }
                    },
                )
                LuneGlassButton(text = "Cancel", icon = Icons.Filled.Close, enabled = !saving, onClick = onCancel)
            }
        }
    }

    if (pickingRating) {
        LuneAlert(
            title = "Maximum Rating",
            message = "Titles rated above this, and unrated titles, are hidden from this profile.",
            onDismiss = { pickingRating = false },
            actions = listOf(
                AlertAction(if (isKids) "${ProfileRules.KIDS_DEFAULT_RATING} (Kids default)" else "No Limit") {
                    maxRating = null
                    pickingRating = false
                },
            ) + ProfileRules.contentRatings.map { rating ->
                AlertAction(rating, primary = rating == maxRating) {
                    maxRating = rating
                    pickingRating = false
                }
            },
        )
    }
}
