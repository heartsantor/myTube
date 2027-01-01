package io.github.heartsantor.mytube.data.remote

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.util.concurrent.CopyOnWriteArrayList

/** Answers requests without a network and remembers them as "path body". A null from [answer] is a 404. */
internal class FakeYouTube(private val answer: (Request, String) -> Pair<Int, String>?) {
    val requests = CopyOnWriteArrayList<String>()

    val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val sent = Buffer().also { request.body?.writeTo(it) }.readUtf8()
        val path = request.url.encodedPath.removePrefix("/youtubei/v1/")
        val (code, body) = when (path) {
            "/sw.js_data" -> 200 to """)]}'[[0,0,[[[0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,"2.20270101.00.00"]]]]]"""
            "visitor_id" -> 200 to """{"responseContext":{"visitorData":"a made-up id that is long enough"}}"""
            else -> {
                requests += "$path $sent"
                answer(request, sent) ?: (404 to "{}")
            }
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody()).build()
    }.build()
}
