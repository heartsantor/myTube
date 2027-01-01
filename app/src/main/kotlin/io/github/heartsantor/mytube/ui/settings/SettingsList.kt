package io.github.heartsantor.mytube.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.FocusRestorer
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.remembersFocus
import kotlinx.coroutines.delay

/**
 * Draws a page that is described by [items].
 *
 * @param target the line somebody searched for; it is in view and lights up for a moment
 */
@Composable
fun SettingsList(items: List<Item>, target: Int?, modifier: Modifier = Modifier) {
    val container = LocalContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val change: ((Settings) -> Settings) -> Unit = { change -> container.launch { this.settings.update(change) } }
    // Two lines above it show where on the page it is.
    val list = rememberLazyListState((items.indexOfFirst { it.id == target } - 2).coerceAtLeast(0))
    FocusRestorer {
        LazyColumn(
            modifier.widthIn(max = 720.dp).fillMaxSize(),
            list,
            contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 32.dp),
        ) {
            items(items, key = { it.id }, contentType = { it::class }) { item ->
                Box(Modifier.remembersFocus(item.id.toString())) {
                    if (item.id == target) Found { Content(item, settings, change) } else Content(item, settings, change)
                }
            }
        }
    }
}

@Composable
private fun Found(content: @Composable () -> Unit) {
    // Coming back from another page is not worth a second show.
    var isNew by rememberSaveable { mutableStateOf(true) }
    val light = remember { Animatable(if (isNew) 1f else 0f) }
    val focus = remember { FocusRequester() }
    val isTv = LocalIsTv.current
    LaunchedEffect(Unit) {
        if (!isNew) return@LaunchedEffect
        isNew = false
        if (isTv) focus.requestFocus()
        delay(900)
        light.animateTo(0f, tween(700))
    }
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(
        Modifier.focusRequester(focus).clip(RoundedCornerShape(8.dp)).drawBehind { drawRect(color, alpha = light.value) },
    ) { content() }
}

@Composable
private fun Content(item: Item, settings: Settings, change: ((Settings) -> Settings) -> Unit) {
    when (item) {
        is Heading -> GroupTitle(stringResource(item.id))
        is Note -> NoteText(stringResource(item.id))
        is Picture -> item.content()
        is SwitchLine -> {
            val blocked = item.blocked(settings)
            SwitchRow(
                stringResource(item.id),
                checked = blocked == null && item.isOn(settings),
                onChange = { on -> change { item.set(it, on) } },
                about = (blocked ?: item.about)?.let { stringResource(it) },
                enabled = blocked == null,
            )
        }
        is ChoiceLine<*> -> ChoiceSetting(item, settings, change)
        is LinkLine -> {
            val open = rememberOpener()
            SettingRow(stringResource(item.id), about = item.about?.let { stringResource(it) }, value = item.value()) { open(item.target) }
        }
        is OtherLine -> item.content()
    }
}

/** Opens a page of the app, or an address in the browser. */
@Composable
fun rememberOpener(): (Any) -> Unit {
    val actions = LocalActions.current
    val context = LocalContext.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    return remember(actions, context) {
        { target ->
            if (target !is String) actions.open(target)
            else try {
                context.startActivity(Intent(Intent.ACTION_VIEW, target.toUri()))
            } catch (_: ActivityNotFoundException) {
                // Televisions usually have no browser. The address helps to open it somewhere else.
                messages.show(resources.getString(R.string.no_app_for_this, target))
            }
        }
    }
}
