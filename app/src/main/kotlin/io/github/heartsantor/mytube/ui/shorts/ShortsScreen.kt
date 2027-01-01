package io.github.heartsantor.mytube.ui.shorts

import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.ThemeMode
import io.github.heartsantor.mytube.player.PlaybackError
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.ShortRoute
import io.github.heartsantor.mytube.ui.ShortsRoute
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.theme.MyTubeTheme
import kotlinx.coroutines.awaitCancellation

/** The tab, which finds the Shorts by itself. */
@Composable
fun ShortsScreen(covered: () -> Boolean) {
    val container = LocalContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    if (settings.hideShorts) return ShortsHiddenPage()

    val model = viewModel { ShortsViewModel(container, opened = null) }
    val reselected = LocalActions.current.reselected
    LaunchedEffect(model, reselected) { reselected.collect { if (it == ShortsRoute) model.startAgain() } }
    Shorts(model, covered)
}

/** A Short that was opened on another page or by a link. */
@Composable
fun OpenedShortScreen(route: ShortRoute, covered: () -> Boolean) {
    val container = LocalContainer.current
    val model = viewModel { ShortsViewModel(container, OpenedShort.of(route)) }
    Shorts(model, covered, onBack = LocalActions.current.back)
}

/**
 * @param covered the open player hides this page
 * @param onBack null on the tab
 */
@Composable
private fun Shorts(model: ShortsViewModel, covered: () -> Boolean, onBack: (() -> Unit)? = null) {
    val onBreak by model.onBreak.collectAsStateWithLifecycle()
    if (onBreak == true) return ShortsBreakPage(model, onBack)

    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    val videos by model.videos.collectAsStateWithLifecycle()
    val messages = LocalMessages.current
    val resources = LocalResources.current
    LaunchedEffect(model) { model.skipped.collect { messages.show(resources.getString(R.string.shorts_skipped)) } }

    val isCovered = covered()
    LightStatusBar(active = !isCovered)
    // Everything here lies on pictures or on black.
    MyTubeTheme(if (settings.theme == ThemeMode.BLACK) ThemeMode.BLACK else ThemeMode.DARK) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            Box(Modifier.behindStatusBar().fillMaxSize().background(Color.Black)) {
                when {
                    onBreak == null -> return@Box
                    videos.isNotEmpty() -> ShortsPager(model, videos, settings, isCovered)
                    else -> {
                        MoreShorts(model, R.string.shorts_empty)
                        // Perhaps everything that was here has just been hidden.
                        LaunchedEffect(model) { if (model.loading.value.error == null) model.loadMore() }
                    }
                }
                if (onBack != null && !LocalIsTv.current) {
                    OverlayButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onBack, Modifier.belowStatusBar())
                }
            }
        }
    }
}

/**
 * Stands where the next Shorts will be, for as long as they are on their way.
 *
 * @param none text for when there are no more
 */
@Composable
internal fun MoreShorts(model: ShortsViewModel, @StringRes none: Int) {
    val loading by model.loading.collectAsStateWithLifecycle()
    val text = when (val error = loading.error) {
        null -> none
        PlaybackError.NETWORK, PlaybackError.BOT_CHECK -> error.text
        else -> R.string.load_failed
    }
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        if (loading.running) CircularProgressIndicator(color = Color.White)
        else MessageBox(stringResource(text), stringResource(R.string.try_again), model::loadMore)
    }
}

/** Pages begin below the status bar, but a picture looks better behind it. */
@Composable
private fun Modifier.behindStatusBar(): Modifier {
    val top = WindowInsets.safeDrawing.getTop(LocalDensity.current)
    return layout { measurable, constraints ->
        val height = constraints.maxHeight + top
        val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
        layout(placeable.width, constraints.maxHeight) { placeable.place(0, -top) }
    }
}

/** For signs on that picture. The usual padding does nothing, because the page has used up the space of the bar. */
@Composable
internal fun Modifier.belowStatusBar(): Modifier =
    padding(top = with(LocalDensity.current) { WindowInsets.safeDrawing.getTop(this).toDp() })

/** White signs in the status bar, also in the light theme. */
@Composable
private fun LightStatusBar(active: Boolean) {
    val window = LocalActivity.current?.window ?: return
    LaunchedEffect(window, active) {
        if (!active) return@LaunchedEffect
        // The activity chooses the color by the theme, a moment after the player has been closed.
        repeat(3) { withFrameNanos { } }
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val before = bars.isAppearanceLightStatusBars
        bars.isAppearanceLightStatusBars = false
        try {
            awaitCancellation()
        } finally {
            bars.isAppearanceLightStatusBars = before
        }
    }
}
