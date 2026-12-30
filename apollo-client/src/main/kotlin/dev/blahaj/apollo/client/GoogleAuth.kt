package dev.blahaj.apollo.client

import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

data class PkceSession(
    val state: String,
    val verifier: String,
    val nonce: String,
    val authUrl: String,
)

object GoogleAuth {
    const val CLIENT_ID = "1068194228517-g7qk7nnfs00cnlccts1va4rjhmn50h7c.apps.googleusercontent.com"
    const val REDIRECT_SCHEME =
        "com.googleusercontent.apps.1068194228517-g7qk7nnfs00cnlccts1va4rjhmn50h7c"
    const val REDIRECT_URI = "$REDIRECT_SCHEME:/oauthredirect"
    const val AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
    const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
    const val SCOPE = "openid"

    private val secureRandom = SecureRandom()

    private fun randomUuid(): String =
        UUID(secureRandom.nextLong(), secureRandom.nextLong()).toString()

    fun codeChallengeS256(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun begin(nonce: String): PkceSession {
        val state = randomUuid()
        val verifier = randomUuid() + randomUuid()
        val challenge = codeChallengeS256(verifier)
        val authUrl = buildAuthUrl(state = state, nonce = nonce, codeChallenge = challenge)
        return PkceSession(state, verifier, nonce, authUrl)
    }

    private fun buildAuthUrl(state: String, nonce: String, codeChallenge: String): String = buildString {
        append(AUTH_ENDPOINT)
        append("?client_id=").append(encodeQuery(CLIENT_ID))
        append("&response_type=code")
        append("&redirect_uri=").append(encodeQuery(REDIRECT_URI))
        append("&scope=").append(encodeQuery(SCOPE))
        append("&state=").append(encodeQuery(state))
        if (nonce.isNotEmpty()) {
            append("&nonce=").append(encodeQuery(nonce))
        }
        append("&code_challenge=").append(encodeQuery(codeChallenge))
        append("&code_challenge_method=S256")
    }

    /** True only for our exact redirect address carrying [expectedState]. Any app or page can open our scheme, so check this first. */
    fun isRedirectFor(url: String, expectedState: String): Boolean {
        val trimmed = url.trim()
        if (expectedState.isEmpty() || !trimmed.startsWith("$REDIRECT_URI?")) return false
        return parseQuery(trimmed.substringAfter('?').substringBefore('#'))["state"] == expectedState
    }

    fun parseRedirect(url: String, expectedState: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Empty OAuth callback input.")
        if (trimmed.contains("://") || trimmed.contains(":/oauthredirect") || trimmed.contains("?")) {
            val queryIndex = trimmed.indexOf('?')
            if (queryIndex == -1) {
                throw IllegalArgumentException("Callback URL does not contain a query string.")
            }
            val params = parseQuery(trimmed.substring(queryIndex + 1).substringBefore('#'))
            val error = params["error"]
            if (!error.isNullOrEmpty()) {
                throw IllegalArgumentException("Google OAuth returned error: $error")
            }
            val state = params["state"]
            if (state != expectedState) {
                throw IllegalArgumentException("OAuth state mismatch — aborting login.")
            }
            val code = params["code"]
            if (code.isNullOrEmpty()) {
                throw IllegalArgumentException("Callback URL did not contain a 'code' parameter.")
            }
            return code
        }
        return trimmed
    }

    suspend fun exchangeCode(http: OkHttpClient, code: String, verifier: String): String {
        val form = FormBody.Builder()
            .add("code", code)
            .add("client_id", CLIENT_ID)
            .add("redirect_uri", REDIRECT_URI)
            .add("code_verifier", verifier)
            .add("grant_type", "authorization_code")
            .build()
        val request = Request.Builder()
            .url(TOKEN_ENDPOINT)
            .header("Accept", "application/json")
            .post(form)
            .build()
        val result = executeText(http, request)
        val parsed = runCatching { ApolloJson.parseToJsonElement(result.body) }.getOrNull() as? JsonObject
        val idToken = (parsed?.get("id_token") as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (result.status !in 200..299 || idToken == null) {
            val detail = (parsed?.get("error_description") as? JsonPrimitive)
                ?.takeIf { it.isString }?.content
                ?: (parsed?.get("error") as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: "HTTP ${result.status}"
            throw IOException("Google token exchange failed: $detail")
        }
        return idToken
    }

    private fun encodeQuery(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")

    private fun parseQuery(query: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val index = pair.indexOf('=')
            val rawKey = if (index >= 0) pair.substring(0, index) else pair
            val rawValue = if (index >= 0) pair.substring(index + 1) else ""
            val key = decodeQueryComponent(rawKey)
            if (!result.containsKey(key)) {
                result[key] = decodeQueryComponent(rawValue)
            }
        }
        return result
    }

    private fun decodeQueryComponent(value: String): String =
        runCatching { URLDecoder.decode(value, Charsets.UTF_8) }.getOrDefault(value)
}
