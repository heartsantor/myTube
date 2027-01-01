package io.github.heartsantor.mytube.player

import java.util.concurrent.TimeUnit

/** Notices when nobody has touched anything for a long time, so that a forgotten device does not play all night. */
internal class StillWatching(private val clock: () -> Long) {
    private var activeAt = clock()

    fun userIsActive() {
        activeAt = clock()
    }

    /** @param costly a picture over mobile data may cost money, so the question comes earlier */
    fun isDue(costly: Boolean): Boolean = clock() - activeAt >= if (costly) ON_MOBILE_DATA_MS else USUALLY_MS

    private companion object {
        val USUALLY_MS = TimeUnit.HOURS.toMillis(4)
        val ON_MOBILE_DATA_MS = TimeUnit.MINUTES.toMillis(30)
    }
}
