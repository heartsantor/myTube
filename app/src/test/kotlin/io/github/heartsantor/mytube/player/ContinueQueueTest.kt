package io.github.heartsantor.mytube.player

import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContinueQueueTest {
    private val details = VideoDetails("", -1, -1, false, "", emptyList(), emptyList(), null, false, null)
    private val state = MutableStateFlow(PlaybackState())
    private val asked = mutableListOf<String>()
    private var answer: (String) -> List<String> = { last -> List(5) { "$last$it" } }

    private fun play(queue: PlayQueue) = state.update { it.startingWith(queue).copy(details = details) }

    private fun mix(vararg ids: String, index: Int = 0) = PlayQueue(ids.map(::video), index, source = OpenList("RDa", ids.last()))

    private fun continuing(test: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) {
        backgroundScope.launch {
            continueQueue(
                state,
                ask = { list ->
                    asked += list.last
                    answer(list.last).map(::video)
                },
                add = { _, more -> state.update { it.with(it.playQueue.continued(more)) } },
            )
        }
        test()
    }

    private val queue get() = state.value.queue.joinToString(" ") { it.id }

    @Test
    fun `asks once when few videos are left`() = continuing {
        play(mix("a", "b", "c", "d", "e"))
        assertEquals(emptyList<String>(), asked)
        play(state.value.playQueue.copy(index = 1))
        assertEquals("a b c d e e0 e1 e2 e3 e4", queue)
        play(state.value.playQueue.copy(index = 2))
        assertEquals(listOf("e"), asked)
    }

    @Test
    fun `tries again with the next video after a failure`() = continuing {
        answer = { throw IOException() }
        play(mix("a", "b", "c"))
        state.update { it.copy(muted = true) }
        assertEquals(listOf("c"), asked)
        answer = { listOf("d") }
        play(state.value.playQueue.copy(index = 1))
        assertEquals("a b c d", queue)
    }

    @Test
    fun `ends when nothing new comes`() = continuing {
        answer = { listOf("b", "a") }
        play(mix("a", "b"))
        assertEquals("a b", queue)
        assertNull(state.value.queueSource)
        play(state.value.playQueue.copy(index = 1))
        assertEquals(listOf("b"), asked)
    }

    @Test
    fun `leaves other queues alone`() = continuing {
        play(PlayQueue(listOf(video("a"))))
        state.update { it.startingWith(mix("a")) }
        play(mix("a"))
        state.value = PlaybackState()
        state.update { it.copy(repeatMode = RepeatMode.ALL) }
        play(mix("b"))
        assertEquals(listOf("a"), asked)
    }
}
