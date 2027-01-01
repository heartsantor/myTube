package io.github.heartsantor.mytube.data.remote

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Return YouTube Dislike and DeArrow. */
class VolunteerServicesTest {
    private val none = Branding(null)

    @Test
    fun `votes are asked for once`() = runBlocking {
        val server = FakeYouTube { _, _ -> 200 to """{"id":"x","likes":62617,"dislikes":1305,"rating":4.9,"viewCount":4238097}""" }
        val service = ReturnYouTubeDislike(server.client)
        repeat(2) { assertEquals(Votes(62_617, 1_305), service.votes("x")) }
        assertEquals(1, server.requests.size)
    }

    @Test
    fun `no votes without a proper answer`() = runBlocking {
        listOf(429 to "", 200 to "<html>", 200 to "{}", 200 to "[]").forEach { answer ->
            assertNull("$answer", ReturnYouTubeDislike(FakeYouTube { _, _ -> answer }.client).votes("x"))
        }
    }

    private fun branding(titles: String) =
        DeArrow.parse("""{"other":{"titles":[{"title":"No","votes":9}]},"mine":{"titles":[$titles]}}""", "mine")

    @Test
    fun `takes the first title when it is trusted`() {
        assertEquals("How batteries age", branding("""{"title":"How batteries age","votes":0}""").title)
        assertEquals("Locked", branding("""{"title":"Locked","votes":-1,"locked":true}""").title)
        assertNull(branding("""{"title":"Disputed","votes":-1},{"title":"Second","votes":5}""").title)
        assertNull(branding("""{"title":"The original","original":true,"votes":3}""").title)
    }

    @Test
    fun `removes the marks for capital letters`() {
        assertEquals("The iPhone vs a >5 year old", branding("""{"title":"The >iPhone vs a >>5 year old","votes":1}""").title)
    }

    @Test
    fun `sends only the start of the hash and remembers the answer`() = runBlocking {
        val server = FakeYouTube { _, _ -> 200 to """{"abc":{"titles":[{"title":"Calm","votes":1}],"thumbnails":[]}}""" }
        val service = DeArrow(server.client)
        assertNull(service.known("abc"))
        repeat(2) { assertEquals(Branding("Calm"), service.branding("abc")) }
        assertEquals(Branding("Calm"), service.known("abc"))
        assertEquals(listOf("/api/branding/ba78 "), server.requests)
    }

    @Test
    fun `nothing known is an answer, an error is not`() = runBlocking {
        assertEquals(none, DeArrow(FakeYouTube { _, _ -> null }.client).branding("abc"))
        assertNull(DeArrow(FakeYouTube { _, _ -> 500 to "" }.client).branding("abc"))
    }

    @Test
    fun `is left alone for a minute when it is down`() = runBlocking {
        var now = 1_000_000L
        val server = FakeYouTube { _, _ -> 500 to "" }
        val service = DeArrow(server.client) { now }
        repeat(5) { assertNull(service.branding("video$it")) }
        assertEquals(1, server.requests.size)
        now += 60_000
        service.branding("abc")
        assertEquals(2, server.requests.size)
    }
}
