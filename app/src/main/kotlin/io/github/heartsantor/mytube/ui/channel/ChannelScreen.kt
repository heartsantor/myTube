package io.github.heartsantor.mytube.ui.channel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.ChannelDetails
import io.github.heartsantor.mytube.data.remote.ChannelTab
import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.ChannelName
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.PagedGrid
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.shareLink
import io.github.heartsantor.mytube.ui.formatCount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ChannelViewModel(private val container: AppContainer, private val id: String) : ViewModel() {
    data class State(
        val details: ChannelDetails? = null,
        val failed: Boolean = false,
        val tab: ChannelTab = ChannelTab.VIDEOS,
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()
    private val lists = mutableMapOf<ChannelTab, PagedList<MediaItemRef>>()

    init {
        load()
    }

    fun load() {
        _state.value = State()
        viewModelScope.launch {
            _state.value = try {
                val details = container.youTube.channel(id)
                State(details, tab = details.tabs.firstOrNull() ?: ChannelTab.VIDEOS)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                State(failed = true)
            }
        }
    }

    fun select(tab: ChannelTab) {
        _state.value = _state.value.copy(tab = tab)
    }

    /** Each tab is loaded when it is first opened and then kept. */
    fun list(details: ChannelDetails, tab: ChannelTab) = lists.getOrPut(tab) {
        PagedList(viewModelScope, MediaItemRef::key) {
            if (tab in details.tabs) container.youTube.channelTab(details, tab) else ResultPage(emptyList(), null)
        }
    }
}

@Composable
fun ChannelScreen(id: String, onBack: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val model = viewModel(key = id) { ChannelViewModel(container, id) }
    val state by model.state.collectAsStateWithLifecycle()
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val details = state.details

    Column {
        ScreenBar(details?.channel?.name.orEmpty(), onBack) {
            if (details != null) {
                IconButton({ shareLink(context, details.channel.name, YouTubeIds.channelUrl(details.channel.id)) }) {
                    Icon(Icons.Filled.Share, stringResource(R.string.share))
                }
            }
        }
        when {
            state.failed -> MessageBox(stringResource(R.string.load_failed), stringResource(R.string.try_again), model::load)
            details == null -> LoadingBox()
            else -> {
                val list = model.list(details, state.tab)
                val items by list.state.collectAsStateWithLifecycle()
                PagedGrid(items, progress, list::loadMore, header = {
                    fullWidth("header") { ChannelHeader(details) }
                    fullWidth("tabs") { Tabs(details.tabs, state.tab, model::select) }
                })
            }
        }
    }
}

@Composable
private fun ChannelHeader(details: ChannelDetails) {
    val library = LocalContainer.current.library
    val scope = rememberCoroutineScope()
    val channel = details.channel
    val subscribed by remember(channel.id) { library.isSubscribed(channel.id) }.collectAsStateWithLifecycle(false)
    var expanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (details.banner != null) {
            AsyncImage(
                details.banner,
                contentDescription = null,
                Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentScale = ContentScale.Crop,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(channel.avatar, 64.dp)
            Column(Modifier.weight(1f)) {
                ChannelName(channel.name, channel.verified)
                if (channel.subscribers >= 0) {
                    Text(
                        stringResource(R.string.subscribers, formatCount(channel.subscribers)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SubscribeButton(subscribed) {
                scope.launch { if (subscribed) library.unsubscribe(channel.id) else library.subscribe(channel) }
            }
        }
        if (details.description.isNotBlank()) {
            Text(
                details.description,
                Modifier.fillMaxWidth().cardClickable(RoundedCornerShape(8.dp)) { expanded = !expanded }.padding(4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SubscribeButton(subscribed: Boolean, onClick: () -> Unit) {
    if (subscribed) FilledTonalButton(onClick) { Text(stringResource(R.string.subscribed)) }
    else Button(onClick) { Text(stringResource(R.string.subscribe)) }
}

@Composable
private fun Tabs(tabs: List<ChannelTab>, selected: ChannelTab, onSelect: (ChannelTab) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(tabs) { tab ->
            val label = when (tab) {
                ChannelTab.VIDEOS -> R.string.tab_videos
                ChannelTab.SHORTS -> R.string.tab_shorts
                ChannelTab.LIVE -> R.string.tab_live
                ChannelTab.PLAYLISTS -> R.string.tab_playlists
            }
            FilterChip(tab == selected, { onSelect(tab) }, { Text(stringResource(label)) })
        }
    }
}
