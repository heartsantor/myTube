package io.github.heartsantor.mytube.ui.player

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.heartsantor.mytube.data.remote.Caption
import io.github.heartsantor.mytube.data.remote.TranscriptCue
import io.github.heartsantor.mytube.data.remote.TranscriptResult
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.data.remote.bestCaption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class TranscriptLine(val startMs: Long, val text: String)

/** The spoken text of a video, made from its subtitles. */
@Stable
class TranscriptText(private val videoId: String, private val youTube: YouTubeRepository, private val scope: CoroutineScope) {
    sealed interface State {
        data object Loading : State
        class Ready(val lines: List<TranscriptLine>) : State

        /** YouTube refuses at the moment, or there is nothing. */
        data object NotAvailable : State
        data object Failed : State
    }

    var state by mutableStateOf<State>(State.Loading)
        private set
    var captions by mutableStateOf(emptyList<Caption>())
        private set
    var chosen by mutableStateOf<Caption?>(null)
        private set

    /** The language [chosen] is translated into, or null. */
    var translation by mutableStateOf<String?>(null)
        private set

    /** The words the lines are searched for. */
    var query by mutableStateOf("")

    /** The list moves with the video until the user scrolls. */
    val following = mutableStateOf(true)

    private var job: Job? = null

    /** @param languages the user's, the preferred one first */
    fun open(languages: List<String>) {
        if (job == null) load { bestCaption(captions, languages) }
    }

    fun choose(caption: Caption) {
        translation = null
        load { caption }
    }

    fun translate(language: String) {
        translation = language
        load { chosen }
    }

    fun retry(languages: List<String>) {
        // The addresses only work for some hours, so the same ones might fail forever.
        captions = emptyList()
        load { captions.find { it.language == chosen?.language && it.automatic == chosen?.automatic } ?: bestCaption(captions, languages) }
    }

    private fun load(choice: () -> Caption?) {
        job?.cancel()
        state = State.Loading
        job = scope.launch {
            state = try {
                if (captions.isEmpty()) captions = youTube.captions(videoId)
                chosen = choice()
                lines()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                State.Failed
            }
        }
    }

    private suspend fun lines(): State {
        val caption = chosen ?: return State.NotAvailable
        val result = youTube.transcript(caption.url, translation) as? TranscriptResult.Cues ?: return State.NotAvailable
        val lines = withContext(Dispatchers.Default) { transcriptLines(result.cues) }
        return if (lines.isEmpty()) State.NotAvailable else State.Ready(lines)
    }
}

/** Subtitles are cut into pieces of a few words. This makes lines that can be read. */
internal fun transcriptLines(cues: List<TranscriptCue>): List<TranscriptLine> {
    val lines = mutableListOf<TranscriptLine>()
    for (cue in cues) {
        val last = lines.lastOrNull()
        if (last == null || last.text.length >= LINE_LENGTH || cue.startMs - last.startMs >= LINE_MS || last.isSentence) {
            lines += TranscriptLine(cue.startMs, cue.text)
        } else {
            lines[lines.lastIndex] = last.copy(text = "${last.text} ${cue.text}")
        }
    }
    return lines
}

private val TranscriptLine.isSentence get() = text.length >= LINE_LENGTH / 2 && text.last() in ".?!…।。？！"

private const val LINE_LENGTH = 70
private const val LINE_MS = 10_000L
