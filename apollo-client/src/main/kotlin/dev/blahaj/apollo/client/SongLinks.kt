package dev.blahaj.apollo.client

import java.io.IOException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

val APPLE_SONG_LINK_REGEX = Regex("^apple:[a-z]{2}:[1-9][0-9]{0,17}$")

private val ALLOWED_APPLE_MUSIC_HOSTS = setOf(
    "music.apple.com",
    "geo.music.apple.com",
    "embed.music.apple.com",
    "itunes.apple.com",
    "geo.itunes.apple.com",
)

private val TRACK_ID_REGEX = Regex("^[1-9][0-9]{0,17}$")
private val COUNTRY_REGEX = Regex("^[a-z]{2}$")
private val ID_PREFIX_REGEX = Regex("^id", RegexOption.IGNORE_CASE)

data class ParsedAppleMusicSongLink(
    val songLink: String,
    val country: String,
    val trackId: String,
    val appleMusicUrl: String,
)

data class ResolvedAppleMusicSong(
    val songLink: String,
    val country: String,
    val trackId: String,
    val appleMusicUrl: String,
    val trackName: String? = null,
    val artistName: String? = null,
)

private fun normalizeTrackId(raw: String): String? {
    val cleaned = ID_PREFIX_REGEX.replace(raw.trim(), "")
    return if (TRACK_ID_REGEX.matches(cleaned)) cleaned else null
}

fun parseAppleMusicSongLink(input: String, defaultCountry: String = "us"): ParsedAppleMusicSongLink {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) throw IllegalArgumentException("Empty Apple Music song link.")

    val fallbackCountry = defaultCountry.trim().lowercase()
    if (!COUNTRY_REGEX.matches(fallbackCountry)) {
        throw IllegalArgumentException("Invalid default country code: $defaultCountry")
    }

    if (APPLE_SONG_LINK_REGEX.matches(trimmed)) {
        val parts = trimmed.split(":")
        val country = parts[1]
        val trackId = parts[2]
        return ParsedAppleMusicSongLink(
            songLink = trimmed,
            country = country,
            trackId = trackId,
            appleMusicUrl = "https://music.apple.com/$country/song/$trackId",
        )
    }

    val url = trimmed.toHttpUrlOrNull()
        ?: throw IllegalArgumentException(
            "Invalid Apple Music link \"$trimmed\". Provide an Apple Music song URL " +
                "(https://music.apple.com/...) or canonical apple:<cc>:<trackId>.",
        )

    if (url.host.lowercase() !in ALLOWED_APPLE_MUSIC_HOSTS) {
        throw IllegalArgumentException(
            "Unsupported song link host \"${url.host}\". Expected music.apple.com or itunes.apple.com.",
        )
    }

    val segments = url.pathSegments.filter { it.isNotEmpty() }
    var country = fallbackCountry
    var startIndex = 0
    if (segments.isNotEmpty() && COUNTRY_REGEX.matches(segments[0].lowercase())) {
        country = segments[0].lowercase()
        startIndex = 1
    }
    val rest = segments.drop(startIndex)

    var trackId: String? = null
    val iParam = url.queryParameter("i")
    if (!iParam.isNullOrEmpty()) {
        trackId = normalizeTrackId(iParam)
    }
    if (trackId == null && rest.firstOrNull()?.equals("song", ignoreCase = true) == true && rest.size >= 2) {
        trackId = normalizeTrackId(rest.last())
    }
    if (trackId == null) {
        if (rest.firstOrNull()?.equals("album", ignoreCase = true) == true) {
            throw IllegalArgumentException(
                "Apple Music album URL is missing a track parameter (?i=<trackId>). " +
                    "Pass a direct song link (/song/<id>) or an album link with ?i=<trackId>.",
            )
        }
        throw IllegalArgumentException(
            "Could not extract an Apple Music song track ID from \"$trimmed\". " +
                "Pass a /song/<id> URL, an /album/...?i=<trackId> URL, or apple:<cc>:<trackId>.",
        )
    }

    val songLink = "apple:$country:$trackId"
    if (!APPLE_SONG_LINK_REGEX.matches(songLink)) {
        throw IllegalArgumentException("Derived invalid songLink \"$songLink\".")
    }
    return ParsedAppleMusicSongLink(
        songLink = songLink,
        country = country,
        trackId = trackId,
        appleMusicUrl = "https://music.apple.com/$country/song/$trackId",
    )
}

suspend fun lookupAppleMusicSong(
    input: String,
    http: OkHttpClient = OkHttpClient(),
    defaultCountry: String = "us",
): ResolvedAppleMusicSong {
    val parsed = parseAppleMusicSongLink(input, defaultCountry)
    val lookupUrl = "https://itunes.apple.com/lookup?id=${encodeUriComponent(parsed.trackId)}" +
        "&country=${encodeUriComponent(parsed.country)}&entity=song"
    val request = Request.Builder()
        .url(lookupUrl)
        .header("Accept", "application/json")
        .get()
        .build()
    val response = executeText(http, request)
    if (response.status !in 200..299) {
        throw IOException("iTunes lookup failed with HTTP ${response.status} for ${parsed.songLink}.")
    }
    val results = parseResults(response.body)
    val track = results.firstOrNull {
        it.string("wrapperType") == "track" || it.string("kind") == "song"
    } ?: results.firstOrNull { it.string("trackName") != null }
    return ResolvedAppleMusicSong(
        songLink = parsed.songLink,
        country = parsed.country,
        trackId = parsed.trackId,
        appleMusicUrl = parsed.appleMusicUrl,
        trackName = track?.string("trackName"),
        artistName = track?.string("artistName"),
    )
}

suspend fun searchAppleMusic(
    http: OkHttpClient,
    term: String,
    country: String = "us",
): List<ResolvedAppleMusicSong> {
    val storefront = country.trim().lowercase()
    if (!COUNTRY_REGEX.matches(storefront)) {
        throw IllegalArgumentException("Invalid country code: $country")
    }
    val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
        .addQueryParameter("media", "music")
        .addQueryParameter("entity", "song")
        .addQueryParameter("term", term)
        .addQueryParameter("country", storefront)
        .build()
    val request = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .get()
        .build()
    val response = executeText(http, request)
    if (response.status !in 200..299) {
        throw IOException("iTunes search failed with HTTP ${response.status}.")
    }
    val results = parseResults(response.body)
    val songs = ArrayList<ResolvedAppleMusicSong>(results.size)
    for (item in results) {
        val rawId = item.primitiveContent("trackId") ?: continue
        val trackId = normalizeTrackId(rawId) ?: continue
        songs.add(
            ResolvedAppleMusicSong(
                songLink = "apple:$storefront:$trackId",
                country = storefront,
                trackId = trackId,
                appleMusicUrl = "https://music.apple.com/$storefront/song/$trackId",
                trackName = item.string("trackName"),
                artistName = item.string("artistName"),
            ),
        )
    }
    return songs
}

private fun parseResults(body: String): List<JsonObject> {
    val element = runCatching { ApolloJson.parseToJsonElement(body) }.getOrNull() as? JsonObject
    val array = element?.get("results") as? JsonArray ?: return emptyList()
    return array.mapNotNull { it as? JsonObject }
}

private fun JsonObject.string(key: String): String? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    if (!primitive.isString) return null
    return primitive.content
}

private fun JsonObject.primitiveContent(key: String): String? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    return primitive.content
}
