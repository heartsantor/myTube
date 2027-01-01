package io.github.heartsantor.mytube.ui.player

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.components.TextLink
import io.github.heartsantor.mytube.ui.components.textLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextLinksTest {
    private val video = "aqz-KE-bpKQ"

    private fun of(url: String) = textLink(url, video)

    @Test
    fun `a time in the same video jumps`() {
        assertEquals(TextLink.Jump(83_000), of("https://www.youtube.com/watch?v=$video&t=83s"))
        assertEquals(TextLink.Jump(0), of("https://www.youtube.com/watch?v=$video&t=0s"))
    }

    @Test
    fun `other videos, channels and playlists stay in the app`() {
        assertEquals(TextLink.InApp(YouTubeIds.Link.Video("dQw4w9WgXcQ", 10)), of("https://youtu.be/dQw4w9WgXcQ?t=10"))
        assertTrue(of("https://www.youtube.com/@blender") is TextLink.InApp)
        assertTrue(of("https://www.youtube.com/playlist?list=PL6B3937A5D230E335") is TextLink.InApp)
    }

    @Test
    fun `the first three hashtags of a description`() {
        fun link(tag: String) = """<a href="https://www.youtube.com/hashtag/${tag.lowercase()}">#$tag</a>"""
        val text = "About #this and <a href=\"https://example.com/#x\">#x</a><br>${listOf("Blender", "3D", "blender", "বাংলা", "More").joinToString(" ", transform = ::link)}"
        assertEquals(listOf("#Blender", "#3D", "#বাংলা"), hashtags(text))
        assertEquals(emptyList<String>(), hashtags("Nothing"))
    }

    @Test
    fun `hashtags become a search`() {
        assertEquals(TextLink.InApp(YouTubeIds.Link.Search("#blender")), of("https://www.youtube.com/hashtag/blender"))
        assertEquals(TextLink.InApp(YouTubeIds.Link.Search("#বাংলা")), of("https://www.youtube.com/hashtag/%E0%A6%AC%E0%A6%BE%E0%A6%82%E0%A6%B2%E0%A6%BE"))
        assertEquals(TextLink.InApp(YouTubeIds.Link.Search("#3d")), of("https://www.youtube.com/hashtag/3d?si=x"))
        assertEquals("a broken address is no reason to crash", TextLink.InApp(YouTubeIds.Link.Search("#100%")), of("https://www.youtube.com/hashtag/100%"))
    }

    @Test
    fun `everything else is for the browser`() {
        assertEquals(TextLink.Web("https://www.blender.org/"), of("https://www.blender.org/"))
        assertEquals(TextLink.Web("https://www.youtube.com/hashtag/"), of("https://www.youtube.com/hashtag/"))
    }

    @Test
    fun `finds the times in a text`() {
        fun AnnotatedString.Builder.link(url: String, text: String) = withLink(LinkAnnotation.Url(url)) { append(text) }
        val text = buildAnnotatedString {
            link("https://www.youtube.com/watch?v=$video&t=80s", "1:20")
            append(" and again ")
            link("https://www.youtube.com/watch?v=$video&t=80s", "1:20")
            link("https://www.blender.org/", "blender.org")
            link("https://www.youtube.com/watch?v=$video&t=5s", "0:05")
        }
        assertEquals(listOf(80_000L, 5_000L), text.jumps(video))
        assertEquals(emptyList<Long>(), AnnotatedString("1:20").jumps(video))
    }

    @Test
    fun `cuts a description where lines are left empty`() {
        val text = AnnotatedString("First\nline\n\n \nSecond\n\n\n")
        assertEquals(listOf("First\nline", "Second"), text.paragraphs().map { it.text })
        assertEquals(listOf("One"), AnnotatedString("One").paragraphs().map { it.text })
        assertEquals(emptyList<String>(), AnnotatedString("").paragraphs().map { it.text })
    }
}
