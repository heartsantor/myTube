package io.github.heartsantor.mytube.ui.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.serialization.saved
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.Bell
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.SearchRoute
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.BellSheet
import io.github.heartsantor.mytube.ui.components.ChannelName
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.FocusRestorer
import io.github.heartsantor.mytube.ui.components.GroupSheet
import io.github.heartsantor.mytube.ui.components.KeyboardOnOk
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.MetaLine
import io.github.heartsantor.mytube.ui.components.PillRow
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.SubscriptionSheet
import io.github.heartsantor.mytube.ui.components.TextDialog
import io.github.heartsantor.mytube.ui.components.allGroups
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.icon
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.formatAge
import io.github.heartsantor.mytube.ui.playlist.SearchField
import io.github.heartsantor.mytube.ui.playlist.Selection
import io.github.heartsantor.mytube.ui.playlist.SelectionBar
import io.github.heartsantor.mytube.ui.playlist.SelectionButton
import io.github.heartsantor.mytube.ui.playlist.SelectionButtons
import io.github.heartsantor.mytube.ui.playlist.SelectionMark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable

@Serializable
data class ChannelQuery(val text: String = "", val group: String? = null, val order: ChannelOrder = ChannelOrder.NAME)

class AllChannelsViewModel(private val container: AppContainer, savedState: SavedStateHandle) : ViewModel() {
    private var savedQuery by savedState.saved { ChannelQuery() }

    /** Not a flow, because a text field needs its text back at once. */
    var query by mutableStateOf(savedQuery)
        private set

    val selection = Selection()

    /** Null until read. */
    val subscriptions = container.library.subscriptions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val watchCounts = flow { emit(countByChannel(container.library.watchedChannels())) }

    /** Null until read. */
    val channels = combine(
        container.library.subscriptions, snapshotFlow { query }, container.library.newestUploads, watchCounts,
    ) { channels, query, newest, watched ->
        listChannels(channels, query.text, query.group, query.order, newest, watched)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun change(change: (ChannelQuery) -> ChannelQuery) {
        query = change(query)
        savedQuery = query
    }

    /** @param name null ends the group; that of another group makes one of the two */
    fun renameGroup(group: String, name: String?, members: List<SubscriptionEntity>) {
        container.launch { library.changeGroups(members.map { it.channelId }) { groups -> groups.mapNotNull { if (it == group) name else it } } }
        change { if (it.group == group) it.copy(group = name) else it }
    }

    fun restoreGroups(channels: List<SubscriptionEntity>) = container.launch { library.restoreGroups(channels) }

    fun unsubscribe(channels: List<SubscriptionEntity>) =
        container.launch { channels.forEach { library.unsubscribe(it.channelId) } }

    fun resubscribe(channels: List<SubscriptionEntity>) =
        container.launch { channels.forEach { library.resubscribe(it) } }
}

@Composable
fun AllChannelsScreen() {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val model = viewModel { AllChannelsViewModel(container, createSavedStateHandle()) }
    val all by model.subscriptions.collectAsStateWithLifecycle()
    val channels by model.channels.collectAsStateWithLifecycle()
    val query = model.query
    val selection = model.selection
    val subscriptions = all
    val groups = remember(subscriptions) { subscriptions.orEmpty().allGroups() }
    var menuFor by remember { mutableStateOf<SubscriptionEntity?>(null) }
    var bellFor by remember { mutableStateOf<SubscriptionEntity?>(null) }

    Column {
        // Also those that a search or a group hides at the moment.
        val chosen = subscriptions.orEmpty().filter { it.channelId in selection }
        if (selection.active) SelectionBar(chosen.size, channels.orEmpty().map { it.id }, selection)
        else ListBar(query.order, model)

        if (subscriptions != null && subscriptions.isEmpty()) {
            MessageBox(stringResource(R.string.subs_none), stringResource(R.string.subs_find_channels)) { actions.open(SearchRoute()) }
            return@Column
        }
        KeyboardOnOk { modifier, readOnly ->
            SearchField(
                query.text,
                { text -> model.change { it.copy(text = text) } },
                stringResource(R.string.channels_search),
                modifier.padding(horizontal = 12.dp),
                readOnly,
            )
        }
        val group = query.group.takeIf { it in groups }
        if (groups.isNotEmpty()) Groups(subscriptions.orEmpty(), groups, group, model)

        val listed = channels ?: return@Column
        FocusRestorer {
            LazyVerticalGrid(
                GridCells.Adaptive(340.dp),
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (listed.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { MessageBox(stringResource(R.string.channels_not_found)) }
                items(listed, key = { it.id }) { channel ->
                    ChannelLine(
                        channel,
                        ticked = if (selection.active) channel.id in selection else null,
                        // While a group is chosen, its name would be the same in every line.
                        groups = channel.subscription.groups.filter { it != group },
                        onClick = { if (selection.active) selection.toggle(channel.id) else actions.openChannel(channel.id) },
                        onBell = { bellFor = channel.subscription },
                        onMenu = { menuFor = channel.subscription },
                    )
                }
            }
        }
        if (selection.active) ChannelActions(chosen, model)
    }
    menuFor?.let { SubscriptionSheet(it) { menuFor = null } }
    bellFor?.let { BellSheet(it) { bellFor = null } }
}

@Composable
private fun ListBar(order: ChannelOrder, model: AllChannelsViewModel) {
    var choosingOrder by remember { mutableStateOf(false) }
    ScreenBar(stringResource(R.string.all_channels)) {
        RoundIconButton(Icons.Filled.Checklist, stringResource(R.string.channels_select), { model.selection.start() })
        RoundIconButton(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.sort_by), { choosingOrder = true })
    }
    if (choosingOrder) {
        AppSheet({ choosingOrder = false }, stringResource(R.string.sort_by)) {
            ChannelOrder.entries.forEach { entry ->
                ChoiceRow(
                    stringResource(entry.label),
                    {
                        model.change { it.copy(order = entry) }
                        choosingOrder = false
                    },
                    selected = entry == order,
                )
            }
        }
    }
}

/** What can be done with the ticked channels. */
@Composable
private fun ChannelActions(selected: List<SubscriptionEntity>, model: AllChannelsViewModel) {
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val undo = stringResource(R.string.undo)
    var choosingGroups by remember { mutableStateOf(false) }

    SelectionButtons {
        SelectionButton(Icons.Outlined.Folder, stringResource(R.string.channels_put_into_group), selected.isNotEmpty()) { choosingGroups = true }
        SelectionButton(Icons.Outlined.PersonRemove, stringResource(R.string.unsubscribe), selected.isNotEmpty()) {
            model.unsubscribe(selected)
            model.selection.end()
            messages.show(resources.getQuantityString(R.plurals.channels_unsubscribed, selected.size, selected.size), undo) {
                model.resubscribe(selected)
            }
        }
    }
    if (choosingGroups) GroupSheet(selected.mapTo(HashSet()) { it.channelId }, { choosingGroups = false })
}

@Composable
private fun Groups(channels: List<SubscriptionEntity>, groups: List<String>, chosen: String?, model: AllChannelsViewModel) {
    var editing by remember { mutableStateOf(false) }
    Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        PillRow(
            items = listOf(null) + groups,
            selected = chosen,
            label = { it ?: stringResource(R.string.filter_all) },
            onSelect = { group -> model.change { it.copy(group = group) } },
            modifier = Modifier.weight(1f),
        )
        RoundIconButton(Icons.Filled.Edit, stringResource(R.string.groups_edit), { editing = true })
    }
    if (editing) GroupEditor(channels, groups, model) { editing = false }
}

@Composable
private fun GroupEditor(channels: List<SubscriptionEntity>, groups: List<String>, model: AllChannelsViewModel, onDismiss: () -> Unit) {
    val messages = LocalMessages.current
    val resources = LocalResources.current
    var renaming by remember { mutableStateOf<String?>(null) }

    renaming?.let { group ->
        return TextDialog(stringResource(R.string.rename), stringResource(R.string.group_name), initial = group, onDismiss = { renaming = null }) { name ->
            val members = channels.filter { group in it.groups }
            model.renameGroup(group, name, members)
            onDismiss()
            // With the name of another group both become one, and nobody could take them apart again by hand.
            messages.show(resources.getString(R.string.group_renamed, name), resources.getString(R.string.undo)) { model.restoreGroups(members) }
        }
    }
    AppSheet(onDismiss, stringResource(R.string.groups)) {
        groups.forEach { group ->
            val members = channels.filter { group in it.groups }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChoiceRow(
                    group,
                    { renaming = group },
                    Modifier.weight(1f),
                    detail = pluralStringResource(R.plurals.channel_count, members.size, members.size),
                )
                RoundIconButton(Icons.Filled.Edit, stringResource(R.string.rename), { renaming = group })
                RoundIconButton(Icons.Outlined.Delete, stringResource(R.string.delete), {
                    model.renameGroup(group, null, members)
                    onDismiss()
                    messages.show(resources.getString(R.string.group_deleted, group), resources.getString(R.string.undo)) { model.restoreGroups(members) }
                })
            }
        }
    }
}

/** @param ticked null while nothing is being selected */
@Composable
private fun ChannelLine(
    channel: ListedChannel,
    ticked: Boolean?,
    groups: List<String>,
    onClick: () -> Unit,
    onBell: () -> Unit,
    onMenu: () -> Unit,
) {
    // The buttons are beside the clickable part and not in it, so that a remote can reach them.
    Row(
        Modifier.background(if (ticked == true) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent, LineShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ticked != null) SelectionMark(ticked, onClick, Modifier.size(48.dp))
        Row(
            Modifier
                .weight(1f)
                .remembersFocus(channel.id)
                .cardClickable(LineShape, if (ticked == null) onMenu else null, onClick)
                .semantics { if (ticked != null) selected = ticked }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(channel.subscription.avatar, 48.dp, name = channel.subscription.name)
            Column(Modifier.weight(1f)) {
                ChannelName(channel.subscription.name, verified = false)
                MetaLine((listOfNotNull(newestText(channel)) + groups).joinToString(" · "))
            }
        }
        if (ticked == null) {
            // Televisions have no list of notifications.
            if (!LocalIsTv.current) Bell(channel.subscription, onBell)
            RoundIconButton(Icons.Filled.MoreVert, stringResource(R.string.more_options), onMenu)
        }
    }
}

@Composable
private fun newestText(channel: ListedChannel): String? {
    val now = System.currentTimeMillis()
    // A planned stream has a date in the future.
    val newest = channel.newest?.takeIf { it <= now } ?: return null
    return if (channel.isSilent(now)) stringResource(R.string.channels_silent)
    else stringResource(R.string.channels_newest, remember(newest) { formatAge(newest) })
}

@Composable
private fun Bell(subscription: SubscriptionEntity, onClick: () -> Unit) {
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    val bell = subscription.bell.takeIf { settings.newVideoAlerts }
    IconButton(onClick) {
        Icon(
            bell.icon,
            stringResource(R.string.bell_of, subscription.name),
            tint = if (bell == Bell.ALL || bell == Bell.LONG) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val LineShape = RoundedCornerShape(12.dp)
