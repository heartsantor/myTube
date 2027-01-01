package io.github.heartsantor.mytube.benchmark

import android.content.Intent
import android.net.Uri
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until

internal val appId: String
    get() = InstrumentationRegistry.getArguments().getString("targetAppId") ?: error("targetAppId is missing")

/** "Big Buck Bunny" from the Blender Foundation, under a free licence and unlikely to disappear. */
private const val VIDEO = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"
private const val WAIT_MS = 10_000L

/** Each step takes 5 ms, so the finger is quick enough for the list to go on by itself. */
private const val FLING_STEPS = 12
private const val FLING_MS = 1_500L

/** What people do most. Few steps on purpose, because every one of them asks YouTube for something. */
internal fun MacrobenchmarkScope.openHome() {
    pressHome()
    startActivityAndWait()
    device.wait(Until.hasObject(By.text("Home")), WAIT_MS)
}

/** By place on the screen, because what is there may be replaced while it is loading. */
internal fun MacrobenchmarkScope.scrollList() {
    device.wait(Until.hasObject(By.scrollable(true)), WAIT_MS)
    val x = device.displayWidth / 2
    val low = device.displayHeight * 3 / 4
    val high = device.displayHeight * 2 / 5
    repeat(3) { fling(x, low, high) }
    fling(x, high, low)
    device.waitForIdle()
}

private fun MacrobenchmarkScope.fling(x: Int, fromY: Int, toY: Int) {
    device.swipe(x, fromY, x, toY, FLING_STEPS)
    device.waitForIdle(FLING_MS)
}

internal fun MacrobenchmarkScope.visitTabs() {
    listOf("Subscriptions", "You", "Home").forEach { tab ->
        device.wait(Until.findObject(By.text(tab)), WAIT_MS)?.click()
        device.waitForIdle()
    }
}

internal fun MacrobenchmarkScope.watchVideo() {
    startActivityAndWait(Intent(Intent.ACTION_VIEW, Uri.parse(VIDEO)).setPackage(appId))
    device.wait(Until.hasObject(By.textContains("Blender")), WAIT_MS)
    device.waitForIdle()
    scrollList()
    device.pressBack()
    device.waitForIdle()
}
