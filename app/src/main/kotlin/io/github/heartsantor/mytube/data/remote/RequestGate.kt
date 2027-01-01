package io.github.heartsantor.mytube.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

/**
 * Every request to YouTube passes here, so that all parts of the app together stay polite.
 *
 * What somebody waits for goes at once. Work in the background lets that go first, uses only a few
 * connections, and rests for a while after YouTube has asked to slow down.
 */
internal class RequestGate(private val clock: () -> Long = System::currentTimeMillis) {
    private val waitedFor = MutableStateFlow(0)
    private val places = Semaphore(PLACES)

    @Volatile
    private var restsUntil = 0L

    suspend fun <T> now(block: suspend () -> T): T {
        waitedFor.update { it + 1 }
        try {
            return withContext(Dispatchers.IO) { block() }
        } finally {
            waitedFor.update { it - 1 }
        }
    }

    /** Fails without asking YouTube while the background rests. */
    suspend fun <T> later(block: suspend () -> T): T = places.withPermit {
        waitedFor.first { it == 0 }
        if (clock() < restsUntil) throw ReCaptchaException("Too many requests a short while ago", "https://www.youtube.com")
        withContext(Dispatchers.IO) { block() }
    }

    /** After YouTube has asked to slow down. */
    fun rest() {
        restsUntil = clock() + REST_MS
    }

    private companion object {
        const val PLACES = 4
        const val REST_MS = 30 * 60_000L
    }
}

/** Allows something [times] an hour. */
internal class HourlyLimit(private val times: Int, private val clock: () -> Long = System::currentTimeMillis) {
    private val starts = ArrayDeque<Long>()

    /** Counts as a start when it returns true. */
    @Synchronized
    fun tryStart(): Boolean {
        val now = clock()
        starts.removeAll { now - it >= HOUR_MS }
        if (starts.size >= times) return false
        starts += now
        return true
    }

    private companion object {
        const val HOUR_MS = 60 * 60_000L
    }
}
