package dev.blahaj.apollo.client

import java.io.IOException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

const val DEFAULT_APOLLO_BASE_URL = "https://friends-mobile-api.asherdipps.chatgpt.site"
const val DEFAULT_TIMEOUT_MS: Long = 18_000L
const val VIDEO_TIMEOUT_MS: Long = 90_000L

/** Eight megabytes on a slow connection take longer to send than to fetch. */
const val VIDEO_UPLOAD_TIMEOUT_MS: Long = 240_000L

internal const val MISSING_TOKEN_MESSAGE =
    "ApolloClient requires a session bearer token (set APOLLO_SESSION_TOKEN or pass token)."

private val JSON_MEDIA_TYPE = "application/json".toMediaType()

class ApolloApiException(
    val status: Int,
    val path: String,
    val apiMessage: String?,
    val body: String?,
) : IOException(
    if (apiMessage != null) {
        "Apollo API error ($status on $path): $apiMessage"
    } else {
        "Apollo API error ($status on $path)"
    },
)

internal data class HttpTextResult(
    val status: Int,
    val etag: String?,
    val body: String,
)

internal data class HttpBytesResult(
    val status: Int,
    val contentType: String?,
    val bytes: ByteArray,
)

internal suspend fun executeText(http: OkHttpClient, request: Request): HttpTextResult {
    return suspendCancellableCoroutine { cont ->
        val call = http.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWith(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use { res ->
                        HttpTextResult(res.code, res.header("ETag"), res.body?.string().orEmpty())
                    }
                } catch (e: Exception) {
                    if (cont.isActive) cont.resumeWith(Result.failure(e))
                    return
                }
                if (cont.isActive) cont.resumeWith(Result.success(result))
            }
        })
    }
}

internal suspend fun executeBytes(http: OkHttpClient, request: Request): HttpBytesResult {
    return suspendCancellableCoroutine { cont ->
        val call = http.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWith(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use { res ->
                        HttpBytesResult(res.code, res.header("Content-Type"), res.body?.bytes() ?: ByteArray(0))
                    }
                } catch (e: Exception) {
                    if (cont.isActive) cont.resumeWith(Result.failure(e))
                    return
                }
                if (cont.isActive) cont.resumeWith(Result.success(result))
            }
        })
    }
}

internal fun extractApiMessage(body: String?): String? {
    if (body.isNullOrEmpty()) return null
    val element = runCatching { ApolloJson.parseToJsonElement(body) }.getOrNull() ?: return null
    val obj = element as? JsonObject ?: return null
    val error = obj["error"] as? JsonPrimitive ?: return null
    if (!error.isString) return null
    return error.content
}

internal data class ApiResponse(
    val status: Int,
    val etag: String?,
    val body: String?,
)

internal data class BinaryResponse(
    val data: ByteArray,
    val contentType: String,
)

internal class ApolloHttpTransport(
    private val baseUrl: String,
    private val tokenProvider: () -> String?,
    private val jsonClient: OkHttpClient,
    private val videoClient: OkHttpClient,
    private val uploadClient: OkHttpClient,
) {
    private fun joinedUrl(path: String): String {
        val base = baseUrl.removeSuffix("/")
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        return base + normalizedPath
    }

    private fun clientFor(path: String): OkHttpClient =
        if (path.endsWith("/video")) videoClient else jsonClient

    suspend fun requestJson(
        method: String,
        path: String,
        body: JsonElement? = null,
        headers: Map<String, String> = emptyMap(),
        requireAuth: Boolean = true,
        videoUpload: Boolean = false,
    ): ApiResponse {
        val token = tokenProvider()
        val builder = Request.Builder()
            .url(joinedUrl(path))
            .header("Accept", "application/json")
        for ((key, value) in headers) {
            builder.header(key, value)
        }
        if (requireAuth) {
            val required = token ?: throw IOException(MISSING_TOKEN_MESSAGE)
            builder.header("Authorization", "Bearer $required")
        } else if (token != null && !headers.keys.any { it.equals("Authorization", ignoreCase = true) }) {
            builder.header("Authorization", "Bearer $token")
        }
        val requestBody = if (body != null) {
            builder.header("Content-Type", "application/json")
            body.toString().toByteArray(Charsets.UTF_8).toRequestBody(JSON_MEDIA_TYPE)
        } else {
            null
        }
        builder.method(method.uppercase(), requestBody)
        val raw = executeText(if (videoUpload) uploadClient else clientFor(path), builder.build())
        if (raw.status != 304 && (raw.status < 200 || raw.status >= 300)) {
            throw ApolloApiException(
                status = raw.status,
                path = path,
                apiMessage = extractApiMessage(raw.body),
                body = raw.body.takeIf { it.isNotEmpty() },
            )
        }
        return ApiResponse(raw.status, raw.etag, raw.body)
    }

    suspend fun requestBinaryPost(
        path: String,
        headers: Map<String, String> = emptyMap(),
    ): BinaryResponse {
        val token = tokenProvider() ?: throw IOException(MISSING_TOKEN_MESSAGE)
        val builder = Request.Builder()
            .url(joinedUrl(path))
            // Not image/*: the server then answers "Expected JSON.", even with the JSON body below.
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
        for ((key, value) in headers) {
            builder.header(key, value)
        }
        val request = builder
            .header("Content-Type", "application/json")
            .post("{}".toByteArray(Charsets.UTF_8).toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val raw = executeBytes(clientFor(path), request)
        if (raw.status < 200 || raw.status >= 300) {
            val text = raw.bytes.toString(Charsets.UTF_8)
            throw ApolloApiException(
                status = raw.status,
                path = path,
                apiMessage = extractApiMessage(text),
                body = text.takeIf { it.isNotEmpty() },
            )
        }
        return BinaryResponse(raw.bytes, raw.contentType ?: "application/octet-stream")
    }

    suspend fun requestBinary(path: String): BinaryResponse {
        val token = tokenProvider() ?: throw IOException(MISSING_TOKEN_MESSAGE)
        val request = Request.Builder()
            .url(joinedUrl(path))
            .header("Accept", "image/*, video/*, */*")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        val raw = executeBytes(clientFor(path), request)
        if (raw.status < 200 || raw.status >= 300) {
            val text = raw.bytes.toString(Charsets.UTF_8)
            throw ApolloApiException(
                status = raw.status,
                path = path,
                apiMessage = extractApiMessage(text),
                body = text.takeIf { it.isNotEmpty() },
            )
        }
        return BinaryResponse(raw.bytes, raw.contentType ?: "application/octet-stream")
    }
}

private const val HEX = "0123456789ABCDEF"

internal fun encodeUriComponent(value: String): String {
    val out = StringBuilder(value.length)
    for (byte in value.toByteArray(Charsets.UTF_8)) {
        val c = byte.toInt() and 0xFF
        val char = c.toChar()
        val unreserved = (c in 'a'.code..'z'.code) ||
            (c in 'A'.code..'Z'.code) ||
            (c in '0'.code..'9'.code) ||
            char == '-' || char == '_' || char == '.' || char == '!' || char == '~' ||
            char == '*' || char == '\'' || char == '(' || char == ')'
        if (unreserved) {
            out.append(char)
        } else {
            out.append('%')
            out.append(HEX[c shr 4])
            out.append(HEX[c and 0x0F])
        }
    }
    return out.toString()
}
