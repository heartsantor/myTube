package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.remote.ChannelTab
import io.github.heartsantor.mytube.data.remote.HomeFeed
import io.github.heartsantor.mytube.data.remote.SearchFilter
import io.github.heartsantor.mytube.data.remote.SponsorBlock
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.PlaybackSource
import io.github.heartsantor.mytube.player.StreamSources
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

/** Checks the real YouTube. Run with: ./gradlew testDebugUnitTest -Plive --tests '*LiveExtractorTest*' */
class LiveExtractorTest {
    private val http = OkHttpClient()
    private lateinit var youTube: YouTubeRepository

    @Before
    fun setUp() {
        assumeTrue("needs -Plive", System.getProperty("mytube.live") == "true")
        youTube = YouTubeRepository(http)
        youTube.applyLocale(Settings(), Locale.US)
    }

    @Test
    fun video() = runBlocking {
        val info = youTube.stream("aqz-KE-bpKQ")
        val source = StreamSources.from(info)
        assertTrue("expected one adaptive manifest, got $source", source is PlaybackSource.Dash)
        assertTrue(info.relatedItems.isNotEmpty())
    }

    @Test
    fun search() = runBlocking {
        val first = youTube.search("blender", SearchFilter.ALL)
        assertTrue(first.items.any { it is Video })
        assertTrue(first.next!!.invoke().items.isNotEmpty())
        assertTrue(youTube.search("blender", SearchFilter.CHANNELS).items.all { it is Channel })
        assertTrue(youTube.suggestions("blend").isNotEmpty())
    }

    @Test
    fun homeFeeds() = runBlocking {
        // Also from a country that YouTube's own charts leave out.
        youTube.applyLocale(Settings(contentCountry = "BD"), Locale.US)
        val sizes = HomeFeed.entries.associateWith { feed -> runCatching { youTube.homeFeed(feed).items.size } }
        assertTrue(sizes.toString(), sizes.values.all { (it.getOrNull() ?: 0) > 0 })
    }

    @Test
    fun channel() = runBlocking {
        val details = youTube.channel("@BlenderOfficial")
        assertTrue(details.channel.id, details.channel.id.startsWith("UC"))
        details.tabs.forEach { tab ->
            assertTrue(tab.name, youTube.channelTab(details, tab).items.isNotEmpty())
        }
        assertTrue(ChannelTab.VIDEOS in details.tabs)
        val uploads = youTube.latestUploads(details.channel)
        assertTrue(uploads.isNotEmpty())
        val odd = uploads.filter { it.channelId != details.channel.id || it.durationSec <= 0 }
        assertTrue("$odd", odd.isEmpty())
    }

    @Test
    fun comments() = runBlocking {
        val page = youTube.comments("aqz-KE-bpKQ")
        assertTrue(page.comments.items.isNotEmpty())
        val withReplies = page.comments.items.first { it.replies != null }
        assertTrue(withReplies.replies!!.invoke().items.isNotEmpty())
    }

    @Test
    fun liveChat() = runBlocking {
        val token = youTube.homeFeed(HomeFeed.LIVE).items.take(4)
            .firstNotNullOf { runCatching { youTube.stream(it.id).liveChatContinuation }.getOrNull() }
        val page = youTube.comments("aqz-KE-bpKQ", token)
        assertTrue(page.isLiveChat)
        assertTrue(page.comments.items.isNotEmpty())
        // The next page is the same chat a moment later.
        assertTrue(page.comments.next != null)
    }

    @Test
    fun sponsorBlock() = runBlocking {
        // Popular enough to have had segments for years.
        assertTrue(SponsorBlock(http).segments("0e3GPea1Tyg").isNotEmpty())
    }
}
