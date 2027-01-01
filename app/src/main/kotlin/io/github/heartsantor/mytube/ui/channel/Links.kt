package io.github.heartsantor.mytube.ui.channel

import androidx.compose.runtime.getValue
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString

private val WebAddress = Regex("""https?://[^\s<>"]+""")

/** The description of a channel is plain text. This makes the addresses in it work. */
internal fun withLinks(text: String): AnnotatedString = buildAnnotatedString {
    append(text)
    WebAddress.findAll(text).forEach { match ->
        // What ends a sentence or closes a bracket does not belong to the address.
        val url = match.value.trimEnd { it in ".,;:!?]'…" || it == ')' && '(' !in match.value }
        addLink(LinkAnnotation.Url(url), match.range.first, match.range.first + url.length)
    }
}

/** "instagram.com/name", which is all that people read of an address. */
internal fun shortAddress(url: String) =
    url.removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')
