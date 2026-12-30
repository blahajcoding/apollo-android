package dev.blahaj.apollo.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SettingsTest {
    private val server = MockWebServer()
    private var privacy: String? = """{"age":"everyone","bio":"everyone","friendCount":"everyone","messages":"friends"}"""
    private var chat = """{"typing":true,"receipts":true}"""
    private var refuse = false
    private val posts = mutableListOf<Pair<String?, JsonElement>>()

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = synchronized(posts) {
                if (request.target == "/state") {
                    val fields = listOfNotNull(privacy?.let { "\"profilePrivacy\":$it" }, "\"chatActivity\":$chat")
                    return jsonResponse("{${fields.joinToString()}}", headers = mapOf("ETag" to "\"e\""))
                }
                if (refuse) return jsonResponse("""{"error":"Check the profile privacy settings."}""", code = 400)
                val body = request.bodyText()
                posts += request.target to ApolloJson.parseToJsonElement(body)
                when (request.target) {
                    "/me/privacy" -> jsonResponse("""{"profilePrivacy":$body}""").also { privacy = body }
                    "/me/chat" -> jsonResponse("""{"chatActivity":$body}""").also { chat = body }
                    "/me/blasts" -> jsonResponse(body)
                    else -> error("unexpected ${request.target}")
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun client() = ApolloClient(token = "tok", baseUrl = server.url("/").toString())

    @Test
    fun changesStartFromWhatTheServerHasAndAreSentWhole() = runBlocking {
        val client = client()
        client.pollState()
        privacy = """{"age":"everyone","bio":"everyone","friendCount":"friends","messages":"friends"}"""
        assertEquals(ProfilePrivacy("everyone", "nobody", "friends", "friends"), client.setPrivacy(bio = "nobody"))
        assertEquals(
            "/me/privacy" to ApolloJson.parseToJsonElement("""{"age":"everyone","bio":"nobody","friendCount":"friends","messages":"friends"}"""),
            posts.single(),
        )
        assertEquals(ChatActivity(typing = true, receipts = false), client.setChatActivity(receipts = false))
        assertEquals("/me/chat" to ApolloJson.parseToJsonElement("""{"typing":true,"receipts":false}"""), posts.last())
        assertEquals(true, client.setBlastsMuted(true))
        assertEquals("/me/blasts" to ApolloJson.parseToJsonElement("""{"muted":true}"""), posts.last())
    }

    @Test
    fun changesMadeAtOnceDontUndoEachOther() = runBlocking {
        val client = client()
        withContext(Dispatchers.IO) {
            listOf(
                async { client.setPrivacy(age = "nobody") },
                async { client.setPrivacy(messages = "nobody") },
                async { client.setPrivacy(bio = "friends") },
            ).awaitAll()
        }
        assertEquals(
            ApolloJson.parseToJsonElement("""{"age":"nobody","bio":"friends","friendCount":"everyone","messages":"nobody"}"""),
            ApolloJson.parseToJsonElement(privacy!!),
        )
    }

    @Test
    fun readingTheSettingsDoesntHideTheUpdateFromWhoeverPolls() = runBlocking {
        val client = client()
        client.setPrivacy(age = "friends")
        assertEquals(null, client.getCachedEtag())
        assertEquals(null, client.getCachedState())
    }

    @Test
    fun nothingIsSentWithoutKnowingTheOtherSettings() = runBlocking {
        val client = client()
        assertTrue(runCatching { client.setPrivacy(age = "private") }.exceptionOrNull() is IllegalArgumentException)
        privacy = null
        assertTrue(runCatching { client.setPrivacy(age = "nobody") }.exceptionOrNull() is IllegalStateException)
        assertTrue(posts.isEmpty())
        privacy = """{"age":"everyone","bio":"everyone","friendCount":"everyone","messages":"friends"}"""
        refuse = true
        val error = runCatching { client.setPrivacy(age = "nobody") }.exceptionOrNull() as ApolloApiException
        assertEquals("Check the profile privacy settings.", error.apiMessage)
        refuse = false
        assertEquals("nobody", client.setPrivacy(age = "nobody").age)
    }
}
