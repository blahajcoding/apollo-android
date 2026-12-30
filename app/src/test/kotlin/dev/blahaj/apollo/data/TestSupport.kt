package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.ApolloClient
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.ApolloJson
import dev.blahaj.apollo.client.RoomHistoryResponse
import dev.blahaj.apollo.client.UserProfile
import java.util.Collections
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer

internal class FakeServer : Interceptor {
    data class Recorded(
        val method: String,
        val host: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String,
    ) {
        fun header(name: String): String? =
            headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
    }

    @Volatile
    var handler: (Recorded) -> Response = { error("unexpected request") }

    private val all = Collections.synchronizedList(mutableListOf<Recorded>())
    val records: List<Recorded>
        get() = synchronized(all) { all.toList() }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val buffer = Buffer()
        request.body?.writeTo(buffer)
        val recorded = Recorded(
            method = request.method,
            host = request.url.host,
            path = request.url.encodedPath,
            headers = request.headers.toMultimap().mapValues { it.value.first() },
            body = buffer.readUtf8(),
        )
        all.add(recorded)
        return handler(recorded).newBuilder().request(request).build()
    }

    fun count(predicate: (Recorded) -> Boolean): Int = records.count(predicate)

    fun ok(
        recorded: Recorded,
        body: String,
        code: Int = 200,
        headers: Map<String, String> = emptyMap(),
    ): Response = Response.Builder()
        .request(Request.Builder().url("https://test.invalid/").build())
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code in 200..299) "OK" else "Error")
        .apply { headers.forEach { (key, value) -> header(key, value) } }
        .body(body.toResponseBody("application/json".toMediaType()))
        .build()
}

internal fun testClient(server: FakeServer, token: String? = "test-token"): ApolloClient =
    ApolloClient(token = token, http = OkHttpClient.Builder().addInterceptor(server).build())

internal fun stateJson(state: AppState): String = ApolloJson.encodeToString(AppState.serializer(), state)

internal fun historyJson(response: RoomHistoryResponse): String =
    ApolloJson.encodeToString(RoomHistoryResponse.serializer(), response)

internal fun profileJson(profile: UserProfile): String =
    ApolloJson.encodeToString(UserProfile.serializer(), profile)

internal class MemorySecretStore : SecretStore {
    val values = mutableMapOf<String, String>()
    override fun get(key: String): String? = values[key]
    override fun put(key: String, value: String) {
        values[key] = value
    }

    override fun remove(key: String) {
        values.remove(key)
    }
}

internal class ReversingCipher : SessionCipher {
    override fun encrypt(plaintext: ByteArray): EncryptedPayload =
        EncryptedPayload(byteArrayOf(7, 8, 9), plaintext.reversedArray())

    override fun decrypt(payload: EncryptedPayload): ByteArray = payload.ciphertext.reversedArray()
}
