package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.model.Video
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SessionFileTest {
    @get:Rule val folder = TemporaryFolder()
    private val file by lazy { File(folder.root, "session.json") }
    private val sessions by lazy { SessionFile(file) }

    private val hour = 60 * 60_000L
    private val queue = PlayQueue(List(3) { video("v$it") }, index = 1, source = OpenList("RDv0", "v2"))

    @Test
    fun `comes back as it was`() = runTest {
        val session = LastSession.of(queue, positionMs = 42_000, audioOnly = true, now = 5 * hour)
        sessions.write(session)
        assertEquals(session, sessions.read(now = 6 * hour))
        assertEquals(queue, sessions.read(now = 6 * hour)?.queue)
        val made = queue.copy(byHand = true)
        sessions.write(LastSession.of(made, 0, audioOnly = false, now = 5 * hour))
        assertEquals(made, sessions.read(now = 6 * hour)?.queue)
    }

    @Test
    fun `a file from before there were queues made by hand still loads`() = runTest {
        file.writeText("""{"videos":[{"id":"a","title":"A"}],"index":0,"positionMs":7,"audioOnly":false,"savedAt":0}""")
        assertEquals(LastSession(listOf(Video("a", "A")), 0, 7, audioOnly = false, savedAt = 0), sessions.read(now = 1))
    }

    @Test
    fun `an old one is not offered any more`() = runTest {
        sessions.write(LastSession.of(queue, 0, audioOnly = false, now = 5 * hour))
        assertEquals(queue, sessions.read(now = 17 * hour)?.queue)
        assertNull(sessions.read(now = 17 * hour + 1))
        // The clock has been set back.
        assertNull(sessions.read(now = 4 * hour))
    }

    @Test
    fun `a missing, broken or empty file is no session`() = runTest {
        assertNull(sessions.read(now = 0))
        file.writeText("{\"videos\":[")
        assertNull(sessions.read(now = 0))
        sessions.write(LastSession.of(PlayQueue(), 0, audioOnly = false, now = 0))
        assertNull(sessions.read(now = 0))
    }

    @Test
    fun `nothing is left after deleting it`() = runTest {
        assertFalse(sessions.isRecent)
        sessions.write(LastSession.of(queue, 0, audioOnly = false, now = 0))
        assertTrue(sessions.isRecent)
        sessions.delete()
        assertFalse(sessions.isRecent)
        assertNull(sessions.read(now = 0))
        assertEquals(emptyList<File>(), folder.root.listFiles()?.toList())
    }

    @Test
    fun `only the part of a long queue around the current video is kept`() {
        val long = PlayQueue(List(1_000) { video("v$it") }, index = 400)
        val session = LastSession.of(long, 0, audioOnly = false, now = 0)
        assertEquals("v400", session.queue.current?.id)
        assertEquals("v350", session.videos.first().id)
        assertEquals("v550", session.videos.last().id)
        assertEquals("v0", LastSession.of(long.copy(index = 0), 0, false, 0).queue.current?.id)
        assertEquals("v999", LastSession.of(long.copy(index = 999), 0, false, 0).queue.current?.id)
    }
}
