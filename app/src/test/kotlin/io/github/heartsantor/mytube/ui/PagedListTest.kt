package io.github.heartsantor.mytube.ui

import io.github.heartsantor.mytube.data.remote.ResultPage
import java.io.IOException
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PagedListTest {
    private var requests = 0

    /** Endless pages of ten. */
    private fun page(start: Int): ResultPage<Int> {
        requests++
        return ResultPage(List(10) { start + it }) { page(start + 10) }
    }

    @Test
    fun `loads as many pages as are needed`() = runTest(UnconfinedTestDispatcher()) {
        val list = PagedList(backgroundScope, { it: Int -> it }) { page(0) }
        list.loadUpTo(25)
        assertEquals(List(30) { it }, list.state.value.items)
        list.loadUpTo(25)
        assertEquals(3, requests)
    }

    @Test
    fun `stops at the end, at an error and at pages that repeat themselves`() = runTest(UnconfinedTestDispatcher()) {
        val short = PagedList(backgroundScope, { it: Int -> it }) { ResultPage(listOf(1)) { ResultPage(listOf(2), null) } }
        short.loadUpTo(100)
        assertEquals(listOf(1, 2), short.state.value.items)

        val broken = PagedList(backgroundScope, { it: Int -> it }) { ResultPage(listOf(1)) { throw IOException() } }
        broken.loadUpTo(100)
        assertEquals(listOf(1), broken.state.value.items)

        suspend fun same(): ResultPage<Int> = ResultPage(listOf(1)) { same() }
        val repeating = PagedList(backgroundScope, { it: Int -> it }) { same() }
        repeating.loadUpTo(100)
        assertNull(repeating.state.value.error)
        assertEquals(listOf(1), repeating.state.value.items)
    }
}
