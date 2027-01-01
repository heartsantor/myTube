package io.github.heartsantor.mytube.ui.library

import android.icu.text.MeasureFormat.FormatWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.WatchWeek
import io.github.heartsantor.mytube.data.local.DayTotal
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.FocusRestorer
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.formatSpan
import io.github.heartsantor.mytube.ui.settings.GroupTitle
import io.github.heartsantor.mytube.ui.settings.NoteText
import io.github.heartsantor.mytube.ui.settings.SettingRow
import io.github.heartsantor.mytube.ui.settings.SettingsPage
import io.github.heartsantor.mytube.ui.settings.formatClock
import java.time.LocalDate
import java.time.format.TextStyle as NameStyle
import kotlin.math.abs

/** Below this, a day more or less says nothing. */
private const val SAME_MS = 5 * 60_000L

@Composable
fun WatchTimeScreen() {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val today = rememberToday()
    val loaded by remember(container, today) { container.watchTime.week(today) }.collectAsStateWithLifecycle(null)
    Column {
        ScreenBar(stringResource(R.string.time_watched))
        val week = loaded ?: return@Column
        FocusRestorer {
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 32.dp),
            ) {
                if (!settings.saveHistory) {
                    item {
                        SettingRow(stringResource(R.string.time_history_off), end = stringResource(R.string.turn_on)) {
                            container.launch { this.settings.update { it.copy(saveHistory = true) } }
                        }
                    }
                }
                item { if (week.isEmpty) MessageBox(stringResource(R.string.time_empty)) else Overview(week) }
                item { GroupTitle(stringResource(R.string.time_reminders)) }
                item {
                    SettingRow(
                        stringResource(R.string.break_every),
                        Modifier.remembersFocus("break"),
                        value = settings.breakEveryMin?.let { stringResource(R.string.every_time, formatSpan(it * 60_000L, FormatWidth.WIDE)) }
                            ?: stringResource(R.string.off),
                    ) { actions.open(SettingsPage.TIME.route(R.string.break_every)) }
                }
                item {
                    val start = settings.bedtimeStartMin
                    val end = settings.bedtimeEndMin
                    SettingRow(
                        stringResource(R.string.bedtime),
                        Modifier.remembersFocus("bedtime"),
                        value = if (start == null || end == null) stringResource(R.string.off)
                        else stringResource(R.string.bedtime_range, formatClock(start), formatClock(end)),
                    ) { actions.open(SettingsPage.TIME.route(R.string.bedtime)) }
                }
                item { NoteText(stringResource(R.string.time_about)) }
            }
        }
    }
}

@Composable
private fun Overview(week: WatchWeek) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        // A remote can only scroll to what can have the focus.
        Modifier.focusFrame(interaction, RoundedCornerShape(8.dp)).focusable(LocalIsTv.current, interaction).padding(16.dp),
        Arrangement.spacedBy(20.dp),
    ) {
        Number(stringResource(R.string.today), week.today, style = MaterialTheme.typography.headlineSmall)
        Chart(week.days)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
            Number(stringResource(R.string.time_daily_average), week.average, Modifier.weight(1f))
            if (week.shortsAverage > 0) Number(stringResource(R.string.time_shorts_average), week.shortsAverage, Modifier.weight(1f))
        }
        week.change?.let { change ->
            Text(
                when {
                    abs(change) < SAME_MS -> stringResource(R.string.time_same)
                    change < 0 -> stringResource(R.string.time_less, formatSpan(-change))
                    else -> stringResource(R.string.time_more, formatSpan(change))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Number(
    label: String,
    ms: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
) {
    Column(modifier.semantics(mergeDescendants = true) { }) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatSpan(ms), style = style, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** One bar per day with its value on top, so no axis is needed. */
@Composable
private fun Chart(days: List<DayTotal>) {
    val highest = days.maxOf { it.watchedMs }.coerceAtLeast(1)
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            days.forEachIndexed { i, day ->
                val isToday = i == days.lastIndex
                val weekday = LocalDate.ofEpochDay(day.day).dayOfWeek
                val name = if (isToday) stringResource(R.string.today) else weekday.getDisplayName(NameStyle.FULL, locale)
                val description = stringResource(R.string.time_bar, name, formatSpan(day.watchedMs, FormatWidth.WIDE))
                Column(
                    Modifier.weight(1f).clearAndSetSemantics { contentDescription = description },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (day.watchedMs > 0) {
                        Text(
                            formatSpan(day.watchedMs, FormatWidth.NARROW),
                            style = if (LocalIsTv.current) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier.width(24.dp).height((120.dp * (day.watchedMs.toFloat() / highest)).coerceAtLeast(2.dp))
                                .background(if (isToday) colors.primary else colors.outline, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics { }) {
            days.forEachIndexed { i, day ->
                Text(
                    LocalDate.ofEpochDay(day.day).dayOfWeek.getDisplayName(NameStyle.SHORT, locale),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    // Some languages have no short names, and large fonts need more room than a seventh of a phone.
                    autoSize = TextAutoSize.StepBased(6.sp, MaterialTheme.typography.labelMedium.fontSize, 0.5.sp),
                    color = if (i == days.lastIndex) colors.onSurface else colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}
