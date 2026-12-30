package dev.blahaj.apollo.client

import java.io.IOException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

const val DEFAULT_GIPHY_BASE_URL = "https://api.giphy.com"
private const val NOTO_BASE = "https://fonts.gstatic.com/s/e/notoemoji/latest/"

enum class GifSource {
    NOTO,
    GIPHY,
}

enum class GifSearchSource {
    AUTO,
    GIPHY,
    NOTO,
}

data class GifItem(
    /** Value to pass as gifID in sendMessage. */
    val id: String,
    val title: String,
    val url: String,
    val previewUrl: String,
    val source: GifSource,
    val emoji: String? = null,
)

data class NotoEmojiGif(
    val id: String,
    val emoji: String,
    val keywords: String,
)

val NOTO_EMOJI_GIFS: List<NotoEmojiGif> = listOf(
    NotoEmojiGif("noto:1f525", "🔥", "fire lit hot flame"),
    NotoEmojiGif("noto:1f602", "😂", "joy laugh lol crying"),
    NotoEmojiGif("noto:1f62d", "😭", "cry sob sad tears"),
    NotoEmojiGif("noto:2764", "❤️", "heart love red"),
    NotoEmojiGif("noto:1f389", "🎉", "party tada celebrate confetti"),
    NotoEmojiGif("noto:1f44d", "👍", "thumbs up ok yes"),
    NotoEmojiGif("noto:1f44f", "👏", "clap applause bravo"),
    NotoEmojiGif("noto:1f60d", "😍", "heart eyes love"),
    NotoEmojiGif("noto:1f92f", "🤯", "mind blown explode shocked"),
    NotoEmojiGif("noto:1f60e", "😎", "cool sunglasses"),
    NotoEmojiGif("noto:1f914", "🤔", "think hmm"),
    NotoEmojiGif("noto:1f64f", "🙏", "pray please thanks"),
    NotoEmojiGif("noto:1f480", "💀", "skull dead rip"),
    NotoEmojiGif("noto:1f973", "🥳", "party face birthday"),
    NotoEmojiGif("noto:1f381", "🎁", "present gift birthday"),
    NotoEmojiGif("noto:2728", "✨", "sparkles stars magic"),
    NotoEmojiGif("noto:1f4af", "💯", "100 hundred perfect"),
    NotoEmojiGif("noto:1f440", "👀", "eyes look"),
    NotoEmojiGif("noto:1f680", "🚀", "rocket launch space"),
    NotoEmojiGif("noto:1f31f", "🌟", "star glow"),
)

fun notoGifUrl(gifId: String): String? {
    if (!gifId.startsWith("noto:")) return null
    val code = gifId.removePrefix("noto:").trim().lowercase()
    if (code.isEmpty() || !code.all { it in '0'..'9' || it in 'a'..'f' || it == '_' }) return null
    return "${NOTO_BASE}$code/512.gif"
}

fun giphyMediaUrl(gifId: String): String? {
    val trimmed = gifId.trim()
    if (trimmed.isEmpty() || trimmed.startsWith("noto:")) return null
    return "https://media.giphy.com/media/${encodeUriComponent(trimmed)}/giphy.gif"
}

private fun NotoEmojiGif.toGifItem(): GifItem {
    val url = notoGifUrl(id) ?: ""
    return GifItem(
        id = id,
        title = keywords.substringBefore(' '),
        url = url,
        previewUrl = url,
        source = GifSource.NOTO,
        emoji = emoji,
    )
}

/**
 * Search GIFs for sendMessage(gifId = ...).
 * Uses Giphy when an API key is provided via [apiKey]; otherwise searches Apollo's built-in
 * animated Noto emoji catalog (noto:<hex>) with no key required.
 */
suspend fun searchGifs(
    query: String = "",
    apiKey: String? = null,
    limit: Int = 20,
    source: GifSearchSource = GifSearchSource.AUTO,
    httpClient: OkHttpClient = OkHttpClient(),
    giphyBaseUrl: String = DEFAULT_GIPHY_BASE_URL,
): List<GifItem> {
    val cappedLimit = limit.coerceIn(1, 50)
    val q = query.trim().lowercase()
    val key = apiKey?.trim().orEmpty()

    if (source == GifSearchSource.GIPHY && key.isEmpty()) {
        throw IllegalArgumentException("Giphy search requires a non-empty apiKey.")
    }

    if (source == GifSearchSource.NOTO || (source == GifSearchSource.AUTO && key.isEmpty())) {
        val matched = if (q.isEmpty()) {
            NOTO_EMOJI_GIFS
        } else {
            NOTO_EMOJI_GIFS.filter {
                it.keywords.contains(q) || it.emoji == q || it.id.contains(q)
            }
        }
        return matched.take(cappedLimit).map { it.toGifItem() }
    }

    val path = if (q.isEmpty()) "/v1/gifs/trending" else "/v1/gifs/search"
    val urlBuilder = (giphyBaseUrl.removeSuffix("/") + path).toHttpUrl().newBuilder()
        .addQueryParameter("api_key", key)
        .addQueryParameter("limit", cappedLimit.toString())
        .addQueryParameter("rating", "pg-13")
    if (q.isNotEmpty()) {
        urlBuilder.addQueryParameter("q", q)
    }

    val request = Request.Builder()
        .url(urlBuilder.build())
        .header("Accept", "application/json")
        .get()
        .build()

    val raw = executeText(httpClient, request)
    if (raw.status < 200 || raw.status >= 300) {
        throw IOException("Giphy request failed with HTTP ${raw.status}.")
    }

    val root = ApolloJson.parseToJsonElement(raw.body) as? JsonObject ?: return emptyList()
    val data = root["data"] as? JsonArray ?: return emptyList()
    val results = ArrayList<GifItem>(data.size)
    for (entry in data) {
        val obj = entry as? JsonObject ?: continue
        val id = (obj["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() } ?: continue
        val title = (obj["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        val images = obj["images"] as? JsonObject
        val originalUrl = ((images?.get("original") as? JsonObject)?.get("url") as? JsonPrimitive)
            ?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
            ?: "https://giphy.com/gifs/$id"
        val previewUrl = ((images?.get("fixed_width") as? JsonObject)?.get("url") as? JsonPrimitive)
            ?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
            ?: originalUrl
        results += GifItem(
            id = id,
            title = title,
            url = originalUrl,
            previewUrl = previewUrl,
            source = GifSource.GIPHY,
        )
    }
    return results.take(cappedLimit)
}
