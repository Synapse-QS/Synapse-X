package com.synapse.social.studioasinc.ui.home

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.synapse.social.studioasinc.feature.shared.theme.Sizes
import com.synapse.social.studioasinc.feature.shared.theme.Spacing
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.synapse.social.studioasinc.R
import com.synapse.social.studioasinc.ui.notifications.NotificationsViewModel
import com.synapse.social.studioasinc.ui.navigation.HomeDestinations
import com.synapse.social.studioasinc.core.navigation.NotificationNavigationCoordinator
import com.synapse.social.studioasinc.ui.navigation.HomeNavGraph
import com.synapse.social.studioasinc.ui.settings.NavigationPlacement
import com.synapse.social.studioasinc.feature.shared.reels.ReelUploadManager
import com.synapse.social.studioasinc.feature.shared.reels.components.UploadProgressOverlay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

/** How long a buffered notification tap waits for this screen's navigation graph before falling back. */
private const val NAV_GRAPH_READY_TIMEOUT_MS = 3_000L

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    reelUploadManager: ReelUploadManager,
    initialTab: Int = 0,
    onNavigateToSearch: () -> Unit,
    onNavigateToProfile: (String) -> Unit,
    onNavigateToInbox: () -> Unit,
    onNavigateToCreatePost: (String?) -> Unit,
    onNavigateToQuotePost: (String) -> Unit,
    onNavigateToStoryViewer: (String, List<String>) -> Unit,
    onNavigateToCreateReel: () -> Unit,
    onNavigateToSyra: () -> Unit = {},
    onNavigateToLive: () -> Unit = {},
    onDrawerNavigate: (String) -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
    notificationsViewModel: NotificationsViewModel = hiltViewModel()
) {
    val navController = rememberNavController()

    // Open a non-default tab (e.g. Reels) when requested from outside the home navigation graph,
    // such as tapping a reels item on a profile. initialTab is stable after composition so this
    // effect runs exactly once and does not interfere with the user-driven tab bar.
    LaunchedEffect(initialTab) {
        when (initialTab) {
            1 -> navController.navigate(HomeDestinations.Reels) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
            2 -> navController.navigate(HomeDestinations.Notifications) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val pendingNotificationNavigation by NotificationNavigationCoordinator.pendingHomeNavigation.collectAsStateWithLifecycle()

    // Open a non-default tab (e.g. Reels) when requested from outside the home navigation graph,
    // such as tapping a reels item on a profile. initialTab is stable after composition so this
    // effect runs exactly once and does not interfere with the user-driven tab bar.
    LaunchedEffect(initialTab) {
        when (initialTab) {
            1 -> navController.navigate(HomeDestinations.Reels) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    LaunchedEffect(pendingNotificationNavigation) {
        val request = pendingNotificationNavigation ?: return@LaunchedEffect
        fun navigateToNotifications() {
            navController.navigate(HomeDestinations.Notifications) { launchSingleTop = true }
        }

        // A notification tap can arrive before this screen's NavHost has attached its graph - the app
        // may be cold-started by the tap while the home content is still settling. Navigating then makes
        // NavController throw IllegalStateException, so wait for the first back-stack entry, which only
        // exists once setGraph() has run.
        withTimeoutOrNull(NAV_GRAPH_READY_TIMEOUT_MS) {
            navController.currentBackStackEntryFlow.firstOrNull()
        }

        try {
            when (request.target) {
                "POST" -> {
                    val postId = request.postId?.takeIf { it.isNotBlank() }
                    if (postId != null) {
                        navController.navigate(HomeDestinations.PostDetail(postId)) { launchSingleTop = true }
                    } else {
                        navigateToNotifications()
                    }
                }
                "POST_COMMENT" -> {
                    val postId = request.postId?.takeIf { it.isNotBlank() }
                    if (postId != null) {
                        navController.navigate(HomeDestinations.PostDetail(postId, request.commentId?.takeIf { it.isNotBlank() })) {
                            launchSingleTop = true
                        }
                    } else {
                        navigateToNotifications()
                    }
                }
                else -> navigateToNotifications()
            }
        } catch (_: IllegalStateException) {
            // The graph is still not ready (or navigation was refused): fall back to the tab, and let
            // runCatching absorb a second refusal instead of crashing the app.
            runCatching { navigateToNotifications() }
        } catch (_: IllegalArgumentException) {
            runCatching { navigateToNotifications() }
        } finally {
            NotificationNavigationCoordinator.consumeHomeNavigation(request)
        }
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isPostDetail = currentDestination?.hasRoute<HomeDestinations.PostDetail>() == true
    val isFeedScreen = currentDestination?.hasRoute<HomeDestinations.Feed>() == true

    val navigationPlacement by viewModel.navigationPlacement.collectAsStateWithLifecycle()
    val unreadNotificationCount by notificationsViewModel.uiState.map { it.unreadCount }.collectAsStateWithLifecycle(initialValue = 0)
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val isBottomMode = true // X-style: bottom icon nav always; top tab bar removed
    val isBottomBarVisible = isBottomMode && (scrollBehavior.state.collapsedFraction < 0.5f) && !isPostDetail

    val navBarTranslationY by animateFloatAsState(
        targetValue = if (isBottomBarVisible) 0f else 1f,
        label = "NavBarAnimation"
    )

    val userAvatarUrl by viewModel.userAvatarUrl.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val unreadMessageCount by viewModel.unreadMessageCount.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()

    val isFeedSelected = currentDestination?.hierarchy?.any { it.hasRoute<HomeDestinations.Feed>() } == true
    val isReelsSelected = currentDestination?.hierarchy?.any { it.hasRoute<HomeDestinations.Reels>() } == true
    val isNotificationsSelected = currentDestination?.hierarchy?.any { it.hasRoute<HomeDestinations.Notifications>() } == true

    val selectedTabIndex = when {
        isReelsSelected -> 1
        isNotificationsSelected -> 2
        else -> 0
    }


    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (userAvatarUrl != null) {
                            com.synapse.social.studioasinc.ui.components.CircularAvatar(
                                imageUrl = userAvatarUrl, contentDescription = stringResource(R.string.profile),
                                size = Sizes.AvatarMedium, onClick = { drawerScope.launch { drawerState.close() }; onNavigateToProfile("me") })
                        }
                        Spacer(Modifier.weight(1f))
                        Icon(Icons.Default.MoreVert, contentDescription = null)
                    }
                    Spacer(Modifier.padding(top = Spacing.space8))
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(currentUser?.displayName ?: currentUser?.nickname ?: currentUser?.username ?: "",
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (currentUser?.isPrivate == true) {
                            Spacer(Modifier.padding(start = Spacing.space4))
                            Icon(Icons.Default.Lock, contentDescription = null)
                        }
                    }
                    Text("@" + (currentUser?.username ?: ""), Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.padding(horizontal = 16.dp, vertical = Spacing.space8)) {
                        Text("${currentUser?.followingCount ?: 0} ", fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.drawer_following) + "   ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${currentUser?.followersCount ?: 0} ", fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.drawer_followers), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val items = listOf(
                        Triple(Icons.Default.Person, R.string.drawer_profile, "profile"),
                        Triple(Icons.Default.Star, R.string.drawer_premium, "premium"),
                        Triple(Icons.Default.Call, R.string.drawer_calls, "calls"),
                        Triple(Icons.Default.Groups, R.string.drawer_communities, "communities"),
                        Triple(Icons.Default.History, R.string.drawer_history, "history"),
                        Triple(Icons.Default.List, R.string.drawer_lists, "lists"),
                        Triple(Icons.Default.Mic, R.string.drawer_spaces, "spaces"),
                        Triple(Icons.Default.PersonAdd, R.string.drawer_follower_requests, "follower_requests"),
                        Triple(Icons.Default.PlayCircle, R.string.drawer_creator_studio, "creator_studio")
                    )
                    items.forEach { (icon, label, key) ->
                        Row(Modifier.fillMaxWidth().clickable {
                            drawerScope.launch { drawerState.close() }; onDrawerNavigate(key)
                        }.padding(horizontal = 16.dp, vertical = Spacing.space12), verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, contentDescription = null)
                            Spacer(Modifier.padding(start = Spacing.space16))
                            Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = Spacing.space8))
                    val items2 = listOf(
                        Triple(Icons.Default.AutoAwesome, R.string.drawer_automate, "syra"),
                        Triple(Icons.Default.Settings, R.string.drawer_settings_privacy, "settings"),
                        Triple(Icons.Default.Search, R.string.drawer_help, "help")
                    )
                    items2.forEach { (icon, label, key) ->
                        Row(Modifier.fillMaxWidth().clickable {
                            drawerScope.launch { drawerState.close() }; onDrawerNavigate(key)
                        }.padding(horizontal = 16.dp, vertical = Spacing.space12), verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, contentDescription = null)
                            Spacer(Modifier.padding(start = Spacing.space16))
                            Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    IconButton(onClick = { viewModel.toggleTheme() }, modifier = Modifier.padding(16.dp)) {
                        Icon(Icons.Default.DarkMode, contentDescription = stringResource(R.string.drawer_settings_privacy))
                    }
                }
            }
        }
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = if (isPostDetail) Modifier else Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            contentWindowInsets = if (isPostDetail) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
            floatingActionButton = {},
            topBar = {
                if (!isPostDetail) {
                    Column {
                        TopAppBar(
                            navigationIcon = {
                                if (userAvatarUrl != null) {
                                    com.synapse.social.studioasinc.ui.components.CircularAvatar(
                                        imageUrl = userAvatarUrl,
                                        contentDescription = stringResource(R.string.profile),
                                        size = Sizes.AvatarTiny,
                                        modifier = Modifier.padding(start = Spacing.space16),
                                        onClick = { drawerScope.launch { drawerState.open() } }
                                    )
                                } else {
                                    IconButton(onClick = { drawerScope.launch { drawerState.open() } }) {
                                        Icon(
                                            imageVector = Icons.Default.Person,
                                            contentDescription = stringResource(R.string.profile)
                                        )
                                    }
                                }
                            },
                            title = {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            },
                            actions = {
                                IconButton(onClick = onNavigateToLive) {
                                    Icon(imageVector = Icons.Default.Mic, contentDescription = stringResource(R.string.drawer_spaces))
                                }
                                IconButton(onClick = onNavigateToSearch) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = stringResource(R.string.search)
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background
                            ),
                            scrollBehavior = scrollBehavior
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    }
                }
            }
        ) { innerPadding ->
            HomeNavGraph(
                navController = navController,
                onNavigateToProfile = onNavigateToProfile,
                onNavigateToQuotePost = onNavigateToQuotePost,
                onNavigateToEditPost = { postId -> onNavigateToCreatePost(postId) },
                onNavigateToStoryViewer = { userId, allUserIds ->
                    onNavigateToStoryViewer(userId, allUserIds)
                },
                onNavigateToCreateReel = onNavigateToCreateReel,
                onNavigateToCreatePost = { onNavigateToCreatePost(null) },
                modifier = Modifier.padding(innerPadding),
                bottomPadding = if (isBottomMode) Sizes.HeightLarge else Spacing.space0
            )
        }

        if (!isPostDetail && isFeedScreen) {
            with(sharedTransitionScope) {
                val fabBoundsTransform = remember {
                    androidx.compose.animation.BoundsTransform { _, _ ->
                        androidx.compose.animation.core.spring(
                            dampingRatio = 0.8f,
                            stiffness = 380f
                        )
                    }
                }
                val fabOverlayClip = remember { OverlayClip(CircleShape) }

                FloatingActionButton(
                    onClick = { onNavigateToCreatePost(null) },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = Spacing.space16,
                            bottom = if (isBottomMode) Sizes.HeightLarge else Spacing.space16
                        )
                        .graphicsLayer {
                            translationY = if (isBottomMode) navBarTranslationY * size.height else 0f
                        }
                        .sharedBounds(
                            rememberSharedContentState(key = "create_post_fab"),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = fabBoundsTransform,
                            clipInOverlayDuringTransition = fabOverlayClip
                        )
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.create_post),
                        modifier = Modifier.sharedElement(
                            rememberSharedContentState(key = "create_post_icon"),
                            animatedVisibilityScope = animatedVisibilityScope
                        )
                    )
                }
            }
        }

        NavigationBar(
            containerColor = MaterialTheme.colorScheme.background,
            modifier = Modifier.align(Alignment.BottomCenter)
                .graphicsLayer { translationY = navBarTranslationY * size.height }
        ) {
            NavigationBarItem(selected = isFeedSelected, onClick = {
                navController.navigate(HomeDestinations.Feed) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true; restoreState = true } },
                icon = { Icon(if (isFeedSelected) Icons.Filled.Home else Icons.Outlined.Home,
                    contentDescription = stringResource(R.string.home)) }, label = {})
            NavigationBarItem(selected = false, onClick = onNavigateToSearch,
                icon = { Icon(Icons.Default.Search, contentDescription = stringResource(R.string.search)) }, label = {})
            NavigationBarItem(selected = false, onClick = onNavigateToSyra,
                icon = { Icon(Icons.Default.AutoAwesome, contentDescription = "Syra") }, label = {})
            NavigationBarItem(selected = isNotificationsSelected, onClick = {
                navController.navigate(HomeDestinations.Notifications) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true; restoreState = true } },
                icon = { BadgedBox(badge = { if (unreadNotificationCount > 0) Badge {
                    Text(if (unreadNotificationCount > 99) "99+" else unreadNotificationCount.toString(),
                        Modifier.padding(horizontal = Spacing.space4)) } }) {
                    Icon(if (isNotificationsSelected) Icons.Filled.Notifications else Icons.Outlined.Notifications,
                        contentDescription = stringResource(R.string.notifications)) } }, label = {})
            NavigationBarItem(selected = false, onClick = onNavigateToInbox,
                icon = { BadgedBox(badge = { if (unreadMessageCount > 0) Badge {
                    Text(if (unreadMessageCount > 99) "99+" else unreadMessageCount.toString(),
                        Modifier.padding(horizontal = Spacing.space4)) } }) {
                    Icon(Icons.Outlined.Mail, contentDescription = stringResource(R.string.inbox)) } }, label = {})
        }

        UploadProgressOverlay(
            uploadManager = reelUploadManager,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = Sizes.Height100)
        )
    }
    }
}
