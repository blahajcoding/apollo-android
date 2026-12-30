package dev.blahaj.apollo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.blahaj.apollo.client.GoogleAuth
import dev.blahaj.apollo.ui.nav.AppRoot
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val redirectUrls = MutableStateFlow<String?>(null)
    private var lastHandledRedirect: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        lastHandledRedirect = savedInstanceState?.getString(KEY_LAST_REDIRECT)
        val graph = (application as ApolloApp).graph
        offerRedirect(intent)
        setContent {
            val redirect by redirectUrls.collectAsState()
            AppRoot(
                graph = graph,
                redirectUrl = redirect,
                onRedirectConsumed = { redirectUrls.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        offerRedirect(intent)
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

    private companion object {
        const val KEY_LAST_REDIRECT = "last_handled_oauth_redirect"
    }
}
