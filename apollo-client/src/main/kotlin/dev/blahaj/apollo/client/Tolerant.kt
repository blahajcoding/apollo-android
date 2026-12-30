@file:OptIn(ExperimentalSerializationApi::class)

package dev.blahaj.apollo.client

import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.MissingFieldException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Notes where a reply differs from the documented shape. Holds only field names and JSON kinds, never values: replies contain
 * private messages. Each difference is reported once.
 */
object ShapeLog {
    @Volatile
    var listener: ((String) -> Unit)? = null
    private val seen = ConcurrentHashMap.newKeySet<String>()

    internal fun report(text: String) {
        val target = listener ?: return
        if (seen.add(text)) target(text)
    }

    internal fun kind(element: JsonElement?): String = when (element) {
        null -> "nothing"
        is JsonNull -> "null"
        is JsonArray -> "array of " + element.map { if (it is JsonObject) "object" else kind(it) }.distinct().ifEmpty { listOf("nothing") }
        is JsonObject -> "object with " + element.entries.map { (key, value) ->
            fieldName(key) + " (" + (if (value is JsonObject) "object" else kind(value)) + ")"
        }.distinct()
        is JsonPrimitive -> when {
            element.isString -> "string"
            element.content == "true" || element.content == "false" -> "boolean"
            element.content.any { it == '.' || it == 'e' || it == 'E' } -> "decimal number"
            else -> "whole number"
        }
    }

    /** Keys can be ids in map-like objects; only plain field names may be printed. */
    fun fieldName(key: String): String = if (PLAIN.matches(key)) key else "<id>"

    private val PLAIN = Regex("[A-Za-z][A-Za-z_]{0,31}")
}

private val SerialDescriptor.shortName: String get() = serialName.substringAfterLast('.').removeSuffix("?")

/**
 * Decodes [element], leaving out the fields whose type is not what we expect instead of failing the whole reply. Throws only when a
 * field we cannot do without is missing or unreadable.
 */
internal fun <T> decodeTolerant(deserializer: DeserializationStrategy<T>, element: JsonElement): T {
    val descriptor = deserializer.descriptor
    if (element is JsonObject && ShapeLog.listener != null) reportUnknownFields(descriptor, element)
    try {
        return ApolloJson.decodeFromJsonElement(deserializer, element)
    } catch (e: Exception) {
        val names = descriptor.elementNames.toSet()
        if (element !is JsonObject || names.isEmpty()) {
            ShapeLog.report("${descriptor.shortName}: got ${ShapeLog.kind(element)}")
            throw e
        }
        val unreadable = element.filterKeys { it in names }.filterNot { (key, value) -> readable(deserializer, key, value) }
        for ((key, value) in unreadable) ShapeLog.report("${descriptor.shortName}.$key: got ${ShapeLog.kind(value)}")
        try {
            return ApolloJson.decodeFromJsonElement(deserializer, JsonObject(element - unreadable.keys))
        } catch (again: Exception) {
            val missing = (again as? MissingFieldException)?.missingFields.orEmpty()
            ShapeLog.report("${descriptor.shortName} left out, needs $missing")
            throw again
        }
    }
}

/** Decodes [key] on its own. Failing only because this type's other fields are absent means the field itself was fine. */
private fun readable(deserializer: DeserializationStrategy<*>, key: String, value: JsonElement): Boolean = try {
    ApolloJson.decodeFromJsonElement(deserializer, JsonObject(mapOf(key to value)))
    true
} catch (e: MissingFieldException) {
    e.message.orEmpty().contains("'${deserializer.descriptor.serialName}'")
} catch (_: Exception) {
    false
}

private fun reportUnknownFields(descriptor: SerialDescriptor, element: JsonObject) {
    if (descriptor == PersonRefSerializer.descriptor || descriptor == DiscoverPersonSerializer.descriptor) return // they decode UserProfile
    val known = descriptor.elementNames.toSet()
    if (known.isEmpty()) return
    if (descriptor == NotificationItem.serializer().descriptor) {
        val type = (element["kind"] as? JsonPrimitive)?.content.orEmpty()
        ShapeLog.report("Notification type ${ShapeLog.fieldName(type)}: ${ShapeLog.kind(element)}")
    }
    if (descriptor == Message.serializer().descriptor) {
        (element["storyCard"] as? JsonObject)?.let { card ->
            fun word(key: String) = ShapeLog.fieldName((card[key] as? JsonPrimitive)?.content.orEmpty())
            ShapeLog.report("Story card kind ${word("kind")}, status ${word("status")}: ${ShapeLog.kind(card)}")
        }
    }
    if (descriptor == MeetupEvent.serializer().descriptor) ShapeLog.report("Event: ${ShapeLog.kind(element)}")
    for ((key, value) in element) {
        if (descriptor == Story.serializer().descriptor && key == "embed") continue // unpacked by StorySerializer
        if (key !in known) ShapeLog.report("${descriptor.shortName}.${ShapeLog.fieldName(key)} is new: ${ShapeLog.kind(value)}")
    }
}
