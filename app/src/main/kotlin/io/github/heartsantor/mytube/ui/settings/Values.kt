package io.github.heartsantor.mytube.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.formatSpan
import io.github.heartsantor.mytube.ui.library.rememberToday
import kotlinx.coroutines.flow.Flow

// What a line shows as its present value. Empty text keeps the height of the line until the value is there.

@Composable
internal fun countText(list: (AppContainer) -> Flow<List<*>>): String {
    val container = LocalContainer.current
    val entries by remember(container) { list(container) }.collectAsStateWithLifecycle(null)
    return when (val count = entries?.size) {
        null -> ""
        0 -> stringResource(R.string.none)
        else -> count.toString()
    }
}

@Composable
internal fun onOff(isOn: (Settings) -> Boolean): String {
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    return stringResource(if (isOn(settings)) R.string.on else R.string.off)
}

@Composable
internal fun timeToday(): String {
    val watchTime = LocalContainer.current.watchTime
    val today = rememberToday()
    val week by remember(watchTime, today) { watchTime.week(today) }.collectAsStateWithLifecycle(null)
    return week?.let { stringResource(R.string.time_today, formatSpan(it.today)) }.orEmpty()
}
