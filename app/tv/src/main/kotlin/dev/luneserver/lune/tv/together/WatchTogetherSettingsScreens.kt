package dev.luneserver.lune.tv.together

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.luneserver.lune.core.network.client.LuneApiError
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.TogetherCode
import dev.luneserver.lune.core.network.models.TogetherGroup
import dev.luneserver.lune.core.network.models.TogetherInvite
import dev.luneserver.lune.core.network.models.TogetherPeople
import dev.luneserver.lune.core.network.models.TogetherPerson
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.core.network.models.TogetherRoomSummary
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.FormActionRow
import dev.luneserver.lune.tv.common.SettingsGroup
import dev.luneserver.lune.tv.common.TvInputField
import dev.luneserver.lune.tv.profiles.ProfileAvatar
import kotlinx.coroutines.launch

/** Max people in one saved group (server limit). */
private const val MAX_GROUP_MEMBERS = 15

/**
 * Join Watch Together (tvOS `WatchTogetherJoinView`): pending invites, the 6-character code entry,
 * and joinable rooms in the household. [onJoined] opens the player on the room's title.
 */
@Composable
fun WatchTogetherJoinScreen(
    together: WatchTogetherCoordinator,
    onJoined: (WatchTogetherSession) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val invites by together.invites.collectAsState()
    val inviteItems by together.inviteItems.collectAsState()
    var code by remember { mutableStateOf("") }
    var joining by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var joinable by remember { mutableStateOf<List<TogetherRoomSummary>>(emptyList()) }
    val firstFocus = remember { FocusRequester() }

    BackHandler(onBack = onCancel)
    LaunchedEffect(Unit) {
        joinable = together.joinableRooms()
        runCatching { firstFocus.requestFocus() }
    }

    fun run(fallback: String, block: suspend () -> WatchTogetherSession) {
        if (joining) return
        joining = true
        error = null
        scope.launch {
            try {
                onJoined(block())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = if ((e as? LuneApiError)?.httpStatus == 404 && fallback.contains("room")) {
                    "No room has that code. Check it and try again."
                } else {
                    WatchTogetherCoordinator.message(e, fallback)
                }
                joining = false
            }
        }
    }

    fun join(raw: String) {
        val normalized = TogetherCode.normalize(raw)
        if (normalized.length != TogetherCode.LENGTH) return
        run("Couldn’t join that room. Try again.") { together.join(normalized) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.canvas),
        contentPadding = PaddingValues(horizontal = 120.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Group, contentDescription = null, tint = colors.ink, modifier = Modifier.size(36.dp))
                Text("Join Watch Together", color = colors.inkStrong, style = LuneFont.sectionTitle)
                Text("Accept an invite or enter the 6-character room code.", color = colors.inkSecondary, style = LuneFont.body)
            }
        }
        if (invites.isNotEmpty()) {
            item {
                SettingsGroup(title = "Pending Invites") {
                    invites.forEachIndexed { index, invite ->
                        InviteRow(
                            invite = invite,
                            title = inviteItems.let { together.itemTitle(invite) },
                            enabled = !joining,
                            joinModifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                            onJoin = { run("Couldn’t join that invite. Try again.") { together.acceptInvite(invite) } },
                            onDecline = {
                                scope.launch {
                                    try {
                                        together.declineInvite(invite)
                                    } catch (e: Exception) {
                                        error = WatchTogetherCoordinator.message(e, "Couldn’t decline that invite.")
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CodeSlots(code)
                TvInputField(
                    label = "Room Code",
                    value = code,
                    onValueChange = {
                        code = TogetherCode.sanitizeInput(it)
                        error = null
                    },
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .then(if (invites.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier),
                )
                if (error != null) Text(error.orEmpty(), color = colors.danger, fontSize = 13.sp, textAlign = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LunePrimaryButton(
                        text = if (joining) "Joining…" else "Join",
                        icon = Icons.Filled.Group,
                        enabled = TogetherCode.isComplete(code) && !joining,
                        onClick = { join(code) },
                    )
                    LuneGlassButton(text = "Cancel", onClick = onCancel)
                }
            }
        }
        if (joinable.isNotEmpty()) {
            item {
                SettingsGroup(title = "In Your Household") {
                    joinable.forEach { room ->
                        FormActionRow(
                            title = "${room.hostDisplayName}’s room · ${TogetherCode.format(room.code)} · ${room.memberCount} watching",
                            icon = if (room.state == TogetherPlaybackState.PLAYING) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            enabled = !joining,
                            onClick = { join(room.code) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InviteRow(
    invite: TogetherInvite,
    title: String,
    enabled: Boolean,
    joinModifier: Modifier,
    onJoin: () -> Unit,
    onDecline: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LuneRadius.md))
            .background(colors.tone.copy(alpha = 0.06f))
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProfileAvatar(invite.fromAvatarUrl, invite.fromAvatarIcon, size = 34.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text("${invite.fromDisplayName} · $title", color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                "${if (invite.state == TogetherPlaybackState.LOBBY) "Waiting to start" else "Already watching"} · ${invite.memberCount} in the room",
                color = colors.inkSecondary,
                fontSize = 12.sp,
            )
        }
        LunePrimaryButton(text = "Join", enabled = enabled, onClick = onJoin, modifier = joinModifier)
        LuneGlassButton(text = "Decline", enabled = enabled, onClick = onDecline)
    }
}

@Composable
private fun CodeSlots(code: String) {
    val colors = LuneThemeTokens.colors
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (index in 0 until TogetherCode.LENGTH) {
            if (index == 3) Text("–", color = colors.inkSecondary, fontSize = 22.sp)
            val filled = index < code.length
            val current = index == code.length
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 50.dp)
                    .clip(RoundedCornerShape(LuneRadius.sm))
                    .background(colors.tone.copy(alpha = if (filled) 0.14f else 0.07f))
                    .border(if (current) 2.dp else 1.dp, colors.tone.copy(alpha = if (current) 0.5f else 0.14f), RoundedCornerShape(LuneRadius.sm)),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (filled) code[index].toString() else "", color = colors.inkStrong, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * People & Groups (tvOS `WatchTogetherPeopleView`): add favourites by exact username, star or
 * unstar people, and create/edit saved invite groups.
 */
@Composable
fun WatchTogetherPeopleScreen(client: LuneClient, onDone: () -> Unit) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<TogetherPeople?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var username by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<GroupEditorTarget?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadNonce) {
        loading = true
        try {
            data = client.togetherPeople()
            error = null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = WatchTogetherCoordinator.message(e, "Couldn’t load your people.")
        }
        loading = false
    }

    editingGroup?.let { target ->
        GroupEditorScreen(
            client = client,
            people = data?.people.orEmpty(),
            existing = target.group,
            onClose = { saved ->
                editingGroup = null
                if (saved) reloadNonce++
            },
        )
        return
    }

    BackHandler(onBack = onDone)

    Row(modifier = Modifier.fillMaxSize().background(colors.canvas)) {
        Column(
            modifier = Modifier.fillMaxHeight().fillMaxWidth(0.36f).padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Icon(Icons.Filled.Group, contentDescription = null, tint = colors.ink, modifier = Modifier.size(40.dp))
            Text("People & Groups", color = colors.inkStrong, style = LuneFont.sectionTitle)
            Text(
                "Save favourites by username and group people together for one-tap room invites.",
                color = colors.inkSecondary,
                style = LuneFont.body,
                textAlign = TextAlign.Center,
            )
            if (error != null) Text(error.orEmpty(), color = colors.danger, fontSize = 13.sp, textAlign = TextAlign.Center)
            if (loading && data == null) {
                CircularProgressIndicator(color = colors.inkSecondary, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            contentPadding = PaddingValues(start = 8.dp, end = LuneSpacing.screenHorizontal, top = 32.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            val loaded = data
            if (loaded != null) {
                item {
                    SettingsGroup(
                        title = "Add Favourite",
                        footer = "Enter someone’s exact username on this server to star them as a favourite.",
                    ) {
                        TvInputField(label = "Exact username", value = username, onValueChange = { username = it })
                        FormActionRow(
                            title = if (adding) "Adding…" else "Add Favourite",
                            icon = Icons.Filled.PersonAdd,
                            enabled = username.isNotBlank() && !adding,
                            onClick = {
                                val cleaned = username.trim().removePrefix("@")
                                if (cleaned.isEmpty() || adding) return@FormActionRow
                                adding = true
                                scope.launch {
                                    try {
                                        client.addTogetherPerson(cleaned)
                                        username = ""
                                        error = null
                                        reloadNonce++
                                    } catch (e: Exception) {
                                        error = if ((e as? LuneApiError)?.httpStatus == 404) {
                                            "No one on this server has that username."
                                        } else {
                                            WatchTogetherCoordinator.message(e, "Couldn’t add that person.")
                                        }
                                    } finally {
                                        adding = false
                                    }
                                }
                            },
                        )
                    }
                }
                item {
                    SettingsGroup(
                        title = "People",
                        footer = if (loaded.people.isNotEmpty()) "Select a person to add or remove them from your favourites." else null,
                    ) {
                        if (loaded.people.isEmpty()) {
                            Text("People you watch with and profiles in your household appear here.", color = colors.inkSecondary, fontSize = 13.sp)
                        }
                        loaded.people.forEach { person ->
                            PersonRow(
                                person = person,
                                trailingIcon = if (person.favourite) Icons.Filled.Star else Icons.Filled.StarBorder,
                                onClick = {
                                    scope.launch {
                                        try {
                                            client.setTogetherFavourite(person.userId, !person.favourite)
                                            data = loaded.copy(people = loaded.people.map { if (it.userId == person.userId) it.copy(favourite = !it.favourite) else it })
                                        } catch (e: Exception) {
                                            error = WatchTogetherCoordinator.message(e, "Couldn’t update that favourite.")
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
                item {
                    SettingsGroup(title = "Saved Groups") {
                        FormActionRow(
                            title = "New Group",
                            icon = Icons.Filled.AddCircle,
                            enabled = loaded.people.isNotEmpty(),
                            onClick = { editingGroup = GroupEditorTarget(null) },
                        )
                        if (loaded.groups.isEmpty()) {
                            Text(
                                if (loaded.people.isEmpty()) "Add a favourite first, then group people for quick invites." else "No saved groups yet.",
                                color = colors.inkSecondary,
                                fontSize = 13.sp,
                            )
                        }
                        loaded.groups.forEach { group ->
                            FormActionRow(
                                title = group.name,
                                subtitle = if (group.members.isEmpty()) "No members" else group.members.joinToString(", ") { it.displayName },
                                trailingText = "Edit",
                                onClick = { editingGroup = GroupEditorTarget(group) },
                            )
                        }
                    }
                }
            }
            item {
                FormActionRow(title = "Done", icon = Icons.Filled.CheckCircle, onClick = onDone)
            }
        }
    }
}

private data class GroupEditorTarget(val group: TogetherGroup?)

@Composable
private fun PersonRow(
    person: TogetherPerson,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = LuneThemeTokens.colors
    FormActionRow(
        title = person.displayName,
        subtitle = if (person.household) "Your household" else "@${person.username}",
        enabled = enabled,
        onClick = onClick,
        leading = { ProfileAvatar(person.avatarUrl, person.avatarIcon, size = 28.dp) },
        trailing = { focused ->
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = if (focused) (if (colors.isDark) colors.onAccent else colors.surface) else colors.telemetry,
                modifier = Modifier.size(18.dp),
            )
        },
    )
}

@Composable
private fun GroupEditorScreen(
    client: LuneClient,
    people: List<TogetherPerson>,
    existing: TogetherGroup?,
    onClose: (saved: Boolean) -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var selected by remember { mutableStateOf(existing?.members?.map { it.userId }?.toSet().orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val trimmed = name.trim()
    // Members already in the group but no longer in the people list still count.
    val candidates = remember(people, existing) {
        (people + existing?.members.orEmpty()).distinctBy { it.userId }
    }

    BackHandler(enabled = !busy) { onClose(false) }

    fun save() {
        if (trimmed.isEmpty() || busy) return
        busy = true
        error = null
        scope.launch {
            try {
                if (existing != null) {
                    client.updateTogetherGroup(existing.id, name = trimmed, memberIds = selected.toList())
                } else {
                    client.createTogetherGroup(trimmed, selected.toList())
                }
                onClose(true)
            } catch (e: Exception) {
                error = WatchTogetherCoordinator.message(e, "Couldn’t save that group.")
                busy = false
            }
        }
    }

    Row(modifier = Modifier.fillMaxSize().background(colors.canvas)) {
        Column(
            modifier = Modifier.fillMaxHeight().fillMaxWidth(0.36f).padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Icon(Icons.Filled.Group, contentDescription = null, tint = colors.ink, modifier = Modifier.size(40.dp))
            Text(
                if (trimmed.isEmpty()) (if (existing == null) "New Group" else "Edit Group") else trimmed,
                color = colors.inkStrong,
                style = LuneFont.sectionTitle,
                maxLines = 2,
            )
            if (error != null) Text(error.orEmpty(), color = colors.danger, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            contentPadding = PaddingValues(start = 8.dp, end = LuneSpacing.screenHorizontal, top = 32.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item {
                SettingsGroup(title = "Group Name") {
                    TvInputField(label = "e.g. Film Club", value = name, onValueChange = { name = it.take(64) })
                }
            }
            item {
                SettingsGroup(title = "Members (${selected.size} of $MAX_GROUP_MEMBERS)") {
                    candidates.forEach { person ->
                        val isSelected = person.userId in selected
                        PersonRow(
                            person = person,
                            trailingIcon = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                            enabled = isSelected || selected.size < MAX_GROUP_MEMBERS,
                            onClick = { selected = if (isSelected) selected - person.userId else selected + person.userId },
                        )
                    }
                }
            }
            item {
                SettingsGroup(title = null) {
                    FormActionRow(
                        title = if (busy) "Saving…" else if (existing == null) "Create Group" else "Save Changes",
                        icon = Icons.Filled.CheckCircle,
                        enabled = trimmed.isNotEmpty() && !busy,
                        onClick = ::save,
                    )
                    if (existing != null) {
                        FormActionRow(
                            title = "Delete Group",
                            icon = Icons.Filled.Delete,
                            iconTint = colors.danger,
                            titleColor = colors.danger,
                            enabled = !busy,
                            onClick = {
                                busy = true
                                scope.launch {
                                    try {
                                        client.deleteTogetherGroup(existing.id)
                                        onClose(true)
                                    } catch (e: Exception) {
                                        error = WatchTogetherCoordinator.message(e, "Couldn’t delete that group.")
                                        busy = false
                                    }
                                }
                            },
                        )
                    }
                    FormActionRow(title = "Cancel", enabled = !busy, onClick = { onClose(false) })
                }
            }
        }
    }
}
