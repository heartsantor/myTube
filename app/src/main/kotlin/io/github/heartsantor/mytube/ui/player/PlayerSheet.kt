package io.github.heartsantor.mytube.ui.player

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** How much of the screen the player takes. */
enum class PlayerPlace { FULL, MINI, HIDDEN }

/**
 * The player lies above every screen and is moved between [PlayerPlace]s by dragging, so a video never
 * stops while the user looks around.
 */
@Stable
class PlayerSheet(initial: PlayerPlace, private val scope: CoroutineScope, private val onPlace: (PlayerPlace) -> Unit) {
    val drag = AnchoredDraggableState(initial)

    /** Where the player is or is heading to. */
    var place by mutableStateOf(initial)
        private set

    /** Set while the system shows the picture in its own small window. */
    var inPip by mutableStateOf(false)

    private var miniTop = 0f
    private var hiddenTop = 0f

    /** Distance of the player's top from the top of the window. */
    val top: Float get() = if (inPip || drag.offset.isNaN()) 0f else drag.offset.coerceAtLeast(0f)

    /** 1 when it fills the window, 0 when it is the small bar. Read it while measuring or drawing only. */
    val expansion: Float
        get() = when {
            inPip -> 1f
            miniTop <= 0f || drag.offset.isNaN() -> if (drag.currentValue == PlayerPlace.FULL) 1f else 0f
            else -> (1f - drag.offset / miniTop).coerceIn(0f, 1f)
        }

    /** Goes to 0 while the small bar is swiped away. */
    val miniAlpha: Float
        get() = if (hiddenTop <= miniTop || drag.offset <= miniTop) 1f else 1f - (drag.offset - miniTop) / (hiddenTop - miniTop)

    fun measure(height: Float, miniHeight: Float, below: Float) {
        hiddenTop = height - below
        miniTop = height - below - miniHeight
        drag.updateAnchors(
            DraggableAnchors {
                PlayerPlace.FULL at 0f
                PlayerPlace.MINI at miniTop
                PlayerPlace.HIDDEN at hiddenTop
            },
            drag.targetValue,
        )
    }

    fun expand() = moveTo(PlayerPlace.FULL)
    fun collapse() = moveTo(PlayerPlace.MINI)
    fun hide() = moveTo(PlayerPlace.HIDDEN)

    /** To be called when a drag has come to rest. */
    fun settled(at: PlayerPlace) {
        place = at
        onPlace(at)
    }

    private fun moveTo(target: PlayerPlace) {
        settled(target)
        scope.launch { drag.animateTo(target, tween(MOVE_MS, easing = Emphasized)) }
    }

    /** For televisions, where a moving picture only delays the remote. */
    fun jumpTo(target: PlayerPlace) {
        settled(target)
        scope.launch { drag.snapTo(target) }
    }

    companion object {
        const val MOVE_MS = 280
        val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    }
}

@Composable
fun rememberPlayerSheet(): PlayerSheet {
    val scope = rememberCoroutineScope()
    var saved by rememberSaveable { mutableStateOf(PlayerPlace.HIDDEN) }
    return remember { PlayerSheet(saved, scope) { saved = it } }
}
