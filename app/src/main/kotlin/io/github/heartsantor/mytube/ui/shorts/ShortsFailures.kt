package io.github.heartsantor.mytube.ui.shorts

/** Counts Shorts that do not play. When nothing works any more, going on would only hide the reason. */
internal class ShortsFailures {
    private val played = HashSet<String>()
    private var inARow = 0

    /** To be called once it has a picture. That it was found says nothing about what this device can play. */
    fun plays(videoId: String) {
        if (played.add(videoId)) inARow = 0
    }

    /** Counts as a failure when it returns true. */
    fun maySkip(): Boolean {
        if (inARow == MAX) return false
        inARow++
        return true
    }

    private companion object {
        const val MAX = 3
    }
}
