package dev.blahaj.apollo.client

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest

fun jsonResponse(
    body: String,
    code: Int = 200,
    headers: Map<String, String> = emptyMap(),
): MockResponse {
    val builder = MockResponse.Builder().code(code).body(body)
    for ((key, value) in headers) {
        builder.addHeader(key, value)
    }
    return builder.build()
}

fun RecordedRequest.bodyText(): String = body?.utf8().orEmpty()

fun RecordedRequest.jsonObject(): JsonObject =
    ApolloJson.parseToJsonElement(bodyText()) as JsonObject

fun JsonObject.stringField(key: String): String? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    return if (primitive.isString) primitive.content else null
}

fun JsonObject.numberField(key: String): Double? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    if (primitive.isString) return null
    return primitive.content.toDoubleOrNull()
}

fun JsonObject.boolField(key: String): Boolean? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    if (primitive.isString) return null
    return primitive.content.toBooleanStrictOrNull()
}
