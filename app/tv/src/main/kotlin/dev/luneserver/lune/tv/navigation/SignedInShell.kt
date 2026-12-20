package dev.luneserver.lune.tv.navigation

import android.os.Build
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.LocalMovies
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.LocalFlorist
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.LocalMovies
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.luneserver.lune.core.network.auth.AuthSession
import dev.luneserver.lune.core.network.auth.AuthState
import dev.luneserver.lune.core.network.client.eventStream
import dev.luneserver.lune.core.network.models.LibraryDTO
import dev.luneserver.lune.core.network.models.ServerEvent
import dev.luneserver.lune.core.network.models.TogetherCode
import dev.luneserver.lune.core.network.models.TogetherInvite
import dev.luneserver.lune.core.network.models.TogetherPlaybackState
import dev.luneserver.lune.core.network.models.TogetherRoomResponse
import dev.luneserver.lune.core.ui.ambient.LocalLuneAmbientFocus
import dev.luneserver.lune.core.ui.ambient.LuneAmbientFocus
import dev.luneserver.lune.core.ui.ambient.LuneAmbientWash
import dev.luneserver.lune.core.ui.brand.LuneLockup
import dev.luneserver.lune.core.ui.components.LocalActiveRatingSources
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens
import dev.luneserver.lune.tv.AppContainer
import dev.luneserver.lune.tv.DeepLink
import dev.luneserver.lune.tv.collections.CollectionDetailScreen
import dev.luneserver.lune.tv.collections.CollectionsScreen
import dev.luneserver.lune.tv.common.AlertAction
import dev.luneserver.lune.tv.common.LuneAlert
import dev.luneserver.lune.tv.detail.ItemDetailScreen
import dev.luneserver.lune.tv.detail.SeriesDetailScreen
import dev.luneserver.lune.tv.home.HomeScreen
import dev.luneserver.lune.tv.library.DiscoverScreen
import dev.luneserver.lune.tv.library.LibraryBrowseScreen
import dev.luneserver.lune.tv.library.MyListScreen
import dev.luneserver.lune.tv.library.RecentLibraryScreen
import dev.luneserver.lune.tv.library.SearchScreen
import dev.luneserver.lune.tv.notifications.NotificationRoute
import dev.luneserver.lune.tv.notifications.NotificationsFormat
import dev.luneserver.lune.tv.notifications.NotificationsScreen
import dev.luneserver.lune.tv.player.LunePlayerScreen
import dev.luneserver.lune.tv.profiles.ProfileAvatar
import dev.luneserver.lune.tv.profiles.ProfilesScreen
import dev.luneserver.lune.tv.requests.RequestsScreen
import dev.luneserver.lune.tv.settings.SettingsScreen
import dev.luneserver.lune.tv.together.WatchTogetherCoordinator
import dev.luneserver.lune.tv.watchnext.WatchNextSync
import kotlinx.coroutines.delay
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

    val ambientFocus = remember { LuneAmbientFocus() }

    CompositionLocalProvider(
        LocalActiveRatingSources provides authSession.activeRatingSources,
        LocalLuneAmbientFocus provides ambientFocus,
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        // The Screen-Lit Room: one blurred, saturated wash behind the entire signed-in shell.
        LuneAmbientWash(
            focus = ambientFocus,
            modifier = Modifier.fillMaxSize(),
        )
        val currentDestination = backStack.lastOrNull()
        val contentScale by animateFloatAsState(
            targetValue = if (sidebarOpen) 0.985f else 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "shellContentScale",
        )
        val contentBlur by animateDpAsState(
            targetValue = if (sidebarOpen && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 14.dp else 0.dp,
            animationSpec = tween(220),
            label = "shellContentBlur",
        )

        // ── 100% Full-Bleed Content (zero permanent sidebar rail) ────────────
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = contentScale
                    scaleY = contentScale
                }
                .then(if (contentBlur > 0.dp) Modifier.blur(contentBlur) else Modifier)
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

        // ── Quiet Left-Edge Handle (cues "press Left for navigation" on root tabs) ──
        AnimatedVisibility(
            visible = !sidebarOpen && activePlayback == null && currentDestination == null,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(120)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.tone.copy(alpha = 0.22f)),
            )
        }

        // ── Directional Gradient Scrim behind floating frosted sidebar ───────
        AnimatedVisibility(
            visible = sidebarOpen,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(160)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.00f to Color(0xFF09090B).copy(alpha = if (colors.isDark) 0.78f else 0.34f),
                            0.38f to Color(0xFF09090B).copy(alpha = if (colors.isDark) 0.46f else 0.20f),
                            1.00f to Color(0xFF09090B).copy(alpha = if (colors.isDark) 0.20f else 0.08f),
                        )
                    ),
            )
        }

        // ── Frosted Floating Rounded Sidebar Drawer ──────────────────────────
        AnimatedVisibility(
            visible = sidebarOpen,
            enter = slideInHorizontally(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) { -it } + fadeIn(tween(180)),
            exit = slideOutHorizontally(tween(170)) { -it } + fadeOut(tween(150)),
        ) {
            val drawerShape = RoundedCornerShape(24.dp)
            val drawerFill = if (colors.isDark) {
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF1C1C22).copy(alpha = 0.78f),
                        Color(0xFF111115).copy(alpha = 0.86f),
                    )
                )
            } else {
                Brush.verticalGradient(
                    listOf(
                        Color(0xFFFFFFFF).copy(alpha = 0.84f),
                        Color(0xFFF2F2F7).copy(alpha = 0.90f),
                    )
                )
            }
            val drawerBorder = if (colors.isDark) {
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.18f),
                        Color.White.copy(alpha = 0.05f),
                    )
                )
            } else {
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.12f),
                        Color.Black.copy(alpha = 0.04f),
                    )
                )
            }

            Column(
                modifier = Modifier
                    .padding(start = 18.dp, top = 18.dp, bottom = 18.dp)
                    .width(248.dp)
                    .fillMaxHeight()
                    .shadow(
                        elevation = 28.dp,
                        shape = drawerShape,
                        ambientColor = Color.Black.copy(alpha = 0.6f),
                        spotColor = Color.Black.copy(alpha = 0.6f),
                    )
                    .clip(drawerShape)
                    .background(drawerFill)
                    .border(1.dp, drawerBorder, drawerShape)
                    .padding(vertical = 20.dp)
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
                    modifier = Modifier.padding(horizontal = 26.dp, vertical = 4.dp),
                )

                SidebarHairlineDivider(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp))

                fun isSelected(tab: NavTab) = currentDestination == null && selectedTab == tab

                // lune-apple tvOS order: Home, Search, My List · Libraries (+ Collections) · Discover (Requests)
                // Horizontal padding lives *inside* verticalScroll so 1.03x focused pills and their
                // focus glow never clip against the scroll viewport or offscreen fade layer.
                val navScrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            val fadePx = 20.dp.toPx()
                            if (navScrollState.canScrollBackward) {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        1f to Color.Black,
                                        startY = 0f,
                                        endY = fadePx,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                            if (navScrollState.canScrollForward) {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.Black,
                                        1f to Color.Transparent,
                                        startY = size.height - fadePx,
                                        endY = size.height,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        }
                        .verticalScroll(navScrollState)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SidebarNavItem(
                        label = "Home",
                        icon = Icons.Filled.Home,
                        unselectedIcon = Icons.Outlined.Home,
                        selected = isSelected(NavTab.Home),
                        modifier = Modifier.focusRequester(requesterFor(NavTab.Home)),
                        onClick = { onPickTab(NavTab.Home) },
                    )
                    SidebarNavItem(
                        label = "Search",
                        icon = Icons.Filled.Search,
                        unselectedIcon = Icons.Outlined.Search,
                        selected = isSelected(NavTab.Search),
                        modifier = Modifier.focusRequester(requesterFor(NavTab.Search)),
                        onClick = { onPickTab(NavTab.Search) },
                    )
                    SidebarNavItem(
                        label = "My List",
                        icon = Icons.Filled.Bookmark,
                        unselectedIcon = Icons.Outlined.BookmarkBorder,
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
                                icon = libraryIcon(lib.kind, filled = true),
                                unselectedIcon = libraryIcon(lib.kind, filled = false),
                                selected = isSelected(tab),
                                modifier = Modifier.focusRequester(requesterFor(tab)),
                                onClick = { onPickTab(tab) },
                            )
                        }
                        if (collectionsEnabled) {
                            SidebarNavItem(
                                label = "Collections",
                                icon = Icons.Filled.GridView,
                                unselectedIcon = Icons.Outlined.GridView,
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
                            unselectedIcon = Icons.AutoMirrored.Outlined.PlaylistAdd,
                            selected = isSelected(NavTab.Requests),
                            modifier = Modifier.focusRequester(requesterFor(NavTab.Requests)),
                            onClick = { onPickTab(NavTab.Requests) },
                        )
                    }
                }

                SidebarHairlineDivider(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))

                // Footer, matching tvOS: Settings, then the active profile pill with the circular
                // Notifications bell beside it (when notifications are enabled).
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SidebarNavItem(
                        label = "Settings",
                        icon = Icons.Filled.Settings,
                        unselectedIcon = Icons.Outlined.Settings,
                        selected = isSelected(NavTab.Settings),
                        modifier = Modifier.focusRequester(requesterFor(NavTab.Settings)),
                        onClick = { onPickTab(NavTab.Settings) },
                    )
                    val activeUser = authSession.currentUser ?: user
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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

private fun libraryIcon(kind: String, filled: Boolean): ImageVector = when (kind.lowercase()) {
    "movies" -> if (filled) Icons.Filled.LocalMovies else Icons.Outlined.LocalMovies
    "shows" -> if (filled) Icons.Filled.LiveTv else Icons.Outlined.LiveTv
    "anime" -> if (filled) Icons.Filled.LocalFlorist else Icons.Outlined.LocalFlorist
    "music" -> if (filled) Icons.Filled.MusicNote else Icons.Outlined.MusicNote
    else -> if (filled) Icons.Filled.Folder else Icons.Outlined.Folder
}

@Composable
private fun SidebarHairlineDivider(modifier: Modifier = Modifier) {
    val colors = LuneThemeTokens.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        colors.tone.copy(alpha = if (colors.isDark) 0.14f else 0.12f),
                        Color.Transparent,
                    )
                )
            ),
    )
}

@Composable
private fun SidebarSectionHeader(title: String) {
    val colors = LuneThemeTokens.colors
    Text(
        text = title,
        color = colors.inkMuted,
        style = LuneFont.meta,
        modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 4.dp),
    )
}

/** The sidebar footer's circular Notifications bell (tvOS `SidebarFooter`), with an unread count badge. */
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
    val idleBg = if (selected) colors.tone.copy(alpha = 0.12f) else Color.Transparent
    val idleFg = if (selected) colors.inkStrong else colors.inkSecondary
    val label = if (unreadCount > 0) "Notifications, $unreadCount unread" else "Notifications"

    Surface(
        onClick = onClick,
        modifier = modifier
            .size(42.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.07f),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(elevationColor = colors.tone.copy(alpha = 0.18f), elevation = 10.dp),
        ),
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
                imageVector = if (selected || isFocused) Icons.Filled.Notifications else Icons.Outlined.Notifications,
                contentDescription = label,
                tint = if (isFocused) focusedFg else idleFg,
                modifier = Modifier.size(19.dp),
            )
            if (unreadCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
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
    unselectedIcon: ImageVector? = icon,
    badge: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = LuneThemeTokens.colors
    var isFocused by remember { mutableStateOf(false) }

    val focusedBg = if (colors.isDark) colors.accent else colors.inkStrong
    val focusedFg = if (colors.isDark) colors.onAccent else colors.surface
    val idleBg = if (selected) colors.tone.copy(alpha = 0.12f) else Color.Transparent
    val idleFg = if (selected) colors.inkStrong else colors.inkSecondary
    val fgColor = if (isFocused) focusedFg else idleFg
    val displayIcon = if (selected || isFocused) icon else (unselectedIcon ?: icon)

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(LuneRadius.pill)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(elevationColor = colors.tone.copy(alpha = 0.16f), elevation = 10.dp),
        ),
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
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            if (leading != null) {
                leading()
            } else if (displayIcon != null) {
                Icon(
                    imageVector = displayIcon,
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
