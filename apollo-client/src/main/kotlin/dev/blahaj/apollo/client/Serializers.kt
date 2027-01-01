@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package dev.blahaj.apollo.client

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.math.floor
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

val ApolloJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    isLenient = true
}

object ApolloTimeSerializer : KSerializer<ApolloTime> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("ApolloTime", PrimitiveKind.LONG)

    override fun serialize(encoder: Encoder, value: ApolloTime) {
        encoder.encodeLong(value.epochSeconds)
    }

    override fun deserialize(decoder: Decoder): ApolloTime {
        val jd = decoder as? JsonDecoder ?: return ApolloTime(0)
        val element = try {
            jd.decodeJsonElement()
        } catch (_: Exception) {
            return ApolloTime(0)
        }
        return ApolloTime(parseTimestamp(element))
    }
}

internal fun parseTimestamp(element: JsonElement): Long {
    return try {
        if (element !is JsonPrimitive) return 0
        if (!element.isString) {
            val value = element.content.toDoubleOrNull() ?: return 0
            if (!value.isFinite()) return 0
            return if (value > 1e12) floor(value / 1000.0).toLong() else floor(value).toLong()
        }
        val text = element.content.trim()
        if (text.isEmpty()) return 0
        text.toDoubleOrNull()?.let { value ->
            if (value.isFinite()) {
                return if (value > 1e12) floor(value / 1000.0).toLong() else floor(value).toLong()
            }
        }
        parseIsoTimestamp(text)
    } catch (_: Exception) {
        0
    }
}

private fun parseIsoTimestamp(text: String): Long {
    val candidates = listOf(text, text.replaceFirst(' ', 'T'))
    for (candidate in candidates) {
        runCatching { Instant.parse(candidate).epochSecond }.getOrNull()?.let { return it }
        runCatching { OffsetDateTime.parse(candidate).toEpochSecond() }.getOrNull()?.let { return it }
        runCatching { LocalDateTime.parse(candidate).toEpochSecond(ZoneOffset.UTC) }.getOrNull()?.let { return it }
        runCatching { LocalDate.parse(candidate).atStartOfDay().toEpochSecond(ZoneOffset.UTC) }.getOrNull()?.let { return it }
    }
    return 0
}

object TolerantStringOrNullSerializer : KSerializer<String?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("TolerantStringOrNull", PrimitiveKind.STRING).nullable

    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }

    override fun deserialize(decoder: Decoder): String? {
        val jd = decoder as? JsonDecoder ?: return null
        val element = try {
            jd.decodeJsonElement()
        } catch (_: Exception) {
            return null
        }
        return when (element) {
            is JsonNull -> null
            is JsonPrimitive -> element.content
            else -> null
        }
    }
}

/**
 * Photos arrive as a link, as data, or as a 0/1 flag that says whether the server has one to download. No photo is always null here, so
 * `image != null` means there is one.
 */
object ImageRefSerializer : KSerializer<String?> by TolerantStringOrNullSerializer {
    override fun deserialize(decoder: Decoder): String? =
        TolerantStringOrNullSerializer.deserialize(decoder)?.trim()?.takeUnless { it in NONE }

    private val NONE = setOf("", "0", "false")
}

object TolerantLongOrNullSerializer : KSerializer<Long?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("TolerantLongOrNull", PrimitiveKind.LONG).nullable

    override fun serialize(encoder: Encoder, value: Long?) {
        if (value == null) encoder.encodeNull() else encoder.encodeLong(value)
    }

    override fun deserialize(decoder: Decoder): Long? {
        val jd = decoder as? JsonDecoder ?: return null
        val element = try {
            jd.decodeJsonElement()
        } catch (_: Exception) {
            return null
        }
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        val raw = primitive.content.trim()
        return raw.toLongOrNull() ?: raw.toDoubleOrNull()?.takeIf { it.isFinite() }?.toLong()
    }
}

object TolerantBoolSerializer : KSerializer<Boolean> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("TolerantBool", PrimitiveKind.BOOLEAN)

    override fun serialize(encoder: Encoder, value: Boolean) {
        encoder.encodeBoolean(value)
    }

    override fun deserialize(decoder: Decoder): Boolean {
        val jd = decoder as? JsonDecoder ?: return false
        val element = try {
            jd.decodeJsonElement()
        } catch (_: Exception) {
            return false
        }
        val primitive = element as? JsonPrimitive ?: throw SerializationException("Expected a boolean")
        if (primitive is JsonNull) return false
        if (primitive.isString) {
            val raw = primitive.content.trim().lowercase()
            return raw.isNotEmpty() && raw != "false" && raw != "0" && raw != "no" && raw != "null"
        }
        return primitive.content.toDoubleOrNull()?.let { it != 0.0 }
            ?: primitive.content.equals("true", ignoreCase = true)
    }
}

object GoingSerializer : KSerializer<Going> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("Going")

    override fun serialize(encoder: Encoder, value: Going) {
        val jsonEncoder = encoder as? JsonEncoder ?: return
        jsonEncoder.encodeJsonElement(buildJsonObject {
            value.count?.let { put("count", it) }
            value.me?.let { put("me", it) }
        })
    }

    override fun deserialize(decoder: Decoder): Going {
        val jd = decoder as? JsonDecoder ?: return Going()
        val element = try {
            jd.decodeJsonElement()
        } catch (_: Exception) {
            return Going()
        }
        val primitive = element as? JsonPrimitive ?: return Going()
        if (primitive is JsonNull) return Going()
        if (primitive.isString) {
            val raw = primitive.content.trim()
            raw.toIntOrNull()?.let { return Going(count = it) }
            raw.toDoubleOrNull()?.let { value ->
                if (value.isFinite()) return Going(count = value.toInt())
            }
            when (raw.lowercase()) {
                "true" -> return Going(count = 1, me = true)
                "false" -> return Going(count = 0, me = false)
            }
            return Going()
        }
        if (primitive.content.equals("true", ignoreCase = true)) return Going(count = 1, me = true)
        if (primitive.content.equals("false", ignoreCase = true)) return Going(count = 0, me = false)
        val number = primitive.content.toDoubleOrNull() ?: return Going()
        if (!number.isFinite()) return Going()
        return Going(count = number.toInt())
    }
}

object PersonRefSerializer : KSerializer<PersonRef> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("PersonRef") {
        element("id", PrimitiveSerialDescriptor("id", PrimitiveKind.STRING))
        element("profile", UserProfile.serializer().descriptor, isOptional = true)
    }

    override fun serialize(encoder: Encoder, value: PersonRef) {
        val jsonEncoder = encoder as? JsonEncoder ?: return
        jsonEncoder.encodeJsonElement(buildJsonObject {
            put("id", value.id)
            value.profile?.let { put("profile", ApolloJson.encodeToJsonElement(UserProfile.serializer(), it)) }
        })
    }

    override fun deserialize(decoder: Decoder): PersonRef {
        val jd = decoder as? JsonDecoder ?: throw SerializationException("PersonRef requires JSON")
        val element = jd.decodeJsonElement()
        return decodePersonRef(jd.json, element)
    }
}

internal fun decodePersonRef(json: Json, element: JsonElement): PersonRef {
    return when (element) {
        is JsonPrimitive -> {
            if (!element.isString) throw SerializationException("Expected string or UserProfile")
            PersonRef(element.content)
        }
        is JsonObject -> {
            val id = element["id"]
            if (id !is JsonPrimitive || !id.isString) throw SerializationException("UserProfile missing id")
            val profile = decodeTolerant(UserProfile.serializer(), element)
            PersonRef(profile.id, profile)
        }
        else -> throw SerializationException("Expected string or UserProfile")
    }
}

object DiscoverPersonSerializer : KSerializer<DiscoverPerson> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("DiscoverPerson") {
        element("person", UserProfile.serializer().descriptor)
        element("mutualCount", PrimitiveSerialDescriptor("mutualCount", PrimitiveKind.INT), isOptional = true)
    }

    override fun serialize(encoder: Encoder, value: DiscoverPerson) {
        val jsonEncoder = encoder as? JsonEncoder ?: return
        jsonEncoder.encodeJsonElement(buildJsonObject {
            put("person", ApolloJson.encodeToJsonElement(UserProfile.serializer(), value.person))
            value.mutualCount?.let { put("mutualCount", it) }
        })
    }

    override fun deserialize(decoder: Decoder): DiscoverPerson {
        val jd = decoder as? JsonDecoder ?: throw SerializationException("DiscoverPerson requires JSON")
        val element = jd.decodeJsonElement()
        if (element !is JsonObject) throw SerializationException("Expected DiscoverPerson object")
        val personElement = element["person"]
        if (personElement is JsonObject) {
            val person = decodeTolerant(UserProfile.serializer(), personElement)
            val mutual = (element["mutualCount"] as? JsonPrimitive)
                ?.takeUnless { it is JsonNull }
                ?.content
                ?.toDoubleOrNull()
                ?.toInt()
            return DiscoverPerson(person, mutual)
        }
        val id = element["id"]
        if (id is JsonPrimitive && id.isString) {
            val person = decodeTolerant(UserProfile.serializer(), element)
            return DiscoverPerson(person, null)
        }
        throw SerializationException("Expected DiscoverPerson")
    }
}

class LenientListSerializer<T>(private val elementSerializer: KSerializer<T>) : KSerializer<List<T>> {
    private val delegate = ListSerializer(elementSerializer)

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: List<T>) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): List<T> {
        val jd = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        val element = jd.decodeJsonElement()
        if (element is JsonNull) return emptyList() // Swift servers may send null for "none".
        if (element !is JsonArray) throw SerializationException("Expected JSON array")
        val result = ArrayList<T>(element.size)
        for (item in element) {
            try {
                result.add(decodeTolerant(elementSerializer, item))
            } catch (_: Exception) {
                // Skip malformed list elements instead of losing the whole payload.
            }
        }
        return result
    }
}

class NullableLenientListSerializer<T>(private val elementSerializer: KSerializer<T>) : KSerializer<List<T>?> {
    private val delegate = LenientListSerializer(elementSerializer)

    override val descriptor: SerialDescriptor = delegate.descriptor.nullable

    override fun serialize(encoder: Encoder, value: List<T>?) {
        if (value == null) encoder.encodeNull() else delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): List<T>? {
        val jd = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        val element = jd.decodeJsonElement()
        if (element is JsonNull) return null
        if (element !is JsonArray) throw SerializationException("Expected JSON array")
        val result = ArrayList<T>(element.size)
        for (item in element) {
            try {
                result.add(decodeTolerant(elementSerializer, item))
            } catch (_: Exception) {
                // Skip malformed list elements instead of losing the whole payload.
            }
        }
        return result
    }
}

object LenientUserProfiles : KSerializer<List<UserProfile>> by LenientListSerializer(UserProfile.serializer())
/**
 * `author` arrives as a person or as an id: the id goes in `author`, the person in `authorProfile`. A reshared story carries the original
 * in `embed`; what the reshare doesn't have itself is taken from there.
 */
object StorySerializer : JsonTransformingSerializer<Story>(Story.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        if (element !is JsonObject) return element
        val fields = element.toMutableMap()
        (element["author"] as? JsonObject)?.let { person ->
            fields["author"] = person["id"] ?: return element
            fields["authorProfile"] = person
        }
        (element["embed"] as? JsonObject)?.let { original ->
            fields.remove("embed")
            (original["author"] as? JsonObject)?.let { fields["resharedFrom"] = it }
            originalStory(original)?.let { fields["original"] = it }
            if (!isSet(element["image"]) && !isSet(element["video"]) && (isSet(original["image"]) || isSet(original["video"]))) {
                original["id"]?.let { fields["mediaId"] = it }
                original["image"]?.let { fields["image"] = it }
                original["video"]?.let { fields["video"] = it }
            }
            fields.remove("text")
            original["text"]?.let { fields["text"] = it }
            if (isSet(element["text"])) fields["caption"] = element.getValue("text")
        }
        return JsonObject(fields)
    }

    /** Null without an id and an author, which would make the reshare itself unreadable. */
    private fun originalStory(embed: JsonObject): JsonObject? {
        val author = embed["author"]
        val person = author as? JsonObject
        val id = embed["id"]?.takeIf(::isId) ?: return null
        val authorId = (if (person != null) person["id"] else author)?.takeIf(::isId) ?: return null
        return JsonObject(
            buildMap {
                put("id", id)
                put("author", authorId)
                person?.let { put("authorProfile", it) }
                for (key in listOf("text", "image", "video")) embed[key]?.let { put(key, it) }
            },
        )
    }

    private fun isId(value: JsonElement): Boolean = value is JsonPrimitive && value.isString && value.content.isNotBlank()

    private fun isSet(value: JsonElement?): Boolean =
        value is JsonPrimitive && value !is JsonNull && value.content.isNotBlank() && (value.isString || value.content !in setOf("0", "false"))
}

object LenientStories : KSerializer<List<Story>> by LenientListSerializer(StorySerializer)
object LenientNotes : KSerializer<List<Note>> by LenientListSerializer(Note.serializer())
object LenientRooms : KSerializer<List<Room>> by LenientListSerializer(Room.serializer())
object LenientNotifications : KSerializer<List<NotificationItem>> by LenientListSerializer(NotificationItem.serializer())
object LenientEvents : KSerializer<List<MeetupEvent>> by LenientListSerializer(MeetupEvent.serializer())
object LenientMessages : KSerializer<List<Message>> by LenientListSerializer(Message.serializer())
object LenientPersonRefs : KSerializer<List<PersonRef>> by LenientListSerializer(PersonRefSerializer)
object LenientMentions : KSerializer<List<UserMention>> by LenientListSerializer(UserMention.serializer())
object LenientReactions : KSerializer<List<MessageReaction>> by LenientListSerializer(MessageReaction.serializer())
object ReceiptsSerializer : KSerializer<Map<String, Int>> {
    private val entries = MapSerializer(String.serializer(), Int.serializer())
    override val descriptor: SerialDescriptor = entries.descriptor

    override fun serialize(encoder: Encoder, value: Map<String, Int>) = entries.serialize(encoder, value)

    /** Leaves out what isn't a whole number instead of losing the others. */
    override fun deserialize(decoder: Decoder): Map<String, Int> {
        val receipts = (decoder as? JsonDecoder)?.decodeJsonElement() as? JsonObject ?: return emptyMap()
        return buildMap {
            for ((id, value) in receipts) (value as? JsonPrimitive)?.content?.toIntOrNull()?.let { put(id, it) }
        }
    }
}

object LenientViewers : KSerializer<List<StoryViewer>> by LenientListSerializer(StoryViewer.serializer())
object LenientStrings : KSerializer<List<String>> by LenientListSerializer(String.serializer())
object LenientInts : KSerializer<List<Int>> by LenientListSerializer(Int.serializer())
object NullableLenientInts : KSerializer<List<Int>?> by NullableLenientListSerializer(Int.serializer())
object LenientDiscoverPeople : KSerializer<List<DiscoverPerson>> by LenientListSerializer(DiscoverPersonSerializer)

/** A malformed note reference never removes the message. A reference without an id still shows that the message was a reply. */
object LenientMessageNoteReply : KSerializer<MessageNoteReply?> {
    override val descriptor: SerialDescriptor =
        buildClassSerialDescriptor("dev.blahaj.apollo.client.MessageNoteReplyMarker").nullable

    override fun serialize(encoder: Encoder, value: MessageNoteReply?) {
        if (value == null) {
            encoder.encodeNull()
            return
        }
        val je = encoder as JsonEncoder
        je.encodeJsonElement(buildJsonObject { value.id?.let { put("id", it) } })
    }

    override fun deserialize(decoder: Decoder): MessageNoteReply? {
        val jd = decoder as? JsonDecoder ?: return null
        val element = jd.decodeJsonElement()
        return when (element) {
            is JsonNull -> null
            is JsonObject -> MessageNoteReply(idOf(element["id"]))
            is JsonPrimitive -> when {
                element.isString -> element.content.takeIf { it.isNotBlank() }?.let { MessageNoteReply(it) }
                element.content == "true" -> MessageNoteReply()
                else -> idOf(element)?.let { MessageNoteReply(it) }
            }
            is JsonArray -> null
        }
    }

    private fun idOf(element: JsonElement?): String? {
        if (element !is JsonPrimitive || element is JsonNull) return null
        if (!element.isString && (element.content == "true" || element.content == "false")) return null
        return element.content.takeIf { it.isNotBlank() }
    }
}
