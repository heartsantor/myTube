package io.github.heartsantor.mytube.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.Bell
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.notify.rememberNotificationRequest
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import kotlinx.coroutines.flow.first

/**
 * Subscribes with one tap. Once subscribed it opens the choices for the channel, so nobody unsubscribes by accident.
 *
 * @param known the subscription, if the page has it already; otherwise the button changes as soon as it is read
 */
@Composable
fun SubscribeButton(channel: Channel, modifier: Modifier = Modifier, known: SubscriptionEntity? = null) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val subscription by remember(channel.id) { container.library.subscription(channel.id) }.collectAsStateWithLifecycle(known)
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    var showOptions by remember { mutableStateOf(false) }

    val current = subscription
    if (current == null) {
        PrimaryButton(
            stringResource(R.string.subscribe),
            {
                container.launch { library.subscribe(channel) }
                messages.show(resources.getString(R.string.subscription_added))
            },
            modifier,
        )
    } else {
        TonalButton(
            stringResource(R.string.subscribed),
            { showOptions = true },
            modifier,
            icon = current.bell.takeIf { settings.newVideoAlerts }.icon,
        )
        if (showOptions) SubscriptionSheet(current) { showOptions = false }
    }
}

/** What can be set for a channel: its bell, its groups, and the end of the subscription. */
@Composable
fun SubscriptionSheet(subscription: SubscriptionEntity, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val id = subscription.channelId
    val stored by remember(id) { container.library.subscription(id) }.collectAsStateWithLifecycle(subscription)
    val current = stored ?: subscription
    var choosesGroups by remember { mutableStateOf(false) }
    var choosesBell by remember { mutableStateOf(false) }

    if (choosesGroups) return GroupSheet(setOf(id), onDismiss)
    if (choosesBell) return BellSheet(current, onDismiss)
    AppSheet(onDismiss, current.name) {
        // Televisions have no list of notifications.
        if (!LocalIsTv.current) {
            val settings by container.settings.settings.collectAsStateWithLifecycle()
            val bell = current.bell.takeIf { settings.newVideoAlerts } ?: Bell.OFF
            ChoiceRow(stringResource(R.string.alerts), { choosesBell = true }, icon = bell.icon, detail = stringResource(bell.label))
        }
        ChoiceRow(
            stringResource(R.string.groups),
            { choosesGroups = true },
            icon = Icons.Outlined.Folder,
            detail = current.groups.joinToString().ifEmpty { stringResource(R.string.no_group) },
        )
        ChoiceRow(
            stringResource(R.string.unsubscribe),
            {
                onDismiss()
                container.launch { library.unsubscribe(id) }
                messages.show(resources.getString(R.string.unsubscribed_from, current.name), resources.getString(R.string.undo)) {
                    container.launch { library.resubscribe(current) }
                }
            },
            icon = Icons.Outlined.PersonRemove,
        )
    }
}

private val Bell.label: Int
    @StringRes get() = when (this) {
        Bell.ALL -> R.string.bell_all
        Bell.LONG -> R.string.bell_long
        Bell.OFF -> R.string.off
    }

/** Null while all notifications are off. */
val Bell?.icon: ImageVector
    get() = when (this) {
        Bell.ALL -> Icons.Filled.NotificationsActive
        Bell.LONG -> Icons.Filled.Notifications
        Bell.OFF, null -> Icons.Outlined.NotificationsNone
    }

/** Which videos of a channel the user wants to hear about. */
@Composable
fun BellSheet(channel: SubscriptionEntity, onDismiss: () -> Unit) {
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    val present = channel.bell.takeIf { settings.newVideoAlerts } ?: Bell.OFF
    val choose = rememberBellChoice()
    AppSheet(onDismiss, channel.name) {
        Bell.entries.reversed().forEach { bell ->
            ChoiceRow(
                stringResource(bell.label),
                {
                    onDismiss()
                    if (bell != present) choose(channel, bell)
                },
                selected = bell == present,
                detail = if (bell == Bell.LONG) stringResource(R.string.bell_long_about) else null,
            )
        }
    }
}

@Composable
private fun rememberBellChoice(): (SubscriptionEntity, Bell) -> Unit {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val askPermission = rememberNotificationRequest()
    return { channel, bell ->
        val wereOn = container.settings.current.newVideoAlerts
        val on = bell != Bell.OFF
        container.launch {
            // While all notifications are off, the bells stay as they are, and now they ring again.
            val others = if (on && !wereOn) library.subscriptions.first().count { it.rings && it.channelId != channel.channelId } else 0
            newVideos.setBell(listOf(channel.channelId), bell)
            val text = when {
                others > 0 -> resources.getQuantityString(R.plurals.bells_are_on_again, others, others)
                else -> resources.getString(if (on) R.string.bell_is_on else R.string.bell_is_off, channel.name)
            }
            messages.show(text, resources.getString(R.string.undo)) {
                container.launch {
                    library.setBell(channel.channelId, channel.bell)
                    if (!wereOn) this.settings.update { it.copy(newVideoAlerts = false) }
                }
            }
        }
        if (on) askPermission()
    }
}

/** Ticks show which groups the channels are in; tapping changes that at once. */
@Composable
fun GroupSheet(channelIds: Set<String>, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val subscriptions by container.library.subscriptions.collectAsStateWithLifecycle(emptyList())
    val groups = remember(subscriptions) { subscriptions.allGroups() }
    val chosen = remember(subscriptions, channelIds) { subscriptions.filter { it.channelId in channelIds } }
    var creating by remember { mutableStateOf(false) }

    if (creating) {
        TextDialog(stringResource(R.string.new_group), stringResource(R.string.group_name), onDismiss = { creating = false }) { name ->
            container.launch { library.changeGroups(channelIds) { it + name } }
        }
    }
    AppSheet(onDismiss, stringResource(R.string.groups)) {
        ChoiceRow(stringResource(R.string.new_group), { creating = true }, icon = Icons.Filled.Add)
        groups.forEach { group ->
            val inside = chosen.count { group in it.groups }
            val all = inside == chosen.size
            CheckRow(
                group,
                all,
                { container.launch { library.changeGroups(channelIds) { if (all) it - group else it + group } } },
                detail = if (all || inside == 0) null else pluralStringResource(R.plurals.group_some, chosen.size, inside, chosen.size),
            )
        }
        PrimaryButton(stringResource(R.string.done), onDismiss, Modifier.align(Alignment.End).padding(horizontal = 16.dp, vertical = 4.dp))
    }
}

fun List<SubscriptionEntity>.allGroups(): List<String> = flatMap { it.groups }.distinct().sortedBy(String::lowercase)
