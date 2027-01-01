package io.github.heartsantor.mytube.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Records which code runs, so that Android can compile it before the app is used for the first time. */
@RunWith(AndroidJUnit4::class)
class BaselineProfile {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startup() = rule.collect(appId, maxIterations = 4, stableIterations = 2, includeInStartupProfile = true) { openHome() }

    @Test
    fun use() = rule.collect(appId, maxIterations = 2, stableIterations = 1) {
        openHome()
        scrollList()
        visitTabs()
        watchVideo()
    }
}
