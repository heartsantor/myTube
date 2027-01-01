package io.github.heartsantor.mytube.data.remote

import org.schabi.newpipe.extractor.stream.StreamInfo
import java.util.Collections

/** A map for several threads that forgets what has not been used for longest. */
internal fun <K, V> recentlyUsed(size: Int): MutableMap<K, V> = Collections.synchronizedMap(
    object : LinkedHashMap<K, V>(size, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<K, V>) = this.size > size
    },
)

/** The page of a video. [streams] is null when only [info] knows how to play it. */
class WatchPage(val info: StreamInfo, val extras: WatchExtras, val streams: PlayerStreams?)

/** Remembers the videos opened last, for as long as their addresses work. */
internal class WatchCache(private val clock: () -> Long = System::currentTimeMillis) {
    private class Entry(val page: WatchPage, val staleAt: Long)

    private val entries = recentlyUsed<String, Entry>(SIZE)

    fun put(videoId: String, page: WatchPage) {
        val soon = clock() + MAX_WITHOUT_EXPIRY_MS
        val streams = page.streams
        val staleAt = when {
            streams == null -> soon
            streams.isLive -> minOf(soon, streams.expiresAt - MARGIN_MS)
            else -> streams.expiresAt - MARGIN_MS
        }
        entries[videoId] = Entry(page, staleAt)
    }

    fun page(videoId: String): WatchPage? {
        val entry = entries[videoId] ?: return null
        if (clock() < entry.staleAt) return entry.page
        entries.remove(videoId)
        return null
    }

    private companion object {
        const val SIZE = 20
        const val MAX_WITHOUT_EXPIRY_MS = 60 * 60_000L

        /** Playing takes a while, so addresses that are about to expire are no use. */
        const val MARGIN_MS = 10 * 60_000L
    }
}
