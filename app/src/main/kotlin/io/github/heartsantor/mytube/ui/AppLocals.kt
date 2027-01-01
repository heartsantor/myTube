package io.github.heartsantor.mytube.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video

/** What the cards on any screen can trigger. */
class AppActions(
    val play: (video: Video, queue: List<Video>) -> Unit,
    val openChannel: (id: String) -> Unit,
    val openPlaylist: (id: String) -> Unit,
    /** The second argument is an extra entry for the screen the video is on. */
    val showMenu: (video: Video, extra: MenuEntry?) -> Unit,
)

class MenuEntry(val label: String, val onClick: () -> Unit)

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer") }
val LocalActions = staticCompositionLocalOf<AppActions> { error("No AppActions") }

/** True on televisions, where everything is done with a remote. */
val LocalIsTv = staticCompositionLocalOf { false }

/** Leaves out hidden channels and, if the user wants that, Shorts. */
@Composable
fun <T : MediaItemRef> List<T>.visible(): List<T> {
    val container = LocalContainer.current
    val hidden by container.library.hiddenChannels.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    return remember(this, hidden, settings.hideShorts) {
        val ids = hidden.map { it.channelId }.toSet()
        filter { item ->
            when (item) {
                is Video -> item.channelId !in ids && !(settings.hideShorts && item.isShort)
                is Channel -> item.id !in ids
                is RemotePlaylist -> true
            }
        }
    }
}
