package dev.blahaj.apollo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.blahaj.apollo.client.GoogleAuth
import dev.blahaj.apollo.data.groupLinkCode
import dev.blahaj.apollo.data.profileLinkUserId
import dev.blahaj.apollo.ui.nav.AppRoot
import dev.blahaj.apollo.ui.nav.Route
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val redirectUrls = MutableStateFlow<String?>(null)

    /** The person in an opened profile link, kept until someone is signed in to look at it. */
    private val profileLinks = MutableStateFlow<String?>(null)

    /** The code in an opened group link, kept the same way. */
    private val groupLinks = MutableStateFlow<String?>(null)

    /** Where a tapped notification leads. */
    private val openRoutes = MutableStateFlow<Route?>(null)
    private var lastHandledRedirect: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        lastHandledRedirect = savedInstanceState?.getString(KEY_LAST_REDIRECT)
        val graph = (application as ApolloApp).graph
        offerRedirect(intent)
        // After a restart, Android hands over the same link again; it was already opened.
        if (savedInstanceState == null) {
            offerAppLink(intent)
            offerNotification(intent)
        }
        setContent {
            val redirect by redirectUrls.collectAsState()
            val profileLink by profileLinks.collectAsState()
            val groupLink by groupLinks.collectAsState()
            val openRoute by openRoutes.collectAsState()
            AppRoot(
                graph = graph,
                redirectUrl = redirect,
                onRedirectConsumed = { redirectUrls.value = null },
                profileLink = profileLink,
                onProfileLinkConsumed = { profileLinks.value = null },
                groupLink = groupLink,
                onGroupLinkConsumed = { groupLinks.value = null },
                openRoute = openRoute,
                onRouteOpened = { openRoutes.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        offerRedirect(intent)
        offerAppLink(intent)
        offerNotification(intent)
    }

    override fun onStart() {
        super.onStart()
        (application as ApolloApp).graph.setForeground(true)
    }

    override fun onStop() {
        super.onStop()
        (application as ApolloApp).graph.setForeground(false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_LAST_REDIRECT, lastHandledRedirect)
    }

    private fun offerRedirect(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val data = intent.data ?: return
        if (data.scheme != GoogleAuth.REDIRECT_SCHEME || data.path != "/oauthredirect") return
        val url = data.toString()
        // Only a fingerprint goes into saved state: the address contains the sign-in code.
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        if (fingerprint == lastHandledRedirect) return
        lastHandledRedirect = fingerprint
        redirectUrls.value = url
    }

    private fun offerNotification(intent: Intent) {
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.getStringExtra(SendingService.EXTRA_CHAT)?.let { openRoutes.value = Route.Chat(it) }
        intent.getStringExtra(SendingService.EXTRA_STORY)?.let { openRoutes.value = Route.PhotoEditor(it) }
    }

    private fun offerAppLink(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        // Reopened from Recents: the link was already followed.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        profileLinkUserId(intent.dataString)?.let { profileLinks.value = it }
        groupLinkCode(intent.dataString)?.let { groupLinks.value = it }
    }

    private companion object {
        const val KEY_LAST_REDIRECT = "last_handled_oauth_redirect"
    }
}
