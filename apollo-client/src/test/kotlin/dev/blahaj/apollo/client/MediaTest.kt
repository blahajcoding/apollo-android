package dev.blahaj.apollo.client

import java.io.IOException
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class MediaTest {
    private lateinit var server: MockWebServer
    private val jpeg = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0x00, 0x80.toByte(), 0xFE.toByte(), 0xFF.toByte(), 0xD9.toByte(),
    )
    private val mp4 = byteArrayOf(
        0, 0, 0, 16, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
        'm'.code.toByte(), 'p'.code.toByte(), '4'.code.toByte(), '2'.code.toByte(),
        0xFF.toByte(), 0x00, 0x80.toByte(), 0x00,
    )
    private val stateJson = """
        {
          "stories": [
            {"id": "photo", "author": "u", "image": 1, "video": 0},
            {"id": "video", "author": "u", "image": 1, "video": 1}
          ]
        }
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun client(token: String? = "tok"): ApolloClient =
        ApolloClient(token = token, baseUrl = server.url("/").toString())

    private fun binaryResponse(bytes: ByteArray, contentType: String): MockResponse =
        MockResponse.Builder()
            .code(200)
            .addHeader("Content-Type", contentType)
            .body(Buffer().write(bytes))
            .build()

    @Test
    fun getStoryMediaReturnsExactBytesAndChoosesVideoEndpoint() = runBlocking {
        server.enqueue(jsonResponse(stateJson))
        server.enqueue(binaryResponse(jpeg, "image/jpeg"))
        server.enqueue(jsonResponse(stateJson))
        server.enqueue(binaryResponse(mp4, "video/mp4"))
        server.enqueue(binaryResponse(jpeg, "image/jpeg"))
        server.enqueue(jsonResponse(stateJson))
        server.enqueue(binaryResponse(jpeg, "image/jpeg"))
        val client = client()

        val photo = client.getStoryMedia("photo")
        assertArrayEquals(jpeg, photo.data)
        assertEquals("image/jpeg", photo.contentType)
        assertEquals("jpg", photo.extension)

        val video = client.getStoryMedia("video")
        assertArrayEquals(mp4, video.data)
        assertEquals("video/mp4", video.contentType)
        assertEquals("mp4", video.extension)

        val thumb = client.getStoryMedia("video", GetStoryMediaOptions(thumbnailOnly = true))
        assertArrayEquals(jpeg, thumb.data)
        assertEquals("image/jpeg", thumb.contentType)
        assertEquals("jpg", thumb.extension)

        val encoded = client.getStoryMedia("a/b")
        assertArrayEquals(jpeg, encoded.data)

        val requests = ArrayList<mockwebserver3.RecordedRequest>()
        repeat(server.requestCount) { requests.add(server.takeRequest()) }
        val mediaCalls = requests.filter { it.url.encodedPath != "/state" }
        assertEquals(
            listOf("/stories/photo", "/stories/video/video", "/stories/video", "/stories/a%2Fb"),
            mediaCalls.map { it.url.encodedPath },
        )
        for (call in mediaCalls) {
            assertEquals("GET", call.method)
            assertEquals("Bearer tok", call.headers["Authorization"])
            val userAgent = call.headers["User-Agent"]
            assertTrue(userAgent.orEmpty().startsWith("okhttp/"))
            assertFalse(userAgent.orEmpty().startsWith("curl/"))
        }
    }

    @Test
    fun getStoryMediaDetectsGenericBinaryTypes() = runBlocking {
        val octetClient = client()
        server.enqueue(jsonResponse(stateJson))
        server.enqueue(binaryResponse(mp4, "application/octet-stream"))
        val video = octetClient.getStoryMedia("video")
        assertEquals("video/mp4", video.contentType)
        assertEquals("mp4", video.extension)

        server.enqueue(jsonResponse(stateJson))
        server.enqueue(binaryResponse(jpeg, "image/jpeg; charset=binary"))
        val photo = octetClient.getStoryMedia("photo")
        assertEquals("image/jpeg", photo.contentType)
        assertEquals("jpg", photo.extension)
    }

    @Test
    fun getStoryMediaReportsErrorsAndValidatesInputs() = runBlocking {
        val client = client()
        server.enqueue(jsonResponse(stateJson))
        server.enqueue(jsonResponse("""{"error":"Story not found."}""", code = 404))
        try {
            client.getStoryMedia("missing")
            fail("expected 404")
        } catch (e: ApolloApiException) {
            assertEquals(404, e.status)
            assertEquals("Story not found.", e.apiMessage)
        }

        val before = server.requestCount
        for (id in listOf("", " ", ".", "..")) {
            try {
                client.getStoryMedia(id)
                fail("expected validation for '$id'")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().contains("non-empty storyId"))
            }
        }
        assertEquals(before, server.requestCount)

        server.enqueue(jsonResponse(stateJson))
        server.enqueue(binaryResponse(ByteArray(0), "image/jpeg"))
        try {
            client.getStoryMedia("photo")
            fail("expected empty media")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("empty story media"))
        }

        server.enqueue(jsonResponse(stateJson))
        server.enqueue(binaryResponse("{}".toByteArray(), "application/json"))
        try {
            client.getStoryMedia("photo")
            fail("expected wrong content type")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("did not return story media"))
        }

        val noToken = client(token = null)
        val countBeforeNoToken = server.requestCount
        try {
            noToken.getStoryMedia("photo", GetStoryMediaOptions(thumbnailOnly = true))
            fail("expected missing token")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("session bearer token"))
        }
        assertEquals(countBeforeNoToken, server.requestCount)
    }
}
