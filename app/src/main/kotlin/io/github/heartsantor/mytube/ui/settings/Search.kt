package io.github.heartsantor.mytube.ui.settings

import android.content.res.Resources
import io.github.heartsantor.mytube.data.containsWord

/** @param line null for a whole page */
class SearchResult(val page: SettingsPage, val line: Int?, val title: String)

/** Finds settings by their title, their explanation and by other names for them. */
class SearchIndex(pages: List<SettingsPage>, device: Device, resources: Resources) {
    private class Entry(val result: SearchResult, val other: String)

    private val entries = pages.flatMap { page ->
        val title = resources.getString(page.title)
        val about = page.about?.let(resources::getString).orEmpty()
        val lines = page.items(device).filterIsInstance<Line>().map { line ->
            val other = listOfNotNull(line.words, line.about).joinToString(" ", transform = resources::getString)
            Entry(SearchResult(page, line.id, resources.getString(line.id)), "$other $title")
        }
        listOf(Entry(SearchResult(page, null, title), about)) + lines
        // The same line can be on two pages.
    }.distinctBy { it.result.line ?: it.result.page }

    fun find(query: String): List<SearchResult> = entries
        .map { it.result to searchRank(query, it.result.title, it.other) }
        .filter { (_, rank) -> rank > 0 }
        .sortedByDescending { (_, rank) -> rank }
        .map { (result, _) -> result }
}

/** How well a setting fits: 0 is not at all. Every word has to be found, and those in the title count more. */
internal fun searchRank(query: String, title: String, other: String): Int {
    var rank = 0
    for (word in query.split(' ').filter(String::isNotBlank)) {
        rank += when {
            names(title, word) -> 2
            names(other, word) -> 1
            else -> return 0
        }
    }
    return rank
}

/** "wifi" finds "Wi-Fi" too. */
private fun names(text: String, word: String) = containsWord(text, word) || containsWord(text.replace("-", ""), word)
