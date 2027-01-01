package io.github.heartsantor.mytube.ui.home

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.TextDialog
import io.github.heartsantor.mytube.ui.playlist.moved

/**
 * Adds topics in the person's own words to Home, sorts and removes them. Leads to the other topics as well.
 *
 * @param onAdded something new is on Home, or was there already
 */
@Composable
fun OwnTopicsSheet(onDismiss: () -> Unit, onChoose: () -> Unit, onAdded: (String) -> Unit) {
    val container = LocalContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val changeTopics = rememberTopicChange()
    val topics = settings.ownTopics
    var adding by rememberSaveable { mutableStateOf(false) }

    if (adding) {
        return TextDialog(stringResource(R.string.topic_add), stringResource(R.string.topic_example), onDismiss = { adding = false }) { words ->
            container.launch { feeds.changeOwnTopics { it.withTopic(words) } }
            onDismiss()
            onAdded(words)
        }
    }
    AppSheet(onDismiss, stringResource(R.string.home_topics)) {
        ChoiceRow(stringResource(R.string.topic_add), { adding = true }, icon = Icons.Filled.Add, detail = stringResource(R.string.topic_add_about))
        topics.forEachIndexed { index, words ->
            key(words) {
                fun moveTo(place: Int) = container.launch { feeds.changeOwnTopics { topics.moved(index, place) } }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(words, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (topics.size > 1) {
                        RoundIconButton(Icons.Filled.KeyboardArrowUp, stringResource(R.string.move_up), { moveTo(index - 1) }, enabled = index > 0)
                        RoundIconButton(
                            Icons.Filled.KeyboardArrowDown, stringResource(R.string.move_down), { moveTo(index + 1) },
                            enabled = index < topics.lastIndex,
                        )
                    }
                    RoundIconButton(Icons.Filled.Close, stringResource(R.string.topic_remove, words), {
                        // The message with the way back would be behind the sheet.
                        onDismiss()
                        changeTopics(words, false)
                    })
                }
            }
        }
        ChoiceRow(stringResource(R.string.home_choose_topics), { onDismiss(); onChoose() }, icon = Icons.Outlined.Tune)
    }
}

/** Puts words on Home as a topic, or takes them away, and tells about it with a way back. */
@Composable
fun rememberTopicChange(): (words: String, onHome: Boolean) -> Unit {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    return remember(container, messages, resources) {
        { words, onHome ->
            val before = container.settings.current.ownTopics
            container.launch { feeds.changeOwnTopics { if (onHome) it.withTopic(words) else it.withoutTopic(words) } }
            val text = resources.getString(if (onHome) R.string.topic_added else R.string.topic_removed, words)
            messages.show(text, resources.getString(R.string.undo)) { container.launch { feeds.changeOwnTopics { before } } }
        }
    }
}
