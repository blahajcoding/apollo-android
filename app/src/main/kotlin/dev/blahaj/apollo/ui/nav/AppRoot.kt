package dev.blahaj.apollo.ui.nav

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.ui.NavDisplay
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
import dev.blahaj.apollo.ui.components.AppToolbar
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.UnsupportedSheet
import dev.blahaj.apollo.ui.compose_story.CameraScreen
import dev.blahaj.apollo.ui.compose_story.PhotoEditorScreen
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
import dev.blahaj.apollo.ui.settings.SettingsScreen
import dev.blahaj.apollo.ui.stories.StoryViewerScreen
import dev.blahaj.apollo.ui.theme.ApolloAccent
import dev.blahaj.apollo.ui.theme.ApolloTheme
import dev.blahaj.apollo.ui.theme.WhiteSystemBarIcons
import kotlinx.coroutines.launch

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
) {
    val settings by graph.settings.settings.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.appearance) {
        Appearance.System -> systemDark
        Appearance.Light -> false
        Appearance.Dark -> true
    }
    val accent = runCatching { ApolloAccent.valueOf(settings.accent) }.getOrDefault(ApolloAccent.Dynamic)
    CompositionLocalProvider(LocalSettingsStore provides graph.settings) {
        ApolloTheme(accent = accent, dark = dark) {
            val repo by graph.repo.collectAsState()
            val expired by graph.sessionExpired.collectAsState()
            val authActions = remember(graph) {
                AuthActions(
                    signOut = { graph.signOut() },
                    exitDemo = { graph.signOut() },
                )
            }
            CompositionLocalProvider(LocalAuthActions provides authActions) {
                val currentRepo = repo
                if (currentRepo == null) {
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
) {
    val me by repo.me.collectAsState()
    val appState by repo.state.collectAsState()
    val sync by repo.sync.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(redirectUrl, repo) {
        if (redirectUrl != null) onRedirectConsumed()
    }

    val profile = me
    if (profile == null) {
        Surface(modifier = Modifier.fillMaxSize()) {
            when {
                appState != null -> OnboardingScreen(repo = repo, onSignOut = { graph.signOut() })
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
                    }
                }
                else -> CenterLoading(Modifier.fillMaxSize())
            }
        }
        return
    }

    CompositionLocalProvider(LocalRepo provides repo) {
        SignedInNav(graph = graph, repo = repo, me = profile)
    }
}

@Composable
private fun SignedInNav(
    graph: AppGraph,
    repo: ApolloRepository,
    me: dev.blahaj.apollo.client.UserProfile,
) {
    val appState by repo.state.collectAsState()
    val backStack = rememberNavBackStack(Route.Main)
    val tabState = rememberSaveable { mutableStateOf(Tab.Chats) }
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
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    val navigator = remember(backStack, tabState) {
        object : Navigator {
            override fun go(route: Route) {
                if (backStack.lastOrNull() == route) return
                backStack.add(route)
            }

            override fun back() {
                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
            }

            override fun replaceWith(route: Route) {
                if (backStack.isEmpty()) {
                    backStack.add(route)
                } else {
                    backStack[backStack.lastIndex] = route
                }
            }

            override fun selectTab(tab: Tab) {
                while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                tabState.value = tab
            }
        }
    }

    val handleBack: () -> Unit = {
        when {
            backStack.size > 1 -> backStack.removeAt(backStack.lastIndex)
            tabState.value != Tab.Chats -> tabState.value = Tab.Chats
            else -> activity?.finish()
        }
    }

    when (backStack.lastOrNull()) {
        is Route.StoryViewer, Route.Camera, Route.TextStory, is Route.PhotoEditor -> WhiteSystemBarIcons()
        else -> Unit
    }

    val chatsUnread = appState?.rooms?.count { it.unread } ?: 0
    val requests = appState?.incoming?.size ?: 0

    CompositionLocalProvider(
        LocalNavigator provides navigator,
        LocalSnackbar provides snackbar,
        LocalUnsupported provides unsupportedHandler,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (backStack.size == 1 && tabState.value != Tab.Chats) {
                BackHandler { tabState.value = Tab.Chats }
            }
            SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalSharedScope provides this) {
                    val motion = MaterialTheme.motionScheme
                    NavDisplay(
                        backStack = backStack,
                        modifier = Modifier.fillMaxSize(),
                        onBack = handleBack,
                        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                        sceneStrategies = listOf(SinglePaneSceneStrategy()),
                        sharedTransitionScope = this,
                        transitionSpec = { navTransition(isPop = false, motion = motion) },
                        popTransitionSpec = { navTransition(isPop = true, motion = motion) },
                        predictivePopTransitionSpec = { _ -> navTransition(isPop = true, motion = motion) },
                        entryProvider = entryProvider {
                            entry<Route.Main> {
                                ProvideNavAnimatedScope {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        Crossfade(
                                            targetState = tabState.value,
                                            animationSpec = motion.defaultEffectsSpec(),
                                            label = "tabCrossfade",
                                        ) { tab ->
                                            Box(modifier = Modifier.fillMaxSize()) {
                                                when (tab) {
                                                    Tab.Chats -> HomeScreen(homeListState)
                                                    Tab.Events -> EventsScreen(eventsGridState)
                                                    Tab.Search -> SearchScreen(searchListState)
                                                    Tab.You -> ProfileScreen(userId = me.id, isTab = true)
                                                }
                                            }
                                        }
                                        AppToolbar(
                                            selected = tabState.value,
                                            me = me,
                                            chatsUnread = chatsUnread,
                                            requests = requests,
                                            onTab = { tab ->
                                                if (tab == tabState.value) {
                                                    when (tab) {
                                                        Tab.Chats -> scope.launch { homeListState.scrollToItem(0) }
                                                        Tab.Events -> scope.launch { eventsGridState.scrollToItem(0) }
                                                        Tab.Search -> scope.launch { searchListState.scrollToItem(0) }
                                                        Tab.You -> Unit
                                                    }
                                                } else {
                                                    navigator.selectTab(tab)
                                                }
                                            },
                                            onCreate = { navigator.go(Route.Camera) },
                                            modifier = Modifier.align(Alignment.BottomCenter),
                                        )
                                    }
                                }
                            }
                            entry<Route.Chat> { key ->
                                ProvideNavAnimatedScope { ChatScreen(key.roomId, key.seq) }
                            }
                            entry<Route.Notifications> {
                                ProvideNavAnimatedScope { NotificationsScreen() }
                            }
                            entry<Route.EventDetail> { key ->
                                ProvideNavAnimatedScope { EventDetailScreen(key.eventId) }
                            }
                            entry<Route.Calendar> { key ->
                                ProvideNavAnimatedScope { CalendarScreen(key.epochDay) }
                            }
                            entry<Route.NewEvent> { key ->
                                ProvideNavAnimatedScope { NewEventScreen(key.epochDay, key.invitee) }
                            }
                            entry<Route.Profile> { key ->
                                ProvideNavAnimatedScope { ProfileScreen(userId = key.userId) }
                            }
                            entry<Route.EditProfile> {
                                ProvideNavAnimatedScope { EditProfileScreen() }
                            }
                            entry<Route.FindFriends> {
                                ProvideNavAnimatedScope { FindFriendsScreen() }
                            }
                            entry<Route.Settings> {
                                ProvideNavAnimatedScope { SettingsScreen() }
                            }
                            entry<Route.Customize> {
                                ProvideNavAnimatedScope { CustomizeScreen() }
                            }
                            entry<Route.ProfilePrivacy> {
                                ProvideNavAnimatedScope { ProfilePrivacyScreen() }
                            }
                            entry<Route.About> {
                                ProvideNavAnimatedScope { AboutScreen() }
                            }
                            entry<Route.StoryViewer> { key ->
                                ProvideNavAnimatedScope {
                                    StoryViewerScreen(key.authorId, key.storyId, key.source)
                                }
                            }
                            entry<Route.Camera> {
                                ProvideNavAnimatedScope { CameraScreen() }
                            }
                            entry<Route.TextStory> {
                                ProvideNavAnimatedScope { TextStoryScreen() }
                            }
                            entry<Route.PhotoEditor> { key ->
                                ProvideNavAnimatedScope { PhotoEditorScreen(key.draftId) }
                            }
                        },
                    )
                }
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 96.dp),
            )
        }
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

private fun isModalScene(scene: Scene<*>): Boolean {
    val key = scene.key?.toString().orEmpty()
    return key.startsWith("NewEvent") || key.startsWith("Settings") || key.startsWith("Calendar")
}

private fun <T : Any> AnimatedContentTransitionScope<Scene<T>>.navTransition(
    isPop: Boolean,
    motion: MotionScheme,
): ContentTransform {
    val modal = if (isPop) isModalScene(initialState) else isModalScene(targetState)
    return if (isPop) {
        if (modal) {
            EnterTransition.None togetherWith (
                slideOutVertically(
                    targetOffsetY = { (it * 0.12f).toInt() },
                    animationSpec = motion.defaultSpatialSpec(),
                ) + fadeOut(animationSpec = motion.defaultEffectsSpec())
            )
        } else {
            EnterTransition.None togetherWith (
                slideOutHorizontally(
                    targetOffsetX = { it / 4 },
                    animationSpec = motion.defaultSpatialSpec(),
                ) + fadeOut(animationSpec = motion.defaultEffectsSpec())
            )
        }
    } else {
        if (modal) {
            (
                slideInVertically(
                    initialOffsetY = { (it * 0.12f).toInt() },
                    animationSpec = motion.defaultSpatialSpec(),
                ) + fadeIn(animationSpec = motion.defaultEffectsSpec())
            ) togetherWith ExitTransition.None
        } else {
            (
                slideInHorizontally(
                    initialOffsetX = { it / 4 },
                    animationSpec = motion.defaultSpatialSpec(),
                ) + fadeIn(animationSpec = motion.defaultEffectsSpec())
            ) togetherWith ExitTransition.None
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
