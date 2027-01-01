package io.github.heartsantor.mytube.data.remote

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class HttpDownloaderTest {
    private val asked = AtomicInteger()
    private var code = 200
    private var refused = 0

    @Volatile
    private var text = "\"visitorData\""
    private var now = 0L
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        Thread.sleep(20)
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
            .body("$text ${asked.incrementAndGet()}".toResponseBody()).build()
    }.build()
    private val downloader = HttpDownloader(client, onRefused = { refused++ }) { now }

    private fun visitorId(body: String = "a") =
        downloader.post("https://youtubei.googleapis.com/youtubei/v1/visitor_id?x", null, body.encodeToByteArray()).responseBody()

    @Test
    fun `shared answers are asked for once and again after an hour`() {
        assertEquals(List(8) { "$text 1" }, together { visitorId() })
        assertEquals("$text 2", visitorId(body = "another language"))
        now = 60 * 60_000L
        assertEquals("$text 3", visitorId())
    }

    private fun <T> together(block: () -> T): List<T> {
        val results = ConcurrentLinkedQueue<T>()
        List(8) { thread { results += block() } }.forEach { it.join() }
        return results.toList()
    }

    @Test
    fun `whoever waits for a shared answer shares its failure`() {
        code = 429
        assertEquals(8, together { runCatching { visitorId() }.exceptionOrNull() }.filterIsInstance<ReCaptchaException>().size)
        assertTrue("${asked.get()} requests", asked.get() < 8)
        code = 200
        assertTrue(visitorId().startsWith(text))
    }

    @Test
    fun `an answer that is no use is not kept`() {
        val good = text
        text = "<html>"
        visitorId()
        text = good
        assertEquals("$good 2", visitorId())
        assertEquals("$good 2", visitorId())
    }

    @Test
    fun `errors and everything else are not kept`() {
        code = 500
        visitorId()
        visitorId()
        code = 200
        repeat(2) { downloader.get("https://www.youtube.com/feeds/videos.xml") }
        assertEquals(4, asked.get())
    }

    @Test
    fun `too many requests are reported`() {
        code = 429
        assertThrows(ReCaptchaException::class.java) { downloader.get("https://www.youtube.com/") }
        assertEquals(1, refused)
    }

    @Test
    fun `listener hears only the answers of its own thread and until the end`() {
        text = "answer"
        val heard = mutableListOf<String>()
        val result = downloader.listening({ request, body -> heard += request.url().substringAfterLast('/') + " " + body }) {
            downloader.get("https://a.b/one")
            thread { downloader.get("https://a.b/other") }.join()
            downloader.get("https://a.b/two").responseBody()
        }
        downloader.get("https://a.b/later")
        assertEquals(listOf("one answer 1", "two answer 3"), heard)
        assertEquals("answer 3", result)
    }

    @Test
    fun `listener can end an extraction early`() {
        assertThrows(IllegalStateException::class.java) {
            downloader.listening({ _, _ -> error("enough") }) { downloader.get("https://a.b/one") }
        }
        // The next extraction on this thread is not disturbed.
        assertTrue(downloader.get("https://a.b/two").responseBody().isNotEmpty())
    }
}
