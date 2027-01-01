package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.data.remote.Samples.DAY
import io.github.heartsantor.mytube.data.remote.Samples.now
import io.github.heartsantor.mytube.model.ChatMessage
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.DashManifest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Everything around one video: the streams, the page, comments, chat and subtitles. */
class WatchTest {
    private val id = "UuPoIBXOttw"

    @Test
    fun `extras of the page`() {
        val extras = WatchExtras.parse(Samples.json("next.json"), now)
        assertEquals(3, extras.heatMap.size)
        assertTrue(extras.heatMap.all { it.durationMs > 0 && it.score in 0f..1f })
        assertNotNull(extras.mostReplayedMs)
        assertEquals(listOf("Red Light" to 0L, "Honeycomb" to 240_000L, "Tug Of War" to 460_000L), extras.autoChapters.map { it.title to it.startMs })
        assertEquals(669_000L, extras.commentCount)
        assertEquals(listOf("v:Wdjh81uH6FU", "v:GJCMYGD3Spk"), extras.related.map { it.key })
        assertEquals(listOf("IlgRmnusxWA", "IOuN_cbkzDI"), extras.relatedShorts.map { it.id })
        // Not the token of the comments, which comes later in the answer.
        assertTrue(extras.moreRelated!!.startsWith("token"))
        assertEquals(2, extras.endScreen.size)
        assertNull(extras.chatReplay)
    }

    @Test
    fun `chat is only offered as a replay when the stream has ended`() {
        fun token(isReplay: Boolean) = WatchExtras.parse(
            Json.parseToJsonElement(
                """{"contents":{"twoColumnWatchNextResults":{"conversationBar":{"liveChatRenderer":{"isReplay":$isReplay,
                "continuations":[{"reloadContinuationData":{"continuation":"chat"}}]}}}}}""",
            ),
        ).chatReplay
        assertEquals("chat", token(isReplay = true))
        assertNull(token(isReplay = false))
    }

    @Test
    fun `an unexpected page has no extras`() {
        listOf("{}", "[]", """{"contents":1,"engagementPanels":{},"frameworkUpdates":[{"macroMarkersListEntity":{}}]}""")
            .forEach { assertEquals(WatchExtras(), WatchExtras.parse(Json.parseToJsonElement(it))) }
    }

    @Test
    fun `streams from the player answer`() {
        val streams = PlayerResponse(Samples.text("player.json"), id, "abc").streams(now)!!
        assertEquals(466L, streams.durationSec)
        assertFalse(streams.isLive)
        assertEquals(now + 21_540_000, streams.expiresAt)
        assertEquals(listOf("313", "137", "399"), streams.video.map { it.id })
        val video = streams.video[1]
        assertEquals("video/mp4" to "avc1.640028", video.mimeType to video.codec)
        assertEquals(Triple(1920, 960, 30), Triple(video.width, video.height, video.fps))
        assertEquals(0..738 to 739..1814, video.initRange to video.indexRange)
        assertTrue(video.url.endsWith("&cpn=abc"))
        // Without the copy of the sound that is only evened out.
        assertEquals(listOf("140-ja.3", "140-en.4"), streams.audio.map { it.id })
        assertEquals(listOf("dub", "main"), streams.audio.map { it.role })
        assertEquals("ja" to "Japanese", streams.audio[0].language to streams.audio[0].label)
        assertEquals(listOf("English", "English (auto)", "日本語"), streams.subtitles.map { it.label })
        assertTrue(streams.subtitles.all { it.url.endsWith("&fmt=ttml") && "srv3" !in it.url })
        val manifest = DashManifest.build(streams.video, streams.audio, streams.subtitles, streams.durationSec)
        assertTrue("av01.0.08M.08" in manifest)
    }

    @Test
    fun `live stream only needs its playlist`() {
        val body = Samples.text("player.json").replace(""""status":"OK"""", """"status":"OK","liveStreamability":{}""")
        val streams = PlayerResponse(body, id, "abc").streams(now)!!
        assertTrue(streams.isLive && streams.video.isEmpty())
        assertTrue(streams.hlsUrl!!.startsWith("https://manifest."))
    }

    @Test
    fun `leaves everything unusual to the library`() {
        val body = Samples.text("player.json")
        fun streams(change: (String) -> String) = PlayerResponse(change(body), id, "abc").streams(now)
        assertNull(streams { it.replace(""""status":"OK"""", """"status":"LOGIN_REQUIRED"""") })
        assertNull(streams { it.replaceFirst("&itag=137", "&itag=137&n=puzzle") })
        assertNull(streams { it.replaceFirst(""""url":"https://rr1""", """"signatureCipher":"s=1&url=https://rr1""") })
        assertNull(streams { it.replace("expiresInSeconds", "other") })
        assertNull(streams { it.replace("audio/", "other/") })
        assertNull(streams { it.replace(""""lengthSeconds":"466"""", """"lengthSeconds":"0"""") })
        assertNull(PlayerResponse(body, "anotherVideo", "abc").streams(now))
        assertNull(PlayerResponse(body, id, cpn = null).streams(now))
        assertNull(PlayerResponse("{}", id, "abc").streams(now))
    }

    @Test
    fun comments() {
        val page = Comments(Samples.json("comments.json"), now)
        assertEquals(4_372L, page.count)
        assertFalse(page.disabled)
        assertTrue(page.next!!.startsWith("token"))
        val (pinned, hearted, edited, last) = page.threads.map { it.comment }
        assertTrue(pinned.pinned && pinned.byUploader && pinned.verified && pinned.creatorReplied)
        assertEquals("848" to 192, pinned.likes to pinned.replyCount)
        assertTrue(hearted.hearted && !hearted.pinned && !hearted.byUploader)
        assertEquals("Comment 1<br>second line", hearted.textHtml)
        assertEquals("@viewer1" to "UC0000000000000000000001", hearted.author to hearted.authorId)
        assertTrue(edited.edited && !edited.creatorReplied)
        assertEquals("1 day ago" to now - DAY, edited.publishedText to edited.publishedAt)
        assertEquals(0, last.replyCount)
        assertEquals(listOf(true, true, true, false), page.threads.map { it.repliesToken != null })
    }

    @Test
    fun `a planned stream names its start`() {
        val body = """{"playabilityStatus":{"status":"LIVE_STREAM_OFFLINE","reason":"This live event will begin in 37 hours.",
            "liveStreamability":{"liveStreamabilityRenderer":{"videoId":"$id","offlineSlate":{"liveStreamOfflineSlateRenderer":{
            "scheduledStartTime":"1798938000","mainText":{"runs":[{"text":"Live in "},{"text":"37 hours"}]}}},"pollDelayMs":"15000"}}},
            "videoDetails":{"videoId":"$id","title":"A stream","channelId":"UC1","author":"Somebody"}}"""
        val response = PlayerResponse(body, id, "abc")
        assertEquals(Video(id, "A stream", "UC1", "Somebody", publishedAt = 1_798_938_000_000), response.planned())
        assertNull(response.streams(now))
        assertNull(PlayerResponse(body, "anotherVideo", "abc").planned())
        assertNull(PlayerResponse(body.replace("scheduledStartTime", "x"), id, "abc").planned())
        assertNull(PlayerResponse(Samples.text("player.json"), id, "abc").planned())
    }

    @Test
    fun `answers to a comment come without threads`() {
        val answer = Samples.text("comments.json").let { body ->
            val key = Regex(""""commentKey":"([^"]+)"""").find(body)!!.groupValues[1]
            val entities = Json.parseToJsonElement(body).at("frameworkUpdates")
            """{"onResponseReceivedEndpoints":[{"appendContinuationItemsAction":{"continuationItems":[
                {"commentViewModel":{"commentKey":"$key"}},{"commentViewModel":{"commentKey":"missing"}}]}}],"frameworkUpdates":$entities}"""
        }
        val page = Comments(Json.parseToJsonElement(answer), now)
        assertEquals(listOf("@Mrwhosetheboss"), page.threads.map { it.comment.author })
        assertNull(page.next)
    }

    @Test
    fun `switched off comments differ from none`() {
        val none = """{"onResponseReceivedEndpoints":[{"reloadContinuationItemsCommand":{"continuationItems":[{"commentsHeaderRenderer":{}}]}}]}"""
        assertFalse(Comments(Json.parseToJsonElement(none), now).disabled)
        assertTrue(Comments(Json.parseToJsonElement("{}"), now).disabled)
    }

    @Test
    fun `chat of a running stream`() {
        val chat = LiveChat(Samples.json("chat.json"))
        assertEquals(10_000L, chat.waitMs)
        assertTrue(chat.next!!.startsWith("token"))
        val (gift, text) = chat.messages
        assertEquals(ChatMessage.Kind.GIFT to "sent Vice City heart", gift.kind to gift.textHtml)
        assertTrue(gift.image!!.startsWith("https://www.gstatic.com/"))
        assertNotNull(gift.authorAvatar)
        assertEquals("Hello &amp; welcome 😀:wave:", text.textHtml)
        assertEquals(1_798_803_048_191L, text.sentAt)
        assertNull(text.positionMs)
    }

    @Test
    fun `the first page of a chat leads to every message`() {
        fun view(token: String) = """{"continuation":{"reloadContinuationData":{"continuation":"$token"}}}"""
        val menu = """{"sortFilterSubMenuRenderer":{"subMenuItems":[${view("top")},${view("all")}]}}"""
        val page = """{"continuationContents":{"liveChatContinuation":{"header":{"liveChatHeaderRenderer":{"viewSelector":$menu}}}}}"""
        assertEquals("all", LiveChat(Json.parseToJsonElement(page)).allMessages)
        assertNull(LiveChat(Samples.json("chat.json")).allMessages)
    }

    @Test
    fun `chat of an ended stream`() {
        val chat = LiveChat(Samples.json("chat-replay.json"))
        val (text, paid, member) = chat.messages
        assertEquals(594_561L, text.positionMs)
        assertEquals(ChatMessage.Kind.SUPER_CHAT to "US$49.99", paid.kind to paid.amount)
        assertEquals(0xFFE91E63.toInt(), paid.color)
        assertEquals("Great stream &lt;3", paid.textHtml)
        assertEquals(ChatMessage.Kind.MEMBERSHIP to "Welcome to Bungulator Board Member", member.kind to member.textHtml)
        assertTrue(member.byMember && !text.byMember)
        assertTrue(chat.next!!.startsWith("token"))
    }

    @Test
    fun `chat that is over`() {
        val chat = LiveChat(Json.parseToJsonElement("{}"))
        assertTrue(chat.messages.isEmpty())
        assertNull(chat.next)
        assertEquals(5_000L, chat.waitMs)
    }

    @Test
    fun `people in the chat`() {
        fun message(badge: String) = LiveChat(
            Json.parseToJsonElement(
                """{"continuationContents":{"liveChatContinuation":{"actions":[{"addChatItemAction":{"item":{"liveChatTextMessageRenderer":
                {"id":"x","authorBadges":[{"liveChatAuthorBadgeRenderer":{"icon":{"iconType":"$badge"}}}]}}}}]}}}""",
            ),
        ).messages.single()
        assertTrue(message("OWNER").byOwner)
        assertTrue(message("MODERATOR").byModerator)
        assertTrue(message("VERIFIED").verified)
    }

    @Test
    fun transcript() {
        val cues = Transcript.parse(Samples.text("captions.json"))
        assertEquals(
            listOf(
                TranscriptCue(2_626, "Alright,", 830),
                TranscriptCue(3_538, "so you're probably busy being family tech support for the holidays,", 2_378),
            ),
            cues,
        )
        val address = "https://www.youtube.com/api/timedtext?v=x&lang=en&fmt=ttml"
        assertEquals("https://www.youtube.com/api/timedtext?v=x&lang=en&fmt=json3", Transcript.url(address, null))
        assertEquals("https://www.youtube.com/api/timedtext?v=x&lang=en&fmt=json3&tlang=bn", Transcript.url(address, "bn"))
    }
}
