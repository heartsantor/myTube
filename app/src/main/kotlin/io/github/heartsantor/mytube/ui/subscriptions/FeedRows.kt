package io.github.heartsantor.mytube.ui.subscriptions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationAdd
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.notify.rememberNotificationRequest
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.LocalEdgeToEdge
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.SectionTitle
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.components.VideoCard
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.components.shelfPadding

/** Premieres and streams that have not started, each with a way to be told when they do. */
@Composable
fun PlannedRow(planned: List<Video>) {
    val actions = LocalActions.current
    Column(Modifier.padding(bottom = 16.dp)) {
        val padding = shelfPadding()
        SectionTitle(stringResource(R.string.subs_coming_up), Modifier.padding(horizontal = padding))
        CompositionLocalProvider(LocalEdgeToEdge provides false) {
            LazyRow(contentPadding = PaddingValues(horizontal = padding), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(planned, key = { it.id }) { video ->
                    Column(Modifier.width(250.dp)) {
                        VideoCard(
                            video,
                            progress = null,
                            onClick = { actions.play(video, listOf(video)) },
                            onMenu = { actions.showMenu(video, null) },
                            modifier = Modifier.remembersFocus("planned:${video.id}"),
                            showAvatar = false,
                        )
                        // Televisions have no list of notifications a reminder could appear in.
                        if (!LocalIsTv.current) RemindButton(video)
                    }
                }
            }
        }
    }
}

/** For a video that has not started yet: a notification shortly before it does. */
@Composable
fun RemindButton(video: Video, modifier: Modifier = Modifier) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val askPermission = rememberNotificationRequest()
    val remembered by container.reminders.videoIds.collectAsStateWithLifecycle(emptySet())
    val isSet = video.id in remembered
    LaunchedEffect(video.id, video.publishedAt, isSet) { if (isSet) container.reminders.follow(video) }

    fun set(on: Boolean) = container.launch { if (on) reminders.add(video) else reminders.remove(video.id) }
    TonalButton(
        stringResource(if (isSet) R.string.reminder_set else R.string.remind_me),
        {
            set(!isSet)
            messages.show(
                resources.getString(if (isSet) R.string.reminder_removed else R.string.reminder_added),
                resources.getString(R.string.undo),
            ) { set(isSet) }
            if (!isSet) askPermission()
        },
        modifier,
        icon = if (isSet) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationAdd,
    )
}

/** Everything below this was already there at the last visit. */
@Composable
fun UpToDateLine() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(Modifier.weight(1f))
        Text(stringResource(R.string.subs_up_to_date), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(Modifier.weight(1f))
    }
}
