package io.github.heartsantor.mytube.player

import android.os.SystemClock
import android.util.Log
import io.github.heartsantor.mytube.BuildConfig

/** Measures the way from the tap to the first picture and writes one line about it to the log of debug builds. */
internal class PlayStart(private val network: Network) {
    private var videoId = ""
    private var startedAt = 0L
    private val steps = mutableListOf<String>()

    fun begin(videoId: String) {
        this.videoId = videoId
        startedAt = SystemClock.elapsedRealtime()
        steps.clear()
    }

    fun mark(step: String) {
        if (startedAt != 0L) steps += "$step ${SystemClock.elapsedRealtime() - startedAt}"
    }

    fun finish(step: String) {
        if (startedAt == 0L) return
        mark(step)
        startedAt = 0
        if (!BuildConfig.DEBUG) return
        val connection = if (network.isMetered) "metered" else "unmetered"
        Log.d("PlayStart", "$videoId ${steps.joinToString()} ms, $connection")
    }
}
