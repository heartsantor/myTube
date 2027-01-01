package io.github.heartsantor.mytube.data.remote

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import org.schabi.newpipe.extractor.downloader.Request as ExtractorRequest

/**
 * Lets NewPipeExtractor make its requests through the app's shared OkHttp client.
 *
 * @param onRefused called when YouTube answers that these are too many requests
 */
class HttpDownloader(
    private val client: OkHttpClient,
    private val onRefused: () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) : Downloader() {
    /** Asks YouTube to leave out what is not for everybody, in the way that networks of schools do it. */
    @Volatile
    var restricted = false

    private val listeners = ThreadLocal<(ExtractorRequest, String) -> Unit>()
    private val shared = ConcurrentHashMap<String, SharedAnswer>()

    /** An answer that is the same for every video. Whoever needs it while it is on its way waits for it, and shares a failure. */
    private class SharedAnswer(val expiresAt: Long, send: () -> Response) : FutureTask<Response>(send)

    /**
     * Runs [extraction] and hands every answer it receives to [onAnswer], right when it arrives.
     *
     * The library only returns what it has made of the answers, but they hold more than that. It
     * works on one thread from start to end, so a listener per thread keeps extractions apart.
     */
    fun <T> listening(onAnswer: (ExtractorRequest, String) -> Unit, extraction: () -> T): T {
        listeners.set(onAnswer)
        try {
            return extraction()
        } finally {
            listeners.remove()
        }
    }

    override fun execute(request: ExtractorRequest): Response {
        val sign = SHARED.entries.find { it.key in request.url() }?.value
        val response = if (sign != null) shared(request, sign) else send(request)
        listeners.get()?.invoke(request, response.responseBody())
        return response
    }

    /**
     * The library asks for the client version and an anonymous visitor id again and again. As in a
     * browser, one of each is kept for a while, and lists that load at the same time wait for it
     * instead of all asking.
     *
     * @param sign is in every good answer. A bad one must not be kept, or nothing would work for an hour.
     */
    private fun shared(request: ExtractorRequest, sign: String): Response {
        val key = request.url() + request.dataToSend()?.decodeToString().orEmpty()
        val answer = shared.compute(key) { _, last ->
            last?.takeIf { clock() < it.expiresAt } ?: SharedAnswer(clock() + SHARED_FOR_MS) { send(request) }
        }!!
        // Does nothing when somebody else has started it already.
        answer.run()
        try {
            return answer.get().also { if (it.responseCode() != 200 || sign !in it.responseBody()) shared.remove(key, answer) }
        } catch (e: ExecutionException) {
            shared.remove(key, answer)
            throw e.cause ?: e
        }
    }

    private fun send(request: ExtractorRequest): Response {
        val builder = Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
            .header("User-Agent", USER_AGENT)
            .apply { if (restricted) header("YouTube-Restrict", "Moderate") }

        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }

        client.newCall(builder.build()).execute().use { response ->
            if (response.code == 429) {
                onRefused()
                throw ReCaptchaException("Too many requests", request.url())
            }
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                response.body.string(),
                response.request.url.toString(),
            )
        }
    }

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0"

        private val SHARED = mapOf("/sw.js_data" to ")]}'", "/v1/visitor_id" to "\"visitorData\"")
        private const val SHARED_FOR_MS = 60 * 60_000L
    }
}
