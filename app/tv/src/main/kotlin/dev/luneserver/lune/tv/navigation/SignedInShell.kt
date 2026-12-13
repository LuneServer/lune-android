package dev.luneserver.lune.tv.navigation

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

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SignedInShell(
    container: AppContainer,
    authSession: AuthSession,
    authenticated: AuthState.Authenticated,
    router: AppRouter,
) {
    val colors = LuneThemeTokens.colors
    val selectedTab by router.selectedTab.collectAsState()
    val backStack by router.backStack.collectAsState()
    val activePlayback by router.activePlayback.collectAsState()
    val epoch by router.libraryRefreshEpoch.collectAsState()

    var libraries by remember { mutableStateOf<List<LibraryDTO>>(emptyList()) }
    var sidebarOpen by remember { mutableStateOf(false) }
    var tabSelectionNonce by remember { mutableIntStateOf(0) }

    val focusManager = LocalFocusManager.current
    val tabFocusRequesters = remember { HashMap<NavTab, FocusRequester>() }
    fun requesterFor(tab: NavTab): FocusRequester = tabFocusRequesters.getOrPut(tab) { FocusRequester() }
    val contentFocusRequester = remember { FocusRequester() }

    LaunchedEffect(epoch) {
        runCatching { libraries = authSession.client.libraries() }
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

    // Back closes the floating sidebar first; otherwise pops detail stack;
    // on non-Home root tabs Back opens the sidebar (matching Apple TV Menu).
    BackHandler(enabled = activePlayback == null && (sidebarOpen || backStack.isNotEmpty() || selectedTab != NavTab.Home)) {
        when {
            sidebarOpen -> {
                sidebarOpen = false
                tabSelectionNonce++
            }
            backStack.isNotEmpty() -> router.popBack()
            else -> sidebarOpen = true
        }
    }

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
                        )
                        is AppDestination.SeriesDetail -> SeriesDetailScreen(
                            authSession = authSession,
                            router = router,
                            libraryId = destination.libraryId,
                            title = destination.title,
                        )
                        is AppDestination.RecentLibrary -> RecentLibraryScreen(
                            authSession = authSession,
                            router = router,
                            libraryId = destination.libraryId,
                            libraryName = destination.libraryName,
                        )
                        is AppDestination.Discover -> DiscoverScreen(
                            authSession = authSession,
                            router = router,
                            kind = destination.kind,
                            value = destination.value,
                        )
                    }
                } else {
                    when (tab) {
                        NavTab.Home -> HomeScreen(authSession, router, libraries)
                        is NavTab.Library -> LibraryBrowseScreen(
                            authSession = authSession,
                            router = router,
                            libraryId = tab.libraryId,
                            libraryName = tab.name,
                            libraryKind = tab.kind,
                        )
                        NavTab.MyList -> MyListScreen(authSession, router)
                        NavTab.Search -> SearchScreen(authSession, router, libraries)
                        NavTab.Requests -> RequestsScreen(authSession, router)
                        NavTab.Settings -> SettingsScreen(container, authSession, focusTrigger = tabSelectionNonce)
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
                            sidebarOpen = false
                            tabSelectionNonce++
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

                // Exact lune-apple tab order: Home -> Libraries -> My List -> Requests -> Search -> Settings
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SidebarNavItem(
                        label = "Home",
                        icon = Icons.Filled.Home,
                        selected = currentDestination == null && selectedTab == NavTab.Home,
                        modifier = Modifier.focusRequester(requesterFor(NavTab.Home)),
                        onClick = { onPickTab(NavTab.Home) },
                    )

                    if (libraries.isNotEmpty()) {
                        libraries.forEach { lib ->
                            val tab = NavTab.Library(lib.id, lib.name, lib.kind)
                            val icon = when (lib.kind) {
                                "movies" -> Icons.Filled.LocalMovies
                                "shows", "anime" -> Icons.Filled.LiveTv
                                else -> Icons.Filled.VideoLibrary
                            }
                            SidebarNavItem(
                                label = lib.name,
                                icon = icon,
                                selected = currentDestination == null && selectedTab == tab,
                                modifier = Modifier.focusRequester(requesterFor(tab)),
                                onClick = { onPickTab(tab) },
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

                    SidebarNavItem(
                        label = "My List",
                        icon = Icons.Filled.Bookmark,
                        selected = currentDestination == null && selectedTab == NavTab.MyList,
                        modifier = Modifier.focusRequester(requesterFor(NavTab.MyList)),
                        onClick = { onPickTab(NavTab.MyList) },
                    )

                    if (authenticated.systemInfo.requestsEnabled && authenticated.user.canRequest) {
                        SidebarNavItem(
                            label = "Requests",
                            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                            selected = currentDestination == null && selectedTab == NavTab.Requests,
                            modifier = Modifier.focusRequester(requesterFor(NavTab.Requests)),
                            onClick = { onPickTab(NavTab.Requests) },
                        )
                    }

                    SidebarNavItem(
                        label = "Search",
                        icon = Icons.Filled.Search,
                        selected = currentDestination == null && selectedTab == NavTab.Search,
                        modifier = Modifier.focusRequester(requesterFor(NavTab.Search)),
                        onClick = { onPickTab(NavTab.Search) },
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp, horizontal = 8.dp)
                        .height(1.dp)
                        .background(colors.hairline.copy(alpha = 0.65f)),
                )

                SidebarNavItem(
                    label = "Settings",
                    icon = Icons.Filled.Settings,
                    selected = currentDestination == null && selectedTab == NavTab.Settings,
                    modifier = Modifier.focusRequester(requesterFor(NavTab.Settings)),
                    onClick = { onPickTab(NavTab.Settings) },
                )
            }
        }

        // ── Full-Screen Cinema-Dark Player Overlay ───────────────────────────
        activePlayback?.let { request ->
            LunePlayerScreen(
                authSession = authSession,
                launchRequest = request,
                onPlayNext = { nextReq -> router.startPlayback(nextReq) },
                onDismiss = { router.dismissPlayback() },
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SidebarNavItem(
    label: String,
    icon: ImageVector,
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
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fgColor,
                modifier = Modifier.size(19.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                color = fgColor,
                fontSize = 14.sp,
                fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
