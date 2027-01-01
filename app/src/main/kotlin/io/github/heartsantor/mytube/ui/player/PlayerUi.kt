package io.github.heartsantor.mytube.ui.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class Panel {
    QUALITY, SPEED, SUBTITLES, AUDIO, CHAPTERS, COMMENTS, RELATED, QUEUE, DESCRIPTION, SLEEP, REPEAT, RESIZE, MORE
}

/** What is open on the player screen right now. */
@Stable
class PlayerUi {
    var controlsVisible by mutableStateOf(true)
    var panel by mutableStateOf<Panel?>(null)
    var showStats by mutableStateOf(false)

    /** Changes with every interaction, which restarts the timer that hides the controls. */
    var interactions by mutableIntStateOf(0)
        private set

    /** Jump that is still being added up from quick presses or taps. */
    var pendingSeekMs by mutableLongStateOf(0L)

    /** Short message in the middle, such as the volume while swiping. */
    var feedback by mutableStateOf<String?>(null)

    fun touch() {
        interactions++
    }

    fun show() {
        controlsVisible = true
        touch()
    }

    fun open(panel: Panel) {
        this.panel = panel
        controlsVisible = false
    }
}
