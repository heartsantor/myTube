package io.github.heartsantor.mytube.data.remote

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RichTextTest {
    private fun html(json: String) = RichText.html(Json.parseToJsonElement(json))

    @Test
    fun `runs become links and styles`() {
        assertEquals(
            """a &lt;b&gt;<br><b>bold</b> <a href="https://www.youtube.com/watch?v=x&amp;t=5">0:05</a>""",
            html(
                """{"runs":[{"text":"a <b>\n"},{"text":"bold","bold":true},{"text":" "},{"text":"0:05",
                "navigationEndpoint":{"commandMetadata":{"webCommandMetadata":{"url":"/watch?v=x&t=5"}}}}]}""",
            ),
        )
    }

    @Test
    fun `styles beside the text may overlap with links`() {
        val link = """{"startIndex":2,"length":4,"onTap":{"innertubeCommand":{"urlEndpoint":{"url":"https://a.b/"}}}}"""
        assertEquals(
            """<b>ab</b><a href="https://a.b/"><b>cd</b></a><a href="https://a.b/">ef</a>&amp;""",
            html("""{"content":"abcdef&","styleRuns":[{"length":4,"weightLabel":"FONT_WEIGHT_MEDIUM"}],"commandRuns":[$link]}"""),
        )
    }

    @Test
    fun `positions outside of the text are ignored`() {
        assertEquals("abc", html("""{"content":"abc","styleRuns":[{"startIndex":50,"length":4,"italic":true}]}"""))
        assertEquals("", RichText.html(null))
        assertEquals("", html("""["unexpected"]"""))
    }

    @Test
    fun `links do not lead through the counting page`() {
        val link = """{"urlEndpoint":{"url":"https://www.youtube.com/redirect?event=x&q=https%3A%2F%2Fexample.com%2Fa%3Fb%3D1"}}"""
        assertEquals("https://example.com/a?b=1", RichText.url(Json.parseToJsonElement(link)))
        assertNull(RichText.url(Json.parseToJsonElement("{}")))
    }
}
