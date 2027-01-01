package dev.blahaj.apollo.client

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class AuditFeaturesTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun client(): ApolloClient = ApolloClient(
        token = "test-session-token",
        baseUrl = server.url("/").toString().removeSuffix("/"),
    )

    @Test
    fun editEventSendsRequiredFieldsAndValidates() = runBlocking {
        val client = client()

        try {
            client.editEvent(
                EditEventOptions(
                    eventId = "ev-1",
                    revision = 2L,
                    title = "Brunch",
                    location = "Cafe",
                    date = 1800000000L,
                    visibility = "friends",
                ),
            )
            fail("expected visibility validation error")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("public"))
        }
        assertEquals(0, server.requestCount)

        server.enqueue(jsonResponse("""{"ok":true}"""))
        client.editEvent(
            EditEventOptions(
                eventId = "EV-1",
                revision = 3L,
                title = "Updated Brunch",
                location = "New Cafe",
                date = 1800000000L,
                visibility = "public",
                latitude = 51.5,
                longitude = -0.1,
                removePhoto = true,
                invitees = listOf("u1", "u2"),
                clientID = "cid-edit",
            ),
        )
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/events", req.target)
        val body = req.jsonObject()
        assertEquals("edit", body.stringField("action"))
        assertEquals("ev-1", body.stringField("event"))
        assertEquals(3.0, body.numberField("revision"))
        assertEquals("Updated Brunch", body.stringField("title"))
        assertEquals("New Cafe", body.stringField("location"))
        assertEquals(1800000000.0, body.numberField("date"))
        assertEquals("public", body.stringField("visibility"))
        assertEquals(51.5, body.numberField("latitude"))
        assertEquals(-0.1, body.numberField("longitude"))
        assertEquals(true, body.boolField("removePhoto"))
        assertEquals("cid-edit", body.stringField("clientID"))
        val invitees = (body["invitees"] as JsonArray).map { (it as JsonPrimitive).content }
        assertEquals(listOf("u1", "u2"), invitees)
    }

    @Test
    fun notificationsStatusOpenedAndClear() = runBlocking {
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        val client = client()

        client.setNotificationRead(42L, true)
        client.markNotificationOpened(42L)
        client.clearNotifications(99L)

        val r1 = server.takeRequest()
        assertEquals("POST", r1.method)
        assertEquals("/notifications/status", r1.target)
        assertEquals(42.0, r1.jsonObject().numberField("id"))
        assertEquals(true, r1.jsonObject().boolField("read"))

        val r2 = server.takeRequest()
        assertEquals("POST", r2.method)
        assertEquals("/notifications/opened", r2.target)
        assertEquals(42.0, r2.jsonObject().numberField("id"))

        val r3 = server.takeRequest()
        assertEquals("POST", r3.method)
        assertEquals("/notifications/clear", r3.target)
        assertEquals(99.0, r3.jsonObject().numberField("through"))

        try {
            client.setNotificationRead(0L, true)
            fail("expected id validation")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun storyVotePinAudienceAndReport() = runBlocking {
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        val client = client()

        client.voteStory("ST-1", 1)
        client.setStoryPinned("ST-1", true)
        client.setStoryAudience("ST-1", false)
        client.reportStory("ST-1", "Spam")

        val rVote = server.takeRequest()
        assertEquals("/stories/st-1", rVote.target)
        assertEquals(1.0, rVote.jsonObject().numberField("vote"))

        val rPin = server.takeRequest()
        assertEquals("pin", rPin.jsonObject().stringField("action"))
        assertEquals(true, rPin.jsonObject().boolField("pinned"))

        val rAud = server.takeRequest()
        assertEquals("audience", rAud.jsonObject().stringField("action"))
        assertEquals(false, rAud.jsonObject().boolField("public"))

        val rRep = server.takeRequest()
        assertEquals("POST", rRep.method)
        assertEquals("/stories/st-1", rRep.target)
        assertEquals("Spam", rRep.jsonObject().stringField("reason"))
        assertNull(rRep.jsonObject()["action"])

        try {
            client.voteStory("st-1", 2)
            fail("expected vote validation")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun reportsForMessageProfileAndEvent() = runBlocking {
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        val client = client()

        client.reportMessage(123L, "Harassment")
        client.reportProfile("USER-1", "Spam")
        client.reportEvent("EV-2", "Inappropriate content")

        val rMsg = server.takeRequest()
        assertEquals("POST", rMsg.method)
        assertEquals("/messages/123/report", rMsg.target)
        assertEquals("Harassment", rMsg.jsonObject().stringField("reason"))

        val rProf = server.takeRequest()
        assertEquals("POST", rProf.method)
        assertEquals("/profiles/user-1/report", rProf.target)
        assertEquals("Spam", rProf.jsonObject().stringField("reason"))

        val rEv = server.takeRequest()
        assertEquals("POST", rEv.method)
        assertEquals("/events/ev-2/report", rEv.target)
        assertEquals("Inappropriate content", rEv.jsonObject().stringField("reason"))
    }

    @Test
    fun sendMessageViewOnceSnapAndReplyToAndGifAndMutualExclusivity() = runBlocking {
        val client = client()

        // Mutually exclusive media check
        try {
            client.sendMessage("r-1", photoJpeg = byteArrayOf(1), snapJpeg = byteArrayOf(2))
            fail("expected mutual exclusivity error")
        } catch (_: IllegalArgumentException) {
        }

        // View-once snap sends base64 JPEG under "snap", NOT a boolean
        server.enqueue(jsonResponse("""{"seq":201}"""))
        val snapSeq = client.sendMessage("R-1", snapJpeg = byteArrayOf(9, 8, 7), clientId = "c-snap")
        assertEquals(201L, snapSeq)
        val snapReq = server.takeRequest()
        val snapBody = snapReq.jsonObject()
        assertEquals("CQgH", snapBody.stringField("snap"))
        assertNull(snapBody["photo"])
        assertEquals("", snapBody.stringField("text"))

        // GIF + replyTo + mentions
        server.enqueue(jsonResponse("""{"seq":202}"""))
        val gifSeq = client.sendMessage(
            "R-1",
            gifId = "noto:1f525",
            replyTo = 201L,
            mentions = listOf(UserMention(id = "u-1", username = "juni")),
            clientId = "c-gif",
        )
        assertEquals(202L, gifSeq)
        val gifReq = server.takeRequest()
        val gifBody = gifReq.jsonObject()
        assertEquals("noto:1f525", gifBody.stringField("gifID"))
        assertEquals(201.0, gifBody.numberField("replyTo"))
        assertNull(gifBody["reply"])
        val mentions = gifBody["mentions"] as JsonArray
        assertEquals(1, mentions.size)
    }

    @Test
    fun aViewOncePhotoInsideJsonIsNotLost() = runBlocking {
        val wrapped = ByteArray(300) { it.toByte() }
        server.enqueue(jsonResponse("""{"ok":true,"id":"m1","photo":"${java.util.Base64.getEncoder().encodeToString(wrapped)}"}"""))
        assertArrayEquals(wrapped, client().openViewOncePhoto(3326L).data)
    }

    @Test
    fun chatPhotoDownloadViewOnceOpenAndReceipts() = runBlocking {
        val jpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "image/jpeg")
                .body(Buffer().write(jpegBytes))
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "image/jpeg")
                .body(Buffer().write(jpegBytes))
                .build(),
        )
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        val client = client()

        val photo = client.getMessagePhoto(3324L)
        assertEquals("image/jpeg", photo.contentType)
        assertArrayEquals(jpegBytes, photo.data)
        val rPhoto = server.takeRequest()
        assertEquals("GET", rPhoto.method)
        assertEquals("/messages/3324/photo", rPhoto.target)

        val opened = client.openViewOncePhoto(3325L)
        assertEquals("image/jpeg", opened.contentType)
        assertArrayEquals(jpegBytes, opened.data)
        val rOpen = server.takeRequest()
        assertEquals("POST", rOpen.method)
        assertEquals("/messages/3325/open", rOpen.target)
        assertEquals("no-store", rOpen.headers["Cache-Control"])
        assertEquals("application/json", rOpen.headers["Accept"])
        assertEquals("application/json", rOpen.headers["Content-Type"])
        assertEquals(0, rOpen.jsonObject().size)

        client.sendDeliveryReceipts(listOf(10L, 11L))
        val rDel = server.takeRequest()
        assertEquals("POST", rDel.method)
        assertEquals("/chat/delivery", rDel.target)
        assertEquals(listOf("10", "11"), (rDel.jsonObject()["messages"] as JsonArray).map { (it as JsonPrimitive).content })

        client.sendReadReceipts("ROOM-1", listOf(11L))
        val rRead = server.takeRequest()
        assertEquals("POST", rRead.method)
        assertEquals("/rooms/room-1/viewed", rRead.target)
        assertEquals(listOf("11"), (rRead.jsonObject()["messages"] as JsonArray).map { (it as JsonPrimitive).content })
    }

    @Test
    fun unfriendBlastMusicPhoneAndAccountRoutes() = runBlocking {
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"clips":[]}"""))
        server.enqueue(jsonResponse("""{"available":false,"verified":false}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"matches":[],"people":[]}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        val client = client()

        client.removeFriend("FRIEND-1")
        val rUnfriend = server.takeRequest()
        assertEquals("POST", rUnfriend.method)
        assertEquals("/links", rUnfriend.target)
        assertEquals("friend-1", rUnfriend.jsonObject().stringField("user"))
        assertEquals("remove", rUnfriend.jsonObject().stringField("action"))

        client.sendBlast("Hey everyone!", listOf("U-1", "U-2"), id = "blast-1")
        val rBlast = server.takeRequest()
        assertEquals("POST", rBlast.method)
        assertEquals("/blasts", rBlast.target)
        assertEquals("blast-1", rBlast.jsonObject().stringField("id"))
        assertEquals("Hey everyone!", rBlast.jsonObject().stringField("text"))
        assertEquals(listOf("u-1", "u-2"), (rBlast.jsonObject()["recipientIDs"] as JsonArray).map { (it as JsonPrimitive).content })

        client.browseMusic()
        val rMusic = server.takeRequest()
        assertEquals("POST", rMusic.method)
        assertEquals("/music", rMusic.target)
        assertEquals("browse", rMusic.jsonObject().stringField("action"))

        val phone = client.getPhoneStatus()
        assertFalse(phone.available)
        assertFalse(phone.verified)
        val rPhone = server.takeRequest()
        assertEquals("GET", rPhone.method)
        assertEquals("/phone", rPhone.target)

        client.startPhoneVerification("+447700900000")
        val rStart = server.takeRequest()
        assertEquals("/phone/start", rStart.target)
        assertEquals("+447700900000", rStart.jsonObject().stringField("number"))

        client.checkPhoneVerification("+447700900000", "123456")
        val rCheck = server.takeRequest()
        assertEquals("/phone/check", rCheck.target)
        assertEquals("123456", rCheck.jsonObject().stringField("code"))

        val matched = client.matchPhoneHashes(listOf("deadbeef"))
        assertTrue(matched.matches.isEmpty())
        val rMatch = server.takeRequest()
        assertEquals("/phone/match", rMatch.target)

        client.removePhoneNumber()
        val rRemovePhone = server.takeRequest()
        assertEquals("/phone/remove", rRemovePhone.target)

        client.logout()
        val rLogout = server.takeRequest()
        assertEquals("POST", rLogout.method)
        assertEquals("/logout", rLogout.target)

        client.deleteAccount()
        val rDelete = server.takeRequest()
        assertEquals("DELETE", rDelete.method)
        assertEquals("/me", rDelete.target)
    }

    @Test
    fun gifSearchSupportsNotoOfflineAndGiphyWithKey() = runBlocking {
        val notoFire = searchGifs(query = "fire")
        assertEquals(1, notoFire.size)
        assertEquals("noto:1f525", notoFire.first().id)
        assertEquals(GifSource.NOTO, notoFire.first().source)
        assertEquals("https://fonts.gstatic.com/s/e/notoemoji/latest/1f525/512.gif", notoFire.first().url)

        server.enqueue(
            jsonResponse(
                """{"data":[{"id":"abc123","title":"Cat","images":{"fixed_width":{"url":"https://img/small.gif"},"original":{"url":"https://img/orig.gif"}}}]}""",
            ),
        )
        val giphyResults = searchGifs(
            query = "cat",
            apiKey = "user-key",
            limit = 5,
            giphyBaseUrl = server.url("/").toString().removeSuffix("/"),
        )
        assertEquals(1, giphyResults.size)
        assertEquals("abc123", giphyResults.first().id)
        assertEquals(GifSource.GIPHY, giphyResults.first().source)
        val req = server.takeRequest()
        assertTrue(req.target.orEmpty().startsWith("/v1/gifs/search?"))
        assertTrue(req.target.orEmpty().contains("api_key=user-key"))
        assertTrue(req.target.orEmpty().contains("q=cat"))
    }
}
