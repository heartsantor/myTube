package io.github.heartsantor.mytube.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.AddHome
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.OnReselect
import io.github.heartsantor.mytube.ui.SearchRoute
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.home.hasTopic
import io.github.heartsantor.mytube.ui.home.rememberTopicChange

/** One page for both steps: writing with suggestions below the field, and the results. */
@Composable
fun SearchScreen(initialQuery: String?) {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val isTv = LocalIsTv.current
    val keyboard = LocalSoftwareKeyboardController.current
    val model = viewModel { SearchViewModel(container, createSavedStateHandle(), initialQuery) }
    val results by model.results.collectAsStateWithLifecycle()
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(atEnd(results?.first?.query.orEmpty())) }
    var editing by rememberSaveable { mutableStateOf(results == null) }
    val grid = rememberSaveable(results?.first, saver = LazyGridState.Saver) { LazyGridState() }
    val fieldFocus = remember { FocusRequester() }
    val filterFocus = remember { FocusRequester() }
    /** What was pressed for new results is gone then. Without a new place for the focus, a remote would start in the menu. */
    var focusResults by rememberSaveable { mutableStateOf(true) }

    /** Back to the results of the last search, if there are any. */
    fun stopEditing() {
        text = atEnd(results?.first?.query.orEmpty())
        editing = results == null
        focusResults = true
        keyboard?.hide()
    }

    fun open(link: YouTubeIds.Link) {
        stopEditing()
        actions.openLink(link)
    }

    fun submit(typed: String) {
        if (typed.isBlank()) return
        val link = YouTubeIds.parse(typed)
        if (link != null && link !is YouTubeIds.Link.Search) return open(link)
        val words = link?.words ?: typed.trim()
        text = atEnd(words)
        editing = false
        keyboard?.hide()
        focusResults = true
        // The same words again give new results.
        grid.requestScrollToItem(0)
        model.search(words)
    }

    fun edit(value: TextFieldValue) {
        if (isPastedLink(text.text, value.text)) return submit(value.text)
        text = value
        editing = true
    }

    BackHandler(editing && results != null, ::stopEditing)
    Column {
        SearchBar(
            text, editing, ::edit, ::submit,
            onBack = { if (editing && results != null) stopEditing() else actions.back() },
            focus = fieldFocus,
        ) { results?.takeIf { !editing }?.let { TopicButton(it.first.query) } }
        val shown = results
        if (editing || shown == null) {
            LaunchedEffect(text.text) { model.type(text.text) }
            val suggestions by model.suggestions.collectAsStateWithLifecycle()
            SuggestionList(
                suggestions, text.text,
                onOpenCopied = rememberOpenCopied(::open),
                onSearch = ::submit,
                onFill = {
                    edit(atEnd("$it "))
                    fieldFocus.requestFocus()
                    // Scrolling through the suggestions has hidden it.
                    if (!isTv) keyboard?.show()
                },
                onForget = model::forget,
                onForgetAll = {
                    model.forgetAll()
                    // The button for it goes away with the searches.
                    fieldFocus.requestFocus()
                },
            )
        } else {
            OnReselect(SearchRoute(), grid) { editing = true }
            ResultPage(
                shown.first, shown.second, grid, filterFocus,
                onSelect = model::select,
                onFilter = { focusResults = true; model.setFilters(it) },
                onSearch = ::submit,
                onExact = { focusResults = true; model.searchExactly() },
            )
            LaunchedEffect(focusResults) {
                if (isTv && focusResults) filterFocus.requestFocus()
                focusResults = false
            }
        }
    }
}

/** Puts the search on Home, where it then always has something new, or takes it away from there. */
@Composable
private fun TopicButton(words: String) {
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    val isOnHome = settings.ownTopics.hasTopic(words)
    val change = rememberTopicChange()
    RoundIconButton(
        if (isOnHome) Icons.Filled.Home else Icons.Outlined.AddHome,
        if (isOnHome) stringResource(R.string.topic_remove, words) else stringResource(R.string.topic_add_to_home),
        { change(words, !isOnHome) },
        tint = if (isOnHome) MaterialTheme.colorScheme.primary else Color.Unspecified,
    )
}

/** Opens the link that was copied in another app. Null when nothing like it was copied. */
@Composable
private fun rememberOpenCopied(onOpen: (YouTubeIds.Link) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val copied = remember(context) { CopiedLink(context) }
    // Something may have been copied while the app was in the background.
    val isActive = LocalWindowInfo.current.isWindowFocused
    val exists = remember(isActive) { isActive && copied.exists() }
    if (!exists) return null
    return { copied.read()?.let(onOpen) ?: messages.show(resources.getString(R.string.search_copied_other)) }
}
