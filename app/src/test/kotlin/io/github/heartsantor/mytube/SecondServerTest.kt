package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.player.SecondServer
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class SecondServerTest {
    private val link = "https://rr5---sn-near.googlevideo.com/videoplayback?expire=1&mn=sn-near%2Csn-far&fvip=3"
    private val near = "rr5---sn-near.googlevideo.com"
    private val far = "rr3---sn-far.googlevideo.com"
    private val silent = mutableSetOf<String>()
    private val asked = mutableListOf<String>()
    private var now = 0L

    private val internet = Interceptor { chain ->
        val host = chain.request().url.host
        asked += host
        if (host in silent) throw SocketTimeoutException()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_2).code(200).message("").body(host.toResponseBody()).build()
    }
    private val client = OkHttpClient.Builder().addInterceptor(SecondServer { now }).addInterceptor(internet).build()

    private fun get(url: String = link) = client.newCall(Request.Builder().url(url).build()).execute().use { it.body.string() }

    @Test
    fun `both kinds of links name a second server`() {
        assertEquals(link.replace(near, far), SecondServer.of(link))
        val part = "https://$near/videoplayback/id/7/itag/603/mn/sn-near,sn-far/fvip/3/file/seg.ts"
        assertEquals(part.replaceFirst(near, far), SecondServer.of(part))
        assertNull(SecondServer.of(link.replace("%2Csn-far", "")))
        assertNull(SecondServer.of(link.replace(near, far)))
        assertNull(SecondServer.of("https://example.org/video"))
    }

    @Test
    fun `a silent server is left alone for a while`() {
        assertEquals(near, get())
        silent += near
        assertEquals(far, get())
        silent.clear()
        assertEquals(far, get())
        now += 6 * 60_000
        assertEquals(near, get())
        assertEquals(listOf(near, near, far, far, near), asked)
    }

    @Test
    fun `when both are silent the first one gets the next chance`() {
        silent += listOf(near, far)
        assertThrows(IOException::class.java) { get() }
        silent -= near
        assertEquals(near, get())
    }
}
