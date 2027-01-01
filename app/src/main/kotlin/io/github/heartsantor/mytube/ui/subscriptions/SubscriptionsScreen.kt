package io.github.heartsantor.mytube.ui.subscriptions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.ListDialog
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.TextDialog
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.mediaItems
import io.github.heartsantor.mytube.ui.visible
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RefreshState(val done: Int = 0, val total: Int = 0, val running: Boolean = false, val failed: Int = 0)

class SubscriptionsViewModel(private val container: AppContainer) : ViewModel() {
    val channels = container.library.subscriptions.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _group = MutableStateFlow<String?>(null)
    val group = _group.asStateFlow()

    val videos = _group.flatMapLatest { container.library.feed(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _refresh = MutableStateFlow(RefreshState())
    val refreshState = _refresh.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch {
            if (container.library.subscriptions.first().isNotEmpty()) refresh()
        }
    }

    fun refresh() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            val failed = container.library.refreshFeed { done, total ->
                _refresh.value = RefreshState(done, total, running = true)
            }
            _refresh.value = RefreshState(failed = failed)
        }
    }

    fun select(group: String?) {
        _group.value = group
    }

    fun setGroup(channelId: String, group: String) =
        viewModelScope.launch { container.library.setGroup(channelId, group) }

    fun unsubscribe(channelId: String) = viewModelScope.launch { container.library.unsubscribe(channelId) }
}

@Composable
fun SubscriptionsScreen() {
    val container = LocalContainer.current
    val model = viewModel { SubscriptionsViewModel(container) }
    val channels by model.channels.collectAsStateWithLifecycle()
    val group by model.group.collectAsStateWithLifecycle()
    val videos by model.videos.collectAsStateWithLifecycle()
    val refresh by model.refreshState.collectAsStateWithLifecycle()
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()

    val loaded = channels ?: return
    val groups = remember(loaded) { loaded.mapNotNull { it.groupName }.distinct().sorted() }
    val shown = videos.visible().let { list ->
        if (settings.hideWatchedInFeed) list.filter { (progress[it.id]?.fraction ?: 0f) < 0.9f } else list
    }

    PullToRefreshBox(isRefreshing = false, onRefresh = model::refresh) {
        MediaGrid {
            if (loaded.isEmpty()) {
                fullWidth("none") { MessageBox(stringResource(R.string.no_subscriptions)) }
                return@MediaGrid
            }
            fullWidth("channels") { ChannelStrip(loaded.filter { group == null || it.groupName == group }, model) }
            fullWidth("filters") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (groups.isNotEmpty()) {
                            item { FilterChip(group == null, { model.select(null) }, { Text(stringResource(R.string.group_all)) }) }
                        }
                        items(groups) { FilterChip(it == group, { model.select(it) }, { Text(it) }) }
                    }
                    IconButton(model::refresh, enabled = !refresh.running) {
                        Icon(Icons.Filled.Refresh, stringResource(R.string.refresh))
                    }
                }
            }
            if (refresh.running || refresh.failed > 0) fullWidth("status") { RefreshStatus(refresh) }
            mediaItems(shown, progress)
        }
    }
}

@Composable
private fun RefreshStatus(state: RefreshState) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (state.running) stringResource(R.string.refreshing, state.done, state.total)
            else stringResource(R.string.refresh_failed, state.failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.running) {
            LinearProgressIndicator({ if (state.total == 0) 0f else state.done.toFloat() / state.total }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ChannelStrip(channels: List<SubscriptionEntity>, model: SubscriptionsViewModel) {
    val actions = LocalActions.current
    var menuFor by remember { mutableStateOf<SubscriptionEntity?>(null) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items(channels, key = { it.channelId }) { channel ->
            Column(
                Modifier
                    .width(92.dp)
                    .cardClickable(RoundedCornerShape(12.dp), { menuFor = channel }) { actions.openChannel(channel.channelId) }
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Avatar(channel.avatar, 56.dp)
                Text(
                    channel.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
    menuFor?.let { ChannelMenu(it, model) { menuFor = null } }
}

@Composable
private fun ChannelMenu(channel: SubscriptionEntity, model: SubscriptionsViewModel, onDismiss: () -> Unit) {
    var editGroup by remember { mutableStateOf(false) }
    if (editGroup) {
        TextDialog(
            title = channel.name,
            label = stringResource(R.string.group_hint),
            initial = channel.groupName.orEmpty(),
            allowEmpty = true,
            onDismiss = onDismiss,
        ) { model.setGroup(channel.channelId, it) }
    } else {
        ListDialog(channel.name, onDismiss) {
            ChoiceRow(stringResource(R.string.group), { editGroup = true }, detail = channel.groupName)
            ChoiceRow(stringResource(R.string.remove), { model.unsubscribe(channel.channelId); onDismiss() })
        }
    }
}
