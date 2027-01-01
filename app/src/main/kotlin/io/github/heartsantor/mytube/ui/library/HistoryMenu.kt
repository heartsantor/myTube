package io.github.heartsantor.mytube.ui.library

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.LocalMessages
import java.time.LocalDate
import java.util.concurrent.TimeUnit

private enum class Step { MENU, DELETE, KEEP }

/**
 * What can be done with the history as a whole.
 *
 * @param onSelect null where several videos cannot be selected
 * @param onChooseDate null when the history is too short to jump in it
 */
@Composable
fun HistoryMenu(
    model: HistoryViewModel,
    settings: Settings,
    hasVideos: Boolean,
    onSelect: (() -> Unit)?,
    onChooseDate: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val messages = LocalMessages.current
    val resources = LocalResources.current
    var step by remember { mutableStateOf(Step.MENU) }

    fun pause(paused: Boolean) {
        onDismiss()
        model.setPaused(paused)
        messages.show(resources.getString(if (paused) R.string.history_now_paused else R.string.history_now_on), resources.getString(R.string.undo)) {
            model.setPaused(!paused)
        }
    }

    when (step) {
        Step.MENU -> AppSheet(onDismiss, stringResource(R.string.history)) {
            if (onSelect != null) {
                ChoiceRow(stringResource(R.string.select_videos), { onDismiss(); onSelect() }, icon = Icons.Outlined.Checklist)
            }
            if (onChooseDate != null) {
                ChoiceRow(stringResource(R.string.go_to_date), { onDismiss(); onChooseDate() }, icon = Icons.Outlined.CalendarMonth)
            }
            if (settings.saveHistory) {
                ChoiceRow(stringResource(R.string.pause_history), { pause(true) }, icon = Icons.Outlined.PauseCircle)
            } else {
                ChoiceRow(stringResource(R.string.turn_history_on), { pause(false) }, icon = Icons.Outlined.PlayCircle)
            }
            if (hasVideos) ChoiceRow(stringResource(R.string.clear_history), { step = Step.DELETE }, icon = Icons.Outlined.Delete)
            ChoiceRow(
                stringResource(R.string.delete_automatically),
                { step = Step.KEEP },
                icon = Icons.Outlined.AutoDelete,
                detail = keepLabel(settings.keepHistoryDays),
            )
        }
        Step.DELETE -> DeleteHistorySheet(onDismiss)
        Step.KEEP -> KeepHistorySheet(onDismiss)
    }
}

/** A calendar in which only [days] can be chosen, so that every choice leads to a place in the list. */
@Composable
fun DateDialog(days: List<LocalDate>, onDismiss: () -> Unit, onDate: (LocalDate) -> Unit) {
    val dayMs = TimeUnit.DAYS.toMillis(1)
    val known = remember(days) { days.mapTo(HashSet()) { it.toEpochDay() } }
    val picker = rememberDatePickerState(
        initialDisplayedMonthMillis = days.first().toEpochDay() * dayMs,
        yearRange = days.last().year..days.first().year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis / dayMs in known
        },
    )
    DatePickerDialog(
        onDismiss,
        confirmButton = {
            TextButton(
                {
                    picker.selectedDateMillis?.let { onDate(LocalDate.ofEpochDay(it / dayMs)) }
                    onDismiss()
                },
                enabled = picker.selectedDateMillis != null,
            ) { Text(stringResource(R.string.open)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) { DatePicker(picker, Modifier.verticalScroll(rememberScrollState())) }
}
