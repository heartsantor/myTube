package io.github.heartsantor.mytube.data.remote

import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Turns the two ways YouTube marks up text into simple HTML with links, bold, italic and struck out parts. */
internal object RichText {
    private const val SITE = "https://www.youtube.com"

    /** [text] is either a list of differently styled "runs", or one content with the styles beside it. */
    fun html(text: JsonElement?): String =
        if (text.at("runs") != null) text.list("runs").joinToString("", transform = ::run) else attributed(text)

    fun escape(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\r", "").replace("\n", "<br>")

    private fun run(run: JsonElement): String {
        val emoji = run.at("emoji")
        val text = when {
            emoji == null -> run.string("text").orEmpty()
            // A channel's own pictures have no character, only a name such as ":wave:".
            emoji.isTrue("isCustomEmoji") -> emoji.string("shortcuts.0").orEmpty()
            else -> emoji.string("emojiId").orEmpty()
        }
        val tags = buildList {
            if (run.isTrue("bold")) add("b")
            if (run.isTrue("italics")) add("i")
            if (run.isTrue("strikethrough")) add("s")
        }
        return link(tags.fold(escape(text)) { html, tag -> "<$tag>$html</$tag>" }, url(run.at("navigationEndpoint")))
    }

    private class Span(val from: Int, val to: Int, val wrap: (String) -> String)

    private fun attributed(text: JsonElement?): String {
        val content = text.string("content") ?: return ""
        val spans = text.list("styleRuns").map { style -> span(style) { styled(it, style) } } +
            text.list("commandRuns").map { command -> span(command) { link(it, url(command.at("onTap.innertubeCommand"))) } }
        // Styles and links may overlap, so the text is cut wherever one of them starts or ends.
        val cuts = (spans.flatMap { listOf(it.from, it.to) } + 0 + content.length)
            .filter { it in 0..content.length }.distinct().sorted()
        return cuts.zipWithNext { from, to ->
            spans.filter { it.from <= from && it.to >= to }
                .fold(escape(content.substring(from, to))) { html, span -> span.wrap(html) }
        }.joinToString("")
    }

    private fun span(run: JsonElement, wrap: (String) -> String): Span {
        val from = run.long("startIndex")?.toInt() ?: 0
        return Span(from, from + (run.long("length")?.toInt() ?: 0), wrap)
    }

    private fun styled(html: String, style: JsonElement): String {
        var result = html
        if (style.string("weightLabel") in setOf("FONT_WEIGHT_MEDIUM", "FONT_WEIGHT_BOLD")) result = "<b>$result</b>"
        if (style.isTrue("italic")) result = "<i>$result</i>"
        if (style.string("strikethrough") == "LINE_STYLE_SINGLE") result = "<s>$result</s>"
        return result
    }

    private fun link(html: String, url: String?) =
        if (url == null) html else """<a href="${escape(url).replace("\"", "&quot;")}">$html</a>"""

    /** Where a tap leads. Links to other sites go through a counting page, whose target is taken out. */
    fun url(command: JsonElement?): String? {
        val url = command.string("commandMetadata.webCommandMetadata.url") ?: command.string("urlEndpoint.url") ?: return null
        if (!url.startsWith("http")) return SITE + url
        return url.toHttpUrlOrNull()?.takeIf { it.encodedPath == "/redirect" }?.queryParameter("q") ?: url
    }
}
