package dev.blahaj.apollo.client

import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SongLinksTest {
    @Test
    fun parsesAppleMusicAndItunesUrlsAndCanonicalLinks() {
        assertEquals(
            "apple:us:1468058171",
            parseAppleMusicSongLink("https://music.apple.com/us/song/cruel-summer/1468058171").songLink,
        )
        assertEquals(
            "apple:gb:1468058171",
            parseAppleMusicSongLink("https://music.apple.com/gb/album/lover/1468058165?i=1468058171").songLink,
        )
        assertEquals(
            "apple:jp:987654321",
            parseAppleMusicSongLink("https://itunes.apple.com/jp/album/foo/id12345?i=987654321").songLink,
        )
        val canonical = parseAppleMusicSongLink("apple:de:5551234")
        assertEquals("apple:de:5551234", canonical.songLink)
        assertEquals("de", canonical.country)
        assertEquals("5551234", canonical.trackId)
        assertEquals("https://music.apple.com/de/song/5551234", canonical.appleMusicUrl)

        val missingTrack = runCatching {
            parseAppleMusicSongLink("https://music.apple.com/us/album/lover/1468058165")
        }.exceptionOrNull()
        assertTrue(missingTrack?.message.orEmpty().contains("missing a track parameter"))

        val badHost = runCatching {
            parseAppleMusicSongLink("https://open.spotify.com/track/123")
        }.exceptionOrNull()
        assertTrue(badHost?.message.orEmpty().contains("Unsupported song link host"))
    }

    @Test
    fun looksUpAppleMusicSongWithExpectedUrlAndMetadata() = runBlocking {
        val seenUrl = AtomicReference<String>()
        val seenUa = AtomicReference<String?>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            seenUrl.set(request.url.toString())
            seenUa.set(request.header("User-Agent"))
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(
                    """
                    {
                      "resultCount": 1,
                      "results": [
                        {
                          "wrapperType": "track",
                          "kind": "song",
                          "trackId": 1468058171,
                          "trackName": "Cruel Summer",
                          "artistName": "Taylor Swift"
                        }
                      ]
                    }
                    """.trimIndent().toResponseBody("application/json".toMediaType()),
                )
                .build()
        }.build()

        val resolved = lookupAppleMusicSong(
            "https://music.apple.com/us/album/cruel-summer/1468058165?i=1468058171",
            http,
        )
        assertEquals(
            "https://itunes.apple.com/lookup?id=1468058171&country=us&entity=song",
            seenUrl.get(),
        )
        assertNotEquals("curl/8.4.0", seenUa.get())
        assertEquals("apple:us:1468058171", resolved.songLink)
        assertEquals("Cruel Summer", resolved.trackName)
        assertEquals("Taylor Swift", resolved.artistName)
    }

    @Test
    fun searchesAppleMusicEndpointAndSkipsMalformedResults() = runBlocking {
        val seenUrl = AtomicReference<String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            seenUrl.set(request.url.toString())
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(
                    """
                    {
                      "resultCount": 3,
                      "results": [
                        {"trackId": 111, "trackName": "One", "artistName": "A"},
                        {"trackName": "No id"},
                        {"trackId": "id222", "trackName": "Two", "artistName": "B"}
                      ]
                    }
                    """.trimIndent().toResponseBody("application/json".toMediaType()),
                )
                .build()
        }.build()

        val results = searchAppleMusic(http, "cruel summer", "gb")
        val url = seenUrl.get()
        assertTrue(url.startsWith("https://itunes.apple.com/search?"))
        assertTrue(url.contains("media=music"))
        assertTrue(url.contains("entity=song"))
        assertTrue(url.contains("country=gb"))
        assertEquals(2, results.size)
        assertEquals("apple:gb:111", results[0].songLink)
        assertEquals("One", results[0].trackName)
        assertEquals("apple:gb:222", results[1].songLink)
        assertEquals("B", results[1].artistName)
        assertNull(results[0].appleMusicUrl.takeIf { it.isEmpty() })
    }

    @Test
    fun lookupFailureReportsHttpStatus() = runBlocking {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(500)
                .message("Error")
                .body("".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        try {
            lookupAppleMusicSong("apple:us:123", http)
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("iTunes lookup failed with HTTP 500 for apple:us:123"))
        }
    }
}
