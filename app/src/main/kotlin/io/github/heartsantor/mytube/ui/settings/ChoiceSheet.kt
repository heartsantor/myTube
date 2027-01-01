package io.github.heartsantor.mytube.ui.settings

import android.content.res.Resources
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.KeyboardOnOk
import io.github.heartsantor.mytube.ui.components.LoadingBox
import java.text.Collator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One of several values. Opens at the present one, so that long lists need no scrolling.
 *
 * @param sorted for long lists of names: orders all but the first and adds a search field
 */
@Composable
fun <T> ChoiceSheet(
    title: String,
    options: List<T>,
    selected: T,
    label: Resources.(T) -> String,
    onDismiss: () -> Unit,
    about: String? = null,
    detail: Resources.(T) -> String? = { null },
    sorted: Boolean = false,
    onSelect: (T) -> Unit,
) {
    val resources = LocalResources.current
    AppSheet(onDismiss, title, scroll = false) {
        if (about != null) {
            Text(
                about,
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val named by produceState(if (sorted) null else options.map { it to label(resources, it) }, options) {
            // Names of countries and languages take a while, and sorting them by the rules of the language too.
            if (sorted) value = withContext(Dispatchers.Default) { sortedByName(options) { label(resources, it) } }
        }
        val all = named ?: return@AppSheet LoadingBox()

        var query by remember { mutableStateOf("") }
        if (sorted) {
            KeyboardOnOk { modifier, readOnly ->
                OutlinedTextField(
                    query,
                    { query = it },
                    modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    readOnly = readOnly,
                    placeholder = { Text(stringResource(R.string.nav_search)) },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    singleLine = true,
                )
            }
        }
        val shown = remember(all, query) { all.filter { query.isBlank() || it.second.contains(query.trim(), ignoreCase = true) } }
        // A few lines above the present value show that the list goes on there.
        val list = rememberLazyListState((all.indexOfFirst { it.first == selected } - 3).coerceAtLeast(0))
        // Full height from the start, otherwise the sheet would jump with every letter typed.
        LazyColumn(if (sorted) Modifier.fillMaxHeight().imePadding() else Modifier, list) {
            items(shown) { (value, name) ->
                ChoiceRow(name, { onSelect(value); onDismiss() }, selected = value == selected, detail = detail(resources, value))
            }
        }
    }
}

/** The first option is a standard such as "Same as device" and stays where it is. */
private fun <T> sortedByName(options: List<T>, label: (T) -> String): List<Pair<T, String>> {
    val named = options.map { it to label(it) }
    return named.take(1) + named.drop(1).sortedWith(compareBy(Collator.getInstance()) { it.second })
}
