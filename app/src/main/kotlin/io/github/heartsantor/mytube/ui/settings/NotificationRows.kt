package io.github.heartsantor.mytube.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.Bell
import io.github.heartsantor.mytube.notify.mayNotify
import io.github.heartsantor.mytube.notify.openNotificationSettings
import io.github.heartsantor.mytube.notify.rememberNotificationRequest
import io.github.heartsantor.mytube.ui.AllChannelsRoute
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.LocalMessages

@Composable
internal fun AlertsSwitch() {
    val container = LocalContainer.current
    val context = LocalContext.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(mayNotify(context)) }
    // It can be changed in the settings of the device while this page is open.
    LifecycleResumeEffect(Unit) {
        allowed = mayNotify(context)
        onPauseOrDispose { }
    }
    val askPermission = rememberNotificationRequest()
    Column {
        SwitchRow(
            stringResource(R.string.alerts),
            settings.newVideoAlerts,
            { on ->
                container.launch { this.settings.update { it.copy(newVideoAlerts = on) } }
                if (on) askPermission()
            },
            about = stringResource(R.string.alerts_about),
        )
        if (settings.newVideoAlerts && !allowed) {
            SettingRow(stringResource(R.string.alerts_blocked), about = stringResource(R.string.alerts_blocked_about)) {
                openNotificationSettings(context)
            }
        }
    }
}

/** Which channels have a bell, and a quick way to give one to all of them. */
@Composable
internal fun AlertChannels() {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val channels by container.library.subscriptions.collectAsStateWithLifecycle(null)
    val silent = channels.orEmpty().filterNot { it.rings }
    Column {
        SettingRow(
            stringResource(R.string.alerts_channels),
            value = channels?.let {
                if (silent.size == it.size) stringResource(R.string.alerts_channels_none)
                else stringResource(R.string.alerts_channels_count, it.size - silent.size, it.size)
            }.orEmpty(),
        ) { actions.open(AllChannelsRoute) }
        if (settings.newVideoAlerts && silent.isNotEmpty()) {
            SettingRow(stringResource(R.string.alerts_for_all)) {
                fun set(bell: Bell) = container.launch { newVideos.setBell(silent.map { it.channelId }, bell) }
                set(Bell.ALL)
                messages.show(resources.getString(R.string.alerts_are_on), resources.getString(R.string.undo)) { set(Bell.OFF) }
            }
        }
    }
}

/** Sound, vibration and the like are up to Android. */
@Composable
internal fun AlertSound() {
    val context = LocalContext.current
    SettingRow(stringResource(R.string.alerts_sound), about = stringResource(R.string.alerts_sound_about)) { openNotificationSettings(context) }
}
