package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.remote.ChannelOrder
import io.github.heartsantor.mytube.data.remote.ChannelTab
import io.github.heartsantor.mytube.data.remote.DeArrow
import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.data.remote.ReturnYouTubeDislike
import io.github.heartsantor.mytube.data.remote.SearchOptions
import io.github.heartsantor.mytube.data.remote.SponsorBlock
import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.PlaybackSource
import io.github.heartsantor.mytube.player.StreamSources
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

/** Checks the real YouTube. Run with: ./gradlew testDebugUnitTest -Plive --tests '*LiveExtractorTest*' */
class LiveExtractorTest {

    @Before
    fun setUp() = assumeTrue("needs -Plive", System.getProperty("mytube.live") == "true")

    private fun assertVideos(videos: List<MediaItemRef>) {
        assertTrue("nothing found", videos.isNotEmpty())
        val odd = videos.filter { it !is Video || it.title.isEmpty() || it.thumbnail == null || it.channelName.isEmpty() }
        assertTrue("incomplete: $odd", odd.isEmpty())
    }

    @Test
    fun video() = runBlocking {
        var early = false
        val page = youTube.watch("aqz-KE-bpKQ") { early = true }
        assertTrue("the streams were not read from the answer for the player", early)
        assertEquals(StreamSources.from(page.info)!!::class, PlaybackSource.Dash::class)
        assertEquals(page.info.duration, page.streams!!.durationSec)
        assertTrue(page.extras.heatMap.size > 50)
        assertTrue(page.extras.commentCount > 0)
        assertVideos(page.extras.endScreen)
        assertTrue(page.extras.related.isNotEmpty())
        assertTrue(page.extras.moreRelated != null)
        assertEquals(page, youTube.cachedWatch("aqz-KE-bpKQ"))
    }

    @Test
    fun search() = runBlocking {
        val first = youTube.search("androd studoi tutorail", SearchOptions())
        assertEquals("android studio tutorial", first.corrected)
        assertTrue(first.items.isNotEmpty() && first.next != null)
        assertEquals(null, youTube.search("androd studoi tutorail", SearchOptions(exact = true)).corrected)
        assertTrue(youTube.suggestions("blend").isNotEmpty())
    }

    @Test
    fun topicsWithAPage() = runBlocking {
        listOf(Topic.GAMING, Topic.NEWS, Topic.SPORTS, Topic.LEARNING).forEach { assertVideos(youTube.topic(it).items) }
    }

    @Test
    fun topicsWithASearch() = runBlocking {
        val music = youTube.topic(Topic.MUSIC).items
        assertVideos(music)
        assertTrue("the chart is missing, only ${music.size} videos", music.size > 50)
        assertVideos(youTube.topic(Topic.PODCASTS).items)
    }

    @Test
    fun channel() = runBlocking {
        val details = youTube.channel("@BlenderOfficial")
        assertTrue(details.channel.id, details.channel.id.startsWith("UC"))
        val latest = youTube.channelTab(details, ChannelTab.VIDEOS).items
        assertVideos(latest)
        val popular = youTube.channelTab(details, ChannelTab.VIDEOS, ChannelOrder.POPULAR).items
        assertVideos(popular)
        assertTrue((popular.first() as Video).views > (latest.first() as Video).views)
        val about = youTube.channelAbout(details)!!
        assertTrue(about.links.isNotEmpty() && about.joinedAt != null && about.views > 0)
        val uploads = youTube.latestUploads(details.channel)
        assertVideos(uploads)
        assertTrue(uploads.all { it.publishedAt != null || it.isLive })
    }

    @Test
    fun comments() = runBlocking {
        val page = youTube.comments("aqz-KE-bpKQ")
        assertTrue(page.count > 0 && !page.disabled)
        val answers = page.comments.items.first { it.replies != null }.replies!!.invoke().items
        assertTrue(answers.isNotEmpty() && answers.all { it.comment.publishedAt != null })
    }

    @Test
    fun live() = runBlocking {
        val streams = youTube.topic(Topic.LIVE).items
        assertVideos(streams)
        val stream = youTube.watch((streams.first() as Video).id)
        assertTrue(stream.streams!!.isLive)
        assertTrue(youTube.liveViewers(stream.info.id)!! > 0)
        val chat = youTube.liveChat(stream.info.liveChatContinuation)
        assertTrue(chat.messages.isNotEmpty() && chat.next != null)
    }

    @Test
    fun playlists() = runBlocking {
        val playlist = youTube.playlist("PLgH5QX0i9K3p9xzYLFGdfYliIRBLVDRV5")
        assertTrue(playlist.playlist.title.isNotEmpty() && playlist.channelId.isNotEmpty())
        assertVideos(playlist.videos.items)
        val mix = youTube.playlist("RDaqz-KE-bpKQ").videos
        assertVideos(mix.items)
        assertTrue((mix.next!!.invoke().items - mix.items.toSet()).isNotEmpty())
        assertVideos(youTube.playlist(HITS).videos.items)
    }

    @Test
    fun shorts() = runBlocking {
        val first: ResultPage<Video> = youTube.firstShorts()
        assertTrue(first.items.isNotEmpty() && first.items.all { it.isShort })
        val feed = youTube.shortsFeed(first.items.first().id)
        assertTrue(feed.items.isNotEmpty() && feed.next != null)
    }

    @Test
    fun volunteers() = runBlocking {
        // Popular enough to have had entries for years.
        assertTrue(SponsorBlock(http).marks("0e3GPea1Tyg").segments.isNotEmpty())
        assertTrue(ReturnYouTubeDislike(http).votes("0e3GPea1Tyg")!!.dislikes > 0)
        assertTrue(DeArrow(http).branding("0e3GPea1Tyg") != null)
    }

    private companion object {
        /** A station of YouTube Music, which looks like a mix but is a normal playlist. */
        const val HITS = "RDCLAK5uy_kUIYz2g4iNum0SG1BzZuz_DHx75c4tHEE"

        /** Leaves two seconds between requests, so that the whole test is no burden. */
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Thread.sleep(2_000)
            chain.proceed(chain.request())
        }.build()

        /** One for all tests, so that what every request needs is only asked for once. The country is one that YouTube's charts leave out. */
        val youTube by lazy { YouTubeRepository(http).also { it.apply(Settings(contentCountry = "BD"), Locale.US) } }
    }
}
