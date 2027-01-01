package io.github.heartsantor.mytube.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.home.OwnTopicsSheet
import io.github.heartsantor.mytube.ui.home.TopicSheet
import io.github.heartsantor.mytube.ui.home.label

/** What Home offers, and what it begins with. */
@Composable
internal fun HomeTopics() {
    val container = LocalContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val chosen = settings.favoriteTopics.orEmpty()
    var changing by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    SettingRow(
        stringResource(R.string.home_topics),
        value = (settings.ownTopics + chosen.map { stringResource(it.label) }).joinToString().ifEmpty { stringResource(R.string.home_topics_none) },
    ) { changing = true }
    if (changing) OwnTopicsSheet({ changing = false }, onChoose = { choosing = true }) {}
    if (choosing) TopicSheet(chosen, { choosing = false }) { container.launch { feeds.chooseTopics(it) } }
}
