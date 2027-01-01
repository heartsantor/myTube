package io.github.heartsantor.mytube.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IncognitoEndTest {
    private val incognito = MutableStateFlow(false)
    private var limit = 30
    private var playing = false
    private val minute = 60_000L

    @Test
    fun `ends after a time without use`() = runTest {
        var ended = 0
        val end = IncognitoEnd(incognito, { limit }, { playing }, { assertTrue(incognito.value); ended++ }) { currentTime }
        backgroundScope.launch { end.watch() }
        advanceTimeBy(100 * minute)
        incognito.value = true
        advanceTimeBy(20 * minute)
        end.userIsActive()
        advanceTimeBy(20 * minute)
        assertTrue("used in between", incognito.value)
        playing = true
        advanceTimeBy(60 * minute)
        assertTrue("something plays", incognito.value)
        playing = false
        advanceTimeBy(32 * minute)
        assertFalse(incognito.value)
        assertEquals(1, ended)
    }

    @Test
    fun `stays on when it may not end by itself`() = runTest {
        limit = 0
        incognito.value = true
        val end = IncognitoEnd(incognito, { limit }, { playing }, {}) { currentTime }
        backgroundScope.launch { end.watch() }
        advanceTimeBy(600 * minute)
        assertTrue(incognito.value)
    }

    @Test
    fun `the first touch after a long sleep comes too late`() {
        var now = 0L
        incognito.value = true
        val end = IncognitoEnd(incognito, { limit }, { playing }, {}) { now }
        now = 31 * minute
        end.userIsActive()
        assertFalse(incognito.value)
    }
}
