package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Stores what plays, so that it can go on after the app was ended. */
internal class SessionKeeper(
    private val file: SessionFile,
    private val state: StateFlow<PlaybackState>,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
    private val position: () -> Long,
) {
    /** Once the video is over there is nothing left to go on with. */
    fun save() {
        if (state.value.video != null && !state.value.ended) write(session(state.value.playQueue, position()))
    }

    /** For a queue whose current video has not been started yet. */
    fun saveNext(queue: PlayQueue) = write(session(queue, 0))

    private fun session(queue: PlayQueue, positionMs: Long) =
        LastSession.of(queue, positionMs, state.value.audioOnly, System.currentTimeMillis())

    private fun write(session: LastSession) {
        if (!settings.incognito.value) scope.launch { file.write(session) }
    }

    fun delete() {
        scope.launch { file.delete() }
    }

    suspend fun last(): LastSession? = file.read(System.currentTimeMillis())
}
