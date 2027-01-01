package io.github.heartsantor.mytube.ui.settings

import android.appwidget.AppWidgetManager
import android.os.Build
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.data.settings.StartPage
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.CheckRow
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.widget.ContinueWidget

fun <T> Set<T>.toggle(item: T): Set<T> = if (item in this) this - item else this + item

internal val StartPage.label: Int
    get() = when (this) {
        StartPage.HOME -> R.string.nav_home
        StartPage.SHORTS -> R.string.nav_shorts
        StartPage.SUBSCRIPTIONS -> R.string.nav_subscriptions
        StartPage.LIBRARY -> R.string.nav_library
    }

private val ShortsPlace.label: Int
    get() = when (this) {
        ShortsPlace.HOME -> R.string.nav_home
        ShortsPlace.SUBSCRIPTIONS -> R.string.nav_subscriptions
        ShortsPlace.SEARCH -> R.string.nav_search
        ShortsPlace.CHANNELS -> R.string.filter_channels
    }

@Composable
internal fun HideShortsRow() {
    val container = LocalContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val hidden = settings.hideShortsIn
    var choosing by remember { mutableStateOf(false) }
    fun hide(places: Set<ShortsPlace>) = container.launch { this.settings.update { it.copy(hideShortsIn = places) } }
    SettingRow(
        stringResource(R.string.hide_shorts),
        about = stringResource(R.string.hide_shorts_about),
        value = when {
            hidden.isEmpty() -> stringResource(R.string.nowhere)
            settings.hideShorts -> stringResource(R.string.everywhere)
            else -> ShortsPlace.entries.filter { it in hidden }.map { stringResource(it.label) }.joinToString()
        },
    ) { choosing = true }
    if (choosing) AppSheet({ choosing = false }, stringResource(R.string.hide_shorts)) {
        CheckRow(
            stringResource(R.string.everywhere), settings.hideShorts,
            { hide(if (settings.hideShorts) emptySet() else ShortsPlace.entries.toSet()) },
            detail = stringResource(R.string.hide_shorts_everywhere),
        )
        ShortsPlace.entries.forEach { place ->
            CheckRow(
                stringResource(place.label), place in hidden, { hide(hidden.toggle(place)) },
                detail = if (place == ShortsPlace.HOME) stringResource(R.string.hide_shorts_home) else null,
            )
        }
    }
}

/** Shown ones in their order, and the others below. */
internal fun Settings.pagesToSort(): List<StartPage> = menuPages + (StartPage.entries - menuPages.toSet())

@Composable
internal fun MenuPagesRow() {
    val container = LocalContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    val shown = settings.menuPages
    SettingRow(stringResource(R.string.menu_pages), value = shown.map { stringResource(it.label) }.joinToString()) { choosing = true }
    if (!choosing) return

    fun show(pages: List<StartPage>) = container.launch { this.settings.update { it.copy(pages = pages) } }
    AppSheet({ choosing = false }, stringResource(R.string.menu_pages)) {
        settings.pagesToSort().forEach { page ->
            key(page) {
                val position = shown.indexOf(page)
                val isFixed = page == StartPage.HOME || page == StartPage.LIBRARY
                val isGone = page == StartPage.SHORTS && settings.hideShorts
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CheckRow(
                        stringResource(page.label), position >= 0,
                        { show(if (position >= 0) shown - page else shown + page) },
                        Modifier.weight(1f),
                        detail = when {
                            isFixed -> stringResource(R.string.menu_pages_fixed)
                            isGone -> stringResource(R.string.shorts_hidden)
                            else -> null
                        },
                        enabled = !isFixed && !isGone,
                    )
                    RoundIconButton(Icons.Filled.KeyboardArrowUp, stringResource(R.string.move_up), { show(shown.swapped(position, position - 1)) }, enabled = position > 0)
                    RoundIconButton(Icons.Filled.KeyboardArrowDown, stringResource(R.string.move_down), { show(shown.swapped(position, position + 1)) }, enabled = position in 0 until shown.lastIndex)
                }
            }
        }
    }
}

private fun <T> List<T>.swapped(a: Int, b: Int): List<T> = toMutableList().apply { this[a] = this@swapped[b]; this[b] = this@swapped[a] }

/** The home screen asks where to put it. */
@Composable
internal fun AddWidget() {
    val context = LocalContext.current
    SettingRow(stringResource(R.string.widget_add), about = stringResource(R.string.widget_about)) {
        if (Build.VERSION.SDK_INT >= 26) AppWidgetManager.getInstance(context)?.requestPinAppWidget(ContinueWidget.component(context), null, null)
    }
}
