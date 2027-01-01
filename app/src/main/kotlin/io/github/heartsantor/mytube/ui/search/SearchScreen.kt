package io.github.heartsantor.mytube.ui.search

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.SearchFilter
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.PagedGrid
import io.github.heartsantor.mytube.ui.components.ScreenPadding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SearchSuggestions(val recent: List<String> = emptyList(), val online: List<String> = emptyList())

class SearchViewModel(private val container: AppContainer) : ViewModel() {
    private val _input = MutableStateFlow(TextFieldValue())
    val input = _input.asStateFlow()

    private val _filter = MutableStateFlow(SearchFilter.ALL)
    val filter = _filter.asStateFlow()

    /** Null while typing. */
    private val _results = MutableStateFlow<PagedList<MediaItemRef>?>(null)
    val results = _results.asStateFlow()

    private val text = _input.map { it.text.trim() }.distinctUntilChanged()

    val suggestions = combine(
        text.flatMapLatest { container.library.recentSearches(it) },
        text.debounce(250).flatMapLatest { query ->
            // Suggestions are a convenience; being offline should not disturb typing.
            flow { emit(runCatching { container.youTube.suggestions(query) }.getOrDefault(emptyList())) }
        }.onStart { emit(emptyList()) },
    ) { recent, online -> SearchSuggestions(recent, online - recent.toSet()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchSuggestions())

    fun type(value: TextFieldValue) {
        if (value.text != _input.value.text) _results.value = null
        _input.value = value
    }

    fun search(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        _input.value = TextFieldValue(trimmed, TextRange(trimmed.length))
        viewModelScope.launch { container.library.rememberSearch(trimmed) }
        run()
    }

    fun setFilter(filter: SearchFilter) {
        _filter.value = filter
        if (_results.value != null) run()
    }

    fun forget(query: String) = viewModelScope.launch { container.library.forgetSearch(query) }

    private fun run() {
        val query = _input.value.text
        val filter = _filter.value
        _results.value = PagedList(viewModelScope, MediaItemRef::key) { container.youTube.search(query, filter) }
    }
}

@Composable
fun SearchScreen(initialQuery: String?, onOpenLink: (YouTubeIds.Link) -> Unit) {
    val container = LocalContainer.current
    val model = viewModel { SearchViewModel(container) }
    val input by model.input.collectAsStateWithLifecycle()
    val filter by model.filter.collectAsStateWithLifecycle()
    val results by model.results.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val inputMode = LocalInputModeManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val fieldFocus = remember { FocusRequester() }
    val filterFocus = remember { FocusRequester() }

    fun submit(query: String) {
        keyboard?.hide()
        // With a remote, something always has the focus; clearing it would only give it back to the field.
        if (inputMode.inputMode == InputMode.Keyboard) filterFocus.requestFocus()
        else focusManager.clearFocus()
        YouTubeIds.parse(query)?.let(onOpenLink) ?: model.search(query)
    }

    LaunchedEffect(Unit) {
        when {
            initialQuery != null && input.text.isEmpty() -> model.search(initialQuery)
            input.text.isEmpty() -> fieldFocus.requestFocus()
        }
    }

    Column {
        Row(Modifier.padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = model::type,
                modifier = Modifier.weight(1f).focusRequester(fieldFocus),
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = if (input.text.isEmpty()) null else {
                    {
                        IconButton({ model.type(TextFieldValue()); fieldFocus.requestFocus() }) {
                            Icon(Icons.Filled.Close, stringResource(R.string.clear))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(input.text) }),
            )
            VoiceButton(::submit)
        }
        LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(SearchFilter.entries) { entry ->
                FilterChip(
                    selected = entry == filter,
                    onClick = { model.setFilter(entry) },
                    label = { Text(stringResource(entry.label)) },
                    modifier = if (entry == filter) Modifier.focusRequester(filterFocus) else Modifier,
                )
            }
        }
        val list = results
        if (list == null) {
            Suggestions(model, ::submit)
        } else {
            val state by list.state.collectAsStateWithLifecycle()
            val progress by container.library.progress.collectAsStateWithLifecycle()
            PagedGrid(state, progress, list::loadMore, emptyText = stringResource(R.string.no_results))
        }
    }
}

private val SearchFilter.label: Int
    get() = when (this) {
        SearchFilter.ALL -> R.string.filter_all
        SearchFilter.VIDEOS -> R.string.filter_videos
        SearchFilter.CHANNELS -> R.string.filter_channels
        SearchFilter.PLAYLISTS -> R.string.filter_playlists
    }

@Composable
private fun Suggestions(model: SearchViewModel, onPick: (String) -> Unit) {
    val suggestions by model.suggestions.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        items(suggestions.recent, key = { "r:$it" }) { query ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChoiceRow(query, { onPick(query) }, Modifier.weight(1f), icon = Icons.Filled.History)
                IconButton({ model.forget(query) }) { Icon(Icons.Filled.Close, stringResource(R.string.remove)) }
            }
        }
        items(suggestions.online, key = { "o:$it" }) { ChoiceRow(it, { onPick(it) }, icon = Icons.Filled.Search) }
    }
}

@Composable
private fun VoiceButton(onResult: (String) -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onResult)
        }
    }
    IconButton({
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
        try {
            launcher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            // No speech recognition on this device; typing still works.
        }
    }) { Icon(Icons.Filled.Mic, stringResource(R.string.voice_search)) }
}
