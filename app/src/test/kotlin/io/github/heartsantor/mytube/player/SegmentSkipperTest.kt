package io.github.heartsantor.mytube.player

import androidx.media3.common.Player
import io.github.heartsantor.mytube.data.remote.SkipSegment
import io.github.heartsantor.mytube.data.remote.VideoMarks
import io.github.heartsantor.mytube.data.settings.SegmentAction
import io.github.heartsantor.mytube.data.settings.SegmentCategory
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SegmentSkipperTest {
    private val sponsor = SkipSegment("a", SegmentCategory.SPONSOR, 10_000, 20_000)
    private val intro = SkipSegment("b", SegmentCategory.INTRO, 30_000, 40_000)
    private val state = MutableStateFlow(PlaybackState(marks = VideoMarks(listOf(sponsor, intro))))
    private val jumps = mutableListOf<Long>()
    private val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, arguments ->
        check(method.name == "seekTo") { "${method.name} is not expected here" }
        jumps += arguments[0] as Long
        null
    } as Player

    private fun TestScope.skipper() = SegmentSkipper(player, backgroundScope, state) {
        if (it == SegmentCategory.SPONSOR) SegmentAction.SKIP else SegmentAction.ASK
    }

    @Test
    fun `tells when to look again`() = runTest {
        val skipper = skipper()
        assertEquals(10_000L, skipper.check(0))
        assertEquals(30_000L, skipper.check(25_000))
        assertEquals(39_000L, skipper.check(30_000))
        assertNull(skipper.check(39_500))
    }

    @Test
    fun `skips a sponsor and says so for a moment`() = runTest {
        assertEquals(30_000L, skipper().check(12_000))
        assertEquals(listOf(20_000L), jumps)
        assertEquals(sponsor, state.value.skipped)
        advanceTimeBy(4_001)
        assertNull(state.value.skipped)
    }

    @Test
    fun `a skip that was undone does not happen again`() = runTest {
        val skipper = skipper()
        skipper.check(12_000)
        skipper.undo()
        assertEquals(listOf(20_000L, 10_000L), jumps)
        skipper.check(10_000)
        assertEquals(2, jumps.size)
        assertNull(state.value.skipped)

        // With another video everything starts again.
        skipper.reset()
        skipper.check(10_000)
        assertEquals(3, jumps.size)
    }

    @Test
    fun `an intro is only offered`() = runTest {
        val skipper = skipper()
        skipper.check(30_000)
        assertEquals(intro, state.value.offeredSkip)
        assertEquals(emptyList<Long>(), jumps)
        skipper.check(39_500)
        assertNull(state.value.offeredSkip)
        skipper.check(31_000)
        skipper.skip(intro)
        assertEquals(listOf(40_000L), jumps)
        assertNull(state.value.offeredSkip)
    }

    @Test
    fun `landing just before the end of a segment is good enough`() {
        assertNull(segmentAt(19_500, listOf(sponsor), emptySet()))
        assertEquals(sponsor, segmentAt(18_999, listOf(sponsor), emptySet()))
    }
}
