package io.github.heartsantor.mytube.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.player.PlaybackController
import io.github.heartsantor.mytube.player.mobileDataLines
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.SettingsRoute
import io.github.heartsantor.mytube.ui.components.LocalMessages
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first

/** A short message when the picture of a video begins to use mobile data. */
@Composable
internal fun TellAboutMobileData(inPip: Boolean) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val actions = LocalActions.current
    val resources = LocalResources.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val wanted = settings.mobileDataNotice && !inPip && !LocalIsTv.current
    LaunchedEffect(wanted, lifecycle) {
        if (wanted) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            container.mobileDataNotice.follow(container.network.mobileData) {
                container.playback.awaitPicture()
                // Another message with a button may still be needed.
                snapshotFlow { messages.asks }.first { !it }
                val lines = mobileDataLines(container.settings.current, container.playback.state.value.tracks)
                val text = if (lines == null) resources.getString(R.string.on_mobile_data_unlimited) else resources.getString(R.string.on_mobile_data, "${lines}p")
                messages.show(text, resources.getString(R.string.change)) { actions.open(SettingsRoute("quality")) }
            }
        }
    }
}

/** Waits until a video plays with its picture. */
private suspend fun PlaybackController.awaitPicture() {
    callbackFlow {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                trySend(isPlaying)
            }
        }
        player.addListener(listener)
        send(player.isPlaying)
        awaitClose { player.removeListener(listener) }
    }.first { it && !state.value.audioOnly }
}
