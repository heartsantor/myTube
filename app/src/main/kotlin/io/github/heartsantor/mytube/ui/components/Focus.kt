package io.github.heartsantor.mytube.ui.components

import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalIsTv
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

/** Draws a clear frame around the focused element, so a remote user always knows where they are. */
@Composable
fun Modifier.focusFrame(interaction: MutableInteractionSource, shape: Shape, zoom: Float = 1f): Modifier {
    // Touch screens have no focus to show, and lists scroll better without the extra work per card.
    if (!LocalIsTv.current) return this
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) zoom else 1f, label = "focus")
    return focusPlace().graphicsLayer { scaleX = scale; scaleY = scale }
        .border(3.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
}

/** Clickable by finger, mouse and remote. Long press or the Menu key opens [onLongClick]. */
@Composable
fun Modifier.cardClickable(shape: Shape, onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier {
    val longClick = if (onLongClick == null) null else stringResource(R.string.more_options)
    if (!LocalIsTv.current) return clip(shape).combinedClickable(onLongClickLabel = longClick, onLongClick = onLongClick, onClick = onClick)
    val interaction = remember { MutableInteractionSource() }
    return focusFrame(interaction, shape, zoom = 1.03f)
        .clip(shape)
        .onPreviewKeyEvent { event ->
            val menu = onLongClick != null && event.key == Key.Menu
            if (menu && event.type == KeyEventType.KeyUp) onLongClick()
            menu
        }
        .combinedClickable(
            interactionSource = interaction,
            indication = ripple(),
            onLongClickLabel = longClick,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

/** With a remote a text field is often only on the way to something else, so the keyboard waits for OK there. */
@Composable
fun KeyboardOnOk(field: @Composable (modifier: Modifier, readOnly: Boolean) -> Unit) {
    if (!LocalIsTv.current) return field(Modifier, false)
    var typing by remember { mutableStateOf(false) }
    field(
        Modifier.onFocusChanged { if (!it.hasFocus) typing = false }.onPreviewKeyEvent { event ->
            val opens = !typing && event.key in OK_KEYS
            if (opens && event.type == KeyEventType.KeyUp) typing = true
            opens
        },
        !typing,
    )
}

private val OK_KEYS = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

/** The card of a list that somebody with a remote was on last. */
internal class FocusMemory(var key: String)

private val LocalFocusMemory = staticCompositionLocalOf<FocusMemory?> { null }

/** Brings a remote user back to the same card after watching a video, if cards use [remembersFocus]. */
@Composable
fun FocusRestorer(content: @Composable () -> Unit) {
    val memory = rememberSaveable(saver = Saver({ it.key }, ::FocusMemory)) { FocusMemory("") }
    CompositionLocalProvider(LocalFocusMemory provides memory, content = content)
}

@Composable
fun Modifier.remembersFocus(key: String): Modifier = LocalFocusMemory.current?.let { focusPlace(it, key) } ?: this

/** Where a remote starts when a page or a sheet opens, such as the value that is chosen now. Otherwise it is at the top. */
@Composable
fun Modifier.startsFocus(here: Boolean = true): Modifier = if (here) focusPlace(isStart = true) else this

/** Moving down and up again returns to the same card of a row. */
@Composable
fun Modifier.returnsToSameCard(): Modifier {
    val row = remember { FocusRequester() }
    return focusProperties {
        onExit = { row.saveFocusedChild() }
        // A card that is asked for by itself must get the focus, whatever the row remembers.
        onEnter = { if (requestedFocusDirection != FocusDirection.Enter) row.restoreFocusedChild() }
    }.focusRequester(row)
}

private val LocalFocusKeeper = staticCompositionLocalOf<FocusKeeperState?> { null }

@Composable
private fun Modifier.focusPlace(memory: FocusMemory? = null, key: String = "", isStart: Boolean = false): Modifier {
    val keeper = LocalFocusKeeper.current
    // Dialogs of a page are windows of their own.
    return if (keeper?.view !== LocalView.current) this else this then FocusPlaceElement(keeper, memory, key, isStart)
}

private data class FocusPlaceElement(
    val keeper: FocusKeeperState,
    val memory: FocusMemory?,
    val key: String,
    val isStart: Boolean,
) : ModifierNodeElement<FocusPlace>() {
    override fun create() = FocusPlace(keeper, memory, key, isStart)

    override fun InspectorInfo.inspectableProperties() {
        name = "focusPlace"
    }

    override fun update(node: FocusPlace) {
        node.memory = memory
        node.key = key
        node.isStart = isStart
    }
}

/** Something a remote can be on. Cards have a [memory], buttons do not. */
internal class FocusPlace(private val keeper: FocusKeeperState, var memory: FocusMemory?, var key: String, var isStart: Boolean) :
    Modifier.Node(), FocusRequesterModifierNode, FocusEventModifierNode, LayoutAwareModifierNode {
    /** Null for the cards a list prepares before they come into view. */
    private var coordinates: LayoutCoordinates? = null

    var hasFocus = false
        private set

    val isCard get() = memory != null
    val isRemembered get() = memory?.key == key

    /** Empty while it is out of sight. */
    val bounds: Rect get() = coordinates?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero

    override fun onAttach() {
        keeper.places += this
    }

    override fun onDetach() {
        keeper.places -= this
        coordinates = null
        hasFocus = false
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
    }

    override fun onFocusEvent(focusState: FocusState) {
        hasFocus = focusState.hasFocus
    }
}

/**
 * Makes sure that a remote is always somewhere: at the top when a page opens, on the same card after coming back, and
 * on the nearest one when the card or button it was on is gone. Android would put it into the main menu.
 */
@Stable
class FocusKeeperState internal constructor(internal val view: View) {
    internal val places = mutableStateListOf<FocusPlace>()
    internal val page = FocusRequester()

    /** To be set from outside: false when nothing in the window has the focus. */
    var windowHasFocus by mutableStateOf(false)

    private var inPage by mutableStateOf(false)

    /** A key has led out of the page, into the menu or the small player. */
    private var left by mutableStateOf(false)

    /** The page itself has the focus, because there is nothing else yet. Nobody sees it, but the keys work. */
    internal var holds by mutableStateOf(false)
        private set

    /** False until somebody has pressed a key, or has come back to the remembered card. Until then a better place may appear. */
    private var settled by mutableStateOf(false)
    private var standIn: FocusPlace? = null

    private var shown by mutableStateOf<Any?>(null)

    /** Where the focus was last on each page. */
    private val spots = mutableMapOf<Any?, Spot>()

    private class Spot(val bounds: Rect, val isCard: Boolean)

    internal val isLost get() = holds || !inPage && !(left && windowHasFocus)
    internal val isSearching get() = isLost || inPage && !settled

    /** Changes when it is worth looking for a place again. Null while there is no need. */
    internal val search get() = if (isSearching) shown to places.toList() else null

    internal fun open(page: Any?) {
        if (page != shown) left = false
        shown = page
        settled = false
    }

    internal fun close() {
        inPage = false
        left = false
        holds = false
    }

    internal fun onFocus(state: FocusState) {
        inPage = state.hasFocus
        if (state.hasFocus) left = false
        if (!state.isFocused) holds = false
    }

    internal fun onExit() {
        left = true
    }

    internal fun onKey(event: KeyEvent, anywhere: Boolean) {
        if (event.type == KeyEventType.KeyDown) {
            // A television that was touched has no focus before the first key.
            if (holds) search(anywhere)
            // onExit is only told about what is on the page.
            left = holds
            settled = !holds
        }
        if (settled) record()
    }

    private fun record() {
        val here = places.filter { it.hasFocus && !it.isStart }
        spots[shown] = Spot((here.firstOrNull() ?: return).bounds, here.any { it.isCard })
        here.forEach { it.memory?.key = it.key }
    }

    /** From the main menu back to where the remote was. The open menu covers part of the page, which would be left out otherwise. */
    internal fun enter() {
        placesNear(spots[shown]).filterNot { it.isStart }.firstOrNull { it.requestFocus() }
    }

    private fun placesNear(spot: Spot?) = places.map { it to it.bounds }.filterNot { (_, bounds) -> bounds.isEmpty }
        .sortedWith(compareBy(nearestTo(spot?.bounds ?: Rect.Zero)) { it.second }).map { it.first }

    /** @param anywhere false only goes back to the remembered card */
    internal fun search(anywhere: Boolean) {
        val spot = spots[shown]
        val near = placesNear(spot)
        val remembered = if (spot?.isCard != false) near.filter { it.isRemembered } else emptyList()
        val starts = if (spot == null) near.filter { it.isStart } else emptyList()
        if ((remembered + starts).any { !it.hasFocus && it.requestFocus() }) {
            settled = true
            return
        }
        if (!anywhere) return
        val wasLost = isLost
        val choice = when {
            wasLost -> near.filterNot { it.isStart }
            // A button at the edge was all there was. Cards that are nearer to the top are what the page is for.
            standIn?.hasFocus == true && near.none { it.hasFocus && it.isCard } -> near.takeWhile { !it.hasFocus }.filter { it.isCard }
            else -> return
        }
        choice.firstOrNull { it.requestFocus() }?.let { standIn = it }
        settled = false
        if (!wasLost || inPage && !holds) return
        holds = false
        // Perhaps there is something without a frame, such as a text field.
        holds = !page.requestFocus()
        if (holds) page.requestFocus()
    }
}

/** First by the gap between the edges, then by the distance of the centers. */
internal fun nearestTo(from: Rect): Comparator<Rect> = compareBy(
    {
        val x = maxOf(it.left - from.right, from.left - it.right, 0f)
        val y = maxOf(it.top - from.bottom, from.top - it.bottom, 0f)
        x * x + y * y
    },
    { (it.center - from.center).getDistanceSquared() },
)

@Composable
fun rememberFocusKeeperState(): FocusKeeperState {
    val view = LocalView.current
    return remember(view) { FocusKeeperState(view) }
}

/**
 * The part of a window in which the [keeper] looks after the focus.
 *
 * @param page another value means that something new is shown, where a remote starts at the top
 * @param free true while the focus is needed outside
 */
@Composable
fun FocusKeeper(
    keeper: FocusKeeperState,
    page: Any?,
    modifier: Modifier = Modifier,
    free: () -> Boolean = { false },
    content: @Composable () -> Unit,
) {
    val isTv = LocalIsTv.current
    val inputMode = LocalInputModeManager.current
    val isFree by rememberUpdatedState(free)
    LaunchedEffect(keeper, page) { keeper.open(page) }
    LaunchedEffect(keeper, isTv) {
        snapshotFlow {
            // Fingers need no focus.
            if (inputMode.inputMode == InputMode.Keyboard && !isFree()) keeper.search else null
        }.filterNotNull().collectLatest {
            // By the next frame everything has its place on the screen.
            withFrameNanos { }
            if (!isFree() && keeper.isSearching) keeper.search(anywhere = isTv)
        }
    }
    DisposableEffect(keeper) { onDispose(keeper::close) }
    CompositionLocalProvider(LocalFocusKeeper provides keeper) {
        Box(
            modifier
                .onFocusChanged(keeper::onFocus)
                .onPreviewKeyEvent { keeper.onKey(it, isTv); false }
                .focusProperties {
                    canFocus = keeper.holds
                    onExit = { keeper.onExit() }
                    onEnter = { if (requestedFocusDirection == FocusDirection.Right) keeper.enter() }
                }
                .focusRequester(keeper.page)
                .focusTarget(),
        ) { content() }
    }
}
