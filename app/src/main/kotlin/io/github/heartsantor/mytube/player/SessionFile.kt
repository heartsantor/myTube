package io.github.heartsantor.mytube.player

import android.content.Context
import io.github.heartsantor.mytube.model.Video
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** What was playing when the app was last used. */
@Serializable
internal data class LastSession(
    val videos: List<Video>,
    val index: Int,
    val positionMs: Long,
    val audioOnly: Boolean,
    val savedAt: Long,
    val byHand: Boolean = false,
    val source: OpenList? = null,
) {
    val queue get() = PlayQueue(videos, index, byHand, source)

    companion object {
        private const val KEEP_BEFORE = 50
        private const val KEEP_AFTER = 150

        /** Only the part of a very long queue around the current video is kept. */
        fun of(queue: PlayQueue, positionMs: Long, audioOnly: Boolean, now: Long): LastSession {
            val from = (queue.index - KEEP_BEFORE).coerceAtLeast(0)
            val to = (queue.index + 1 + KEEP_AFTER).coerceAtMost(queue.videos.size)
            val videos = queue.videos.subList(from, to).toList()
            return LastSession(videos, queue.index - from, positionMs, audioOnly, now, queue.byHand, queue.source)
        }
    }
}

/** Keeps the [LastSession] in a small file, so playback can go on after the system has ended the app. */
internal class SessionFile(private val file: File) {
    /** One at a time, so that a late write cannot bring back what was deleted. */
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)

    /** A quick look from the outside, without reading it. */
    val isRecent get() = System.currentTimeMillis() - file.lastModified() in 0..MAX_AGE_MS

    suspend fun write(session: LastSession) = withContext(dispatcher) {
        try {
            // A half-written file would lose the session, so the finished one takes its place.
            val draft = File(file.path + ".new")
            draft.writeText(json.encodeToString(session))
            draft.renameTo(file)
        } catch (_: IOException) {
            // A full disk only costs the convenience of going on later.
        }
    }

    /** Null when there is none, or when it is from another day and would only surprise. */
    suspend fun read(now: Long): LastSession? = withContext(dispatcher) {
        try {
            json.decodeFromString<LastSession>(file.readText())
                .takeIf { it.queue.current != null && now - it.savedAt in 0..MAX_AGE_MS }
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        }
    }

    suspend fun delete() {
        withContext(dispatcher) { file.delete() }
    }

    companion object {
        private val MAX_AGE_MS = TimeUnit.HOURS.toMillis(12)
        private val json = Json { ignoreUnknownKeys = true }

        fun of(context: Context) = SessionFile(File(context.filesDir, "session.json"))
    }
}
