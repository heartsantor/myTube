package io.github.heartsantor.mytube.player

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Goes to the second server that the link of a stream names when the first one does not answer.
 *
 * The first one is near, but when few people around have watched a video, it can take a minute until it has it.
 *
 * @param clock milliseconds
 */
internal class SecondServer(private val clock: () -> Long = System::currentTimeMillis) : Interceptor {
    private val slowUntil = ConcurrentHashMap<String, Long>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val near = request.url.host
        val second = of(request.url.toString()) ?: return chain.proceed(request)
        if (clock() >= (slowUntil[near] ?: 0)) {
            try {
                return chain.withConnectTimeout(PATIENCE_MS, TimeUnit.MILLISECONDS)
                    .withReadTimeout(PATIENCE_MS, TimeUnit.MILLISECONDS)
                    .proceed(request)
            } catch (e: IOException) {
                if (chain.call().isCanceled() || (e !is SocketTimeoutException && e !is ConnectException)) throw e
                slowUntil[near] = clock() + AVOIDED_MS
            }
        }
        try {
            return chain.proceed(request.newBuilder().url(second).build())
        } catch (e: IOException) {
            slowUntil.remove(near)
            throw e
        }
    }

    companion object {
        private const val PATIENCE_MS = 2_500
        private const val AVOIDED_MS = 5 * 60_000L

        /** The same stream on the second server, or null if [link] names only one. */
        fun of(link: String): String? {
            // Separate streams have these values behind the question mark, the others in the path.
            fun value(name: String) = Regex("[?&/]$name[=/]([^&/]+)").find(link)?.groupValues?.get(1)
            val server = value("mn")?.split("%2C", ",")?.getOrNull(1) ?: return null
            val number = value("fvip") ?: return null
            val host = link.substringAfter("://").substringBefore('/')
            return link.replaceFirst(host, "rr$number---$server.googlevideo.com").takeIf { it != link }
        }
    }
}
