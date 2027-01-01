package io.github.heartsantor.mytube.player

import android.util.Log
import androidx.compose.runtime.Immutable
import io.github.heartsantor.mytube.data.remote.TranscriptCue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Captions in a language the video does not come with.
 *
 * @property cues empty while they are on their way
 * @property refused YouTube does not translate at the moment, which happens often
 */
@Immutable
data class Translation(val language: String, val cues: List<TranscriptCue> = emptyList(), val refused: Boolean = false)

/** What is said at [positionMs]. Automatic captions overlap, and then the newest one counts. */
fun Translation.cueAt(positionMs: Long): TranscriptCue? {
    // Never says "equal", so the search ends behind the last of several with the same time.
    val end = -cues.binarySearch { if (it.startMs <= positionMs) -1 else 1 } - 1
    return cues.getOrNull(end - 1)?.takeIf { positionMs < it.startMs + it.durationMs }
}

/**
 * Gets translated captions. They are not in the stream like the others, so the player knows nothing of them.
 *
 * @param load returns null when YouTube refuses. It is only asked once, because every other try would be refused as well.
 * @param onShown the other captions have to go or may come back
 */
internal class CaptionTranslator(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<PlaybackState>,
    private val load: suspend (videoId: String, language: String, from: String?) -> List<TranscriptCue>?,
    private val onShown: () -> Unit,
) {
    private var job: Job? = null

    /** Null goes back to the captions of the video. */
    fun translate(language: String?) {
        val video = state.value.video ?: return
        cancel()
        if (language == null) return
        state.update { it.copy(translation = Translation(language)) }
        job = scope.launch {
            val cues = try {
                load(video.id, language, state.value.tracks.subtitles.find { it.selected }?.language)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("CaptionTranslator", "No captions in $language for ${video.id}", e)
                null
            }
            state.update { it.copy(translation = Translation(language, cues.orEmpty(), refused = cues == null)) }
            onShown()
        }
    }

    fun cancel() {
        job?.cancel()
        if (state.value.translation == null) return
        state.update { it.copy(translation = null) }
        onShown()
    }
}
