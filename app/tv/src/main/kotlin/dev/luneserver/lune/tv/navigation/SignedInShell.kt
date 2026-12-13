package dev.luneserver.lune.tv.navigation

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.Notifications
import dev.luneserver.lune.tv.DeepLink
import dev.luneserver.lune.tv.watchnext.WatchNextSync
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.LocalMovies
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.auth.AuthState
import dev.luneserver.lune.core.network.models.LibraryDTO
import dev.luneserver.lune.core.ui.brand.LuneLockup
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.AppContainer
import dev.luneserver.lune.tv.detail.ItemDetailScreen
import dev.luneserver.lune.tv.detail.SeriesDetailScreen
import dev.luneserver.lune.tv.home.HomeScreen
import dev.luneserver.lune.tv.library.DiscoverScreen
import dev.luneserver.lune.tv.library.LibraryBrowseScreen
import dev.luneserver.lune.tv.library.MyListScreen
import dev.luneserver.lune.tv.library.RecentLibraryScreen
import dev.luneserver.lune.tv.library.SearchScreen
import dev.luneserver.lune.tv.player.LunePlayerScreen
import dev.luneserver.lune.tv.requests.RequestsScreen
import dev.luneserver.lune.tv.settings.SettingsScreen
import kotlinx.coroutines.delay
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.luneserver.lune.core.network.client.eventStream
import dev.luneserver.lune.core.network.models.ServerEvent
import dev.luneserver.lune.core.network.models.TogetherCode
import dev.luneserver.lune.core.network.models.TogetherInvite
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.core.network.models.TogetherRoomResponse
import dev.luneserver.lune.core.ui.components.LocalActiveRatingSources
import dev.luneserver.lune.tv.collections.CollectionDetailScreen
import dev.luneserver.lune.tv.collections.CollectionsScreen
import dev.luneserver.lune.tv.common.AlertAction
import dev.luneserver.lune.tv.common.LuneAlert
import dev.luneserver.lune.tv.notifications.NotificationRoute
import dev.luneserver.lune.tv.notifications.NotificationsFormat
import dev.luneserver.lune.tv.notifications.NotificationsScreen
import dev.luneserver.lune.tv.profiles.ProfileAvatar
import dev.luneserver.lune.tv.profiles.ProfilesScreen
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SignedInShell(
    container: AppContainer,
    authSession: AuthSession,
    authenticated: AuthState.Authenticated,
    router: AppRouter,
) {
    val colors = LuneThemeTokens.colors
    val scope = rememberCoroutineScope()
    val selectedTab by router.selectedTab.collectAsState()
    val backStack by router.backStack.collectAsState()
    val activePlayback by router.activePlayback.collectAsState()
    val epoch by router.libraryRefreshEpoch.collectAsState()
    val notificationsState by container.notifications.state.collectAsState()
    val togetherInvites by container.together.invites.collectAsState()
    val pendingRejoin by container.together.pendingRejoin.collectAsState()
    val incomingInvite by container.together.incomingInvite.collectAsState()
    val inviteItems by container.together.inviteItems.collectAsState()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isResumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    val user = authenticated.user
    val collectionsEnabled = authSession.collectionsEnabled
    val canAccessRequests = authSession.canAccessRequests
    val notificationsEnabled = authSession.notificationsEnabled
    val watchTogetherEnabled = authSession.watchTogetherEnabled

    var libraries by remember { mutableStateOf<List<LibraryDTO>>(emptyList()) }
    var sidebarOpen by remember { mutableStateOf(false) }
    var profileRowFocused by remember { mutableStateOf(false) }
    var tabSelectionNonce by remember { mutableIntStateOf(0) }

    val focusManager = LocalFocusManager.current
    val tabFocusRequesters = remember { HashMap<NavTab, FocusRequester>() }
    fun requesterFor(tab: NavTab): FocusRequester = tabFocusRequesters.getOrPut(tab) { FocusRequester() }
    val contentFocusRequester = remember { FocusRequester() }

    val inviteCount = if (watchTogetherEnabled) togetherInvites.size else 0
    val totalNotificationsBadge = notificationsState.unreadCount + inviteCount
    val showNotificationsEntry = notificationsEnabled &&
        (notificationsState.isSupported || (watchTogetherEnabled && togetherInvites.isNotEmpty()))

    LaunchedEffect(epoch) {
        runCatching { libraries = authSession.client.libraries() }
        authSession.refreshSystemInfo()
        // Home keeps Watch Next fresh itself; elsewhere (e.g. after playback from a library tab)
        // refresh it here, as tvOS does for the Top Shelf.
        if (router.selectedTab.value != NavTab.Home) {
            val cw = runCatching { authSession.client.continueWatching(WatchNextSync.MAX_ITEMS) }.getOrNull()
            val nu = runCatching { authSession.client.nextUp(WatchNextSync.MAX_ITEMS) }.getOrNull()
            if (cw != null && nu != null) {
                container.watchNext.sync(cw, nu, authSession.currentUser?.preferences?.combineNextUp ?: true)
            }
        }
    }

    // Watch Next deep links: play resumes from saved progress; item opens the detail page.
    val pendingDeepLink by container.pendingDeepLink.collectAsState()
    LaunchedEffect(pendingDeepLink) {
        when (val link = container.consumeDeepLink() ?: return@LaunchedEffect) {
            is DeepLink.Play -> {
                router.resetToHome()
                router.startPlayback(PlaybackLaunchRequest(itemId = link.itemId))
            }
            is DeepLink.Item -> {
                router.dismissPlayback()
                router.openFromHome(AppDestination.ItemDetail(link.itemId))
            }
        }
    }

    // Leaving a tab whose feature was just turned off returns to Home (matching tvOS).
    LaunchedEffect(collectionsEnabled, canAccessRequests, showNotificationsEntry) {
        val tab = selectedTab
        if ((tab == NavTab.Collections && !collectionsEnabled) ||
            (tab == NavTab.Requests && !canAccessRequests) ||
            (tab == NavTab.Notifications && !showNotificationsEntry)
        ) {
            router.selectTab(NavTab.Home)
        }
    }

    // Watch Together: offer a room this session was still in, once per sign-in.
    LaunchedEffect(user.id) {
        container.together.checkForExistingRoom(enabled = watchTogetherEnabled)
    }

    // Notifications inbox: load on sign-in, profile switch, and when the toggle changes.
    LaunchedEffect(user.id, notificationsEnabled) {
        container.notifications.refresh(enabled = notificationsEnabled)
    }

    // Returning to the foreground refreshes invites and the inbox.
    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        container.together.refreshInvites(enabled = watchTogetherEnabled, notifyNew = false, isPlaying = router.activePlayback.value != null)
        container.notifications.refresh(enabled = notificationsEnabled)
    }

    // Live catalog / user-state events over SSE while the app is in the foreground.
    LaunchedEffect(user.id, isResumed) {
        if (!isResumed) return@LaunchedEffect
        authSession.client.eventStream().collect { event ->
            when (event.type) {
                ServerEvent.TOGETHER_INVITES -> container.together.refreshInvites(
                    enabled = authSession.watchTogetherEnabled,
                    notifyNew = true,
                    isPlaying = router.activePlayback.value != null,
                )
                ServerEvent.USER_NOTIFICATIONS -> container.notifications.refresh(enabled = authSession.notificationsEnabled)
                else -> if (router.activePlayback.value == null) router.refreshIfStale(LIVE_EVENT_REFRESH_INTERVAL_MS)
            }
        }
    }

    // Focus the currently active tab in the floating sidebar (matching Apple TV's .sidebarAdaptable)
    LaunchedEffect(sidebarOpen) {
        if (sidebarOpen) {
            delay(40)
            val target = tabFocusRequesters[selectedTab] ?: requesterFor(NavTab.Home)
            runCatching { target.requestFocus() }
        }
    }

    // Return focus into content after picking a tab
    LaunchedEffect(tabSelectionNonce) {
        if (tabSelectionNonce > 0) {
            delay(100)
            runCatching { contentFocusRequester.requestFocus() }
        }
    }

    fun onPickTab(tab: NavTab) {
        sidebarOpen = false
        router.selectTab(tab)
        tabSelectionNonce++
    }

    fun backToHome() {
        router.resetToHome()
        tabSelectionNonce++
    }

    fun handleNotificationRoute(route: NotificationRoute) {
        when (route) {
            NotificationRoute.Requests -> if (canAccessRequests) onPickTab(NavTab.Requests)
            NotificationRoute.MyList -> onPickTab(NavTab.MyList)
            NotificationRoute.Collections -> if (collectionsEnabled) onPickTab(NavTab.Collections)
            is NotificationRoute.Library -> libraries.firstOrNull { it.id == route.id }?.let {
                onPickTab(NavTab.Library(it.id, it.name, it.kind))
            }
            is NotificationRoute.Item -> router.openFromHome(AppDestination.ItemDetail(route.id))
            is NotificationRoute.Series -> router.openFromHome(AppDestination.SeriesDetail(route.libraryId, route.title))
            is NotificationRoute.Collection -> if (collectionsEnabled) router.openFromHome(AppDestination.CollectionDetail(route.id))
        }
    }

    fun rejoinTogether(pending: TogetherRoomResponse) {
        val membership = container.together.adopt(pending)
        router.resetToHome()
        router.startPlayback(PlaybackLaunchRequest(pending.room.itemId, membership.expectedPositionMs().toLong()))
    }

    suspend fun acceptTogetherInvite(invite: TogetherInvite) {
        try {
            val membership = container.together.acceptInvite(invite)
            router.resetToHome()
            router.startPlayback(PlaybackLaunchRequest(membership.room.value.itemId, membership.expectedPositionMs().toLong()))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            container.together.refreshInvites(enabled = watchTogetherEnabled, notifyNew = false)
        }
    }

    // Back closes the floating sidebar first; otherwise pops detail stack;
    // on non-Home root tabs Back returns Home (matching tvOS onExitCommand).
    // Back, matching tvOS: pushed page → back one page; tab root → Home; Home → sidebar; sidebar on
    // Home → leave the app (the handler is disabled so the system finishes the activity). Back in a
    // sidebar opened elsewhere closes it and goes Home, so Back never loops.
    val atHomeRoot = backStack.isEmpty() && selectedTab == NavTab.Home
    BackHandler(enabled = activePlayback == null && !(sidebarOpen && atHomeRoot)) {
        when {
            sidebarOpen -> {
                sidebarOpen = false
                backToHome()
            }
            backStack.isNotEmpty() -> router.popBack()
            selectedTab != NavTab.Home -> backToHome()
            else -> sidebarOpen = true
        }
    }

    CompositionLocalProvider(LocalActiveRatingSources provides authSession.activeRatingSources) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        val currentDestination = backStack.lastOrNull()

        // ── 100% Full-Bleed Content (zero permanent sidebar rail) ────────────
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(contentFocusRequester)
                .focusGroup()
                .onPreviewKeyEvent { ev ->
                    if (!sidebarOpen &&
                        activePlayback == null &&
                        ev.type == KeyEventType.KeyDown &&
                        ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                    ) {
                        // Try normal leftward focus traversal inside the page (e.g. carousel or button row).
                        // Only if nothing exists to the left, slide in the floating sidebar!
                        val moved = focusManager.moveFocus(FocusDirection.Left)
                        if (!moved) {
                            sidebarOpen = true
                        }
                        true
                    } else {
                        false
                    }
                },
        ) {
            AnimatedContent(
                targetState = currentDestination to selectedTab,
                transitionSpec = {
                    fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                },
                label = "shellContent",
            ) { (destination, tab) ->
                if (destination != null) {
                    when (destination) {
                        is AppDestination.ItemDetail -> ItemDetailScreen(
                            authSession = authSession,
                            router = router,
                            itemId = destination.itemId,
                            together = container.together,
                        )
                        is AppDestination.SeriesDetail -> SeriesDetailScreen(
                            authSession = authSession,
                            router = router,
                            libraryId = destination.libraryId,
                            title = destination.title,
                            together = container.together,
                        )
                        is AppDestination.RecentLibrary -> RecentLibraryScreen(
                            authSession = authSession,
                            router = router,
                            libraryId = destination.libraryId,
                            libraryName = destination.libraryName,
                            libraryKind = destination.libraryKind,
                        )
                        is AppDestination.Discover -> DiscoverScreen(
                            authSession = authSession,
                            router = router,
                            kind = destination.kind,
                            value = destination.value,
                        )
                        is AppDestination.CollectionDetail -> CollectionDetailScreen(
                            authSession = authSession,
                            router = router,
                            collectionId = destination.collectionId,
                        )
                    }
                } else {
                    when (tab) {
                        NavTab.Home -> HomeScreen(
                            authSession = authSession,
                            router = router,
                            libraries = libraries,
                            together = container.together,
                            onAcceptInvite = { scope.launch { acceptTogetherInvite(it) } },
                            watchNext = container.watchNext,
                        )
                        is NavTab.Library -> LibraryBrowseScreen(
                            authSession = authSession,
                            router = router,
                            libraryId = tab.libraryId,
                            libraryName = tab.name,
                            libraryKind = tab.kind,
                        )
                        NavTab.MyList -> MyListScreen(authSession, router)
                        NavTab.Search -> SearchScreen(authSession, router, libraries)
                        NavTab.Collections -> CollectionsScreen(authSession, router)
                        NavTab.Requests -> RequestsScreen(authSession, router)
                        NavTab.Notifications -> NotificationsScreen(
                            authSession = authSession,
                            store = container.notifications,
                            together = container.together,
                            libraries = libraries,
                            onNavigate = ::handleNotificationRoute,
                            onAcceptInvite = { acceptTogetherInvite(it) },
                            focusTrigger = tabSelectionNonce,
                        )
                        NavTab.Settings -> SettingsScreen(
                            container = container,
                            authSession = authSession,
                            router = router,
                            focusTrigger = tabSelectionNonce,
                            onOpenProfiles = { onPickTab(NavTab.Profiles) },
                            onJoinedTogether = { membership ->
                                router.resetToHome()
                                router.startPlayback(
                                    PlaybackLaunchRequest(membership.room.value.itemId, membership.expectedPositionMs().toLong()),
                                )
                            },
                        )
                        NavTab.Profiles -> ProfilesScreen(
                            authSession = authSession,
                            router = router,
                            onSwitched = ::backToHome,
                            focusTrigger = tabSelectionNonce,
                        )
                    }
                }
            }
        }

        // ── Dim Scrim behind floating sidebar ────────────────────────────────
        AnimatedVisibility(
            visible = sidebarOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF09090B).copy(alpha = 0.58f)),
            )
        }

        // ── Apple TV-Style Floating Rounded Sidebar Drawer ───────────────────
        AnimatedVisibility(
            visible = sidebarOpen,
            enter = slideInHorizontally(tween(200)) { -it } + fadeIn(tween(180)),
            exit = slideOutHorizontally(tween(170)) { -it } + fadeOut(tween(150)),
        ) {
            val drawerShape = RoundedCornerShape(20.dp)
            Column(
                modifier = Modifier
                    .padding(start = 18.dp, top = 18.dp, bottom = 18.dp)
                    .width(242.dp)
                    .fillMaxHeight()
                    .shadow(24.dp, drawerShape)
                    .clip(drawerShape)
                    .background(colors.surface.copy(alpha = 0.96f))
                    .border(1.dp, colors.hairline.copy(alpha = 0.85f), drawerShape)
                    .padding(horizontal = 14.dp, vertical = 20.dp)
                    .focusGroup()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown &&
                            ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                        ) {
                            // Right from the profile row reaches the bell beside it; anywhere else it
                            // closes the sidebar.
                            if (profileRowFocused && showNotificationsEntry) {
                                runCatching { requesterFor(NavTab.Notifications).requestFocus() }
                            } else {
                                sidebarOpen = false
                                tabSelectionNonce++
                            }
                            true
                        } else {
                            false
                        }
                    },
            ) {
                LuneLockup(
                    markSize = 24.dp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )

                Spacer(modifier = Modifier.height(16.dp))

                fun isSelected(tab: NavTab) = currentDestination == null && selectedTab == tab

                // lune-apple tvOS order: Home, Search, My List · Libraries (+ Collections) · Discover (Requests)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SidebarNavItem(
                        label = "Home",
                        icon = Icons.Filled.Home,
                        selected = isSelected(NavTab.Home),
                        modifier = Modifier.focusRequester(requesterFor(NavTab.Home)),
                        onClick = { onPickTab(NavTab.Home) },
                    )
                    SidebarNavItem(
                        label = "Search",
                        icon = Icons.Filled.Search,
                        selected = isSelected(NavTab.Search),
                        modifier = Modifier.focusRequester(requesterFor(NavTab.Search)),
                        onClick = { onPickTab(NavTab.Search) },
                    )
                    SidebarNavItem(
                        label = "My List",
                        icon = Icons.Filled.Bookmark,
                        selected = isSelected(NavTab.MyList),
                        modifier = Modifier.focusRequester(requesterFor(NavTab.MyList)),
                        onClick = { onPickTab(NavTab.MyList) },
                    )

                    if (libraries.isNotEmpty() || collectionsEnabled) {
                        SidebarSectionHeader("Libraries")
                        libraries.forEach { lib ->
                            val tab = NavTab.Library(lib.id, lib.name, lib.kind)
                            SidebarNavItem(
                                label = lib.name,
                                icon = libraryIcon(lib.kind),
                                selected = isSelected(tab),
                                modifier = Modifier.focusRequester(requesterFor(tab)),
                                onClick = { onPickTab(tab) },
                            )
                        }
                        if (collectionsEnabled) {
                            SidebarNavItem(
                                label = "Collections",
                                icon = Icons.Filled.GridView,
                                selected = isSelected(NavTab.Collections),
                                modifier = Modifier.focusRequester(requesterFor(NavTab.Collections)),
                                onClick = { onPickTab(NavTab.Collections) },
                            )
                        }
                    }

                    if (canAccessRequests) {
                        SidebarSectionHeader("Discover")
                        SidebarNavItem(
                            label = "Requests",
                            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                            selected = isSelected(NavTab.Requests),
                            modifier = Modifier.focusRequester(requesterFor(NavTab.Requests)),
                            onClick = { onPickTab(NavTab.Requests) },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp, horizontal = 8.dp)
                        .height(1.dp)
                        .background(colors.hairline.copy(alpha = 0.65f)),
                )

                // Footer, matching tvOS: Settings, then the active profile with the Notifications
                // bell beside it (when notifications are enabled).
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SidebarNavItem(
                        label = "Settings",
                        icon = Icons.Filled.Settings,
                        selected = isSelected(NavTab.Settings),
                        modifier = Modifier.focusRequester(requesterFor(NavTab.Settings)),
                        onClick = { onPickTab(NavTab.Settings) },
                    )
                    val activeUser = authSession.currentUser ?: user
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SidebarNavItem(
                            label = activeUser.displayName,
                            icon = null,
                            leading = { ProfileAvatar(activeUser.avatarUrl, activeUser.avatarIcon, size = 22.dp) },
                            selected = isSelected(NavTab.Profiles),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(requesterFor(NavTab.Profiles))
                                .onFocusChanged { profileRowFocused = it.isFocused },
                            onClick = { onPickTab(NavTab.Profiles) },
                        )
                        if (showNotificationsEntry) {
                            SidebarBellButton(
                                unreadCount = totalNotificationsBadge,
                                selected = isSelected(NavTab.Notifications),
                                modifier = Modifier.focusRequester(requesterFor(NavTab.Notifications)),
                                onClick = { onPickTab(NavTab.Notifications) },
                            )
                        }
                    }
                }
            }
        }

        // ── Full-Screen Cinema-Dark Player Overlay ───────────────────────────
        activePlayback?.let { request ->
            LunePlayerScreen(
                authSession = authSession,
                launchRequest = request,
                together = container.together,
                onPlayNext = { nextReq -> router.startPlayback(nextReq) },
                onDismiss = { router.dismissPlayback() },
            )
        }
    }

    // ── Watch Together alerts ────────────────────────────────────────────────
    val rejoin = pendingRejoin
    val invite = incomingInvite
    if (rejoin != null && activePlayback == null) {
        val others = rejoin.room.members.filter { it.id != rejoin.memberId }.map { it.displayName }
        val code = TogetherCode.format(rejoin.room.code)
        LuneAlert(
            title = "Rejoin Watch Together?",
            message = if (others.isEmpty()) {
                "You’re still in room $code."
            } else {
                "You’re still in room $code with ${WatchTogetherCoordinator.formatNames(others)}."
            },
            onDismiss = { container.together.clearPendingRejoin() },
            actions = listOf(
                AlertAction("Rejoin", primary = true) { rejoinTogether(rejoin) },
                AlertAction("Leave Room", destructive = true) { scope.launch { container.together.declineRejoin(rejoin) } },
            ),
        )
    } else if (invite != null && activePlayback == null) {
        val title = inviteItems.let { container.together.itemTitle(invite) }
        val stateText = if (invite.state == TogetherPlaybackState.LOBBY) "Waiting to start" else "Already watching"
        LuneAlert(
            title = "Watch Together Invite",
            message = "${invite.fromDisplayName} invited you to watch $title. $stateText.",
            onDismiss = { container.together.dismissIncomingInvite() },
            actions = listOf(
                AlertAction("Join", primary = true) { scope.launch { acceptTogetherInvite(invite) } },
                AlertAction("Decline", destructive = true) { scope.launch { runCatching { container.together.declineInvite(invite) } } },
                AlertAction("Later") { container.together.dismissIncomingInvite() },
            ),
        )
    }
    }
}

private const val LIVE_EVENT_REFRESH_INTERVAL_MS = 2_000L

private fun libraryIcon(kind: String): ImageVector = when (kind.lowercase()) {
    "movies" -> Icons.Filled.LocalMovies
    "shows" -> Icons.Filled.LiveTv
    "anime" -> Icons.Filled.AutoAwesome
    "music" -> Icons.Filled.MusicNote
    else -> Icons.Filled.Folder
}

@Composable
private fun SidebarSectionHeader(title: String) {
    val colors = LuneThemeTokens.colors
    Text(
        text = title.uppercase(),
        color = colors.inkMuted,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.2.sp,
        modifier = Modifier.padding(start = 12.dp, top = 14.dp, bottom = 4.dp),
    )
}

/** The sidebar footer's Notifications bell (tvOS `SidebarFooter`), with an unread count badge. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SidebarBellButton(
    unreadCount: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    var isFocused by remember { mutableStateOf(false) }
    val focusedBg = if (colors.isDark) colors.accent else colors.inkStrong
    val focusedFg = if (colors.isDark) colors.onAccent else colors.surface
    val idleBg = if (selected) colors.tone.copy(alpha = 0.10f) else Color.Transparent
    val idleFg = if (selected) colors.inkStrong else colors.inkSecondary
    val label = if (unreadCount > 0) "Notifications, $unreadCount unread" else "Notifications"

    Surface(
        onClick = onClick,
        modifier = modifier
            .size(42.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(LuneRadius.md)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = idleBg,
            contentColor = idleFg,
            focusedContainerColor = focusedBg,
            focusedContentColor = focusedFg,
            pressedContainerColor = focusedBg.copy(alpha = 0.85f),
            pressedContentColor = focusedFg,
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Outlined.Notifications,
                contentDescription = label,
                tint = if (isFocused) focusedFg else idleFg,
                modifier = Modifier.size(20.dp),
            )
            if (unreadCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 3.dp)
                        .heightIn(min = 14.dp)
                        .widthIn(min = 14.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.telemetry)
                        .padding(horizontal = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = NotificationsFormat.badgeLabel(unreadCount),
                        color = if (colors.isDark) colors.onAccent else Color.White,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SidebarNavItem(
    label: String,
    icon: ImageVector?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = LuneThemeTokens.colors
    var isFocused by remember { mutableStateOf(false) }

    val focusedBg = if (colors.isDark) colors.accent else colors.inkStrong
    val focusedFg = if (colors.isDark) colors.onAccent else colors.surface
    val idleBg = if (selected) colors.tone.copy(alpha = 0.10f) else Color.Transparent
    val idleFg = if (selected) colors.inkStrong else colors.inkSecondary
    val fgColor = if (isFocused) focusedFg else idleFg

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(LuneRadius.md)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = idleBg,
            contentColor = idleFg,
            focusedContainerColor = focusedBg,
            focusedContentColor = focusedFg,
            pressedContainerColor = focusedBg.copy(alpha = 0.85f),
            pressedContentColor = focusedFg,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            if (selected && !isFocused) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(16.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.inkStrong),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            if (leading != null) {
                leading()
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = fgColor,
                    modifier = Modifier.size(19.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                color = fgColor,
                fontSize = 14.sp,
                fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (badge != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isFocused) focusedFg else colors.telemetry)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badge,
                        color = if (isFocused) focusedBg else Color.Black,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
