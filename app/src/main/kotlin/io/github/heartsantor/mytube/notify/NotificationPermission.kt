package io.github.heartsantor.mytube.notify

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.components.ConfirmDialog

fun mayNotify(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

/**
 * Returns what to call right after the user has switched on something that needs notifications. Android then
 * asks for the permission. If the answer is no, now or long ago, a dialog says what is missing and where to change it.
 */
@Composable
fun rememberNotificationRequest(): () -> Unit {
    val context = LocalContext.current
    var refused by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { granted -> refused = !granted }

    if (refused) {
        ConfirmDialog(stringResource(R.string.notifications_blocked), stringResource(R.string.open_settings), { refused = false }) {
            openNotificationSettings(context)
        }
    }
    return remember(permission) {
        {
            when {
                mayNotify(context) -> {}
                Build.VERSION.SDK_INT >= 33 -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> refused = true
            }
        }
    }
}

/** Android's own page for the notifications of this app. */
fun openNotificationSettings(context: Context) {
    val page = if (Build.VERSION.SDK_INT >= 26) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
    }
    try {
        context.startActivity(page)
    } catch (_: ActivityNotFoundException) {
        // A few devices come without this page.
    }
}
