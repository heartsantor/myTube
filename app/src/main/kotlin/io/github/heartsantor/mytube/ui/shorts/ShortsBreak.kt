package io.github.heartsantor.mytube.ui.shorts

/** When the time for today is over, a running Short may still come to its end. */
internal class ShortsBreak {
    private var lastRound: Any? = null

    /**
     * @param over the time for today is used up
     * @param round differs for every Short and for every time it starts again; null while none is there
     */
    fun isDue(over: Boolean, round: Any?): Boolean {
        if (!over) {
            lastRound = null
            return false
        }
        if (round == null) return true
        if (lastRound == null) lastRound = round
        return round != lastRound
    }
}
