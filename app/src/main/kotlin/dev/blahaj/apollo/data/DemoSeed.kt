package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.BlastStatus
import dev.blahaj.apollo.client.ChatActivity
import dev.blahaj.apollo.client.DiscoverPerson
import dev.blahaj.apollo.client.Going
import dev.blahaj.apollo.client.GroupDetails
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.MessageQuote
import dev.blahaj.apollo.client.MessageReaction
import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.client.NotificationItem
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.ProfilePrivacy
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryCard
import dev.blahaj.apollo.client.StoryPoll
import dev.blahaj.apollo.client.StoryViewer
import dev.blahaj.apollo.client.UserProfile

internal data class DemoSeed(
    val me: UserProfile,
    val state: AppState,
    val bios: Map<String, String>,
    val suggestions: List<UserProfile>,
    val viewers: Map<String, List<StoryViewer>>,
    val pinned: Map<String, Set<String>>,
)

internal fun buildDemoSeed(now: Long): DemoSeed {
    val me = UserProfile(
        id = "user-me",
        name = "Avery Quinn",
        username = "averyq",
        age = 27,
        birthday = "1999-04-12",
        revision = "1",
        lastSeen = ApolloTime(now),
        canMessage = true,
    )

    val mina = UserProfile("user-mina", "Mina Okafor", "minao", 26, "2000-02-08", "1", ApolloTime(now - 60), canMessage = true)
    val theo = UserProfile("user-theo", "Theo Lindqvist", "theol", 29, "1997-09-21", "1", ApolloTime(now - 120), canMessage = true)
    val rafi = UserProfile("user-rafi", "Rafi Haddad", "rafi.h", 25, "2001-06-30", "1", ApolloTime(now - 8_000), canMessage = true)
    val suki = UserProfile("user-suki", "Suki Tan", "sukitan", 24, "2002-11-03", "1", ApolloTime(now - 2_000), canMessage = true)
    val jonas = UserProfile("user-jonas", "Jonas Weber", "jweber", 31, "1995-01-17", "1", ApolloTime(now - 200), canMessage = true)
    val ines = UserProfile("user-ines", "Ines Prado", "inesp", 28, "1998-07-25", "1", ApolloTime(now - 30_000), canMessage = true)
    val priya = UserProfile("user-priya", "Priya Nair", "priyan", 30, "1996-03-14", "1", ApolloTime(now - 12_000), canMessage = true)
    val mateo = UserProfile("user-mateo", "Mateo Silva", "mateos", 27, "1999-10-09", "1", ApolloTime(now - 50_000), canMessage = true)
    val friends = listOf(mina, theo, rafi, suki, jonas, ines, priya, mateo)

    val zara = UserProfile("user-zara", "Zara Mensah", "zaram", 25, revision = "1", lastSeen = ApolloTime(now - 900))
    val lukas = UserProfile("user-lukas", "Lukas Berg", "lukasb", 30, revision = "1", lastSeen = ApolloTime(now - 4_000))
    val amara = UserProfile("user-amara", "Amara Osei", "amarao", 26, revision = "1", lastSeen = ApolloTime(now - 7_000))
    val kenji = UserProfile("user-kenji", "Kenji Watanabe", "kenjiw", 28, revision = "1", lastSeen = ApolloTime(now - 10_000))
    val noor = UserProfile("user-noor", "Noor Aziz", "noora", 29, revision = "1", lastSeen = ApolloTime(now - 20_000), canMessage = true)
    val elena = UserProfile("user-elena", "Elena Rossi", "elenar", 27, revision = "1", lastSeen = ApolloTime(now - 60_000))

    val suggestions = listOf(
        UserProfile("user-tariq", "Tariq Hassan", "tariqh", 27, revision = "1"),
        UserProfile("user-freya", "Freya Nilsen", "freyan", 26, revision = "1"),
        UserProfile("user-diego", "Diego Marin", "diegom", 30, revision = "1"),
        UserProfile("user-hana", "Hana Sato", "hanas", 24, revision = "1"),
        UserProfile("user-owen", "Owen Clarke", "owenc", 31, revision = "1"),
        UserProfile("user-leila", "Leila Karimi", "leilak", 28, revision = "1"),
    )

    var seq = 1L
    fun msg(
        sender: String,
        minutesAgo: Long,
        text: String? = null,
        image: String? = null,
        gifId: String? = null,
        voice: Double? = null,
        video: Double? = null,
        snap: Boolean? = null,
        reactions: List<MessageReaction> = emptyList(),
        reply: MessageQuote? = null,
        unsent: Boolean = false,
        storyCard: StoryCard? = null,
    ) = Message(
        seq = seq++,
        sender = sender,
        text = text,
        sent = true,
        created = ApolloTime(now - minutesAgo * 60),
        image = image,
        gifID = gifId,
        voiceDuration = voice,
        videoDuration = video,
        snap = snap,
        reactions = reactions,
        reply = reply,
        unsent = if (unsent) true else null,
        storyCard = storyCard,
    )

    fun dmMessages(other: UserProfile, unread: Int, lastMinutesAgo: Long, builder: () -> List<Message>): Room {
        val messages = builder().sortedBy { it.created.epochSeconds }
        return Room(
            id = "room-" + other.id.removePrefix("user-"),
            members = listOf(PersonRef(other.id, other)),
            unread = unread > 0,
            messages = messages,
            canSend = true,
            revision = 1,
            hasEarlier = false,
        )
    }

    val coffeeQuestion = msg("user-me", 240, "Coffee tomorrow?")
    val replyQuote = MessageQuote(seq = coffeeQuestion.seq, sender = "user-me", text = coffeeQuestion.text)
    val theoMessages = listOf(
        coffeeQuestion,
        msg("user-theo", 200, "Yes! 10 at the usual place.", reply = replyQuote),
        msg("user-theo", 60, "I'll be there a bit early."),
    )

    val minaMessages = listOf(
        msg("user-mina", 190, "Did you see the new exhibition?"),
        msg("user-me", 180, "Not yet. Going on Saturday."),
        msg("user-mina", 30, "Want to come along? I have a spare ticket."),
        msg(
            "user-mina", 12, "Also, bring the tote bag if you can.",
            reactions = listOf(MessageReaction("👍", 1, true), MessageReaction("❤️", 2, false)),
        ),
    )

    val rafiMessages = listOf(
        msg("user-me", 34, "Did the bass arrive?"),
        msg("user-rafi", 31, "Not yet, tracking says tomorrow."),
        msg("user-rafi", 25, null, unsent = true),
    )

    val sukiMessages = listOf(
        msg("user-suki", 420, "Found the dumpling place!"),
        msg("user-me", 410, "Adding it to the list."),
        msg("user-suki", 45, null, image = "demo-photo"),
        msg("user-suki", 44, "Look at these!"),
    )

    val jonasMessages = listOf(
        msg("user-jonas", 380, "Trail route for Sunday is ready."),
        msg("user-me", 370, "How long is it?"),
        msg("user-jonas", 360, "About 12k, mostly flat."),
        msg(
            "user-jonas", 97, "Invited you to collaborate on a story",
            storyCard = StoryCard("tag", "story-jonas-1", "pending", "public", now + 16 * 3600),
        ),
        msg("user-me", 95, "See you at 7."),
    )

    val inesMessages = listOf(
        msg("user-ines", 160, "That soup recipe was great."),
        msg("user-me", 130, "Thanks for the recipe!"),
    )

    val priyaMessages = listOf(
        msg("user-me", 540, "Shared a story", storyCard = StoryCard("share", "story-me-1", "sent", "public", now + 20 * 3600)),
        msg("user-priya", 530, "Shared a story", storyCard = StoryCard("share")),
        msg("user-me", 525, "Where was this?", storyCard = StoryCard("reply", "story-priya-1", audience = "public", expires = now + 16 * 3600)),
        msg("user-priya", 520, "Slides are almost done."),
        msg("user-priya", 500, "Sending the slides tonight."),
    )

    val mateoMessages = listOf(
        msg("user-mateo", 640, "Match starts at eight."),
        msg("user-me", 600, "Go team!"),
    )

    val noorMessages = listOf(
        msg("user-noor", 720, "Thanks for reaching out!"),
        msg("user-me", 690, "Good to reconnect."),
    )

    val groupMessages = listOf(
        msg("user-mina", 120, "Saturday hike still on?"),
        msg("user-me", 118, "I'm in. What time?"),
        msg("user-jonas", 110, "Let's meet at 9 at the trailhead."),
        msg(
            "user-theo", 35, "I'll bring snacks.",
            reactions = listOf(MessageReaction("🔥", 2, false)),
        ),
        msg("user-suki", 8, "Weather looks clear too."),
    )

    val rooms = listOf(
        dmMessages(mina, 2, 12) { minaMessages },
        dmMessages(theo, 1, 60) { theoMessages },
        dmMessages(rafi, 0, 25) { rafiMessages },
        dmMessages(suki, 0, 44) { sukiMessages },
        dmMessages(jonas, 0, 95) { jonasMessages },
        dmMessages(ines, 0, 130) { inesMessages },
        dmMessages(priya, 0, 500) { priyaMessages },
        dmMessages(mateo, 0, 600) { mateoMessages },
        Room(
            id = "room-group-weekend",
            members = listOf(
                PersonRef(mina.id, mina),
                PersonRef(theo.id, theo),
                PersonRef(suki.id, suki),
                PersonRef(jonas.id, jonas),
            ),
            unread = true,
            messages = groupMessages.sortedBy { it.created.epochSeconds },
            canSend = true,
            group = GroupDetails(creator = me.id, name = "Weekend Crew", revision = 1, isPublic = false),
            revision = 1,
            hasEarlier = false,
        ),
        dmMessages(noor, 0, 690) { noorMessages },
    ).sortedByDescending { room -> room.messages.maxOfOrNull { it.created.epochSeconds } ?: 0L }

    val stories = listOf(
        Story(
            id = "story-me-1",
            author = me.id,
            text = "Chasing light after the rain.",
            score = 9,
            vote = 0,
            public = true,
            created = ApolloTime(now - 3600),
            viewed = true,
            viewCount = 14,
            otherUpvotes = 9,
        ),
        Story(
            id = "story-mina-1",
            author = mina.id,
            text = "Slow morning, good coffee.",
            score = 4,
            vote = 0,
            public = false,
            created = ApolloTime(now - 5 * 3600),
            viewed = false,
            viewCount = 18,
        ),
        Story(
            id = "story-jonas-1",
            author = jonas.id,
            text = "Trail run before work. Fog everywhere.",
            score = 12,
            vote = 0,
            public = true,
            created = ApolloTime(now - 8 * 3600),
            viewed = true,
            viewCount = 40,
        ),
        Story(
            id = "story-suki-poll",
            author = suki.id,
            text = "Help me pick dinner",
            score = 2,
            vote = 0,
            public = false,
            created = ApolloTime(now - 3 * 3600),
            viewed = false,
            viewCount = 9,
            poll = StoryPoll(
                question = "Dinner tonight?",
                options = listOf("Ramen", "Tacos", "Curry"),
                x = 0.5,
                y = 0.55,
                scale = 1.0,
                rotation = 0.0,
                aspect = 0.75,
                counts = listOf(4, 2, 1),
            ),
        ),
        Story(
            id = "story-theo-poll",
            author = theo.id,
            text = "Weekend plan?",
            score = 5,
            vote = 0,
            public = true,
            created = ApolloTime(now - 6 * 3600),
            viewed = true,
            viewCount = 22,
            poll = StoryPoll(
                question = "Which day works?",
                options = listOf("Saturday", "Sunday"),
                x = 0.5,
                y = 0.5,
                scale = 1.0,
                rotation = 0.0,
                aspect = 0.75,
                counts = listOf(3, 3),
            ),
        ),
        Story(
            id = "story-ines-song",
            author = ines.id,
            text = "On repeat all week.",
            score = 7,
            vote = 0,
            public = false,
            created = ApolloTime(now - 10 * 3600),
            viewed = true,
            viewCount = 31,
            songLink = "apple:us:1468058171",
        ),
        Story(
            id = "story-priya-1",
            author = priya.id,
            text = "Tiny desk, big ideas.",
            score = 3,
            vote = 0,
            public = true,
            created = ApolloTime(now - 12 * 3600),
            viewed = true,
            viewCount = 12,
        ),
    )

    val notes = listOf(
        Note("note-me", me.id, "Packing for the weekend trip", now + 23 * 3600, 2, 0),
        Note("note-mina", mina.id, "Tea at five? Bring the good cups.", now + 20 * 3600, 5, 0),
        Note("note-theo", theo.id, "Sourdough starter is finally alive.", now + 18 * 3600, 3, 0),
        Note("note-suki", suki.id, "New dumpling spot on 5th. Worth the queue.", now + 16 * 3600, 7, 0),
        Note("note-rafi", rafi.id, "Looking for a bassist, ping me.", now + 21 * 3600, 1, 0),
        Note("note-ines", ines.id, "Rooftop sunset was unreal.", now + 15 * 3600, 4, 0),
    )

    fun ref(profile: UserProfile): PersonRef = PersonRef(profile.id, profile)

    val events = listOf(
        MeetupEvent(
            id = "event-1",
            title = "Rooftop picnic",
            location = "Southbank rooftop garden",
            date = ApolloTime(now + 8 * 3600),
            going = Going(4, true),
            host = ref(mina),
            attendees = listOf(ref(me), ref(mina), ref(theo), ref(suki)),
            visibility = "public",
            revision = 1,
            coverRevision = 1,
            latitude = 51.5069,
            longitude = -0.1160,
        ),
        MeetupEvent(
            id = "event-2",
            title = "Board game night",
            location = "Theo's flat",
            date = ApolloTime(now + 30 * 3600),
            going = Going(3, false),
            host = ref(theo),
            attendees = listOf(ref(theo), ref(jonas), ref(rafi)),
            visibility = "friends",
            invitees = listOf(ref(me)),
            invited = true,
            revision = 1,
            coverRevision = 1,
        ),
        MeetupEvent(
            id = "event-3",
            title = "Pottery class",
            location = "Clay Room, Eastside",
            date = ApolloTime(now + 52 * 3600),
            going = Going(2, false),
            host = ref(suki),
            attendees = listOf(ref(suki), ref(ines)),
            visibility = "public",
            revision = 1,
            coverRevision = 1,
        ),
        MeetupEvent(
            id = "event-4",
            title = "Morning run by the canal",
            location = "Canal bridge",
            date = ApolloTime(now + 3 * 86_400L + 9 * 3600),
            going = Going(3, true),
            host = ref(jonas),
            attendees = listOf(ref(me), ref(jonas), ref(mateo)),
            visibility = "public",
            revision = 1,
            coverRevision = 1,
            latitude = 51.5155,
            longitude = -0.0724,
        ),
        MeetupEvent(
            id = "event-5",
            title = "Book swap evening",
            location = "Corner library",
            date = ApolloTime(now + 5 * 86_400L + 18 * 3600),
            going = Going(3, false),
            host = ref(priya),
            attendees = listOf(ref(priya), ref(ines), ref(mina)),
            visibility = "friends",
            revision = 1,
            coverRevision = 1,
        ),
        MeetupEvent(
            id = "event-6",
            title = "Sunset photo walk",
            location = "Old harbour steps",
            date = ApolloTime(now + 6 * 86_400L + 19 * 3600),
            going = Going(4, true),
            host = ref(me),
            attendees = listOf(ref(me), ref(mina), ref(rafi), ref(suki)),
            visibility = "public",
            revision = 1,
            coverRevision = 1,
            latitude = 51.5057,
            longitude = -0.1200,
        ),
        MeetupEvent(
            id = "event-7",
            title = "Soup supper",
            location = "Mateo's kitchen",
            date = ApolloTime(now + 8 * 86_400L + 19 * 3600),
            going = Going(2, true),
            host = ref(mateo),
            attendees = listOf(ref(mateo), ref(me)),
            visibility = "private",
            invitees = listOf(ref(me)),
            invited = true,
            revision = 1,
            coverRevision = 1,
        ),
        MeetupEvent(
            id = "event-8",
            title = "Trivia at the corner cafe",
            location = "Corner cafe on Elm",
            date = ApolloTime(now + 9 * 86_400L + 19 * 3600),
            going = Going(4, false),
            host = ref(rafi),
            attendees = listOf(ref(rafi), ref(theo), ref(jonas), ref(mina)),
            visibility = "friends",
            revision = 1,
            coverRevision = 1,
        ),
    )

    val notifications = listOf(
        NotificationItem(
            id = "notif-1", kind = "reaction", actor = ref(mina), name = mina.name,
            created = ApolloTime(now - 60), seen = false, roomID = "room-mina", seq = minaMessages.last().seq,
            preview = minaMessages.last().text,
        ),
        NotificationItem(
            id = "notif-2", kind = "friend_request", actor = ref(zara), name = zara.name,
            created = ApolloTime(now - 300), seen = false,
        ),
        NotificationItem(
            id = "notif-3", kind = "event_invite", actor = ref(mateo), name = mateo.name,
            created = ApolloTime(now - 900), seen = false, eventID = "event-7",
            eventTitle = "Soup supper", invited = true,
        ),
        NotificationItem(
            id = "notif-4", kind = "reply", actor = ref(theo), name = theo.name,
            created = ApolloTime(now - 3_600), seen = true, roomID = "room-theo", seq = theoMessages[1].seq,
            preview = theoMessages[1].text,
        ),
        NotificationItem(
            id = "notif-5", kind = "story_view", actor = ref(suki), name = suki.name,
            created = ApolloTime(now - 5_400), seen = true, preview = "Suki viewed your story",
        ),
        NotificationItem(
            id = "notif-6", kind = "note_vote", actor = ref(ines), name = ines.name,
            created = ApolloTime(now - 7_200), seen = true, preview = "Ines upvoted your note",
        ),
        NotificationItem(
            id = "notif-7", kind = "mention", actor = ref(jonas), name = jonas.name,
            created = ApolloTime(now - 9_000), seen = true, roomID = "room-group-weekend", seq = groupMessages[2].seq,
            preview = groupMessages[2].text,
        ),
        NotificationItem(
            id = "notif-8", kind = "event_rsvp", actor = ref(priya), name = priya.name,
            created = ApolloTime(now - 12_000), seen = true, eventID = "event-5",
            eventTitle = "Book swap evening", responseCount = 3,
        ),
        NotificationItem(
            id = "notif-9", kind = "friend_request", actor = ref(lukas), name = lukas.name,
            created = ApolloTime(now - 15_000), seen = true,
        ),
        NotificationItem(
            id = "notif-10", kind = "reaction", actor = ref(suki), name = suki.name,
            created = ApolloTime(now - 20_000), seen = true, roomID = "room-suki", seq = sukiMessages.last().seq,
            preview = sukiMessages.last().text,
        ),
    )

    val viewers = mapOf(
        "story-me-1" to listOf(
            StoryViewer(mina, ApolloTime(now - 3_000)),
            StoryViewer(theo, ApolloTime(now - 2_500)),
            StoryViewer(suki, ApolloTime(now - 1_800)),
        ),
    )

    val bios = mapOf(
        me.id to "Weekend wanderer. Coffee first, plans later.",
        mina.id to "Museums, markets and long walks.",
        theo.id to "Bread, board games and bad puns.",
        rafi.id to "Bass player looking for a band.",
        suki.id to "Always hunting for the best noodles.",
        jonas.id to "Runs before sunrise. Hikes after.",
        ines.id to "Recipes and rooftop photos.",
        priya.id to "Designer, reader, library regular.",
        mateo.id to "Cooks for friends, watches every match.",
    )

    val state = AppState(
        friends = friends,
        incoming = listOf(zara, lukas, amara, kenji),
        outgoing = listOf(noor, elena),
        blocked = emptyList(),
        stories = stories,
        notes = notes,
        rooms = rooms,
        notifications = notifications,
        unseenNotifications = notifications.count { !it.seen },
        events = events,
        blast = BlastStatus(nextAvailable = ApolloTime(now + 6 * 3600), muted = false),
        profilePrivacy = ProfilePrivacy(age = "friends", bio = "everyone", friendCount = "friends", messages = "friends"),
        chatActivity = ChatActivity(typing = true, receipts = true),
        role = "member",
        canCancelEvents = true,
        canRetryStories = true,
        receiptRoutes = true,
        canReportMessages = true,
        canReportProfiles = true,
        canReportEvents = true,
        storyCards = true,
        chatVideos = false,
        groupDetails = true,
        publicGroups = true,
        messageControls = true,
        musicEnabled = true,
    )

    return DemoSeed(
        me = me,
        state = state,
        bios = bios,
        suggestions = suggestions,
        viewers = viewers,
        pinned = mapOf(me.id to setOf("story-me-1")),
    )
}
