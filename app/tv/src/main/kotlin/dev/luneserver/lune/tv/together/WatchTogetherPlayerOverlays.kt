package dev.luneserver.lune.tv.together

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.TogetherCode
import dev.luneserver.lune.core.network.models.TogetherControlMode
import dev.luneserver.lune.core.network.models.TogetherGroup
import dev.luneserver.lune.core.network.models.TogetherInviteResult
import dev.luneserver.lune.core.network.models.TogetherInviteResultStatus
import dev.luneserver.lune.core.network.models.TogetherMember
import dev.luneserver.lune.core.network.models.TogetherMemberStatus
import dev.luneserver.lune.core.network.models.TogetherPeople
import dev.luneserver.lune.core.network.models.TogetherPerson
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.core.network.models.TogetherRoom
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.LuneIconButton
import dev.luneserver.lune.core.ui.components.LunePrimaryButton
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.FormActionRow
import dev.luneserver.lune.tv.common.TvInputField
import dev.luneserver.lune.tv.profiles.ProfileAvatar
import kotlinx.coroutines.launch

/** Translucent cinema-dark card used by the lobby and room panel. */
@Composable
private fun GlassCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(LuneRadius.lg)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF141418).copy(alpha = 0.94f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(24.dp),
    ) { content() }
}

/**
 * The Watch Together lobby over the paused first frame: members with their Start votes, a summary
 * of who we're waiting for, Start / Not Ready Yet, Invite People, Leave, and the host's
 * Start Now for Everyone.
 */
@Composable
fun WatchTogetherLobbyCard(
    session: WatchTogetherSession,
    title: String,
    onInvite: () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val room by session.room.collectAsState()
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val voteFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { voteFocus.requestFocus() } }

    val me = room.member(session.memberId)
    val votedMe = me?.startReady ?: false
    val (voted, total) = room.lobbyVotes
    val pendingNames = room.members
        .filter { it.canWatch && it.status != TogetherMemberStatus.AWAY && !it.startReady && it.id != session.memberId }
        .map { it.displayName }
    val loadingHere = me?.status != TogetherMemberStatus.READY && me?.canWatch != false
    val canWatch = me?.canWatch != false

    fun run(kind: String, op: suspend () -> Unit) {
        if (busy != null) return
        busy = kind
        error = null
        scope.launch {
            try {
                op()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = WatchTogetherCoordinator.message(e, "Something went wrong. Try again.")
            } finally {
                busy = null
            }
        }
    }

    GlassCard(modifier = modifier.widthIn(max = 620.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "WATCH TOGETHER · ${TogetherCode.format(room.code)}",
                    color = colors.inkSecondary,
                    style = LuneFont.pill,
                )
                Text(title, color = Color.White, style = LuneFont.sectionTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                items(room.members, key = { "m_${it.id}" }) { member ->
                    LobbyAvatar(
                        name = if (member.id == session.memberId) "You" else member.displayName,
                        avatarUrl = member.avatarUrl,
                        avatarIcon = member.avatarIcon,
                        isReady = member.startReady,
                        isHost = member.isHost,
                        isInvited = false,
                    )
                }
                items(room.invited, key = { "i_${it.userId}" }) { invitee ->
                    LobbyAvatar(
                        name = invitee.displayName,
                        avatarUrl = invitee.avatarUrl,
                        avatarIcon = invitee.avatarIcon,
                        isReady = false,
                        isHost = false,
                        isInvited = true,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = when {
                        room.members.size == 1 -> "It’s just you so far. Invite people, then press Start."
                        votedMe && pendingNames.isNotEmpty() -> "Waiting for ${WatchTogetherCoordinator.formatNames(pendingNames)} to press Start…"
                        votedMe -> "Starting…"
                        else -> "$voted of $total ready. Playback starts once everyone presses Start."
                    },
                    color = Color.White.copy(alpha = 0.86f),
                    style = LuneFont.body,
                )
                if (loadingHere) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = colors.inkSecondary, modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Text("Loading the video…", color = colors.inkSecondary, fontSize = 12.sp)
                    }
                }
                if (!canWatch) Text("Your profile can’t watch this title.", color = colors.warning, fontSize = 12.sp)
                error?.let { Text(it, color = colors.danger, fontSize = 12.sp) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (votedMe) {
                    LuneGlassButton(
                        text = if (busy == "vote") "Updating…" else "Not Ready Yet",
                        icon = Icons.Filled.CheckCircle,
                        active = true,
                        enabled = busy == null && canWatch,
                        modifier = Modifier.focusRequester(voteFocus),
                        onClick = { run("vote") { session.setStartReady(false) } },
                    )
                } else {
                    LunePrimaryButton(
                        text = if (busy == "vote") "Starting…" else "Start",
                        icon = Icons.Filled.PlayArrow,
                        enabled = busy == null && canWatch,
                        modifier = Modifier.focusRequester(voteFocus),
                        onClick = { run("vote") { session.setStartReady(true) } },
                    )
                }
                LuneGlassButton(text = "Invite People", icon = Icons.Filled.PersonAdd, onClick = onInvite)
                LuneGlassButton(text = "Leave", icon = Icons.AutoMirrored.Filled.ExitToApp, onClick = onLeave)
            }
            if (session.isHost && room.members.size > 1 && voted < total) {
                LuneGlassButton(
                    text = if (busy == "start") "Starting…" else "Start Now for Everyone",
                    icon = Icons.Filled.PlayCircle,
                    enabled = busy == null,
                    onClick = { run("start") { session.startNow() } },
                )
            }
        }
    }
}

@Composable
private fun LobbyAvatar(
    name: String,
    avatarUrl: String?,
    avatarIcon: String?,
    isReady: Boolean,
    isHost: Boolean,
    isInvited: Boolean,
) {
    val colors = LuneThemeTokens.colors
    Column(
        modifier = Modifier.width(72.dp).alpha(if (isInvited) 0.55f else 1f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .border(2.dp, if (isReady) colors.healthy else Color.White.copy(alpha = 0.18f), CircleShape),
            ) {
                ProfileAvatar(avatarUrl, avatarIcon, size = 48.dp)
            }
            if (isReady) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp, y = 2.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(colors.healthy),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Check, contentDescription = "Ready", tint = Color.Black, modifier = Modifier.size(12.dp))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (isHost) Icon(Icons.Filled.WorkspacePremium, contentDescription = "Host", tint = colors.telemetry, modifier = Modifier.size(12.dp))
        }
        if (isInvited) Text("Invited", color = colors.inkSecondary, fontSize = 10.sp)
    }
}

/** Status pill text for the player (waiting, countdown, notices, in-player invite notice). */
fun togetherStatusText(
    session: WatchTogetherSession?,
    room: TogetherRoom?,
    activeItemId: String?,
    countdownSeconds: Int?,
    notice: String?,
    inviteNotice: String?,
): Pair<String, Boolean>? {
    if (session != null && room != null) {
        if (!session.canWatch) return "The room is playing something your profile can’t watch" to false
        if (room.itemId != activeItemId) return "Switching to what the room is watching…" to true
        if (room.state == TogetherPlaybackState.WAITING) {
            val names = room.waitingOn.filter { it.id != session.memberId }.map { it.displayName }
            return (if (names.isEmpty()) "Getting everyone ready…" else "Waiting for ${WatchTogetherCoordinator.formatNames(names)}…") to true
        }
        if (countdownSeconds != null) return "Starting together in ${maxOf(1, countdownSeconds)}…" to true
    }
    notice?.let { return it to false }
    inviteNotice?.let { return it to false }
    return null
}

@Composable
fun WatchTogetherStatusPill(text: String, showsSpinner: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xFF141418).copy(alpha = 0.88f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(999.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showsSpinner) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp)
        } else {
            Icon(Icons.Filled.Groups, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
        }
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2)
    }
}

/**
 * The player's Watch Together side panel: room code, invite by username / saved groups / people,
 * who's here and invited, the host's room settings, and Leave Room.
 */
@Composable
fun WatchTogetherPanel(
    session: WatchTogetherSession,
    client: LuneClient,
    focusInvite: Boolean,
    onClose: () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val room by session.room.collectAsState()
    var people by remember { mutableStateOf<TogetherPeople?>(null) }
    var username by remember { mutableStateOf("") }
    var inviteBusyKey by remember { mutableStateOf<String?>(null) }
    var inviteResults by remember { mutableStateOf<List<TogetherInviteResult>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val firstFocus = remember { FocusRequester() }
    val canInvite = !room.locked || session.isHost
    val hereUserIds = room.members.map { it.userId }.toSet()
    val invitedUserIds = room.invited.map { it.userId }.toSet()

    LaunchedEffect(Unit) {
        people = runCatching { client.togetherPeople() }.getOrNull()
        runCatching { firstFocus.requestFocus() }
    }

    fun run(op: suspend () -> Unit) {
        scope.launch {
            try {
                op()
                error = null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = WatchTogetherCoordinator.message(e, "Something went wrong. Try again.")
            }
        }
    }

    fun sendInvite(key: String, usernames: List<String>? = null, userIds: List<String>? = null, groupIds: List<String>? = null) {
        if (inviteBusyKey != null) return
        inviteBusyKey = key
        error = null
        scope.launch {
            try {
                inviteResults = session.invite(usernames, userIds, groupIds)
                if (key == "username" && inviteResults.any { it.status == TogetherInviteResultStatus.INVITED }) username = ""
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = WatchTogetherCoordinator.message(e, "Couldn’t send invites. Try again.")
            } finally {
                inviteBusyKey = null
            }
        }
    }

    GlassCard(modifier = modifier.width(400.dp)) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("ROOM CODE", color = colors.inkSecondary, style = LuneFont.pill)
                    Text(TogetherCode.format(room.code), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (room.locked) {
                            "The room is locked. Only people you invite can join."
                        } else {
                            "Invite people below, or share this code to join from Settings ▸ Watch Together or the web."
                        },
                        color = colors.inkSecondary,
                        fontSize = 12.sp,
                    )
                }
            }
            if (canInvite) {
                item { SectionHeader("Invite People") }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                        TvInputField(
                            label = "Exact username",
                            value = username,
                            onValueChange = { username = it },
                            modifier = Modifier.weight(1f).then(if (focusInvite) Modifier.focusRequester(firstFocus) else Modifier),
                        )
                        LuneGlassButton(
                            text = if (inviteBusyKey == "username") "Sending…" else "Invite",
                            icon = Icons.AutoMirrored.Filled.Send,
                            enabled = username.isNotBlank() && inviteBusyKey == null,
                            onClick = {
                                val cleaned = username.trim().removePrefix("@")
                                if (cleaned.isNotEmpty()) sendInvite("username", usernames = listOf(cleaned))
                            },
                        )
                    }
                }
                if (inviteResults.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(LuneRadius.md))
                                .background(Color.White.copy(alpha = 0.06f))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            inviteResults.forEach { result ->
                                val ok = result.status == TogetherInviteResultStatus.INVITED || result.status == TogetherInviteResultStatus.ALREADY_HERE
                                Text(resultMessage(result), color = if (ok) Color.White.copy(alpha = 0.85f) else colors.warning, fontSize = 12.sp)
                            }
                        }
                    }
                }
                val groups = people?.groups.orEmpty()
                if (groups.isNotEmpty()) {
                    item { SubHeader("Saved Groups") }
                    items(groups, key = { "g_${it.id}" }) { group ->
                        val pending = group.members.filter { it.userId !in hereUserIds && it.userId !in invitedUserIds }
                        GroupInviteRow(
                            group = group,
                            isDone = group.members.isNotEmpty() && pending.isEmpty(),
                            isBusy = inviteBusyKey == "g:${group.id}",
                            enabled = inviteBusyKey == null && group.members.isNotEmpty(),
                            onInvite = { sendInvite("g:${group.id}", groupIds = listOf(group.id)) },
                        )
                    }
                }
                val folks = people?.people.orEmpty()
                if (folks.isNotEmpty()) {
                    item { SubHeader("Your People") }
                    items(folks, key = { "p_${it.userId}" }) { person ->
                        PersonInviteRow(
                            person = person,
                            isHere = person.userId in hereUserIds,
                            isInvited = person.userId in invitedUserIds,
                            isBusy = inviteBusyKey == "p:${person.userId}",
                            enabled = inviteBusyKey == null,
                            onToggleFavourite = {
                                run {
                                    client.setTogetherFavourite(person.userId, !person.favourite)
                                    people = people?.let { p ->
                                        p.copy(people = p.people.map { if (it.userId == person.userId) it.copy(favourite = !it.favourite) else it })
                                    }
                                }
                            },
                            onInvite = { sendInvite("p:${person.userId}", userIds = listOf(person.userId)) },
                        )
                    }
                }
            } else {
                item { Text("The host has locked this room, so only they can invite people.", color = colors.inkSecondary, fontSize = 12.sp) }
            }

            item {
                SectionHeader("${if (room.state == TogetherPlaybackState.LOBBY) "In Lobby" else "Watching"} · ${room.members.size} of ${room.maxParticipants}")
            }
            items(room.members, key = { "m_${it.id}" }) { member ->
                MemberRow(
                    member = member,
                    isMe = member.id == session.memberId,
                    inLobby = room.state == TogetherPlaybackState.LOBBY,
                    canRemove = session.isHost && member.id != session.memberId,
                    onRemove = { run { session.removeMember(member.id) } },
                )
            }
            if (room.invited.isNotEmpty()) {
                item { SectionHeader("Invited · ${room.invited.size}") }
                items(room.invited, key = { "inv_${it.userId}" }) { invitee ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ProfileAvatar(invitee.avatarUrl, invitee.avatarIcon, size = 28.dp, modifier = Modifier.alpha(0.6f))
                        Text(invitee.displayName, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("Invited", color = colors.inkSecondary, fontSize = 12.sp)
                    }
                }
            }

            if (session.isHost) {
                item { SectionHeader("Room Settings") }
                item {
                    FormActionRow(
                        title = "Everyone can control",
                        subtitle = "Off: only you can play, pause, seek or change episodes.",
                        trailingText = if (room.controlMode == TogetherControlMode.EVERYONE) "On" else "Off",
                        modifier = if (!focusInvite) Modifier.focusRequester(firstFocus) else Modifier,
                        onClick = {
                            val next = if (room.controlMode == TogetherControlMode.EVERYONE) TogetherControlMode.HOST else TogetherControlMode.EVERYONE
                            run { session.updateSettings(controlMode = next) }
                        },
                    )
                }
                item {
                    FormActionRow(
                        title = "Wait for everyone",
                        subtitle = "Pause for anyone who’s buffering. Off: slow connections catch up on their own.",
                        trailingText = if (room.waitForAll) "On" else "Off",
                        onClick = { run { session.updateSettings(waitForAll = !room.waitForAll) } },
                    )
                }
                item {
                    FormActionRow(
                        title = "Lock room",
                        subtitle = "Only people you invite can join.",
                        trailingText = if (room.locked) "On" else "Off",
                        onClick = { run { session.updateSettings(locked = !room.locked) } },
                    )
                }
            } else if (!session.canControl) {
                item { Text("Only the host can control playback in this room.", color = colors.inkSecondary, fontSize = 12.sp) }
            }
            error?.let { message -> item { Text(message, color = colors.danger, fontSize = 12.sp) } }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LuneGlassButton(
                        text = if (room.state == TogetherPlaybackState.LOBBY) "Back to Lobby" else "Close",
                        icon = if (room.state == TogetherPlaybackState.LOBBY) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Close,
                        modifier = if (!canInvite && !session.isHost) Modifier.focusRequester(firstFocus) else Modifier,
                        onClick = onClose,
                    )
                    LuneGlassButton(
                        text = "Leave Room",
                        icon = Icons.AutoMirrored.Filled.ExitToApp,
                        tintOverride = colors.danger,
                        onClick = onLeave,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(title.uppercase(), color = LuneThemeTokens.colors.inkSecondary, style = LuneFont.pill, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun SubHeader(title: String) {
    Text(title.uppercase(), color = LuneThemeTokens.colors.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun GroupInviteRow(group: TogetherGroup, isDone: Boolean, isBusy: Boolean, enabled: Boolean, onInvite: () -> Unit) {
    val colors = LuneThemeTokens.colors
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Groups, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(group.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                if (group.members.isEmpty()) "No one yet" else group.members.joinToString(", ") { it.displayName },
                color = colors.inkSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isDone) {
            Text("Invited", color = colors.inkSecondary, fontSize = 12.sp)
        } else {
            LuneGlassButton(text = if (isBusy) "Sending…" else "Invite", enabled = enabled, onClick = onInvite)
        }
    }
}

@Composable
private fun PersonInviteRow(
    person: TogetherPerson,
    isHere: Boolean,
    isInvited: Boolean,
    isBusy: Boolean,
    enabled: Boolean,
    onToggleFavourite: () -> Unit,
    onInvite: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ProfileAvatar(person.avatarUrl, person.avatarIcon, size = 28.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(person.displayName, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(if (person.household) "Your household" else "@${person.username}", color = colors.inkSecondary, fontSize = 11.sp, maxLines = 1)
        }
        LuneIconButton(
            icon = if (person.favourite) Icons.Filled.Star else Icons.Filled.StarBorder,
            contentDescription = if (person.favourite) "Remove ${person.displayName} from favourites" else "Add ${person.displayName} to favourites",
            active = person.favourite,
            onClick = onToggleFavourite,
        )
        when {
            isHere -> Text("Here", color = colors.inkSecondary, fontSize = 12.sp)
            isInvited -> Text("Invited", color = colors.inkSecondary, fontSize = 12.sp)
            else -> LuneGlassButton(text = if (isBusy) "Sending…" else "Invite", enabled = enabled, onClick = onInvite)
        }
    }
}

@Composable
private fun MemberRow(member: TogetherMember, isMe: Boolean, inLobby: Boolean, canRemove: Boolean, onRemove: () -> Unit) {
    val colors = LuneThemeTokens.colors
    val status = when {
        !member.canWatch -> "Can’t watch this title"
        inLobby -> when {
            member.status == TogetherMemberStatus.AWAY -> "Away"
            member.startReady -> "Ready to start"
            else -> "Not ready yet"
        }
        else -> when (member.status) {
            TogetherMemberStatus.READY -> "Ready"
            TogetherMemberStatus.BUFFERING -> "Buffering…"
            TogetherMemberStatus.AWAY -> "Away"
            TogetherMemberStatus.LOADING -> "Loading…"
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        ProfileAvatar(member.avatarUrl, member.avatarIcon, size = 28.dp)
        Column(modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(member.displayName, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (isMe) Text("(you)", color = colors.inkSecondary, fontSize = 12.sp)
                if (member.isHost) Icon(Icons.Filled.WorkspacePremium, contentDescription = "Host", tint = colors.telemetry, modifier = Modifier.size(12.dp))
            }
            Text(status, color = colors.inkSecondary, fontSize = 11.sp)
        }
        if (canRemove) {
            LuneIconButton(icon = Icons.Filled.PersonRemove, contentDescription = "Remove ${member.displayName}", onClick = onRemove)
        }
    }
}

private fun resultMessage(result: TogetherInviteResult): String = when (result.status) {
    TogetherInviteResultStatus.INVITED -> "Invited ${result.name}"
    TogetherInviteResultStatus.ALREADY_HERE -> "${result.name} is already here"
    TogetherInviteResultStatus.CANT_WATCH -> "${result.name} can’t watch this title"
    TogetherInviteResultStatus.UNAVAILABLE -> "Couldn’t invite ${result.name}. Check the username; they may not be taking invites."
}
