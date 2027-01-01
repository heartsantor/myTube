package io.github.heartsantor.mytube.ui.library

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.ConfirmDialog
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.PlainButton
import io.github.heartsantor.mytube.ui.formatDate
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// Used by the page with the history and by the settings.

/** Asks how much of the history to delete. Everything at once is too much to keep for an "Undo". */
@Composable
fun DeleteHistorySheet(onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    var confirmsAll by remember { mutableStateOf(false) }
    var choosesDays by remember { mutableStateOf(false) }

    fun delete(from: Long, until: Long = Long.MAX_VALUE) {
        onDismiss()
        container.launch {
            val deleted = library.clearHistoryBetween(from, until)
            val count = deleted.videoCount
            if (count == 0) messages.show(resources.getString(R.string.nothing_watched_then))
            else messages.show(resources.getQuantityString(R.plurals.removed_from_history, count, count), resources.getString(R.string.undo)) {
                container.launch { library.restoreHistory(deleted) }
            }
        }
    }

    if (confirmsAll) {
        return ConfirmDialog(stringResource(R.string.clear_history_confirm), stringResource(R.string.delete), onDismiss) {
            container.launch { library.clearHistory() }
            messages.show(resources.getString(R.string.history_deleted))
        }
    }
    if (choosesDays) {
        return ChooseDays(onDismiss) { first, last ->
            val (from, until) = momentsOf(first, last)
            delete(from, until)
        }
    }
    AppSheet(onDismiss, stringResource(R.string.clear_history)) {
        ChoiceRow(stringResource(R.string.clear_hour), { delete(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1)) })
        ChoiceRow(stringResource(R.string.today), { delete(momentsOf(LocalDate.now()).first) })
        ChoiceRow(stringResource(R.string.clear_week), { delete(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)) })
        ChoiceRow(stringResource(R.string.clear_days), { choosesDays = true })
        ChoiceRow(stringResource(R.string.clear_all), { confirmsAll = true })
    }
}

/** From the start of the [first] day until the end of the [last] one. */
internal fun momentsOf(first: LocalDate, last: LocalDate = first, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> =
    first.atStartOfDay(zone).toInstant().toEpochMilli() to last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

@Composable
private fun ChooseDays(onDismiss: () -> Unit, onChosen: (first: LocalDate, last: LocalDate) -> Unit) {
    val library = LocalContainer.current.library
    val days = remember { library.historyByDay().map { entries -> groupByDay(entries).map(HistoryDay::date) } }.collectAsStateWithLifecycle(null).value ?: return
    when {
        days.isEmpty() -> AppSheet(onDismiss, stringResource(R.string.clear_days)) { MessageBox(stringResource(R.string.nothing_here)) }
        LocalIsTv.current -> DaySheets(days, onDismiss, onChosen)
        else -> RangeDialog(days, onDismiss, onChosen)
    }
}

/** A calendar is hard to use with a remote, so there the days are two lists. */
@Composable
private fun DaySheets(days: List<LocalDate>, onDismiss: () -> Unit, onChosen: (first: LocalDate, last: LocalDate) -> Unit) {
    var first by remember { mutableStateOf<LocalDate?>(null) }
    val start = first
    key(start) {
        AppSheet(onDismiss, stringResource(if (start == null) R.string.clear_first_day else R.string.clear_last_day), scroll = false) {
            LazyColumn {
                items(if (start == null) days else days.filter { it >= start }) { day ->
                    ChoiceRow(formatDate(momentsOf(day).first), { if (start == null) first = day else onChosen(start, day) })
                }
            }
        }
    }
}

@Composable
private fun RangeDialog(days: List<LocalDate>, onDismiss: () -> Unit, onChosen: (first: LocalDate, last: LocalDate) -> Unit) {
    val dayMs = TimeUnit.DAYS.toMillis(1)
    val known = days.last().toEpochDay()..days.first().toEpochDay()
    val picker = rememberDateRangePickerState(
        initialDisplayedMonthMillis = known.last * dayMs,
        yearRange = days.last().year..days.first().year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis / dayMs in known
        },
    )
    val first = picker.selectedStartDateMillis
    DatePickerDialog(
        onDismiss,
        confirmButton = {
            // A single day is enough.
            PlainButton(
                stringResource(R.string.delete),
                { if (first != null) onChosen(LocalDate.ofEpochDay(first / dayMs), LocalDate.ofEpochDay((picker.selectedEndDateMillis ?: first) / dayMs)) },
                enabled = first != null,
            )
        },
        dismissButton = { PlainButton(stringResource(R.string.cancel), onDismiss) },
    ) { DateRangePicker(picker, Modifier.weight(1f), title = { Text(stringResource(R.string.clear_days_title), Modifier.padding(start = 24.dp, top = 16.dp)) }) }
}

/** Days; 0 keeps the history for ever. */
private val KEEP_DAYS = listOf(0, 30, 90, 180, 365, 3 * 365)

/** Asks after which time the history goes by itself. */
@Composable
fun KeepHistorySheet(onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    // How long to keep the history, and how many videos that deletes right now.
    var confirm by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    fun keepFor(days: Int) {
        onDismiss()
        container.launch { keepHistoryFor(days) }
        val months = days / 30
        messages.show(
            if (days == 0) resources.getString(R.string.history_kept)
            else resources.getQuantityString(R.plurals.history_kept_for, months, months),
        )
    }

    confirm?.let { (days, old) ->
        return ConfirmDialog(pluralStringResource(R.plurals.keep_history_confirm, old, old), stringResource(R.string.delete), onDismiss) { keepFor(days) }
    }
    AppSheet(onDismiss, stringResource(R.string.delete_automatically)) {
        KEEP_DAYS.forEach { days ->
            ChoiceRow(
                keepLabel(days),
                {
                    scope.launch {
                        val old = if (days > 0) container.library.countOlderThan(days) else 0
                        if (old > 0) confirm = days to old else keepFor(days)
                    }
                },
                selected = days == settings.keepHistoryDays,
            )
        }
    }
}

@Composable
fun keepLabel(days: Int): String {
    val months = (days / 30).coerceAtLeast(1)
    return if (days <= 0) stringResource(R.string.never) else pluralStringResource(R.plurals.after_months, months, months)
}

private suspend fun AppContainer.keepHistoryFor(days: Int) {
    settings.update { it.copy(keepHistoryDays = days) }
    library.deleteOldHistory(days)
}
