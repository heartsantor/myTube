package io.github.heartsantor.mytube.ui.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.heartsantor.mytube.player.PlaybackController

/** What opens below the video, or beside it in full screen. COMMENTS is the chat while a stream is running, CHAT the one of an ended stream. */
enum class Panel { CHAPTERS, COMMENTS, CHAT, RELATED, QUEUE, DESCRIPTION, TRANSCRIPT }

/** The pages behind the gear. */
enum class SettingsPage { MAIN, QUALITY, ALL_QUALITIES, SPEED, PITCH, CAPTIONS, TRANSLATE, AUDIO, SLEEP, MORE, REPEAT, LOOP, RESIZE, CHANNEL, OTHER_PLAYERS }

/** Faster while a finger is held down. Locked, it stays until the user ends it. */
enum class Boost { OFF, HELD, LOCKED }

/** What is open on the player right now. */
@Stable
class PlayerUi {
    var controlsVisible by mutableStateOf(false)
    var panel by mutableStateOf<Panel?>(null)
    var settingsPage by mutableStateOf<SettingsPage?>(null)
    var showStats by mutableStateOf(false)

    /** Chosen with the button. Turning a phone sideways has the same effect without setting it. */
    var fullscreen by mutableStateOf(false)

    /** Ignores every touch, for children and pockets. */
    var locked by mutableStateOf(false)

    var boost by mutableStateOf(Boost.OFF)
        private set

    /** Where the finger on the seek bar is, or null. */
    var scrubMs by mutableStateOf<Long?>(null)

    /** Changes with every interaction, which restarts the timer that hides the controls. */
    var interactions by mutableIntStateOf(0)
        private set

    /** Jump that is still being added up from quick presses on a remote. */
    var pendingSeekMs by mutableLongStateOf(0L)

    /** Where a part that repeats will begin; it starts once its end is chosen. */
    var loopStartMs by mutableStateOf<Long?>(null)

    /** Sum of the quick taps so far. Each of them has already moved the video. */
    var tappedSeekMs by mutableLongStateOf(0L)

    /** On offer for a few seconds. */
    var jump by mutableStateOf<Jump?>(null)

    val zoom = PictureZoom()

    /** Short message at the top, such as the volume while swiping. */
    var feedback by mutableStateOf<String?>(null)

    fun touch() {
        interactions++
    }

    fun show() {
        controlsVisible = true
        touch()
    }

    fun toggleControls() {
        if (controlsVisible) controlsVisible = false else show()
    }

    fun open(panel: Panel) {
        this.panel = panel
        controlsVisible = false
    }

    /** Plays faster until [endBoost]. The player itself knows how fast. */
    fun startBoost(controller: PlaybackController) {
        controller.holdSpeed(true)
        boost = Boost.HELD
    }

    fun lockBoost() {
        boost = Boost.LOCKED
    }

    fun endBoost(controller: PlaybackController) {
        if (boost == Boost.OFF) return
        controller.holdSpeed(false)
        boost = Boost.OFF
    }

    /** Back to how a video starts. */
    fun reset() {
        fullscreen = false
        locked = false
        panel = null
        settingsPage = null
    }

    /** Ends what belonged to the video before. A jump that was still being chosen must not happen in the new one. */
    fun startVideo(controller: PlaybackController) {
        controller.cancelScrub()
        scrubMs = null
        pendingSeekMs = 0
        tappedSeekMs = 0
        jump = null
        boost = Boost.OFF
        loopStartMs = null
        zoom.reset()
    }
}
