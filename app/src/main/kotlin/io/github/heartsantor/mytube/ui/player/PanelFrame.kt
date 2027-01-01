package io.github.heartsantor.mytube.ui.player

import androidx.compose.animation.core.animate
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.FocusKeeper
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.SheetHandle
import io.github.heartsantor.mytube.ui.components.rememberFocusKeeperState

/** What a panel gets from the place it is shown in. */
@Stable
internal class PanelFrame(val isSheet: Boolean, val pull: Modifier, val close: () -> Unit)

/** @param onBack for a page inside a panel */
@Composable
internal fun PanelHeader(
    frame: PanelFrame,
    title: String,
    detail: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    // A remote has a key for it.
    val showsBack = onBack != null && !LocalIsTv.current
    Column(frame.pull) {
        if (frame.isSheet) SheetHandle(Modifier.fillMaxWidth())
        Row(
            Modifier.heightIn(min = 52.dp).padding(start = if (showsBack) 4.dp else 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showsBack) RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onBack)
            Row(
                Modifier.weight(1f).semantics(mergeDescendants = true) { heading() },
                Arrangement.spacedBy(8.dp),
                Alignment.CenterVertically,
            ) {
                Text(title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail != null) {
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            actions()
            RoundIconButton(Icons.Filled.Close, stringResource(R.string.close), frame.close)
        }
    }
}

/**
 * Keeps a remote inside a panel. On the picture nothing would show where it is.
 *
 * @param page another value means that something new is shown, where a remote starts at the top
 * @param free true while something else waits for an answer
 */
@Composable
internal fun PanelFocus(page: Any?, free: () -> Boolean, content: @Composable () -> Unit) {
    val isTv = LocalIsTv.current
    FocusKeeper(
        rememberFocusKeeperState(),
        page,
        Modifier.focusProperties { onExit = { if (isTv && !free() && requestedFocusDirection in ARROWS) cancelFocusChange() } }.focusGroup(),
        free,
        content,
    )
}

private val ARROWS = setOf(FocusDirection.Left, FocusDirection.Right, FocusDirection.Up, FocusDirection.Down)

/** Lets a finger pull a panel down: by its top, or by a list that is at its beginning. */
@Stable
internal class SheetPull(private val onClose: () -> Unit) : NestedScrollConnection {
    var offset by mutableFloatStateOf(0f)
        private set
    var height = 0

    /** Counts the movements, so that a finger that comes back ends the way home. */
    private var moves = 0

    fun reset() {
        offset = 0f
    }

    fun move(distance: Float): Float {
        moves++
        val before = offset
        offset = (before + distance).coerceAtLeast(0f)
        return offset - before
    }

    suspend fun release(velocity: Float) {
        // A finger that flicks back up has changed its mind, however far it has pulled.
        if (velocity > CLOSING_SPEED || (offset > height * 0.25f && velocity > -CLOSING_SPEED)) return onClose()
        val last = moves
        animate(offset, 0f) { value, _ -> if (moves == last) offset = value }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (available.y < 0 && source == NestedScrollSource.UserInput) Offset(0f, move(available.y)) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (available.y > 0 && source == NestedScrollSource.UserInput) Offset(0f, move(available.y)) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (offset == 0f) return Velocity.Zero
        release(available.y)
        return available
    }

    private companion object {
        /** Pixels per second. */
        const val CLOSING_SPEED = 1_200f
    }
}
