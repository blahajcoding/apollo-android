package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.GoogleAuth
import dev.blahaj.apollo.client.UserProfile
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthManagerTest {
    private val me = UserProfile("user-me", "Avery Quinn", "averyq")

    private fun session(): SessionStore = SessionStore(MemorySecretStore(), ReversingCipher())

    private fun auth(
        server: FakeServer,
        session: SessionStore,
        installed: MutableList<String>,
        clock: () -> Long = { 2_000L },
    ) = AuthManager(
        session = session,
        http = OkHttpClient.Builder().addInterceptor(server).build(),
        installSession = { token ->
            installed.add(token)
            Result.success(Unit)
        },
        clock = clock,
    )

    @Test
    fun tokenIsValidatedWithMeBeforeInstalling() = runTest {
        val server = FakeServer()
        server.handler = { rec ->
            when {
                rec.method == "GET" && rec.path == "/me" -> server.ok(rec, profileJson(me))
                else -> error("unexpected ${rec.method} ${rec.path}")
            }
        }
        val installed = mutableListOf<String>()
        val result = auth(server, session(), installed).signInWithToken("  Bearer secret-token  ")
        assertTrue(result.isSuccess)
        assertEquals(listOf("secret-token"), installed)
        val request = server.records.single()
        assertEquals("/me", request.path)
        assertEquals("Bearer secret-token", request.header("Authorization"))
    }

    @Test
    fun badTokenFailsBeforeInstalling() = runTest {
        val server = FakeServer()
        server.handler = { rec ->
            server.ok(rec, "{\"error\":\"Expired session\"}", code = 401)
        }
        val installed = mutableListOf<String>()
        val result = auth(server, session(), installed).signInWithToken("bad-token")
        assertTrue(result.isFailure)
        assertEquals("That token didn't work.", result.exceptionOrNull()?.message)
        assertTrue(installed.isEmpty())
    }

    @Test
    fun beginGoogleSignInStoresPendingPkce() = runTest {
        val server = FakeServer()
        server.handler = { rec ->
            when {
                rec.method == "POST" && rec.path == "/challenge" -> server.ok(rec, "{\"nonce\":\"server-nonce\"}")
                else -> error("unexpected ${rec.method} ${rec.path}")
            }
        }
        val session = session()
        val installed = mutableListOf<String>()
        val url = auth(server, session, installed, clock = { 1_000L }).beginGoogleSignIn().getOrThrow()
        assertTrue(url.startsWith(GoogleAuth.AUTH_ENDPOINT))
        assertTrue(url.contains("nonce=server-nonce"))
        val pending = session.takePendingOAuth(1_500L)
        assertNotNull(pending)
        assertEquals("server-nonce", pending!!.nonce)
        assertTrue(url.contains("state=${pending.state}"))
        assertTrue(pending.verifier.length >= 43)
    }

    @Test
    fun pastedRedirectCompletesPkceFlow() = runTest {
        val server = FakeServer()
        server.handler = { rec ->
            when {
                rec.host == "oauth2.googleapis.com" && rec.path == "/token" ->
                    server.ok(rec, "{\"id_token\":\"google-id-token\"}")
                rec.method == "POST" && rec.path == "/login" -> server.ok(rec, "{\"token\":\"session-token\"}")
                rec.method == "GET" && rec.path == "/me" -> server.ok(rec, profileJson(me))
                else -> error("unexpected ${rec.method} ${rec.path}")
            }
        }
        val session = session()
        session.savePendingOAuth(PendingOAuth("state-1", "verifier-1", "nonce-1", 1_000L))
        val installed = mutableListOf<String>()
        val redirect = GoogleAuth.REDIRECT_URI + "?state=state-1&code=code-1"
        val result = auth(server, session, installed, clock = { 2_000L }).signInWithToken(redirect)
        assertTrue(result.isSuccess)
        assertEquals(listOf("session-token"), installed)
        assertEquals(null, session.takePendingOAuth(2_000L))
        assertTrue(server.records.any { it.path == "/login" })
    }

    @Test
    fun expiredPendingOAuthFailsWithoutNetwork() = runTest {
        val server = FakeServer()
        val session = session()
        session.savePendingOAuth(PendingOAuth("s", "v", "n", 0L))
        val installed = mutableListOf<String>()
        val result = auth(server, session, installed, clock = { SessionStore.PENDING_EXPIRY_MS + 1 })
            .completeGoogleSignIn(GoogleAuth.REDIRECT_URI + "?state=s&code=c")
        assertTrue(result.isFailure)
        assertTrue(installed.isEmpty())
        assertTrue(server.records.isEmpty())
    }

    @Test
    fun aForeignRedirectLeavesTheSignInUntouched() = runTest {
        val server = FakeServer()
        val session = session()
        session.savePendingOAuth(PendingOAuth("state-1", "verifier-1", "nonce-1", 1_000L))
        val installed = mutableListOf<String>()
        val auth = auth(server, session, installed)
        val foreign = listOf("?error=x", "?state=wrong&code=c", "?code=c", "x?state=state-1&code=c")
        for (query in foreign) {
            assertTrue(query, auth.completeGoogleSignIn(GoogleAuth.REDIRECT_URI + query).exceptionOrNull() is UnrelatedRedirectException)
        }
        assertTrue(server.records.isEmpty())
        assertNotNull("the real redirect must still work", session.takePendingOAuth(2_000L))
    }

    @Test
    fun aPastedGoogleIdTokenIsSwappedForASession() = runTest {
        val server = FakeServer()
        server.handler = { rec ->
            when {
                rec.path == "/login" -> server.ok(rec, "{\"token\":\"session-token\"}")
                rec.header("Authorization") == "Bearer session-token" -> server.ok(rec, profileJson(me))
                else -> server.ok(rec, "{\"error\":\"Expired session\"}", code = 401)
            }
        }
        val installed = mutableListOf<String>()
        val result = auth(server, session(), installed).signInWithToken("eyJhbGciOi.eyJzdWIi.c2ln-_")
        assertTrue(result.toString(), result.isSuccess)
        assertEquals(listOf("session-token"), installed)
    }

    @Test
    fun aRefusalIsNotReportedAsABadToken() = runTest {
        val server = FakeServer()
        server.handler = { rec -> server.ok(rec, "{\"error\":\"Request unavailable.\"}", code = 403) }
        val error = auth(server, session(), mutableListOf()).signInWithToken("some-token").exceptionOrNull()
        assertEquals(403, (error as dev.blahaj.apollo.client.ApolloApiException).status)
    }
}
