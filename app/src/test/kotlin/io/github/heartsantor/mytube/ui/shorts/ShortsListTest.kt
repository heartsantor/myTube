package io.github.heartsantor.mytube.ui.shorts

import io.github.heartsantor.mytube.model.Video
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortsListTest {
    @Test
    fun `never holds a Short twice`() {
        val list = ShortsList().plus(shorts("a b a")).plus(shorts("b c a d"))
        assertEquals("a b c d", list.videos.ids())
    }

    @Test
    fun `watched Shorts wait until there is nothing new`() {
        val list = ShortsList().plus(shorts("a b c"), watched = setOf("b")).plus(shorts("b d"), watched = setOf("b"))
        assertEquals("a c d", list.videos.ids())
        assertEquals("a c d b", list.plusLater().videos.ids())
        assertTrue(list.plusLater().later.isEmpty())
    }

    @Test
    fun `the opened Short goes to its place in the channel`() {
        assertEquals("a b c d", ShortsList(shorts("c")).plusInOrder(shorts("a b c d")).videos.ids())
    }

    @Test
    fun `later pages of the channel follow`() {
        val first = ShortsList(shorts("b")).plusInOrder(shorts("a b c"))
        assertEquals("a b c d e", first.plusInOrder(shorts("c d e")).videos.ids())
    }

    @Test
    fun `a Short too old for the first page of its channel stays first`() {
        assertEquals("z a b", ShortsList(shorts("z")).plusInOrder(shorts("a b")).videos.ids())
    }

    @Test
    fun `learns the title without moving anything`() {
        val list = ShortsList(shorts("a b"))
        val known = Video("b", "Title", isShort = true)
        assertEquals(listOf("", "Title"), list.with(known).videos.map(Video::title))
        assertSame("nothing new", list, list.with(list.videos[0]))
        assertSame("not in the list", list, list.with(Video("x", "Title")))
    }

    @Test
    fun `takes the Shorts of the list one was opened from`() {
        val list = shorts("a") + Video("long", "") + shorts("b c")
        assertEquals("a b c", shortsAround(list[2], list).ids())
        assertEquals("x", shortsAround(shorts("x").single(), list).ids())
    }

    @Test
    fun `starts from what was watched or liked`() {
        val seeds = (1..50).map { chooseSeed(shorts("a b"), shorts("c"), shorts("d"), Random(it)) }.toSet()
        assertEquals(setOf("a", "b", "c"), seeds)
        assertEquals("d", chooseSeed(emptyList(), emptyList(), shorts("d e")))
        assertNull(chooseSeed(emptyList(), emptyList(), emptyList()))
    }

    @Test
    fun `spreads subscribed channels over the suggestions`() {
        assertEquals("a b c x d e f y g", mixShorts(shorts("a b c d e f g"), shorts("x y")).ids())
        assertEquals("a x", mixShorts(shorts("a"), shorts("x y")).ids())
    }
}

/** @param ids separated by spaces */
internal fun shorts(ids: String): List<Video> = ids.split(' ').filter(String::isNotEmpty).map { Video(it, "", isShort = true) }

internal fun List<Video>.ids() = joinToString(" ") { it.id }
