package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.ApolloApiException
import dev.blahaj.apollo.client.ApolloClient
import dev.blahaj.apollo.client.GoogleAuth
import okhttp3.OkHttpClient

/** A redirect that does not belong to the sign-in in progress. The sign-in itself is untouched and can still finish. */
class UnrelatedRedirectException : IllegalArgumentException("OAuth state mismatch: this link belongs to a different sign-in.")

class AuthManager(
    private val session: SessionStore,
    private val http: OkHttpClient,
    private val installSession: suspend (String) -> Result<Unit>,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val authClient = ApolloClient(token = null, http = http)

    /** Accepts a raw session token, a "Bearer ..." value, or a pasted OAuth redirect URL. */
    suspend fun signInWithToken(raw: String): Result<Unit> = suspendResultOf {
        val trimmed = raw.trim()
        val cleaned = if (trimmed.startsWith("Bearer ", ignoreCase = true)) {
            trimmed.substring("Bearer ".length).trim()
        } else {
            trimmed
        }
        if (cleaned.isEmpty()) throw IllegalArgumentException("Enter a session token or redirect link.")
        if (cleaned.contains(":/oauthredirect")) {
            completeGoogleSignIn(cleaned).getOrThrow()
            return@suspendResultOf
        }
        val token = when {
            works(cleaned) -> cleaned
            // A Google ID token is not a session yet; Apollo swaps it for one.
            JWT.matches(cleaned) -> exchangeIdToken(cleaned)
            else -> throw IllegalArgumentException(BAD_TOKEN)
        }
        installSession(token).getOrThrow()
    }

    suspend fun beginGoogleSignIn(): Result<String> = suspendResultOf {
        val nonce = authClient.createChallenge()
        val pkce = GoogleAuth.begin(nonce)
        session.savePendingOAuth(
            PendingOAuth(
                state = pkce.state,
                verifier = pkce.verifier,
                nonce = pkce.nonce,
                createdAtMs = clock(),
            ),
        )
        pkce.authUrl
    }

    fun isPendingRedirect(redirectUrl: String): Boolean =
        session.peekPendingOAuth(clock())?.let { GoogleAuth.isRedirectFor(redirectUrl, it.state) } == true

    suspend fun completeGoogleSignIn(redirectUrl: String): Result<Unit> = suspendResultOf {
        val expected = session.peekPendingOAuth(clock())
            ?: throw IllegalStateException("That sign-in link expired. Start Google sign-in again.")
        // Check before using up the pending sign-in, or any page could cancel it by opening our address.
        if (!GoogleAuth.isRedirectFor(redirectUrl, expected.state)) throw UnrelatedRedirectException()
        val pending = session.takePendingOAuth(clock())?.takeIf { it.state == expected.state } ?: throw UnrelatedRedirectException()
        val code = GoogleAuth.parseRedirect(redirectUrl, pending.state)
        val idToken = GoogleAuth.exchangeCode(http, code, pending.verifier)
        val token = authClient.login("google", idToken)
        if (!works(token)) throw IllegalArgumentException(BAD_TOKEN)
        installSession(token).getOrThrow()
    }

    /** False when Apollo rejects the token (401); other failures are thrown. */
    private suspend fun works(token: String): Boolean {
        authClient.token = token
        return try {
            authClient.getMe()
            true
        } catch (e: ApolloApiException) {
            if (e.status == 401) false else throw e
        } finally {
            authClient.token = null
        }
    }

    private suspend fun exchangeIdToken(idToken: String): String = try {
        authClient.login("google", idToken)
    } catch (e: ApolloApiException) {
        if (e.status in 400..401) throw IllegalArgumentException(BAD_TOKEN) else throw e
    }

    private companion object {
        const val BAD_TOKEN = "That token didn't work."
        val JWT = Regex("eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")
    }
}
