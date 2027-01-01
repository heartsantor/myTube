package io.github.heartsantor.mytube.ui.search

import io.github.heartsantor.mytube.model.YouTubeIds

/** Words that can be searched for with one tap. [stored] ones were searched for on this device before. */
data class Suggestion(val text: String, val stored: Boolean)

/** The user's own searches come first and are not repeated. */
internal fun suggestions(stored: List<String>, online: List<String>): List<Suggestion> {
    val known = stored.mapTo(HashSet()) { it.lowercase() }
    return stored.map { Suggestion(it, stored = true) } +
        online.filter { known.add(it.trim().lowercase()) }.map { Suggestion(it, stored = false) }
}

/** How much of the start of [suggestion] is what the user has typed. */
internal fun typedLength(suggestion: String, typed: String): Int {
    val text = typed.trim()
    return if (suggestion.startsWith(text, ignoreCase = true)) text.length else 0
}

/** Whether the change from [old] to [new] brought in a whole link, and not just one more letter of it. */
internal fun isPastedLink(old: String, new: String): Boolean =
    new.length > old.length + 1 && YouTubeIds.parse(new) != null
