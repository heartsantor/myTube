package io.github.heartsantor.mytube.ui.library

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.MenuEntry
import io.github.heartsantor.mytube.ui.components.ConfirmDialog
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.ScreenPadding
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.SectionTitle
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.mediaItems
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val library = LocalContainer.current.library
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    val history by remember(query) { library.history(query) }.collectAsStateWithLifecycle(null)
    val progress by library.progress.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    val removeLabel = stringResource(R.string.remove_from_history)

    if (confirmClear) {
        ConfirmDialog(stringResource(R.string.clear_history_confirm), stringResource(R.string.delete), { confirmClear = false }) {
            scope.launch { library.clearHistory() }
        }
    }
    Column {
        ScreenBar(stringResource(R.string.history), onBack) {
            IconButton({ confirmClear = true }) { Icon(Icons.Filled.DeleteSweep, stringResource(R.string.clear_history)) }
        }
        OutlinedTextField(
            query,
            { query = it },
            Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 4.dp),
            placeholder = { Text(stringResource(R.string.history_search)) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
        )
        val loaded = history ?: return@Column
        val days = remember(loaded) {
            loaded.groupBy { Instant.ofEpochMilli(it.watchedAt).atZone(ZoneId.systemDefault()).toLocalDate() }
        }
        MediaGrid {
            if (loaded.isEmpty()) {
                fullWidth("empty") {
                    MessageBox(stringResource(if (query.isEmpty()) R.string.history_empty else R.string.no_results))
                }
            }
            days.forEach { (day, entries) ->
                fullWidth(day.toString()) { SectionTitle(dayLabel(day)) }
                mediaItems(entries.map { it.video }, progress) { video ->
                    MenuEntry(removeLabel) { scope.launch { library.removeFromHistory(video.id) } }
                }
            }
        }
    }
}

@Composable
private fun dayLabel(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> DateUtils.formatDateTime(
            LocalContext.current,
            day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY,
        )
    }
}
