package dev.luneserver.lune.tv.notifications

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.models.LibraryDTO
import dev.luneserver.lune.core.network.models.NotificationSeverity
import dev.luneserver.lune.core.network.models.TogetherInvite
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.core.network.models.UserNotificationDTO
import dev.luneserver.lune.core.ui.components.LunePillBadge
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.common.AlertAction
import dev.luneserver.lune.tv.common.FormActionRow
import dev.luneserver.lune.tv.common.LuneAlert
import dev.luneserver.lune.tv.common.SettingsGroup
import dev.luneserver.lune.tv.profiles.ProfileAvatar
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import kotlinx.coroutines.launch

/**
 * Notifications inbox (tvOS `NotificationsView`): a summary column on the left, and on the right
 * pending Watch Together invites, the inbox, and Mark All as Read / Clear All. Long press a row to
 * mark it read or dismiss it.
 */
@Composable
fun NotificationsScreen(
    authSession: AuthSession,
    store: NotificationsStore,
    together: WatchTogetherCoordinator,
    libraries: List<LibraryDTO>,
    onNavigate: (NotificationRoute) -> Unit,
    onAcceptInvite: suspend (TogetherInvite) -> Unit,
    focusTrigger: Int = 0,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val state by store.state.collectAsState()
    val allInvites by together.invites.collectAsState()
    val inviteItems by together.inviteItems.collectAsState()
    val invites = if (authSession.watchTogetherEnabled) allInvites else emptyList()
    val libraryIds = remember(libraries) { libraries.map { it.id }.toSet() }
    val isEmpty = invites.isEmpty() && state.items.isEmpty()

    var busyRoomId by remember { mutableStateOf<String?>(null) }
    var selectedInvite by remember { mutableStateOf<TogetherInvite?>(null) }
    var contextItem by remember { mutableStateOf<UserNotificationDTO?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { store.refresh(authSession.notificationsEnabled) }
    LaunchedEffect(focusTrigger, isEmpty) {
        if (!isEmpty) runCatching { firstFocus.requestFocus() }
    }

    fun respond(invite: TogetherInvite, accept: Boolean) {
        if (busyRoomId != null) return
        busyRoomId = invite.roomId
        scope.launch {
            try {
                if (accept) onAcceptInvite(invite) else runCatching { together.declineInvite(invite) }
            } finally {
                busyRoomId = null
            }
        }
    }

    // inviteItems is read so titles recompose once prefetched details arrive.
    fun inviteTitle(invite: TogetherInvite): String = inviteItems.let { together.itemTitle(invite) }

    Row(modifier = Modifier.fillMaxSize().background(colors.canvas)) {
        // ── Summary column ──────────────────────────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.38f)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(colors.tone.copy(alpha = 0.12f))
                    .border(1.dp, colors.tone.copy(alpha = 0.2f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isEmpty) Icons.Filled.Notifications else Icons.Filled.NotificationsActive,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(34.dp),
                )
            }
            Text("Notifications", color = colors.ink, fontSize = 24.sp, style = LuneFont.sectionTitle)
            val hasUnseen = state.unreadCount > 0 || invites.isNotEmpty()
            Text(
                text = if (hasUnseen || (isEmpty && state.isLoading)) {
                    "Watch Together invites, request updates, and alerts."
                } else {
                    "You're all caught up."
                },
                color = colors.inkSecondary,
                style = LuneFont.body,
                textAlign = TextAlign.Center,
            )
            if (hasUnseen) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.unreadCount > 0) LunePillBadge(text = "${NotificationsFormat.badgeLabel(state.unreadCount)} Unread")
                    if (invites.isNotEmpty()) LunePillBadge(text = if (invites.size == 1) "1 Invite" else "${invites.size} Invites")
                }
            }
            if (state.isLoading && isEmpty) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = colors.inkSecondary, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Loading notifications…", color = colors.inkSecondary, fontSize = 13.sp)
                }
            }
        }

        // ── Right form ──────────────────────────────────────────────────────
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            contentPadding = PaddingValues(start = 8.dp, end = LuneSpacing.screenHorizontal, top = 32.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            if (invites.isNotEmpty()) {
                item(key = "invites") {
                    SettingsGroup(title = "Watch Together Invites") {
                        invites.forEachIndexed { index, invite ->
                            FormActionRow(
                                title = "${invite.fromDisplayName} invited you to watch ${inviteTitle(invite)}",
                                subtitle = inviteSubtitle(invite),
                                emphasized = true,
                                enabled = busyRoomId == null,
                                trailingText = if (busyRoomId == invite.roomId) "Joining…" else "Join",
                                modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                leading = {
                                    ProfileAvatar(invite.fromAvatarUrl, invite.fromAvatarIcon, size = 30.dp)
                                },
                                onClick = { if (busyRoomId == null) selectedInvite = invite },
                            )
                        }
                    }
                }
            }
            item(key = "inbox") {
                SettingsGroup(
                    title = "Inbox",
                    footer = if (state.items.isNotEmpty()) "Press and hold a notification to mark it read or dismiss it." else null,
                ) {
                    if (state.items.isEmpty()) {
                        if (!state.isLoading) {
                            Text("Request updates and alerts appear here.", color = colors.inkSecondary, fontSize = 13.sp)
                        }
                    } else {
                        state.items.forEachIndexed { index, item ->
                            val route = NotificationRoute.resolve(
                                actionPath = item.actionPath,
                                canAccessRequests = authSession.canAccessRequests,
                                collectionsEnabled = authSession.collectionsEnabled,
                                libraryIds = libraryIds,
                            )
                            NotificationRow(
                                item = item,
                                isNavigable = route != null,
                                modifier = if (index == 0 && invites.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
                                onSelect = {
                                    if (!item.read) scope.launch { store.markRead(item.id) }
                                    route?.let(onNavigate)
                                },
                                onLongPress = { contextItem = item },
                            )
                        }
                    }
                }
            }
            if (state.items.isNotEmpty()) {
                item(key = "actions") {
                    SettingsGroup(title = null) {
                        if (state.unreadCount > 0) {
                            FormActionRow(
                                title = "Mark All as Read",
                                icon = Icons.Filled.CheckCircle,
                                onClick = { scope.launch { store.markAllRead() } },
                            )
                        }
                        FormActionRow(
                            title = "Clear All",
                            icon = Icons.Filled.Delete,
                            iconTint = colors.danger,
                            titleColor = colors.danger,
                            onClick = { confirmClearAll = true },
                        )
                    }
                }
            }
        }
    }

    selectedInvite?.let { invite ->
        LuneAlert(
            title = "${invite.fromDisplayName} invited you to watch ${inviteTitle(invite)}",
            message = inviteStatus(invite),
            onDismiss = { selectedInvite = null },
            actions = listOf(
                AlertAction("Join", primary = true) { selectedInvite = null; respond(invite, accept = true) },
                AlertAction("Decline", destructive = true) { selectedInvite = null; respond(invite, accept = false) },
                AlertAction("Cancel") { selectedInvite = null },
            ),
        )
    }

    contextItem?.let { item ->
        LuneAlert(
            title = item.title,
            message = null,
            onDismiss = { contextItem = null },
            actions = buildList {
                if (!item.read) add(AlertAction("Mark as Read", primary = true) { contextItem = null; scope.launch { store.markRead(item.id) } })
                add(AlertAction("Dismiss", destructive = true) { contextItem = null; scope.launch { store.dismiss(item.id) } })
                add(AlertAction("Cancel") { contextItem = null })
            },
        )
    }

    if (confirmClearAll) {
        LuneAlert(
            title = "Clear All Notifications?",
            message = "This removes every notification in your inbox across all devices.",
            onDismiss = { confirmClearAll = false },
            actions = listOf(
                AlertAction("Clear All", destructive = true) { confirmClearAll = false; scope.launch { store.clearAll() } },
                AlertAction("Cancel") { confirmClearAll = false },
            ),
        )
    }
}

@Composable
private fun NotificationRow(
    item: UserNotificationDTO,
    isNavigable: Boolean,
    onSelect: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    val iconColor = NotificationsFormat.iconColor(item, colors)
    FormActionRow(
        title = item.title,
        subtitle = item.body,
        caption = NotificationsFormat.relativeTime(item.createdAt),
        emphasized = !item.read,
        showChevron = isNavigable,
        modifier = modifier,
        onClick = onSelect,
        onLongClick = onLongPress,
        leading = { focused ->
            val focusedFg = if (colors.isDark) colors.onAccent else colors.surface
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (focused) focusedFg.copy(alpha = 0.10f) else iconColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = NotificationsFormat.icon(item),
                    contentDescription = null,
                    tint = if (focused) {
                        if (item.severity == NotificationSeverity.ERROR) colors.dangerOnLight else focusedFg
                    } else {
                        iconColor
                    },
                    modifier = Modifier.size(16.dp),
                )
            }
        },
        trailing = { focused ->
            if (!item.read) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (focused) (if (colors.isDark) colors.onAccent else colors.surface) else colors.telemetry),
                )
            }
        },
    )
}

private fun inviteStatus(invite: TogetherInvite): String {
    val people = if (invite.memberCount == 1) "person" else "people"
    val state = if (invite.state == TogetherPlaybackState.LOBBY) "Waiting to start" else "Already watching"
    return "$state · ${invite.memberCount} $people in room"
}

private fun inviteSubtitle(invite: TogetherInvite): String {
    val parts = mutableListOf(inviteStatus(invite))
    invite.invitedAt?.let { parts += NotificationsFormat.relativeTime(it) }
    return parts.joinToString(" · ")
}
