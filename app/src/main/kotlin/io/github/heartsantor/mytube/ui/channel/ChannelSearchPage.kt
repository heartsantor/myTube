package io.github.heartsantor.mytube.ui.channel

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.PagedGrid
import io.github.heartsantor.mytube.ui.search.SearchBar
import io.github.heartsantor.mytube.ui.search.atEnd

/** Takes the place of the channel's page while the user looks for one of its videos. */
@Composable
fun ChannelSearchPage(model: ChannelViewModel, channelName: String, onClose: () -> Unit) {
    val found by model.found.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var editing by rememberSaveable { mutableStateOf(true) }

    // After the system has ended the app in the background, only the words are left.
    LaunchedEffect(Unit) { if (!editing && model.found.value == null) model.search(text.text) }

    /** From new words back to the results of the last search, and from there to the page. */
    fun back() {
        val last = found
        if (!editing || last == null) return onClose()
        text = atEnd(last.first)
        editing = false
        keyboard?.hide()
    }
    BackHandler(onBack = ::back)
    Column {
        SearchBar(
            text, editing,
            onEdit = {
                text = it
                editing = true
            },
            onSubmit = { words ->
                if (words.isNotBlank()) {
                    text = atEnd(words)
                    editing = false
                    keyboard?.hide()
                    model.search(words)
                }
            },
            onBack = ::back,
            hint = stringResource(R.string.channel_page_search_in, channelName),
        )
        found?.let { (words, videos) ->
            val state by videos.state.collectAsStateWithLifecycle()
            val progress by LocalContainer.current.library.progress.collectAsStateWithLifecycle()
            key(words) { PagedGrid(state, progress, videos::loadMore, emptyText = stringResource(R.string.no_results)) }
        }
    }
}
