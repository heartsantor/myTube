package io.github.heartsantor.mytube.data

import android.os.SystemClock
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest

/**
 * Ends incognito once nothing was touched and nothing has played for a while.
 *
 * @param limitMin how long that is; 0 for never
 * @param onEnd what is still open belongs to what nobody should find
 */
class IncognitoEnd(
    private val incognito: MutableStateFlow<Boolean>,
    private val limitMin: () -> Int,
    private val isPlaying: () -> Boolean,
    private val onEnd: () -> Unit,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    private var usedAt = clock()

    fun userIsActive() {
        check()
        usedAt = clock()
    }

    fun check() {
        if (!incognito.value) return
        if (isPlaying()) usedAt = clock()
        if (limitMin() == 0 || clock() - usedAt < TimeUnit.MINUTES.toMillis(limitMin().toLong())) return
        // First, because what it stores on the way is not to be stored.
        onEnd()
        incognito.value = false
    }

    /** Stands still while the device sleeps, so whoever comes back has to [check] too. */
    suspend fun watch() {
        incognito.collectLatest { on ->
            usedAt = clock()
            while (on) {
                delay(1.minutes)
                check()
            }
        }
    }
}
