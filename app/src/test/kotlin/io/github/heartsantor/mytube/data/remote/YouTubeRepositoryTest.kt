package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.player.PlaybackError
import io.github.heartsantor.mytube.player.toPlaybackError
import java.time.Instant
import java.util.Locale
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

/** Which requests are made, in which order, and what happens when one of them fails. */
class YouTubeRepositoryTest {
    private val id = "UuPoIBXOttw"
    private val channel = Channel("UCBJycsmduvYEL83R_U4JriQ", "Marques Brownlee", avatar = "a")

    private fun repository(answer: (Request, String) -> Pair<Int, String>?): Pair<YouTubeRepository, FakeYouTube> {
        val server = FakeYouTube(answer)
        return YouTubeRepository(server.client).also { it.apply(Settings(contentCountry = "BD"), Locale.US) } to server
    }

    private fun sample(name: String) = 200 to Samples.text(name)

    private fun videos(vararg ids: String, next: String? = null): Pair<Int, String> {
        val cards = ids.map { """{"videoRenderer":{"videoId":"$it","title":{"simpleText":"$it"}}}""" } +
            listOfNotNull(next?.let { """{"continuationItemRenderer":{"continuationCommand":{"token":"$it"}}}""" })
        return 200 to """{"contents":[${cards.joinToString()}]}"""
    }

    @Test
    fun `requests are anonymous, in English and for the chosen country`() = runBlocking {
        val (youTube, server) = repository { _, _ -> sample("search.json") }
        val first = youTube.search("androd", SearchOptions(SearchType.VIDEOS))
        first.next!!.invoke()
        assertEquals(2, server.requests.size)
        server.requests.forEach {
            assertTrue(it, it.startsWith("search {") && """"hl":"en-GB","gl":"BD"""" in it && "visitorData" !in it)
        }
        assertTrue(""""query":"androd","params":"EgIQAQ=="""" in server.requests[0])
        assertTrue(""""continuation":"token-""" in server.requests[1])
    }

    @Test
    fun `opening a channel brings its videos along`() = runBlocking {
        val (youTube, server) = repository { _, sent ->
            when {
                "resolve_url" in sent || "\"url\"" in sent -> 200 to """{"endpoint":{"browseEndpoint":{"browseId":"${channel.id}"}}}"""
                "continuation" in sent -> videos("oldest")
                else -> sample("channel.json")
            }
        }
        val details = youTube.channel("@mkbhd")
        val latest = youTube.channelTab(details, ChannelTab.VIDEOS)
        assertEquals(2, server.requests.size)
        assertTrue(latest.items.all { (it as Video).channelName == "Marques Brownlee" && it.channelId == channel.id })

        val oldest = youTube.channelTab(details, ChannelTab.VIDEOS, ChannelOrder.OLDEST)
        assertEquals("v:oldest", oldest.items.single().key)
        assertEquals(3, server.requests.size)
        val token = details.pages.getValue(ChannelTab.VIDEOS).orders.getValue(ChannelOrder.OLDEST)
        assertTrue(""""continuation":"$token"""" in server.requests.last())
        // A tab that the channel does not have needs no request.
        if (ChannelTab.COURSES !in details.tabs) assertTrue(youTube.channelTab(details, ChannelTab.COURSES).items.isEmpty())
        assertEquals(3, server.requests.size)
    }

    @Test
    fun `topic is mixed from its shelves and goes on with a search`() = runBlocking {
        val (youTube, server) = repository { request, _ ->
            if (request.url.encodedPath.endsWith("/browse")) sample("shelves.json") else videos("found")
        }
        val page = youTube.topic(Topic.SPORTS)
        assertEquals(listOf("v:OsSjnL5up08", "v:z4gjsMovX7Q", "v:Fj6Nr8D0KwU"), page.items.take(3).map { it.key })
        assertEquals(1, server.requests.size)
        assertEquals("v:found", page.next!!.invoke().items.single().key)
    }

    @Test
    fun `topic without a page for the country is a search`() = runBlocking {
        listOf<Pair<Int, String>?>(null, 200 to "{}").forEach { answer ->
            val (youTube, _) = repository { request, _ ->
                if (request.url.encodedPath.endsWith("/browse")) answer else videos("found")
            }
            Topic.entries.forEach { assertEquals(it.name, "v:found", youTube.topic(it).items.single().key) }
        }
    }

    @Test
    fun `own topic begins with what is new and goes on with the rest`() = runBlocking {
        // The filter for the last month is not part of the second request.
        val (youTube, _) = repository { _, body -> if (body.contains("EgQIBBAB")) videos("new") else videos("old") }
        val page = youTube.topic("chess")
        assertEquals("v:new", page.items.single().key)
        val rest = page.next!!.invoke()
        assertEquals("v:old", rest.items.single().key)
        assertNull(rest.next)
    }

    @Test
    fun `own topic without anything new`() = runBlocking {
        val (youTube, server) = repository { _, body -> if (body.contains("EgQIBBAB")) 200 to "{}" else videos("old") }
        assertEquals("v:old", youTube.topic("chess").items.single().key)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun `music chart is mixed with a search for the country`() = runBlocking {
        val (youTube, _) = repository { request, _ ->
            if (request.url.encodedPath.endsWith("/browse")) videos("chart1", "chart2") else videos("local1", "local2")
        }
        assertEquals(listOf("v:local1", "v:chart1", "v:local2", "v:chart2"), youTube.topic(Topic.MUSIC).items.map { it.key })
    }

    private fun mixPage(current: Int, vararg ids: String): Pair<Int, String> {
        val entries = ids.mapIndexed { i, id ->
            """{"playlistPanelVideoRenderer":{"videoId":"$id","title":{"simpleText":"$id"},
                "navigationEndpoint":{"watchEndpoint":{"videoId":"$id","index":$i,"params":"p"}}}}"""
        }
        return 200 to """{"contents":{"twoColumnWatchNextResults":{"playlist":{"playlist":{"title":"Mix",
            "currentIndex":$current,"contents":[${entries.joinToString()}]}}}}}"""
    }

    @Test
    fun `mix goes on after its last video`() = runBlocking {
        val (youTube, server) = repository { _, sent ->
            if ("playlistIndex" in sent) mixPage(1, "a", "b", "c", "d") else mixPage(0, "a", "b")
        }
        val videos = youTube.allVideos("RDdQw4w9WgXcQ", max = 5)
        // The third page has nothing new, which ends the list.
        assertEquals(listOf("a", "b", "c", "d"), videos.map { it.id })
        assertTrue(""""playlistId":"RDdQw4w9WgXcQ","videoId":"dQw4w9WgXcQ"""" in server.requests[0])
        assertTrue(""""videoId":"b","playlistIndex":1,"params":"p"""" in server.requests[1])
        assertEquals(3, server.requests.size)
    }

    @Test
    fun `a list around a video, and how it goes on`() = runBlocking {
        val (youTube, server) = repository { _, sent ->
            if ("\"videoId\":\"b\"" in sent) mixPage(1, "a", "b", "c") else mixPage(2, "a", "b", "c", "d")
        }
        assertEquals(listOf("a", "b", "c"), youTube.listAround("PLx", "b").map { it.id })
        assertEquals(listOf("d"), youTube.listAfter("PLx", "c").map { it.id })
        assertTrue(""""playlistId":"PLx","videoId":"c"""" in server.requests[1])
    }

    private fun commentsOfPost(text: String) = 200 to """{"onResponseReceivedEndpoints":[
        {"reloadContinuationItemsCommand":{"continuationItems":[{"commentsHeaderRenderer":{"countText":{"runs":[{"text":"1,055"},{"text":" Comments"}]},
            "sortMenu":{"sortFilterSubMenuRenderer":{"subMenuItems":[
                {"title":"Top","serviceEndpoint":{"continuationCommand":{"token":"top"}}},
                {"title":"Newest","serviceEndpoint":{"continuationCommand":{"token":"newest"}}}]}}}}]}},
        {"reloadContinuationItemsCommand":{"continuationItems":[{"commentThreadRenderer":{
            "commentViewModel":{"commentViewModel":{"commentKey":"k"}},
            "replies":{"commentRepliesRenderer":{"contents":[{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"replies"}}}}]}}}}]}}],
        "frameworkUpdates":{"entityBatchUpdate":{"mutations":[{"entityKey":"k","payload":{"commentEntityPayload":{
            "properties":{"commentId":"c","content":{"content":"$text"}},"author":{"displayName":"@somebody","channelId":"UCx"},"toolbar":{"replyCount":"2"}}}}]}}}"""

    @Test
    fun `a post with its comments`() = runBlocking {
        val (youTube, server) = repository { _, sent ->
            when {
                "\"url\"" in sent -> 200 to """{"endpoint":{"browseEndpoint":{"browseId":"FEpost_detail","params":"asked"}}}"""
                "\"continuation\"" in sent -> commentsOfPost(if ("newest" in sent) "new" else "good")
                else -> 200 to """{"contents":[{"backstagePostRenderer":{"postId":"Ugkx1","contentText":{"runs":[{"text":"Hello"}]}}},
                    {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"first"}}}}]}"""
            }
        }
        val details = youTube.post("Ugkx1", "UCBJycsmduvYEL83R_U4JriQ")
        assertEquals("Hello", details.post.textHtml)
        // The channel is known, so nothing has to be found out before.
        assertEquals(1, server.requests.size)

        val comments = details.comments ?: throw AssertionError("No comments")
        val page = comments(CommentOrder.TOP)
        assertEquals(1_055, page.count)
        assertEquals("good", page.comments.items.single().comment.textHtml)
        assertEquals("new", comments(CommentOrder.NEWEST).comments.items.single().comment.textHtml)
        page.comments.items.single().replies?.invoke()
        assertEquals(listOf("first", "newest", "replies"), server.requests.drop(1).map { it.substringAfter("continuation\":\"").substringBefore('"') })
        assertTrue(server.requests.all { it.startsWith("browse ") })

        youTube.post("Ugkx1")
        assertTrue("\"url\":\"https://www.youtube.com/post/Ugkx1\"" in server.requests[4])
        assertTrue("\"params\":\"asked\"" in server.requests[5])
    }

    @Test
    fun `a post is asked for like on the website`() = assertEquals(
        "wgNaEhhVQ0JKeWNzbWR1dllFTDgzUl9VNEpyaVEaJFVna3hYNmdrRHhRMEtSdWN2eUc3Tkx1aTBMaGpIcDBDTGxmWloYVUNCSnljc21kdXZZRUw4M1JfVTRKcmlR",
        Posts.params("UgkxX6gkDxQ0KRucvyG7NLui0LhjHp0CLlfZ", "UCBJycsmduvYEL83R_U4JriQ"),
    )

    @Test
    fun `links that only YouTube understands`() = runBlocking {
        val (youTube, _) = repository { _, sent ->
            200 to when {
                "live" in sent -> """{"endpoint":{"watchEndpoint":{"videoId":"gCNeDWCI0vo"}}}"""
                "blender" in sent -> """{"endpoint":{"browseEndpoint":{"browseId":"UCblender"}}}"""
                else -> """{"endpoint":{"browseEndpoint":{"browseId":"FEtrending"}}}"""
            }
        }
        assertEquals(YouTubeIds.Link.Video("gCNeDWCI0vo"), youTube.resolve("https://www.youtube.com/@news/live"))
        assertEquals(YouTubeIds.Link.Channel("UCblender"), youTube.resolve("https://www.youtube.com/blender"))
        assertTrue(runCatching { youTube.resolve("https://www.youtube.com/feed/trending") }.exceptionOrNull() is ContentNotAvailableException)
    }

    @Test
    fun `all videos of a playlist up to a limit`() = runBlocking {
        val (youTube, server) = repository { _, sent ->
            if ("\"continuation\"" in sent) videos("more1", "more2", "more3", next = "again") else sample("playlist.json")
        }
        assertEquals(listOf("more1", "more2"), youTube.allVideos("PLx", max = 4).map { it.id }.drop(2))
        assertEquals(2, server.requests.size)
        assertTrue(""""browseId":"VLPLx"""" in server.requests[0])
    }

    @Test
    fun `endless mix ends after a hundred videos`() = runBlocking {
        var page = 0
        val (youTube, server) = repository { _, _ ->
            val ids = Array(25) { "v${page * 25 + it}" }
            page++
            mixPage(0, *ids)
        }
        assertEquals(100, youTube.allVideos("RDdQw4w9WgXcQ").distinct().size)
        assertTrue("${server.requests.size} requests", server.requests.size <= 5)
    }

    @Test
    fun `playlist names the owner where the cards do not`() = runBlocking {
        val (youTube, _) = repository { _, _ ->
            200 to """{"header":{"playlistHeaderRenderer":{"title":{"simpleText":"Course"},"ownerText":{"runs":[{"text":"Teacher",
                "navigationEndpoint":{"browseEndpoint":{"browseId":"UCteacher"}}}]}}},"contents":[
                {"videoRenderer":{"videoId":"own","title":{"simpleText":"1"}}},
                {"videoRenderer":{"videoId":"guest","title":{"simpleText":"2"},"ownerText":{"runs":[{"text":"Guest",
                "navigationEndpoint":{"browseEndpoint":{"browseId":"UCguest"}}}]}}},
                {"videoRenderer":{"videoId":"both","title":{"simpleText":"3"},"ownerText":{"runs":[{"text":"Guest and 2 more",
                "navigationEndpoint":{"showDialogCommand":{"browseId":"UCguest"}}}]}}}]}"""
        }
        val playlist = youTube.playlist("PLx")
        assertEquals("Course" to "Teacher", playlist.playlist.title to playlist.playlist.channelName)
        assertEquals(
            listOf("UCteacher" to "Teacher", "UCguest" to "Guest", "UCguest" to "Guest and 2 more"),
            playlist.videos.items.map { it.channelId to it.channelName },
        )
    }

    private fun entry(id: String, published: Instant, path: String = "watch?v=", views: Int = 5) = """<entry>
        <yt:videoId>$id</yt:videoId><title>$id</title><link rel="alternate" href="https://www.youtube.com/$path$id"/>
        <published>$published</published><media:statistics views="$views"/></entry>"""

    private fun feed(vararg entries: String) =
        200 to """<feed xmlns:yt="y" xmlns:media="m">${entries.joinToString("")}</feed>"""

    @Test
    fun `light check finds running streams among new videos`() = runBlocking {
        val new = Instant.now().minusSeconds(600)
        val (youTube, server) = repository { request, _ ->
            when {
                request.url.queryParameter("channel_id") != null ->
                    feed(entry("stream", new), entry("video", new), entry("short", new, "shorts/"), entry("old", Instant.EPOCH))
                request.url.queryParameter("playlist_id") != null -> feed(entry("stream", new), entry("old", Instant.EPOCH))
                else -> 200 to """{"videoViewCountRenderer":{"viewCount":{"simpleText":"9,172 watching now"}}}"""
            }
        }
        val uploads = youTube.latestUploads(channel)
        assertEquals(listOf("stream", "video", "short", "old"), uploads.map { it.id })
        assertEquals(listOf("stream"), uploads.filter { it.isLive }.map { it.id })
        assertEquals(9_172L, uploads[0].views)
        // As in all lists, a running stream has no date. The feed only knows when it was announced.
        assertNull(uploads[0].publishedAt)
        assertEquals(listOf("short"), uploads.filter { it.isShort }.map { it.id })
        assertEquals(3, server.requests.size)
    }

    @Test
    fun `light check leaves out planned streams, also when they were announced long ago`() = runBlocking {
        val (youTube, _) = repository { request, sent ->
            when {
                "feeds" in request.url.encodedPath ->
                    feed(entry("planned", Instant.EPOCH, views = 0), entry("unseen", Instant.EPOCH, views = 0), entry("old", Instant.EPOCH))
                "planned" in sent -> 200 to """{"videoViewCountRenderer":{"viewCount":{"simpleText":"317 waiting"}}}"""
                else -> 200 to """{"videoViewCountRenderer":{"viewCount":{"simpleText":"No views"}}}"""
            }
        }
        val uploads = youTube.latestUploads(channel)
        assertEquals(listOf("unseen", "old"), uploads.map { it.id })
        assertTrue(uploads.none { it.isLive })
    }

    @Test
    fun `light check leaves out what may be planned until it is sure`() = runBlocking {
        val many = (1..5).map { entry("planned$it", Instant.EPOCH, views = 0) }.toTypedArray()
        val (youTube, server) = repository { request, sent ->
            when {
                "feeds" in request.url.encodedPath -> feed(*many, entry("old", Instant.EPOCH))
                "planned1" in sent -> null
                else -> 200 to """{"videoViewCountRenderer":{"viewCount":{"simpleText":"317 waiting"}}}"""
            }
        }
        assertEquals(listOf("old"), youTube.latestUploads(channel).map { it.id })
        assertEquals(3, server.requests.count { it.startsWith("updated_metadata") })
    }

    @Test
    fun `light check notices when a stream is over`() = runBlocking {
        var answer: Pair<Int, String>? = 200 to """{"videoViewCountRenderer":{"viewCount":{"simpleText":"40 watching now"}}}"""
        val (youTube, _) = repository { request, _ -> if ("feeds" in request.url.encodedPath) feed(entry("stream", Instant.EPOCH)) else answer }
        suspend fun isLive(running: Set<String>) = youTube.latestUploads(channel, running).single().isLive

        // It began long ago, so without knowing about it nobody would look.
        assertFalse(isLive(emptySet()))
        assertTrue(isLive(setOf("stream")))
        // Without an answer it goes on.
        answer = null
        assertTrue(isLive(setOf("stream")))
        answer = 200 to """{"videoViewCountRenderer":{"viewCount":{"simpleText":"1,000 views"}}}"""
        assertFalse(isLive(setOf("stream")))
    }

    @Test
    fun `light check does not load the large page of every channel when no feed answers`() = runBlocking {
        val (youTube, server) = repository { request, _ -> if ("feeds" in request.url.encodedPath) null else sample("channel.json") }
        val answered = (1..200).count { runCatching { youTube.latestUploads(channel) }.isSuccess }
        assertEquals(10, answered)
        assertEquals(10, server.requests.count { it.startsWith("browse") })
    }

    @Test
    fun `light check of a quiet channel is a single request`() = runBlocking {
        val (youTube, server) = repository { _, _ -> sample("feed.xml") }
        // The dates in the sample are fixed, so they are in the past whenever this runs.
        if (Instant.now() > Instant.parse("2026-12-25T00:00:00Z")) {
            assertEquals(2, youTube.latestUploads(channel).size)
            assertEquals(1, server.requests.size)
        }
    }

    @Test
    fun `the page replaces a feed that does not answer`() = runBlocking {
        val (youTube) = repository { request, _ -> if ("feeds" in request.url.encodedPath) null else sample("channel.json") }
        assertEquals("UuPoIBXOttw", youTube.latestUploads(channel).first().id)
    }

    @Test
    fun `the page brings durations and the picture of an imported channel, but not for every channel`() = runBlocking {
        val (youTube, server) = repository { _, _ -> sample("channel.json") }
        val page = youTube.uploadsPage(Channel(channel.id, "Imported"))!!
        assertTrue(page.picture!!.startsWith("https://"))
        assertTrue(page.videos.all { it.channelAvatar == page.picture && it.channelId == channel.id })
        assertTrue(page.videos.any { it.durationSec > 0 })
        assertEquals(19, (1..200).count { youTube.uploadsPage(channel) != null })
        assertEquals(20, server.requests.size)
    }

    @Test
    fun `does not try another way when YouTube asks to slow down`() = runBlocking {
        val (youTube, server) = repository { _, _ -> 429 to "" }
        assertTrue(runCatching { youTube.topic(Topic.NEWS) }.exceptionOrNull() is ReCaptchaException)
        assertEquals(1, server.requests.size)
        // Nothing in the background asks again for a while.
        assertTrue(runCatching { youTube.latestUploads(channel) }.exceptionOrNull() is ReCaptchaException)
        assertTrue(runCatching { youTube.uploadsPage(channel) }.exceptionOrNull() is ReCaptchaException)
        assertTrue(runCatching { youTube.embedding(id) }.exceptionOrNull() is ReCaptchaException)
        assertEquals(1, server.requests.size)
        // What somebody wants to see now is tried.
        runCatching { youTube.search("x", SearchFilter.ALL) }
        assertEquals(2, server.requests.size)
    }

    @Test
    fun `viewers of streams that are running`() = runBlocking {
        fun viewers(text: String) = runBlocking {
            repository { _, _ -> 200 to """{"videoViewCountRenderer":{"viewCount":{"simpleText":"$text"}}}""" }.first.liveViewers("x")
        }
        assertEquals(9_172L, viewers("9,172 watching now"))
        assertNull(viewers("317 waiting"))
        assertNull(viewers("1,000 views"))
    }

    @Test
    fun `transcript is not available while YouTube refuses`() = runBlocking {
        val address = "https://www.youtube.com/api/timedtext?v=x"
        listOf(429 to "", 404 to "<html>", 200 to "", 200 to "<html>").forEach { answer ->
            assertEquals(TranscriptResult.NotAvailableNow, repository { _, _ -> answer }.first.transcript(address, "bn"))
        }
        val (working) = repository { request, _ -> if (request.url.queryParameter("tlang") == "bn") sample("captions.json") else null }
        assertEquals(2, (working.transcript(address, "bn") as TranscriptResult.Cues).cues.size)
    }

    /** All that is asked for to show a video. */
    private fun watchPage(player: String = Samples.text("player.json")) = repository { request, _ ->
        if (request.url.encodedPath.endsWith("/next")) sample("next.json") else 200 to player
    }

    @Test
    fun `a planned stream fails with its start`() = runBlocking {
        val (youTube) = watchPage(
            """{"playabilityStatus":{"status":"LIVE_STREAM_OFFLINE","reason":"This live event will begin in 37 hours.","liveStreamability":
            {"liveStreamabilityRenderer":{"offlineSlate":{"liveStreamOfflineSlateRenderer":{"scheduledStartTime":"1798938000"}}}}},
            "videoDetails":{"videoId":"$id","title":"A stream"}}""",
        )
        val error = runCatching { youTube.watch(id) }.exceptionOrNull() as NotStartedException
        assertEquals(1_798_938_000_000, error.video.publishedAt)
        assertEquals(PlaybackError.UPCOMING, error.toPlaybackError())
    }

    @Test
    fun `watching needs three requests and has the streams after the first`() = runBlocking {
        val (youTube, server) = watchPage()
        var early: PlayerStreams? = null
        val page = youTube.watch(id) {
            assertEquals(1, server.requests.size)
            early = it
        }
        assertEquals(listOf("player", "player", "next"), server.requests.map { it.substringBefore(' ') })
        assertSame(early, page.streams)
        assertSame(page, youTube.cachedWatch(id))
        assertEquals("OnePlus 16 Review But I Respect Your Time", page.info.name)
        assertTrue(page.extras.related.isNotEmpty() && page.extras.heatMap.isNotEmpty())
        // The library finds them in the same answer. It only leaves out AV1.
        val later = (page.info.videoOnlyStreams + page.info.audioStreams).map { it.content }
        val urls = page.streams!!.run { video.filter { "av01" !in it.codec } + audio }.map { it.url }
        assertTrue(urls.size > 2 && later.containsAll(urls))
    }

    @Test
    fun `nothing starts to play after somebody has gone on to another video`() = runBlocking {
        lateinit var opening: Job
        val (youTube, server) = repository { _, _ ->
            opening.cancel()
            sample("player.json")
        }
        var started = false
        opening = launch(start = CoroutineStart.LAZY) { youTube.watch(id) { started = true } }
        opening.join()
        assertFalse(started)
        assertEquals(1, server.requests.size)
        assertNull(youTube.cachedWatch(id))
    }

    @Test
    fun `chat replay starts where the video is`() = runBlocking {
        val (youTube, server) = repository { _, _ -> sample("chat-replay.json") }
        assertEquals(3, youTube.chatReplay("chat", 600_000).messages.size)
        assertTrue(""""continuation":"chat","currentPlayerState":{"playerOffsetMs":"600000"}""" in server.requests.single())
    }
}
