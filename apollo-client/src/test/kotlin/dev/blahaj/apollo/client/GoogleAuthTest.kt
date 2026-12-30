package dev.blahaj.apollo.client

import java.io.IOException
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GoogleAuthTest {
    @Test
    fun generatesRfc7636S256PkcePair() {
        val session = GoogleAuth.begin("nonce-456")
        assertTrue(session.verifier.length in 43..128)
        assertTrue(session.verifier.all { it.isLetterOrDigit() || it in "-._~" })
        val challenge = GoogleAuth.codeChallengeS256(session.verifier)
        assertEquals(challenge, session.authUrl.substringAfter("code_challenge=").substringBefore("&"))
        assertFalse(challenge.contains("+"))
        assertFalse(challenge.contains("/"))
        assertFalse(challenge.contains("="))
        assertEquals("S256", session.authUrl.substringAfter("code_challenge_method="))
    }

    @Test
    fun pkceKnownAnswerMatchesRfc7636AppendixB() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", GoogleAuth.codeChallengeS256(verifier))
    }

    @Test
    fun buildsExactGoogleAuthorizationUrl() {
        val session = GoogleAuth.begin("nonce-456")
        val authUrl = session.authUrl
        assertTrue(authUrl.startsWith("https://accounts.google.com/o/oauth2/v2/auth?"))
        val params = parseQuery(authUrl.substringAfter("?"))
        assertEquals(GoogleAuth.CLIENT_ID, params["client_id"])
        assertEquals("code", params["response_type"])
        assertEquals(GoogleAuth.REDIRECT_URI, params["redirect_uri"])
        assertEquals("openid", params["scope"])
        assertEquals(session.state, params["state"])
        assertEquals("nonce-456", params["nonce"])
        assertEquals(GoogleAuth.codeChallengeS256(session.verifier), params["code_challenge"])
        assertEquals("S256", params["code_challenge_method"])
    }

    @Test
    fun parsesCustomSchemeCallbackAndRejectsBadInputs() {
        val url = "${GoogleAuth.REDIRECT_URI}?state=ok-state&code=abc-code&scope=openid"
        assertEquals("abc-code", GoogleAuth.parseRedirect(url, "ok-state"))
        assertEquals("raw-code", GoogleAuth.parseRedirect("raw-code", "ok-state"))

        assertThrowsMessage("OAuth state mismatch") {
            GoogleAuth.parseRedirect("${GoogleAuth.REDIRECT_URI}?state=wrong&code=abc", "ok-state")
        }
        assertThrowsMessage("OAuth state mismatch") {
            GoogleAuth.parseRedirect("${GoogleAuth.REDIRECT_URI}?code=abc", "ok-state")
        }
        assertThrowsMessage("Google OAuth returned error: access_denied") {
            GoogleAuth.parseRedirect("${GoogleAuth.REDIRECT_URI}?error=access_denied&state=ok", "ok-state")
        }
        assertThrowsMessage("did not contain a 'code'") {
            GoogleAuth.parseRedirect("${GoogleAuth.REDIRECT_URI}?state=ok", "ok")
        }
        assertThrowsMessage("Empty OAuth callback") {
            GoogleAuth.parseRedirect("   ", "ok")
        }
    }

    @Test
    fun exchangesCodeForIdToken() = runBlocking {
        val captured = AtomicReference<CapturedRequest>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val buffer = Buffer()
            request.body?.writeTo(buffer)
            captured.set(
                CapturedRequest(
                    url = request.url.toString(),
                    method = request.method,
                    contentType = request.body?.contentType()?.toString(),
                    body = buffer.readUtf8(),
                ),
            )
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("""{"id_token":"google.jwt.token"}""".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()

        val idToken = GoogleAuth.exchangeCode(http, "auth-code-1", "verifier-1")
        assertEquals("google.jwt.token", idToken)
        val request = captured.get()
        assertEquals("https://oauth2.googleapis.com/token", request.url)
        assertEquals("POST", request.method)
        assertEquals("application/x-www-form-urlencoded", request.contentType)
        val params = parseQuery(request.body)
        assertEquals("authorization_code", params["grant_type"])
        assertEquals(GoogleAuth.CLIENT_ID, params["client_id"])
        assertEquals(GoogleAuth.REDIRECT_URI, params["redirect_uri"])
        assertEquals("auth-code-1", params["code"])
        assertEquals("verifier-1", params["code_verifier"])
    }

    @Test
    fun exchangeCodeSurfacesGoogleErrorDescription() = runBlocking {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(400)
                .message("Bad Request")
                .body("""{"error":"invalid_grant","error_description":"Bad code"}""".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        try {
            GoogleAuth.exchangeCode(http, "bad", "verifier")
            fail("expected IOException")
        } catch (e: IOException) {
            assertEquals("Google token exchange failed: Bad code", e.message)
        }
    }

    private data class CapturedRequest(
        val url: String,
        val method: String,
        val contentType: String?,
        val body: String,
    )

    private fun parseQuery(query: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (pair in query.split("&")) {
            if (pair.isEmpty()) continue
            val index = pair.indexOf('=')
            val key = if (index >= 0) pair.substring(0, index) else pair
            val value = if (index >= 0) pair.substring(index + 1) else ""
            result[URLDecoder.decode(key, Charsets.UTF_8)] = URLDecoder.decode(value, Charsets.UTF_8)
        }
        return result
    }

    private fun assertThrowsMessage(fragment: String, block: () -> Unit) {
        try {
            block()
            fail("expected exception containing $fragment")
        } catch (e: IllegalArgumentException) {
            assertTrue("message=${e.message}", e.message.orEmpty().contains(fragment))
        }
    }
}
