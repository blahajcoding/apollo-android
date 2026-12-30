package dev.blahaj.apollo.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.AppSnackbar
import dev.blahaj.apollo.ui.AuthActions
import dev.blahaj.apollo.ui.LocalAuthActions
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.Navigator
import dev.blahaj.apollo.ui.UnsupportedHandler
import dev.blahaj.apollo.ui.components.AppToolbar
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.nav.Tab
import dev.blahaj.apollo.ui.theme.ApolloAccent
import dev.blahaj.apollo.ui.theme.ApolloTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

const val FIXED_NOW: Long = 1_767_261_600L

fun demoRepo(clock: Long = FIXED_NOW): DemoApolloRepository =
    DemoApolloRepository(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), clock = { clock })

class FakeNavigator : Navigator {
    val routes = mutableListOf<Route>()
    var backs = 0
    var replaced: Route? = null
    var selectedTab: Tab? = null

    override fun go(route: Route) {
        routes.add(route)
    }

    override fun back() {
        backs++
    }

    override fun replaceWith(route: Route) {
        replaced = route
    }

    override fun selectTab(tab: Tab) {
        selectedTab = tab
    }
}

@Composable
fun UiEnv(
    repo: ApolloRepository,
    dark: Boolean = true,
    fontScale: Float? = null,
    navigator: FakeNavigator? = null,
    content: @Composable () -> Unit,
) {
    val baseDensity = LocalDensity.current
    val density = if (fontScale != null) Density(baseDensity.density, fontScale) else baseDensity
    val nav = navigator ?: remember { FakeNavigator() }
    CompositionLocalProvider(LocalDensity provides density) {
        ApolloTheme(accent = ApolloAccent.Mono, dark = dark) {
            CompositionLocalProvider(
                LocalRepo provides repo,
                LocalNavigator provides nav,
                LocalSnackbar provides AppSnackbar(),
                LocalUnsupported provides UnsupportedHandler(),
                LocalAuthActions provides AuthActions(),
            ) {
                content()
            }
        }
    }
}

@Composable
fun HomeScreenFrame(
    repo: ApolloRepository,
    filter: dev.blahaj.apollo.data.StoryFilter = dev.blahaj.apollo.data.StoryFilter.All,
    sort: dev.blahaj.apollo.data.StorySort = dev.blahaj.apollo.data.StorySort.Recent,
    sync: dev.blahaj.apollo.data.SyncStatus = dev.blahaj.apollo.data.SyncStatus.Idle,
    empty: Boolean = false,
) {
    val state = repo.state.value
    val me = repo.me.value
    val rooms = if (empty) emptyList() else state?.rooms.orEmpty()
    val friends = if (empty) emptyList() else state?.friends.orEmpty()
    val stories = if (empty) emptyList() else state?.stories.orEmpty()
    val notes = if (empty) emptyList() else state?.notes.orEmpty()
    Box(modifier = Modifier.fillMaxSize()) {
        dev.blahaj.apollo.ui.home.HomeContent(
            me = me,
            friends = friends,
            rooms = rooms,
            stories = stories,
            notes = notes,
            unseenNotifications = if (empty) 0 else state?.unseenNotifications ?: 0,
            sync = sync,
            now = FIXED_NOW,
            filter = filter,
            sort = sort,
            isDemo = repo.isDemo,
        )
        AppToolbar(
            selected = Tab.Chats,
            me = me,
            chatsUnread = rooms.count { it.unread },
            requests = if (empty) 0 else state?.incoming?.size ?: 0,
            onTab = {},
            onCreate = {},
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
fun SheetShotFrame(
    title: String,
    action: (@Composable () -> Unit)? = null,
    topInset: Dp = 56.dp,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.surface)
            .padding(top = topInset),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = scheme.surfaceContainer,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Close",
                        modifier = Modifier.padding(start = 12.dp),
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Box(
                        modifier = Modifier.padding(end = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        action?.invoke()
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                ) {
                    content()
                }
            }
        }
    }
}
