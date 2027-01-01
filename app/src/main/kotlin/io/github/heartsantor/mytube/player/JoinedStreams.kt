package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.data.remote.recentlyUsed

/**
 * Knows when to play the one stream with picture and sound instead of separate ones.
 *
 * At times YouTube stops to send the separate streams after the first minute, for as long as the app keeps its
 * anonymous visitor number. The joined one, which is in the same answer, goes on to the end. It is only the second
 * choice, because it can have fewer sizes and the sound is a little worse.
 *
 * @param clock milliseconds
 */
internal class JoinedStreams(private val clock: () -> Long = System::currentTimeMillis) {
    private val offered = recentlyUsed<String, Boolean>(20)
    private var refusedUntil = 0L

    val areBetter get() = clock() < refusedUntil

    /** @param offered whether the answer about this video has a joined stream */
    fun note(videoId: String, offered: Boolean) {
        this.offered[videoId] = offered
    }

    /**
     * To be told when YouTube does not send a stream any more.
     *
     * @param link of the stream. An old one does not work for another reason.
     * @return whether the video has to be loaded again, now as a joined stream
     */
    fun onRefused(videoId: String, link: String?): Boolean {
        val expiresAt = link?.let { EXPIRY.find(it) }?.groupValues?.get(1)?.toLongOrNull() ?: return false
        if (areBetter || expiresAt * 1000 < clock() || offered[videoId] != true) return false
        refusedUntil = clock() + REMEMBERED_MS
        return true
    }

    private companion object {
        /** Only separate streams have it in this form. */
        val EXPIRY = Regex("[?&]expire=(\\d+)")
        /** As long as the visitor number is kept. */
        const val REMEMBERED_MS = 60 * 60_000L
    }
}
