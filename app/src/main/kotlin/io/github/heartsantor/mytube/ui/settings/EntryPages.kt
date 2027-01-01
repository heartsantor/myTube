package io.github.heartsantor.mytube.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.NotInterestedEntity
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.channel.channelSummary
import io.github.heartsantor.mytube.ui.components.KeyboardOnOk
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.components.rememberChannelHiding

// Pages with things the user has put there and can take away again.

@Composable
private fun <T> EntryList(
    entries: List<T>?,
    key: (T) -> Any,
    empty: String?,
    top: LazyListScope.() -> Unit = {},
    row: @Composable (T) -> Unit,
) {
    LazyColumn(
        Modifier.widthIn(max = 720.dp).fillMaxSize(),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 32.dp),
    ) {
        top()
        when {
            entries == null -> item { LoadingBox() }
            entries.isEmpty() -> if (empty != null) item { MessageBox(empty) }
            else -> items(entries, key) { row(it) }
        }
    }
}

@Composable
internal fun HiddenChannelsPage() {
    val hideChannel = rememberChannelHiding()
    val channels by LocalContainer.current.library.hiddenChannels.collectAsStateWithLifecycle()
    EntryList(channels, { it.channelId }, stringResource(R.string.hidden_channels_empty)) { channel ->
        SettingRow(channel.name, end = stringResource(R.string.show_again)) { hideChannel(channel.channelId, channel.name, false) }
    }
}

@Composable
internal fun HiddenVideosPage() {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val videos by container.reactions.notInterested.collectAsStateWithLifecycle()
    fun hide(hidden: List<NotInterestedEntity>) = container.launch {
        hidden.forEach { reactions.setNotInterested(Video(it.videoId, it.title), true) }
    }
    EntryList(
        videos,
        { it.videoId },
        stringResource(R.string.hidden_videos_empty),
        top = {
            if (videos.size > 1) {
                item {
                    TonalButton(
                        stringResource(R.string.show_all_again),
                        {
                            val hidden = videos
                            container.launch { reactions.clearNotInterested() }
                            messages.show(resources.getString(R.string.all_shown_again), resources.getString(R.string.undo)) { hide(hidden) }
                        },
                        Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        },
    ) { video ->
        SettingRow(video.title, end = stringResource(R.string.show_again)) {
            container.launch { reactions.setNotInterested(Video(video.videoId, video.title), false) }
            messages.show(resources.getString(R.string.shown_again, video.title), resources.getString(R.string.undo)) { hide(listOf(video)) }
        }
    }
}

@Composable
internal fun HiddenWordsPage() {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    var word by rememberSaveable { mutableStateOf("") }
    val isLongEnough = word.trim().length >= 2

    fun hide(word: String) = container.launch {
        this.settings.update { s -> s.copy(blockedWords = s.blockedWords.filterNot { it.equals(word, ignoreCase = true) } + word) }
    }
    fun add() {
        if (!isLongEnough) return
        hide(word.trim())
        word = ""
    }
    EntryList(
        settings.blockedWords.asReversed(),
        { it },
        empty = null,
        top = {
            item {
                Column {
                    NoteText(stringResource(R.string.blocked_words_about))
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        Arrangement.spacedBy(12.dp),
                        Alignment.CenterVertically,
                    ) {
                        KeyboardOnOk { modifier, readOnly ->
                            OutlinedTextField(
                                word,
                                { word = it },
                                modifier.weight(1f),
                                readOnly = readOnly,
                                label = { Text(stringResource(R.string.blocked_words_hint)) },
                                // A single letter would hide almost everything.
                                supportingText = if (word.isBlank() || isLongEnough) null else {
                                    { Text(stringResource(R.string.blocked_words_short)) }
                                },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { add() }),
                                singleLine = true,
                            )
                        }
                        TonalButton(stringResource(R.string.add), ::add)
                    }
                }
            }
        },
    ) { hidden ->
        SettingRow(hidden, end = stringResource(R.string.remove)) {
            container.launch { this.settings.update { it.copy(blockedWords = it.blockedWords - hidden) } }
            messages.show(resources.getString(R.string.blocked_words_removed, hidden), resources.getString(R.string.undo)) { hide(hidden) }
        }
    }
}

@Composable
internal fun ChannelSettingsPage() {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val channels by container.channelSettings.all.collectAsStateWithLifecycle(null)
    EntryList(channels, { it.channelId }, stringResource(R.string.channel_settings_empty)) { channel ->
        SettingRow(channel.name, value = channelSummary(channel), end = stringResource(R.string.remove)) {
            container.launch { channelSettings.remove(channel.channelId) }
            messages.show(resources.getString(R.string.channel_settings_removed, channel.name), resources.getString(R.string.undo)) {
                container.launch { channelSettings.update(channel.channelId, channel.name) { channel } }
            }
        }
    }
}
