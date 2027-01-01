package dev.blahaj.apollo.ui.nav

import dev.blahaj.apollo.ui.theme.AppBackground
import java.time.LocalDate
import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation3.runtime.rememberNavBackStack
import dev.blahaj.apollo.SendingService
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.AppGraph
import dev.blahaj.apollo.data.Appearance
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.AppSnackbar
import dev.blahaj.apollo.ui.AuthActions
import dev.blahaj.apollo.ui.LocalAuthActions
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.Navigator
import dev.blahaj.apollo.ui.UnsupportedHandler
import dev.blahaj.apollo.ui.auth.OnboardingScreen
import dev.blahaj.apollo.ui.auth.SignInScreen
import dev.blahaj.apollo.ui.chat.ChatScreen
import dev.blahaj.apollo.ui.chat.EditGroupScreen
import dev.blahaj.apollo.ui.chat.GroupDetailsScreen
import dev.blahaj.apollo.ui.chat.JoinGroupSheet
import dev.blahaj.apollo.ui.components.AppRail
import dev.blahaj.apollo.ui.components.AppSnackbarHost
import dev.blahaj.apollo.ui.components.AppToolbar
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.UnsupportedSheet
import dev.blahaj.apollo.ui.compose_story.CameraScreen
import dev.blahaj.apollo.ui.compose_story.PhotoEditorScreen
import dev.blahaj.apollo.ui.compose_story.StoryDraftStore
import dev.blahaj.apollo.ui.compose_story.StoryPosts
import dev.blahaj.apollo.ui.compose_story.TextStoryScreen
import dev.blahaj.apollo.ui.events.CalendarScreen
import dev.blahaj.apollo.ui.events.EventDetailScreen
import dev.blahaj.apollo.ui.events.EventsScreen
import dev.blahaj.apollo.ui.events.NewEventScreen
import dev.blahaj.apollo.ui.home.HomeScreen
import dev.blahaj.apollo.ui.notifications.NotificationsScreen
import dev.blahaj.apollo.ui.profile.EditProfileScreen
import dev.blahaj.apollo.ui.profile.ProfileScreen
import dev.blahaj.apollo.ui.search.FindFriendsScreen
import dev.blahaj.apollo.ui.search.SearchScreen
import dev.blahaj.apollo.ui.settings.AboutScreen
import dev.blahaj.apollo.ui.settings.CustomizeScreen
import dev.blahaj.apollo.ui.settings.LocalSettingsStore
import dev.blahaj.apollo.ui.settings.ProfilePrivacyScreen
import dev.blahaj.apollo.ui.settings.LocalUpdater
import dev.blahaj.apollo.ui.settings.SettingsScreen
import dev.blahaj.apollo.ui.settings.UpdatePrompt
import dev.blahaj.apollo.ui.stories.StoryViewerScreen
import dev.blahaj.apollo.ui.theme.ApolloAccent
import dev.blahaj.apollo.ui.theme.ApolloTheme
import dev.blahaj.apollo.ui.theme.SystemBarIcons
import dev.blahaj.apollo.ui.video.ChatVideoScreen
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class UnsupportedRequest(
    val feature: String,
    val body: String,
    val altLabel: String?,
    val onAlt: (() -> Unit)?,
)

@Composable
fun AppRoot(
    graph: AppGraph,
    redirectUrl: String? = null,
    onRedirectConsumed: () -> Unit = {},
    profileLink: String? = null,
    onProfileLinkConsumed: () -> Unit = {},
    groupLink: String? = null,
    onGroupLinkConsumed: () -> Unit = {},
    openRoute: Route? = null,
    onRouteOpened: () -> Unit = {},
    layout: AppLayout = rememberAppLayout(),
) {
    val settings by graph.settings.settings.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.appearance) {
        Appearance.System -> systemDark
        Appearance.Light -> false
        Appearance.Dark -> true
    }
    val accent = runCatching { ApolloAccent.valueOf(settings.accent) }.getOrDefault(ApolloAccent.Dynamic)
    CompositionLocalProvider(LocalSettingsStore provides graph.settings, LocalAppLayout provides layout) {
        ApolloTheme(accent = accent, dark = dark, background = AppBackground.named(settings.background, LocalDate.now()), textSize = settings.textSize) {
            val repo by graph.repo.collectAsState()
            val expired by graph.sessionExpired.collectAsState()
            val authActions = remember(graph) {
                AuthActions(
                    signOut = { graph.signOut() },
                    exitDemo = { graph.signOut() },
                )
            }
            CompositionLocalProvider(LocalAuthActions provides authActions, LocalUpdater provides graph.updater) {
                val currentRepo = repo
                if (currentRepo == null) {
                    // Also here: an update may be what makes signing in work again.
                    UpdatePrompt(graph.updater)
                    SignInScreen(
                        graph = graph,
                        redirectUrl = redirectUrl,
                        onRedirectConsumed = onRedirectConsumed,
                        sessionEnded = expired,
                        onSessionEndedCleared = { graph.clearSessionExpired() },
                    )
                } else {
                    SignedInApp(
                        graph = graph,
                        repo = currentRepo,
                        redirectUrl = redirectUrl,
                        onRedirectConsumed = onRedirectConsumed,
                        profileLink = profileLink,
                        onProfileLinkConsumed = onProfileLinkConsumed,
                        groupLink = groupLink,
                        onGroupLinkConsumed = onGroupLinkConsumed,
                        openRoute = openRoute,
                        onRouteOpened = onRouteOpened,
                    )
                }
            }
        }
    }
}

@Composable
private fun SignedInApp(
    graph: AppGraph,
    repo: ApolloRepository,
    redirectUrl: String?,
    onRedirectConsumed: () -> Unit,
    profileLink: String?,
    onProfileLinkConsumed: () -> Unit,
    groupLink: String?,
    onGroupLinkConsumed: () -> Unit,
    openRoute: Route?,
    onRouteOpened: () -> Unit,
) {
    val me by repo.me.collectAsState()
    val needsProfile by repo.needsProfile.collectAsState()
    val sync by repo.sync.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(redirectUrl, repo) {
        if (redirectUrl != null) onRedirectConsumed()
    }

    val profile = me
    if (profile == null) {
        Surface(modifier = Modifier.fillMaxSize()) {
            when {
                needsProfile -> OnboardingScreen(repo = repo, onSignOut = { graph.signOut() })
                sync is SyncStatus.Offline || sync is SyncStatus.Error -> {
                    val message = when (val s = sync) {
                        is SyncStatus.Offline -> "You're offline."
                        is SyncStatus.Error -> s.message
                        else -> ""
                    }
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        OfflineBanner(sync = sync, onRetry = { scope.launch { repo.refresh() } })
                        Spacer(Modifier.height(24.dp))
                        Text(message, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(12.dp))
                        Button(shapes = ButtonDefaults.shapes(), onClick = { scope.launch { repo.refresh() } }) { Text("Try again") }
                        if (sync is SyncStatus.Error) {
                            Spacer(Modifier.height(4.dp))
                            TextButton(shapes = ButtonDefaults.shapes(), onClick = { graph.signOut() }) { Text("Sign out") }
                        }
                    }
                }
                else -> CenterLoading(Modifier.fillMaxSize())
            }
        }
        return
    }

    CompositionLocalProvider(LocalRepo provides repo) {
        SignedInNav(
            graph = graph,
            repo = repo,
            me = profile,
            profileLink = profileLink,
            onProfileLinkConsumed = onProfileLinkConsumed,
            groupLink = groupLink,
            onGroupLinkConsumed = onGroupLinkConsumed,
            openRoute = openRoute,
            onRouteOpened = onRouteOpened,
        )
    }
}

@Composable
private fun SignedInNav(
    graph: AppGraph,
    repo: ApolloRepository,
    me: dev.blahaj.apollo.client.UserProfile,
    profileLink: String?,
    onProfileLinkConsumed: () -> Unit,
    groupLink: String?,
    onGroupLinkConsumed: () -> Unit,
    openRoute: Route?,
    onRouteOpened: () -> Unit,
) {
    val appState by repo.state.collectAsState()
    val backStack = rememberNavBackStack(Route.Main)
    val tabHistoryState = rememberSaveable { mutableStateOf(listOf(Tab.Chats)) }
    val currentTab = tabHistoryState.value.lastOrNull() ?: Tab.Chats
    val homeListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val eventsGridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbar = remember(snackbarHostState, scope) { AppSnackbar(snackbarHostState, scope) }
    var unsupported by remember { mutableStateOf<UnsupportedRequest?>(null) }
    val unsupportedHandler = remember {
        UnsupportedHandler { feature, body, altLabel, onAlt ->
            unsupported = UnsupportedRequest(feature, body, altLabel, onAlt)
        }
    }
    val navigator = remember(backStack, tabHistoryState) {
        object : Navigator {
            override fun go(route: Route) {
                if (backStack.lastOrNull() == route) return
                backStack.add(route)
            }

            override fun back() {
                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
            }

            override fun backToTabs() {
                while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
            }

            override fun replaceWith(route: Route) {
                if (backStack.isEmpty()) {
                    backStack.add(route)
                } else {
                    backStack[backStack.lastIndex] = route
                }
            }

            override fun selectTab(tab: Tab) {
                backToTabs()
                tabHistoryState.value = pushTabHistory(tabHistoryState.value, tab)
            }
        }
    }

    // For the tabs when pages open next to them.
    val besideTabs = remember(navigator) {
        object : Navigator by navigator {
            override fun go(route: Route) {
                val now = backStack.map { it as Route }
                val next = openBesideTabs(now, route)
                if (next == now) return
                val kept = now.zip(next).takeWhile { (a, b) -> a == b }.size
                while (backStack.size > kept) backStack.removeAt(backStack.lastIndex)
                backStack.addAll(next.drop(kept))
            }
        }
    }
    val layout = LocalAppLayout.current
    val open = backStack.map { it as Route }.withIndex().toList()
    val memory = rememberPageMemory(open)
    val tabStates = rememberSaveableStateHolder()

    LaunchedEffect(profileLink) {
        val userId = profileLink ?: return@LaunchedEffect
        if (userId == me.id) navigator.selectTab(Tab.You) else navigator.go(Route.Profile(userId))
        onProfileLinkConsumed()
    }

    LaunchedEffect(openRoute) {
        navigator.go(openRoute ?: return@LaunchedEffect)
        onRouteOpened()
    }

    AskToNotify(graph)
    UpdatePrompt(graph.updater, quietPlace = { backStack.size == 1 })
    UnsentStories(navigator, snackbar, shown = { (backStack.lastOrNull() as? Route.PhotoEditor)?.draftId })

    when (backStack.lastOrNull()) {
        is Route.StoryViewer, Route.Camera, Route.TextStory, is Route.PhotoEditor, is Route.ChatVideo -> SystemBarIcons(whiteStatus = true, whiteNavigation = true)
        else -> Unit
    }

    val chatsUnread = appState?.rooms?.count { it.unread || it.reminder != null } ?: 0
    val requests = appState?.incoming?.size ?: 0

    val onTab: (Tab) -> Unit = { tab ->
        if (tab == currentTab) {
            when (tab) {
                Tab.Chats -> scope.launch { homeListState.scrollToItem(0) }
                Tab.Events -> scope.launch { eventsGridState.scrollToItem(0) }
                Tab.Search -> scope.launch { searchListState.scrollToItem(0) }
                Tab.You -> Unit
            }
        } else {
            navigator.selectTab(tab)
        }
    }

    CompositionLocalProvider(
        LocalNavigator provides navigator,
        LocalSnackbar provides snackbar,
        LocalUnsupported provides unsupportedHandler,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val stacks = paneStacks(open.map { it.value }, layout.twoPane)
            // Starts over when the window gains or loses a pane. The old pages save what was typed as they go, so the new ones wait a frame
            // for that.
            var drawnFor by remember { mutableStateOf(layout.twoPane) }
            SideEffect { drawnFor = layout.twoPane }
            if (drawnFor == layout.twoPane) key(layout.twoPane) {
                // Predictive back for tabs lives inside TabBackHost on Route.Main.
                PageStack(
                    stack = stacks.window,
                    motionFor = ::pageMotion,
                    zoomKey = { route -> (route as? Route.StoryViewer)?.let { "story-${it.authorId}" } },
                    onBack = navigator::back,
                    memory = memory,
                ) { route ->
                    if (route != Route.Main) {
                        Page(route)
                        return@PageStack
                    }
                    val split = layout.twoPane && (stacks.pane.isNotEmpty() || currentTab.alwaysSplit)
                    TwoPane(
                        split = split,
                        hinge = layout.hinge,
                        hasRail = layout.rail,
                        rail = {
                            if (layout.rail) {
                                AppRail(
                                    selected = currentTab,
                                    me = me,
                                    chatsUnread = chatsUnread,
                                    requests = requests,
                                    onTab = onTab,
                                    onCreate = { navigator.go(Route.Camera) },
                                )
                            }
                        },
                        list = {
                            CompositionLocalProvider(
                                LocalNavigator provides if (layout.twoPane) besideTabs else navigator,
                                LocalOpenPage provides stacks.pane.firstOrNull()?.value,
                                LocalBesideOthers provides (layout.rail || layout.twoPane),
                            ) {
                                TabBackHost(
                                    history = tabHistoryState.value,
                                    enabled = LocalPageOnTop.current && backStack.size == 1,
                                    onPopTab = { tabHistoryState.value = popTabHistory(tabHistoryState.value) },
                                    stateHolder = tabStates,
                                ) { tab ->
                                    SamePlace {
                                        when (tab) {
                                            Tab.Chats -> HomeScreen(homeListState)
                                            // A grid, which has a use for all of the width.
                                            Tab.Events -> EventsScreen(eventsGridState)
                                            Tab.Search -> PageWidth { SearchScreen(searchListState) }
                                            Tab.You -> BelowStatusBar { ProfileScreen(userId = me.id, isTab = true) }
                                        }
                                    }
                                }
                            }
                            if (!layout.rail) {
                                AppToolbar(
                                    selected = currentTab,
                                    me = me,
                                    chatsUnread = chatsUnread,
                                    requests = requests,
                                    onTab = onTab,
                                    onCreate = { navigator.go(Route.Camera) },
                                    modifier = Modifier.align(Alignment.BottomCenter),
                                )
                            }
                        },
                        detail = {
                            // The first page fades in over the one it replaces; those opened from it move like everywhere else.
                            val first = stacks.pane.firstOrNull()?.value
                            CompositionLocalProvider(LocalBesideOthers provides true) {
                                PageStack(
                                    stack = listOf(IndexedValue(-1, Route.Main)) + stacks.pane,
                                    motionFor = { if (first == null || it == first) PageMotion.Zoom else pageMotion(it) },
                                    zoomKey = { null },
                                    onBack = navigator::back,
                                    memory = memory,
                                ) { page ->
                                    if (page == Route.Main) {
                                        NothingOpen(currentTab)
                                    } else {
                                        val back = when {
                                            page != first -> PaneBack.Back
                                            currentTab.alwaysSplit -> PaneBack.Hidden
                                            else -> PaneBack.Close
                                        }
                                        CompositionLocalProvider(LocalPaneBack provides back) {
                                            Page(page)
                                        }
                                    }
                                }
                            }
                        },
                    )
                }
            }
            AppSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = if (layout.rail) 24.dp else 96.dp),
            )
        }
        if (groupLink != null) key(groupLink) { JoinGroupSheet(groupLink, onDismiss = onGroupLinkConsumed) }
        val pending = unsupported
        if (pending != null) {
            UnsupportedSheet(
                feature = pending.feature,
                body = pending.body,
                onDismiss = { unsupported = null },
                altLabel = pending.altLabel,
                onAlt = pending.onAlt,
            )
        }
    }
}

/** Every page except the tabs, over them or next to them. */
@Composable
private fun Page(route: Route) = SamePlace {
    PageWidth {
        if (route is Route.Profile || route is Route.EventDetail) BelowStatusBar { PageContent(route) } else PageContent(route)
    }
}

/**
 * Saved state belongs to a place in the composition, and unfolding puts a page in another one. Movable content is a root of its own there,
 * so what was typed is found again. It is never really moved: text fields crash when they are.
 */
@Composable
private fun SamePlace(content: @Composable () -> Unit) {
    val place = remember { movableContentOf { inner: @Composable () -> Unit -> inner() } }
    place(content)
}

@Composable
private fun PageContent(route: Route) {
    when (route) {
        Route.Main -> Unit
        is Route.Chat -> ChatScreen(route.roomId, route.seq)
        is Route.GroupDetails -> GroupDetailsScreen(route.roomId)
        is Route.EditGroup -> EditGroupScreen(route.roomId)
        Route.Notifications -> NotificationsScreen()
        is Route.EventDetail -> EventDetailScreen(route.eventId)
        is Route.Calendar -> CalendarScreen(route.epochDay)
        is Route.NewEvent -> NewEventScreen(route.epochDay, route.invitee)
        is Route.Profile -> ProfileScreen(userId = route.userId)
        Route.EditProfile -> EditProfileScreen()
        Route.FindFriends -> FindFriendsScreen()
        Route.Settings -> SettingsScreen()
        Route.Customize -> CustomizeScreen()
        Route.ProfilePrivacy -> ProfilePrivacyScreen()
        Route.About -> AboutScreen()
        is Route.StoryViewer -> StoryViewerScreen(route.authorId, route.storyId, route.source)
        Route.Camera -> CameraScreen()
        Route.TextStory -> TextStoryScreen()
        is Route.PhotoEditor -> PhotoEditorScreen(route.draftId)
        is Route.ChatVideo -> ChatVideoScreen(route.seq)
    }
}

private fun pageMotion(route: Route): PageMotion = when (route) {
    Route.Settings, is Route.Calendar, is Route.NewEvent, is Route.EventDetail, Route.Camera, Route.TextStory, is Route.ChatVideo -> PageMotion.Rise
    is Route.StoryViewer -> PageMotion.Zoom
    else -> PageMotion.Slide
}

/** A long send may end after you left the app. Asks once, when the first one starts, whether Apollo may show how it went. */
@Composable
private fun AskToNotify(graph: AppGraph) {
    if (Build.VERSION.SDK_INT < 33) return
    val context = LocalContext.current
    val sending by graph.sending.now.collectAsState()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val large = sending.any { it.large }
    LaunchedEffect(large) {
        if (!large || SendingService.mayNotify(context)) return@LaunchedEffect
        val asked = context.getSharedPreferences("asked", Context.MODE_PRIVATE)
        if (asked.getBoolean("notifications", false)) return@LaunchedEffect
        asked.edit { putBoolean("notifications", true) }
        ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** Says how a story ended whose editor was closed, and offers one that never got through. [shown] is the draft on screen. */
@Composable
private fun UnsentStories(navigator: Navigator, snackbar: AppSnackbar, shown: () -> String?) {
    val context = LocalContext.current
    var offered by rememberSaveable { mutableStateOf<String?>(null) }
    fun offer(draftId: String) {
        offered = draftId
        snackbar.show("Your story wasn't posted.", action = "Open", onAction = { navigator.go(Route.PhotoEditor(draftId)) })
    }
    LaunchedEffect(Unit) {
        StoryPosts.finished.collect { post ->
            when {
                shown() == post.draftId -> Unit
                post.posted -> snackbar.show("Your story is posted.")
                else -> offer(post.draftId)
            }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val unsent = withContext(Dispatchers.IO) { StoryDraftStore(File(context.filesDir, "story_drafts")).unsent() } ?: return@repeatOnLifecycle
            if (unsent != offered && unsent != shown() && !StoryPosts.isPosting(unsent)) offer(unsent)
        }
    }
}
