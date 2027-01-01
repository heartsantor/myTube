package io.github.heartsantor.mytube.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import kotlinx.coroutines.flow.SharedFlow

/** What the cards on any screen can trigger. */
class AppActions(
    val play: (video: Video, queue: List<Video>) -> Unit,
    val playFrom: (video: Video, positionMs: Long) -> Unit,
    /** Plays the video and after it others that go with it, without end. */
    val startMix: (video: Video) -> Unit,
    val openChannel: (id: String) -> Unit,
    val openPlaylist: (id: String) -> Unit,
    /** The second argument is an extra entry for the screen the video is on. */
    val showMenu: (video: Video, extra: MenuEntry?) -> Unit,
    /** Puts the video on the list that was used last and offers the others. */
    val save: (video: Video) -> Unit,
    val choosePlaylist: (video: Video) -> Unit,
    /** Opens a page; the player makes room for it. */
    val open: (route: Any) -> Unit,
    val openLink: (YouTubeIds.Link) -> Unit,
    val back: () -> Unit,
    /** Emits the route of a tab that is chosen while it is already open. */
    val reselected: SharedFlow<Any>,
)

class MenuEntry(val label: String, val icon: ImageVector = Icons.Outlined.Delete, val onClick: () -> Unit)

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer") }
val LocalActions = staticCompositionLocalOf<AppActions> { error("No AppActions") }

/** True on televisions, where everything is done with a remote. */
val LocalIsTv = staticCompositionLocalOf { false }

/** Leaves out what the user has hidden, here or in this [place]. */
@Composable
fun <T : MediaItemRef> List<T>.visible(place: ShortsPlace? = null): List<T> {
    val filter by LocalContainer.current.filter.collectAsStateWithLifecycle()
    return remember(this, filter, place) { filter { filter.allows(it, place) } }
}
