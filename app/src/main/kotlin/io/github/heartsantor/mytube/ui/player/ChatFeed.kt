package io.github.heartsantor.mytube.ui.player

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.AnnotatedString
import io.github.heartsantor.mytube.data.remote.ChatPage
import io.github.heartsantor.mytube.data.remote.ChatReplayPage
import io.github.heartsantor.mytube.model.ChatMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.abs

/** A message that is ready to be drawn. */
@Immutable
class ChatItem(val message: ChatMessage, val text: AnnotatedString) {
    companion object {
        fun from(message: ChatMessage) = ChatItem(message, htmlText(message.textHtml))
    }
}

/** The chat of a stream, while it is running or afterwards together with the picture. */
@Stable
class ChatFeed(
    private val live: suspend (token: String) -> ChatPage,
    private val recorded: suspend (token: String, positionMs: Long) -> ChatReplayPage,
    private val prepare: (ChatMessage) -> ChatItem,
) {
    enum class Status { LOADING, READY, OVER, FAILED }

    /** Oldest first. */
    var messages by mutableStateOf(emptyList<ChatItem>())
        private set
    var status by mutableStateOf(Status.LOADING)
        private set

    /** Starts the chat with every message, once YouTube has said how. */
    var allMessages by mutableStateOf<String?>(null)
        private set

    private var window: ReplayWindow? = null

    /** To be called before another kind of messages is read. */
    fun clear() {
        messages = emptyList()
        window = null
        status = Status.LOADING
    }

    /** Reads a running chat until it ends or the caller stops, which it has to do while nobody is looking. */
    suspend fun follow(token: String) = reporting {
        // Starting over brings the newest messages, however long nobody has looked.
        var next = token
        while (true) {
            val page = patiently { live(next) }
            if (page.allMessages != null) allMessages = page.allMessages
            val new = withContext(Dispatchers.Default) { page.messages.map(prepare) }
            messages = (messages + new).distinctBy { it.message.id }.takeLast(KEPT_MESSAGES)
            status = Status.READY
            next = page.next ?: return@reporting
            delay(page.waitMs)
        }
    }

    /** Shows what had been written at the position of the video, also after a jump. */
    suspend fun replay(token: String, positionMs: () -> Long) = reporting {
        while (true) {
            val now = positionMs()
            val loaded = window?.takeIf { it.reaches(now) }
            if (loaded == null && window != null) {
                // Somebody who looks for a place jumps several times.
                delay(SETTLE_MS)
                if (abs(positionMs() - now) > MAX_DRIFT_MS) continue
            }
            val part = loaded?.let { extended(it, now) } ?: startingAt(token, now)
            window = part
            val visible = part.shownAt(positionMs())
            if (visible != messages) messages = visible
            status = Status.READY
            delay(TICK_MS)
        }
    }

    private suspend fun startingAt(token: String, now: Long): ReplayWindow {
        status = Status.LOADING
        val page = patiently { recorded(token, now) }
        if (page.allMessages != null) allMessages = page.allMessages
        return ReplayWindow.startingAt(now, prepared(page), page.next)
    }

    private suspend fun extended(loaded: ReplayWindow, now: Long): ReplayWindow {
        val next = loaded.nextAt(now) ?: return loaded
        val page = patiently { recorded(next, now) }
        return loaded.plus(prepared(page), page.next, now)
    }

    private suspend fun prepared(page: ChatReplayPage) = withContext(Dispatchers.Default) { page.messages.map(prepare) }

    private suspend fun reporting(read: suspend () -> Unit) {
        if (status != Status.READY) status = Status.LOADING
        status = try {
            read()
            Status.OVER
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Status.FAILED
        }
    }

    /** A short loss of the connection is not worth a question. YouTube asking to slow down is no [IOException]. */
    private suspend fun <T> patiently(load: suspend () -> T): T {
        repeat(TRIES) { failures ->
            try {
                return load()
            } catch (_: IOException) {
                delay(FIRST_RETRY_MS shl failures)
            }
        }
        return load()
    }

    private companion object {
        const val TICK_MS = 500L
        const val SETTLE_MS = 700L

        /** More than a video moves by itself in that time, even at four times the speed. */
        const val MAX_DRIFT_MS = 4_000L
        const val TRIES = 3
        const val FIRST_RETRY_MS = 2_000L
    }
}

internal const val KEPT_MESSAGES = 300

/**
 * The part of a recorded chat that is loaded: everything that was written from [fromMs] to [untilMs].
 *
 * @param messages sorted by position
 * @param next for the part after it, null at the end of the chat
 */
internal class ReplayWindow private constructor(
    val fromMs: Long,
    val untilMs: Long,
    val messages: List<ChatItem>,
    val next: String?,
) {
    /** False after a jump to somewhere else. A little ahead the part after this one is the faster way. */
    fun reaches(positionMs: Long): Boolean = positionMs >= fromMs && (next == null || positionMs <= untilMs + GAP_MS)

    /** The token for the following part when it is time to load it. */
    fun nextAt(positionMs: Long): String? = next?.takeIf { positionMs > untilMs - AHEAD_MS }

    fun shownAt(positionMs: Long): List<ChatItem> {
        val end = messages.indexAt(positionMs) { it.positionMs } + 1
        return messages.subList((end - KEPT_MESSAGES).coerceAtLeast(0), end)
    }

    /** Lets go of what is too old to be shown at [nowMs]. */
    fun plus(more: List<ChatItem>, next: String?, nowMs: Long): ReplayWindow {
        val old = (messages.indexAt(nowMs) { it.positionMs } + 1 - KEPT_MESSAGES).coerceAtLeast(0)
        val kept = messages.drop(old)
        return ReplayWindow(
            fromMs = if (old == 0) fromMs else kept.first().positionMs,
            untilMs = until(more, untilMs),
            messages = (kept + more).distinctBy { it.message.id }.sortedBy { it.positionMs },
            next = next,
        )
    }

    companion object {
        private const val GAP_MS = 30_000L
        private const val AHEAD_MS = 5_000L

        /** What an empty answer counts for. Otherwise a quiet part would be asked for over and over. */
        private const val QUIET_MS = 15_000L

        fun startingAt(positionMs: Long, messages: List<ChatItem>, next: String?): ReplayWindow {
            val sorted = messages.sortedBy { it.positionMs }
            return ReplayWindow(minOf(positionMs, sorted.firstOrNull()?.positionMs ?: positionMs), until(sorted, positionMs), sorted, next)
        }

        private fun until(messages: List<ChatItem>, knownMs: Long): Long =
            messages.maxOfOrNull { it.positionMs }?.takeIf { it > knownMs } ?: (knownMs + QUIET_MS)
    }
}

private val ChatItem.positionMs: Long get() = message.positionMs ?: 0
