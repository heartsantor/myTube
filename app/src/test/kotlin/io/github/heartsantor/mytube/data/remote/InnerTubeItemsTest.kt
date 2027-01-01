package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.data.remote.Samples.DAY
import io.github.heartsantor.mytube.data.remote.Samples.now
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InnerTubeItemsTest {
    private val page = InnerTubeItems.page(Samples.json("cards.json"), now)
    private val videos = page.items.filterIsInstance<Video>().associateBy { it.id }
    private val playlists = page.items.filterIsInstance<RemotePlaylist>().associateBy { it.id }

    @Test
    fun `finds every card in order and skips what it does not know`() {
        assertEquals(17, page.items.size)
        assertEquals(listOf("v:teAo0VKibww", "v:UuPoIBXOttw", "v:Cvep_Ut7gok"), page.items.take(3).map(MediaItemRef::key))
        // Not the token that is in the header.
        assertEquals("more", page.next)
    }

    @Test
    fun `newer card of a video`() {
        val video = videos.getValue("teAo0VKibww")
        assertEquals("The Secret Behind China’s Impossibly Cheap Tech", video.title)
        assertEquals("UCMiJRAwDNSNzuYeN2uWa0pA", video.channelId)
        assertEquals("Mrwhosetheboss", video.channelName)
        assertTrue(video.channelAvatar!!.startsWith("https://yt3."))
        assertTrue(video.thumbnail!!.startsWith("https://i.ytimg.com/vi/teAo0VKibww/"))
        assertEquals(28 * 60L + 23, video.durationSec)
        assertEquals(5_900_000L, video.views)
        assertEquals("1 day ago", video.publishedText)
        assertEquals(now - DAY, video.publishedAt)
        assertFalse(video.isLive || video.isShort || video.isUpcoming)
    }

    @Test
    fun `card in a channel's own list has no owner`() {
        val video = videos.getValue("UuPoIBXOttw")
        assertEquals("" to "", video.channelId to video.channelName)
        assertEquals(4_200_000L, video.views)
        assertEquals(now - 8 * DAY, video.publishedAt)
    }

    @Test
    fun `older card of a video`() {
        val video = videos.getValue("p6GKKdwufOk")
        assertEquals("Quantastic", video.channelName)
        assertTrue(video.channelId.startsWith("UC"))
        // The exact number, not the rounded one next to it.
        assertEquals(8_603_361L, video.views)
        assertEquals(370L, video.durationSec)
        assertEquals(now - 210 * DAY, video.publishedAt)
        // On a topic page the duration is only on the picture, and the stream is over.
        val stream = videos.getValue("YZcKOoTV4ao")
        assertTrue(stream.durationSec > 0)
        assertFalse(stream.isLive)
    }

    @Test
    fun `live and upcoming streams`() {
        val live = videos.values.filter { it.isLive }.associate { it.id to it.views }
        assertEquals(mapOf("WJYl3GtiQ30" to 4_200L, "Mq-Jh7vS42Q" to 845L), live)
        val upcoming = videos.getValue("HA-Zr7FuW1I")
        assertEquals(1_798_938_000_000L, upcoming.publishedAt)
        assertEquals(317L, upcoming.views)
        assertFalse(upcoming.isLive)
    }

    @Test
    fun `Shorts in all three forms`() {
        assertEquals(setOf("MDmLx4Cb_n8", "_9Jn2j6tcO0", "V4SuD5NVsdk"), videos.values.filter { it.isShort }.map { it.id }.toSet())
        val inChannel = videos.getValue("_9Jn2j6tcO0")
        assertEquals("Santa IS Real", inChannel.title)
        assertEquals(1_400_000L, inChannel.views)
        assertNull(inChannel.publishedAt)
        val inSearch = videos.getValue("V4SuD5NVsdk")
        assertEquals(48_000_000L, inSearch.views)
        assertEquals("1 yr ago", inSearch.publishedText)
    }

    @Test
    fun `playlists, courses, podcasts and mixes`() {
        val playlist = playlists.getValue("PLeCpoxUq3EhmgHp7KI-Ih3X2PcNYRtC5y")
        assertEquals("Sai Gopi" to 75L, playlist.channelName to playlist.videoCount)
        assertTrue(playlist.thumbnail!!.startsWith("https://i.ytimg.com/"))
        val course = playlists.getValue("PLgH5QX0i9K3p9xzYLFGdfYliIRBLVDRV5")
        assertEquals("Anisul Islam" to 165L, course.channelName to course.videoCount)
        // The first line of a podcast is its latest episode, not the owner.
        val podcast = playlists.getValue("PLBsP89CPrMeNIuvr9j3_EQaMwaNJ6rhuQ")
        assertEquals("" to 5L, podcast.channelName to podcast.videoCount)
        assertEquals(-1L, playlists.getValue("RDEMtu8TSn01ATwUIqXnxfa6zQ").videoCount)
    }

    @Test
    fun channels() {
        val channel = page.items.filterIsInstance<Channel>().single()
        assertEquals("UCG7J20LhUeLl6y_Emi7OJrA", channel.id)
        assertEquals("The Studio", channel.name)
        assertTrue(channel.subscribers > 0)
        // Search shows the handle in the place of the subscribers.
        val found = """{"contents":[{"channelRenderer":{"channelId":"UCx","title":{"simpleText":"X"},
            "subscriberCountText":{"simpleText":"@x"},"videoCountText":{"simpleText":"1.2m subscribers"},
            "ownerBadges":[{"metadataBadgeRenderer":{"icon":{"iconType":"CHECK_CIRCLE_THICK"}}}]}}]}"""
        assertEquals(
            listOf(Channel("UCx", "X", subscribers = 1_200_000, verified = true)),
            InnerTubeItems.page(Json.parseToJsonElement(found), now).items,
        )
    }

    @Test
    fun `leaves out videos for members`() {
        val badge = """"badges":[{"metadataBadgeRenderer":{"style":"BADGE_STYLE_TYPE_MEMBERS_ONLY"}}]"""
        val answer = """{"contents":[{"videoRenderer":{"videoId":"x","title":{"simpleText":"X"},$badge}}]}"""
        assertTrue(InnerTubeItems.page(Json.parseToJsonElement(answer), now).items.isEmpty())
    }

    private fun parse(json: String) = InnerTubeItems.page(Json.parseToJsonElement("""{"contents":[$json]}"""), now)

    @Test
    fun `video of several channels belongs to the first one`() {
        val video = parse(
            """{"videoRenderer":{"videoId":"OGKbVm94uoE","title":{"simpleText":"T"},"ownerText":{"runs":[{
                "text":"Adobe Video and 2 more","navigationEndpoint":{"showDialogCommand":{"listItems":[
                {"browseEndpoint":{"browseId":"FEsomething"}},{"browseEndpoint":{"browseId":"UCadobe"}},
                {"browseEndpoint":{"browseId":"UCguest"}}]}}}]}}}""",
        ).items.single() as Video
        assertEquals("UCadobe" to "Adobe Video and 2 more", video.channelId to video.channelName)
    }

    @Test
    fun `token of a button is not the next page`() {
        val chips = """{"chipBarViewModel":{"chips":[{"chipViewModel":{"token":"oldest"}}]}}"""
        val answer = """{"reloadContinuationItemsCommand":{"continuationItems":[$chips]}}"""
        assertNull(parse(answer).next)
        assertEquals("more", parse("""$answer,{"continuationItemRenderer":{"token":"more"}},$answer""").next)
    }

    @Test
    fun `card of another kind is not a playlist`() {
        fun card(type: String) = """{"lockupViewModel":{"contentId":"x","contentType":"LOCKUP_CONTENT_TYPE_$type",
            "metadata":{"lockupMetadataViewModel":{"title":{"content":"T"}}}}}"""
        assertEquals(listOf("p:x"), parse(card("CHANNEL") + "," + card("PLAYLIST") + "," + card("PRODUCT")).items.map { it.key })
    }

    @Test
    fun `an unexpected answer is an empty page`() {
        val answers = listOf("{}", "[]", "1", """{"contents":{"videoRenderer":[1,null,{"videoId":{}}],"lockupViewModel":"x"}}""")
        answers.map { InnerTubeItems.page(Json.parseToJsonElement(it), now) }.forEach {
            assertTrue(it.items.isEmpty())
            assertNull(it.next)
        }
        assertTrue(InnerTubeItems.page(JsonNull, now).items.isEmpty())
    }

    @Test
    fun `takes one card from every shelf in turn`() {
        val shelves = InnerTubeItems.shelves(Samples.json("shelves.json"), now)
        assertEquals(listOf(2, 2), shelves.map { it.size })
        val expected = listOf(shelves[0][0], shelves[1][0], shelves[0][1], shelves[1][1])
        assertEquals(expected, mixed(shelves))
        // The same card in two shelves stays at its better place.
        assertEquals(expected, mixed(shelves + listOf(shelves[0])))
        assertTrue(mixed(emptyList<List<Video>>()).isEmpty())
    }
}
