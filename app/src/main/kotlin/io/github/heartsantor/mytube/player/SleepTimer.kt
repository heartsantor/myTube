package io.github.heartsantor.mytube.player

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Ends playback after some time, or with the current video. The last seconds get quieter, so that the silence
 * does not wake anybody.
 *
 * @param waitsForEnd whether the running video may end when the time is up
 * @param onWait the end of the video has to come now, whatever repeats
 */
internal class SleepTimer(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<PlaybackState>,
    private val clock: () -> Long,
    private val setVolume: (Float) -> Unit,
    private val waitsForEnd: () -> Boolean,
    private val onWait: () -> Unit,
    private val onSleep: () -> Unit,
) {
    private var job: Job? = null

    fun start(minutes: Int) = startUntil(clock() + TimeUnit.MINUTES.toMillis(minutes.toLong()))

    /** Without a running timer this starts one. */
    fun extend(minutes: Int) = startUntil((state.value.sleepAtMs ?: clock()) + TimeUnit.MINUTES.toMillis(minutes.toLong()))

    fun atEndOfVideo() {
        cancel()
        state.update { it.copy(sleepAtEnd = true) }
        onWait()
    }

    fun cancel() {
        job?.cancel()
        setVolume(1f)
        state.update { it.copy(sleepAtMs = null, sleepAtEnd = false) }
    }

    /** A timer that ran out while the device slept must not stop what is started the next morning. */
    fun dropIfOver() {
        val endMs = state.value.sleepAtMs ?: return
        if (endMs <= clock()) cancel()
    }

    private fun startUntil(endMs: Long) {
        cancel()
        state.update { it.copy(sleepAtMs = endMs) }
        job = scope.launch {
            while (true) {
                val left = endMs - clock()
                if (left <= 0) break
                if (left <= FADE_MS && !waitsForEnd()) setVolume(left.toFloat() / FADE_MS)
                // Time does not pass for delay() while the device sleeps, so it is checked again from time to time.
                delay(if (left > FADE_MS) (left - FADE_MS).coerceAtMost(CHECK_MS) else FADE_STEP_MS)
            }
            if (waitsForEnd()) return@launch atEndOfVideo()
            onSleep()
            cancel()
        }
    }

    private companion object {
        const val FADE_MS = 10_000L
        const val FADE_STEP_MS = 200L
        const val CHECK_MS = 60_000L
    }
}
