package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.data.remote.Samples.DAY
import io.github.heartsantor.mytube.data.remote.Samples.at
import io.github.heartsantor.mytube.data.remote.Samples.now
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.Video
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException

/** Search, channels, posts and playlists. */
class PagesTest {
    private val someone = Channel("UCsomeone", "Someone", avatar = "a")

    @Test
    fun `search keeps Shorts apart`() {
        val page = SearchPage(Samples.json("search.json"), SearchOptions(), now)
        assertEquals(listOf("v:VgQiOLZMTok", "v:lFguWR9uMD0"), page.items.map { it.key })
        assertEquals(listOf("rYmRDYC1N1A", "MFUFZWJWT-E"), page.shorts.map { it.id })
        assertEquals("android studio tutorial", page.corrected)
        assertNull(page.suggestion)
        assertTrue(page.next!!.startsWith("token"))
    }

    @Test
    fun `search for Shorts returns them as results`() {
        val page = SearchPage(Samples.json("search.json"), SearchOptions(SearchType.SHORTS), now)
        assertEquals(4, page.items.size)
        assertTrue(page.shorts.isEmpty())
    }

    @Test
    fun `did you mean`() {
        val answer = """{"contents":{"didYouMeanRenderer":{"correctedQueryEndpoint":{"searchEndpoint":{"query":"cats"}}}}}"""
        val page = SearchPage(Json.parseToJsonElement(answer), SearchOptions(), now)
        assertEquals("cats" to null, page.suggestion to page.corrected)
    }

    @Test
    fun `search for a channel brings its last videos`() {
        val page = SearchPage(Samples.json("search-channel.json"), SearchOptions(), now)
        // They are beside the results, not among them.
        assertEquals(listOf("c:UCBJycsmduvYEL83R_U4JriQ", "v:3jkwf42jIBo"), page.items.map { it.key })
        assertEquals(listOf("UuPoIBXOttw", "_9Jn2j6tcO0"), page.ofChannel.map(Video::id))
        val video = page.ofChannel.first()
        assertEquals("OnePlus 16 Review But I Respect Your Time", video.title)
        assertEquals("UCBJycsmduvYEL83R_U4JriQ" to "Marques Brownlee", video.channelId to video.channelName)
        assertEquals(467L to 4_200_000L, video.durationSec to video.views)
        assertEquals(now - 8 * DAY, video.publishedAt)
        assertTrue(SearchPage(Samples.json("search.json"), SearchOptions(), now).ofChannel.isEmpty())
    }

    @Test
    fun channel() {
        val details = ChannelPage.parse(Samples.json("channel.json"), now)
        assertEquals("UCBJycsmduvYEL83R_U4JriQ", details.channel.id)
        assertEquals("Marques Brownlee", details.channel.name)
        assertEquals(21_500_000L, details.channel.subscribers)
        assertTrue(details.channel.verified)
        assertEquals("@mkbhd", details.handle)
        assertEquals(1_800L, details.videoCount)
        assertEquals(ChannelLink("X", "http://twitter.com/MKBHD"), details.link)
        assertTrue(details.description.endsWith("NYC"))
        assertTrue(details.banner!!.startsWith("https://"))
        assertTrue(details.aboutToken!!.startsWith("token"))
        assertTrue(details.hasPosts)
        assertEquals(
            listOf(ChannelTab.VIDEOS, ChannelTab.SHORTS, ChannelTab.LIVE),
            details.tabs.take(3),
        )
        val videos = details.pages.getValue(ChannelTab.VIDEOS)
        assertEquals(listOf("UuPoIBXOttw", "565uU9YEP18"), videos.page.items.map { (it as Video).id })
        assertEquals(ChannelOrder.entries, details.orders(ChannelTab.VIDEOS))
        assertEquals(3, videos.orders.values.toSet().size)
        assertTrue(videos.page.next !in videos.orders.values)
        assertTrue(details.orders(ChannelTab.SHORTS).isEmpty())
    }

    @Test
    fun `first page of a channel`() {
        val details = ChannelPage.parse(Samples.json("channel-home.json"), now)
        val (greeting, videos, channels, shorts, playlist) = details.shelves!!
        // The posts are left out.
        assertEquals(5, details.shelves.size)
        assertTrue(details.hasHome && details.hasPosts && details.pages.isEmpty())

        assertNull(greeting.title)
        val first = greeting.items.single() as Video
        assertEquals("UuPoIBXOttw", first.id)
        assertEquals("OnePlus 16 Review But I Respect Your Time", first.title)
        assertEquals("Marques Brownlee", first.channelName)
        assertEquals(4_238_633L, first.views)

        assertEquals("Videos" to ChannelTab.VIDEOS, videos.title to videos.tab)
        assertEquals(listOf("UuPoIBXOttw", "565uU9YEP18"), videos.items.map { (it as Video).id })
        assertEquals("The Studio", (channels.items.single() as Channel).name)
        assertEquals(null to null, channels.tab to channels.playlistId)
        assertEquals("Shorts" to ChannelTab.SHORTS, shorts.title to shorts.tab)
        assertEquals("Explained!" to "PL6566A39B68523E18", playlist.title to playlist.playlistId)
    }

    @Test
    fun `a stream at the top of a channel`() {
        fun isLive(views: String) =
            InnerTubeItems.video(Json.parseToJsonElement("""{"videoId":"v","title":{"simpleText":"Radio"},"viewCountText":{"simpleText":"$views"}}"""), now)!!.isLive
        assertTrue(isLive("371 watching"))
        assertFalse(isLive("371 views"))
    }

    @Test
    fun `an empty first page is not offered`() {
        fun tab(name: String, more: String) =
            """{"tabRenderer":{"endpoint":{"commandMetadata":{"webCommandMetadata":{"url":"/@x/$name"}},"browseEndpoint":{"params":"p"}}$more}}"""
        fun hasHome(vararg tabs: String) = ChannelPage.parse(
            Json.parseToJsonElement(
                """{"metadata":{"channelMetadataRenderer":{"externalId":"UCx"}},
                "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[${tabs.joinToString()}]}}}""",
            ),
            now,
        ).hasHome
        val open = ""","selected":true"""
        assertFalse(hasHome(tab("featured", open), tab("videos", "")))
        assertTrue(hasHome(tab("featured", ""), tab("videos", open)))
        assertFalse(hasHome(tab("videos", open)))
    }

    @Test
    fun `missing channel gives YouTube's reason`() {
        val answer = """{"alerts":[{"alertRenderer":{"text":{"simpleText":"This channel does not exist."}}}]}"""
        val error = assertThrows(ContentNotAvailableException::class.java) { ChannelPage.parse(Json.parseToJsonElement(answer), now) }
        assertEquals("This channel does not exist.", error.message)
    }

    @Test
    fun `about panel`() {
        val link = """{"channelExternalLinkViewModel":{"title":{"content":"Site"},"link":{"content":"example.com",
            "commandRuns":[{"onTap":{"innertubeCommand":{"urlEndpoint":{"url":"https://www.youtube.com/redirect?q=https%3A%2F%2Fexample.com"}}}}]}}}"""
        val about = ChannelPage.about(
            Json.parseToJsonElement(
                """{"x":[{"aboutChannelViewModel":{"country":"United States","viewCountText":"5,000 views",
                "joinedDateText":{"content":"Joined 21 Mar 2008"},"links":[$link,{}]}}]}""",
            ),
        )!!
        assertEquals(listOf(ChannelLink("Site", "https://example.com")), about.links)
        assertEquals("United States", about.country)
        assertEquals(5_000L, about.views)
        assertEquals(at("2008-03-21T12:00:00Z"), about.joinedAt)
        assertNull(ChannelPage.about(Json.parseToJsonElement("{}")))
    }

    @Test
    fun `posts with a picture, several pictures and a video`() {
        val (picture, pictures, video) = Posts.parse(Samples.json("posts.json"), someone, now)
        assertEquals("UgkxZN2SvrU_okjdMCuAS8EULb_QIZ030jIy", picture.id)
        assertEquals("Marques Brownlee", picture.channel.name)
        assertEquals(74_000L to 1_600L, picture.likes to picture.comments)
        assertEquals(now - 3 * 365 * DAY, picture.publishedAt)
        assertEquals(1, picture.images.size)
        assertTrue(picture.textHtml, """<a href="https://www.youtube.com/watch?v=I85gpjErUVw""" in picture.textHtml)
        assertEquals(4, pictures.images.size)
        assertTrue(pictures.textHtml, """<a href="https://atoms.com/products/mkbhd251-1">""" in pictures.textHtml)
        assertEquals("as_kxJn4Xwc", video.video?.id)
        assertTrue(video.images.isEmpty() && video.pollChoices.isEmpty())
        assertTrue(InnerTubeItems.page(Samples.json("posts.json"), now).next != null)
    }

    @Test
    fun poll() {
        val poll = """{"pollRenderer":{"totalVotes":{"simpleText":"1.2k votes"},"choices":[
            {"text":{"runs":[{"text":"Yes"}]},"voteRatioIfNotSelected":0.75},{"text":{"runs":[{"text":"No"}]}},{}]}}"""
        val post = Posts.parse(
            Json.parseToJsonElement("""{"backstagePostRenderer":{"postId":"x","backstageAttachment":$poll}}"""), someone, now,
        ).single()
        assertEquals(someone, post.channel)
        assertEquals(listOf("Yes" to 0.75f, "No" to null), post.pollChoices.map { it.text to it.share })
        assertEquals(1_200L, post.pollVotes)
        assertEquals(-1L, post.likes)
    }

    @Test
    fun playlist() {
        val page = PlaylistPage(Samples.json("playlist.json"), "PLx", now)
        assertEquals("PLx" to "Top 100 Songs Global", page.playlist.id to page.playlist.title)
        assertEquals("YouTube Music Global Charts", page.playlist.channelName)
        assertEquals("UCrKZcyOJVWnJ60zM1XWllNw", page.channelId)
        assertEquals(100L, page.playlist.videoCount)
        assertEquals("This week's ranking of the most popular songs on YouTube.", page.description)
        assertEquals(now, page.updatedAt)
        assertEquals(2, page.page.items.size)
        assertTrue(page.page.next!!.startsWith("token"))
    }

    @Test
    fun `playlist that is not there`() {
        assertThrows(ContentNotAvailableException::class.java) { PlaylistPage(Json.parseToJsonElement("{}"), "PLx", now) }
    }

    @Test
    fun mix() {
        val page = MixPage(Samples.json("mix.json"), "RDdQw4w9WgXcQ", now)
        assertEquals("YouTube", page.playlist.channelName)
        assertEquals(listOf("4UnPSvk0K6U", "Qt2mbGP6vFI", "k2C5TjS2sh4"), page.videos.map { it.id })
        assertEquals("Phil Collins" to 291L, page.videos[1].channelName to page.videos[1].durationSec)
        // A later page starts with the video it was asked for.
        assertEquals(listOf("Qt2mbGP6vFI", "k2C5TjS2sh4"), page.newVideos.map { it.id })
        assertEquals("k2C5TjS2sh4" to 2L, page.last.string("videoId") to page.last.long("index"))
        assertThrows(ContentNotAvailableException::class.java) { MixPage(Json.parseToJsonElement("{}"), "RDx", now) }
    }

    @Test
    fun `tells mixes from playlists`() {
        assertTrue(MixPage.isMix("RDdQw4w9WgXcQ"))
        assertTrue(!MixPage.isMix("RDCLAK5uy_kUIYz2g4iNum0SG1BzZuz_DHx75c4tHEE") && !MixPage.isMix("PLx"))
        assertEquals("dQw4w9WgXcQ", MixPage.videoId("RDdQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", MixPage.videoId("RDMMdQw4w9WgXcQ"))
        assertNull(MixPage.videoId("RDEMtu8TSn01ATwUIqXnxfa6zQ"))
    }

    @Test
    fun `Shorts feed`() {
        val feed = ShortsFeed(Samples.json("shorts-feed.json"), now)
        val (known, unknown) = feed.videos
        assertEquals("0POhTsCNhpk", known.id)
        assertEquals("UCi7wDE2ZTiR5QYYrUY5WhtA" to "CarterPCs", known.channelId to known.channelName)
        assertEquals(28L, known.durationSec)
        assertEquals(now - 8 * DAY, known.publishedAt)
        assertTrue(known.channelAvatar != null && known.isShort)
        // Only the picture is known of all the others.
        assertEquals(Video("sQjWFvpTg7Y", "", thumbnail = unknown.thumbnail, isShort = true), unknown)
        assertTrue(unknown.thumbnail!!.endsWith("/frame0.jpg"))
        assertTrue(feed.next!!.startsWith("token"))
    }

    @Test
    fun `uploads feed`() {
        val (video, short) = UploadsFeed.parse(Samples.text("feed.xml"), someone)
        assertEquals("UuPoIBXOttw" to "OnePlus 16 Review But I Respect Your Time", video.id to video.title)
        assertEquals("UCsomeone" to "a", video.channelId to video.channelAvatar)
        assertEquals(4_238_097L, video.views)
        assertEquals(at("2026-12-23T21:05:39Z"), video.publishedAt)
        assertTrue(!video.isShort && short.isShort)
        assertEquals("_9Jn2j6tcO0", short.id)
        assertEquals("https://www.youtube.com/feeds/videos.xml?playlist_id=UULVabc", UploadsFeed.streamsUrl("UCabc"))
    }
}
