package io.github.heartsantor.mytube.ui.settings

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.ConfirmDialog
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.formatSpan
import io.github.heartsantor.mytube.ui.library.DeleteHistorySheet
import io.github.heartsantor.mytube.ui.library.KeepHistorySheet
import io.github.heartsantor.mytube.ui.library.keepLabel
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun IncognitoSwitch() {
    val settings = LocalContainer.current.settings
    val incognito by settings.incognito.collectAsStateWithLifecycle()
    SwitchRow(
        stringResource(R.string.incognito),
        incognito,
        { settings.incognito.value = it },
        about = stringResource(R.string.incognito_about),
    )
}

@Composable
internal fun KeepHistory() {
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    SettingRow(stringResource(R.string.delete_automatically), value = keepLabel(settings.keepHistoryDays)) { choosing = true }
    if (choosing) KeepHistorySheet { choosing = false }
}

@Composable
internal fun ClearHistory() {
    val watched by LocalContainer.current.library.progress.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    SettingRow(
        stringResource(R.string.clear_history),
        value = if (watched.isEmpty()) stringResource(R.string.nothing_here) else pluralStringResource(R.plurals.video_count, watched.size, watched.size),
        enabled = watched.isNotEmpty(),
    ) { choosing = true }
    if (choosing) DeleteHistorySheet { choosing = false }
}

@Composable
internal fun ClearSearches() {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    var confirming by remember { mutableStateOf(false) }
    val done = stringResource(R.string.searches_cleared)
    SettingRow(stringResource(R.string.clear_searches)) { confirming = true }
    if (confirming) {
        ConfirmDialog(stringResource(R.string.clear_searches_confirm), stringResource(R.string.delete), { confirming = false }) {
            container.launch { library.clearSearches() }
            messages.show(done)
        }
    }
}

@Composable
internal fun ClearCache() {
    val context = LocalContext.current
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val done = stringResource(R.string.cache_cleared)
    var cleared by remember { mutableIntStateOf(0) }
    val size by produceState<Long?>(null, cleared) {
        value = withContext(Dispatchers.IO) { (SingletonImageLoader.get(context).diskCache?.size ?: 0) + container.mediaSources.cachedBytes }
    }
    SettingRow(
        stringResource(R.string.clear_cache),
        about = stringResource(R.string.clear_cache_about),
        value = size?.let { Formatter.formatShortFileSize(context, it) }.orEmpty(),
    ) {
        container.launch {
            withContext(Dispatchers.IO) {
                SingletonImageLoader.get(context).diskCache?.clear()
                mediaSources.clearCache()
            }
            cleared++
            messages.show(done)
        }
    }
}

/** Without a screen lock it leads to where one can be set up. */
@Composable
internal fun AppLockRow() {
    val context = LocalContext.current
    val container = LocalContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    var choosing by remember { mutableStateOf(false) }
    var hasScreenLock by remember { mutableStateOf(true) }
    LifecycleResumeEffect(context) {
        hasScreenLock = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
        onPauseOrDispose { }
    }
    fun label(minutes: Int?) = when (minutes) {
        null -> resources.getString(R.string.off)
        0 -> resources.getString(R.string.app_lock_always)
        else -> resources.getString(R.string.app_lock_after, formatSpan(TimeUnit.MINUTES.toMillis(minutes.toLong())))
    }
    SettingRow(
        stringResource(R.string.app_lock),
        about = stringResource(if (hasScreenLock) R.string.app_lock_about else R.string.app_lock_needs),
        value = label(settings.appLockMin.takeIf { hasScreenLock }),
    ) {
        if (hasScreenLock) choosing = true else openScreenLockSettings(context)
    }
    if (choosing) AppSheet({ choosing = false }, stringResource(R.string.app_lock)) {
        listOf(null, 0, 1, 5, 15, 60).forEach { minutes ->
            ChoiceRow(
                label(minutes),
                {
                    choosing = false
                    container.launch { this.settings.update { it.copy(appLockMin = minutes) } }
                },
                selected = minutes == settings.appLockMin,
            )
        }
    }
}

private fun openScreenLockSettings(context: Context) {
    try {
        context.startActivity(Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}
