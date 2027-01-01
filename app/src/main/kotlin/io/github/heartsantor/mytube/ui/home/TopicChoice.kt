package io.github.heartsantor.mytube.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.CardShape
import io.github.heartsantor.mytube.ui.components.CheckRow
import io.github.heartsantor.mytube.ui.components.FilterPill
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import io.github.heartsantor.mytube.ui.components.TonalButton

/** For the very first start. The list below it can be used without an answer. */
@Composable
fun TopicQuestion(onAnswer: (List<Topic>) -> Unit, modifier: Modifier = Modifier) {
    var picked by rememberSaveable { mutableStateOf(emptySet<Topic>()) }
    Column(
        modifier.fillMaxWidth().padding(vertical = 12.dp).clip(CardShape)
            .background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.home_ask_title),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            stringResource(R.string.home_ask_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Far enough apart to hit the right one.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Topic.entries.forEach { topic ->
                FilterPill(stringResource(topic.label), topic in picked, { picked = picked.toggle(topic) }, role = Role.Checkbox)
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) {
            TonalButton(stringResource(R.string.home_skip), { onAnswer(emptyList()) })
            PrimaryButton(stringResource(R.string.done), { onAnswer(picked.toList()) })
        }
    }
}

/** The same choice at any later time. */
@Composable
fun TopicSheet(chosen: List<Topic>, onDismiss: () -> Unit, onDone: (List<Topic>) -> Unit) {
    var picked by rememberSaveable { mutableStateOf(chosen.toSet()) }
    AppSheet(onDismiss, stringResource(R.string.home_ask_title)) {
        Topic.entries.forEach { topic ->
            CheckRow(stringResource(topic.label), topic in picked, { picked = picked.toggle(topic) })
        }
        PrimaryButton(
            stringResource(R.string.done),
            { onDismiss(); onDone(picked.toList()) },
            Modifier.align(Alignment.End).padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
}

private fun Set<Topic>.toggle(topic: Topic) = if (topic in this) this - topic else this + topic
