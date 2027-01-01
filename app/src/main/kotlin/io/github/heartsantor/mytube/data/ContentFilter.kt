package io.github.heartsantor.mytube.data

import androidx.compose.runtime.Immutable
import io.github.heartsantor.mytube.data.local.AppDatabase
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import java.text.Normalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Decides what the user never wants to see in a list. */
@Immutable
class ContentFilter(
    private val hiddenChannels: Set<String> = emptySet(),
    private val hiddenVideos: Set<String> = emptySet(),
    private val hideShortsIn: Set<ShortsPlace> = emptySet(),
    blockedWords: List<String> = emptyList(),
    private val minSec: Int = 0,
    private val maxSec: Int = 0,
) {
    private val words = blockedWords.map(String::trim).filter(String::isNotEmpty)

    /** @param place null where Shorts are only left out when they are hidden everywhere */
    fun allows(item: MediaItemRef, place: ShortsPlace? = null): Boolean = when (item) {
        is Video -> item.channelId !in hiddenChannels && item.id !in hiddenVideos &&
            !(item.isShort && hidesShorts(place)) && hasGoodLength(item) && !blocked(item.title) && !blocked(item.channelName)
        is Channel -> item.id !in hiddenChannels && !blocked(item.name)
        is RemotePlaylist -> !blocked(item.title) && !blocked(item.channelName)
    }

    private fun hidesShorts(place: ShortsPlace?) = if (place == null) hideShortsIn.size == ShortsPlace.entries.size else place in hideShortsIn

    /** Streams have no length yet, some lists do not tell it, and Shorts are short by nature. */
    private fun hasGoodLength(video: Video): Boolean {
        val length = video.durationSec
        return length <= 0 || video.isLive || video.isShort || length >= minSec && (maxSec == 0 || length <= maxSec)
    }

    private fun blocked(text: String) = words.any { containsWord(text, it) }

    companion object {
        fun flow(db: AppDatabase, settings: SettingsStore): Flow<ContentFilter> = combine(
            db.hiddenChannels().observeAll(), db.notInterested().observeAll(),
            db.videos().observeHiddenShorts().distinctUntilChanged(), settings.settings,
        ) { channels, videos, shorts, s ->
            ContentFilter(
                hiddenChannels = channels.mapTo(HashSet()) { it.channelId },
                hiddenVideos = videos.mapTo(shorts.toHashSet()) { it.videoId },
                hideShortsIn = s.hideShortsIn,
                blockedWords = s.blockedWords,
                minSec = s.minVideoSec,
                maxSec = s.maxVideoSec,
            )
        }
    }
}

/**
 * Whether a word in [text] begins with [word]: "prank" also finds "Pranks", but "art" does not find "party".
 * Some languages write without spaces, so there a word can begin anywhere.
 */
internal fun containsWord(text: String, word: String): Boolean = containsWordAsWritten(text.comparable(), word.comparable())

/** Some letters, such as য় in Bangla, can be stored as one sign or as two. */
private fun String.comparable() = if (all { it < '\u0300' }) this else Normalizer.normalize(this, Normalizer.Form.NFC)

private fun containsWordAsWritten(text: String, word: String): Boolean {
    var start = text.indexOf(word, ignoreCase = true)
    while (start >= 0) {
        if (start == 0 || !isInsideWord(text[start - 1], word[0])) return true
        start = text.indexOf(word, start + 1, ignoreCase = true)
    }
    return false
}

private fun isInsideWord(before: Char, first: Char) = before.isPartOfWord() && first.isPartOfWord() && !first.isWrittenWithoutSpaces()

/** Vowel signs of languages such as Bangla are neither letters nor digits for Unicode. */
private fun Char.isPartOfWord() = isLetterOrDigit() || category == CharCategory.NON_SPACING_MARK || category == CharCategory.COMBINING_SPACING_MARK

private fun Char.isWrittenWithoutSpaces() = Character.UnicodeBlock.of(this) in scriptsWithoutSpaces

private val scriptsWithoutSpaces = setOf(
    Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS,
    Character.UnicodeBlock.HIRAGANA,
    Character.UnicodeBlock.KATAKANA,
    Character.UnicodeBlock.THAI,
    Character.UnicodeBlock.LAO,
    Character.UnicodeBlock.KHMER,
    Character.UnicodeBlock.MYANMAR,
)
