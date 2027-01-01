package io.github.heartsantor.mytube.ui.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.Bell
import io.github.heartsantor.mytube.data.local.NotificationRow
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.data.local.toModel
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.notify.CheckResult
import io.github.heartsantor.mytube.notify.mayNotify
import io.github.heartsantor.mytube.notify.openNotificationSettings
import io.github.heartsantor.mytube.notify.rememberNotificationRequest
import io.github.heartsantor.mytube.ui.AllChannelsRoute
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.MenuEntry
import io.github.heartsantor.mytube.ui.SearchRoute
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import io.github.heartsantor.mytube.ui.components.RefreshBox
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.components.VideoMenu
import io.github.heartsantor.mytube.ui.components.VideoRow
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.settings.SettingsPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class NotificationsViewModel(private val container: AppContainer) : ViewModel() {
    /** Null until read. */
    val entries = container.notifications.all
        .map { rows -> rows.sortedByDescending { it.video.publishedAt ?: it.createdAt } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Ids of the videos that were new when the page was opened and have not been played since. */
    private val _unread = MutableStateFlow(emptySet<String>())
    val unread = _unread.asStateFlow()

    private val _checking = MutableStateFlow(false)
    val checking = _checking.asStateFlow()

    /** Whoever looks at the page has seen what is on it, so the number on the bell and Android's notifications go away. */
    suspend fun markSeen() {
        container.notifier.clearNewVideos()
        container.notifications.all.collect { rows ->
            val new = rows.filter { !it.seen }
            if (new.isEmpty()) return@collect
            _unread.update { it + new.map { row -> row.video.id } }
            container.notifications.markAllSeen()
        }
    }

    fun markRead(videoId: String) = _unread.update { it - videoId }

    fun markAllRead() {
        _unread.value = emptySet()
    }

    fun check(onProblem: (CheckResult) -> Unit) {
        if (_checking.value) return
        _checking.value = true
        viewModelScope.launch {
            val result = container.newVideos.check(onlyWithBell = true)
            _checking.value = false
            if (result.failed > 0) onProblem(result)
        }
    }
}

@Composable
fun NotificationsScreen() {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val context = LocalContext.current
    val isTv = LocalIsTv.current
    val model = viewModel { NotificationsViewModel(container) }
    val entries by model.entries.collectAsStateWithLifecycle()
    val unread by model.unread.collectAsStateWithLifecycle()
    val checking by model.checking.collectAsStateWithLifecycle()
    val subscriptions by container.library.subscriptions.collectAsStateWithLifecycle(null)
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val progress by container.library.progress.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(mayNotify(context)) }
    var menuFor by remember { mutableStateOf<NotificationRow?>(null) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(model, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.markSeen() } }
    LifecycleResumeEffect(context) {
        // Somebody may come back from Android's settings.
        allowed = mayNotify(context)
        onPauseOrDispose {}
    }

    Column {
        ScreenBar(stringResource(R.string.notifications)) {
            if (unread.isNotEmpty()) {
                RoundIconButton(Icons.Filled.DoneAll, stringResource(R.string.alerts_mark_read), model::markAllRead)
            }
            if (!isTv) {
                IconButton({ actions.open(SettingsPage.NOTIFICATIONS.route()) }) { Icon(Icons.Outlined.Settings, stringResource(R.string.alerts_settings)) }
            }
        }
        val channels = subscriptions ?: return@Column
        val rows = entries ?: return@Column
        val isOn = settings.newVideoAlerts && channels.any { it.rings }
        val check = { if (isOn) model.check { messages.show(it.problem(resources)) } }

        RefreshBox(checking, check) {
            MediaGrid(minColumnWidth = 400.dp) {
                when {
                    isTv -> if (rows.isEmpty()) fullWidth("tv") { MessageBox(stringResource(R.string.alerts_not_on_tv)) }
                    !isOn -> fullWidth("intro") { Intro(channels) }
                    !allowed -> fullWidth("blocked") {
                        MessageBox(stringResource(R.string.notifications_blocked), stringResource(R.string.open_settings)) { openNotificationSettings(context) }
                    }
                }
                items(rows, key = { it.video.id }, contentType = { "video" }) { row ->
                    val video = remember(row) { row.video.toModel() }
                    val isUnread = video.id in unread
                    val unreadText = stringResource(R.string.alerts_unread)
                    Box(Modifier.animateItem()) {
                        VideoRow(
                            video,
                            progress[video.id],
                            onClick = {
                                model.markRead(video.id)
                                actions.play(video, listOf(video))
                            },
                            onMenu = { menuFor = row },
                            modifier = Modifier.remembersFocus(video.id).semantics { if (isUnread) stateDescription = unreadText },
                        )
                        if (isUnread) UnreadDot(Modifier.align(Alignment.CenterStart))
                    }
                }
                if (isOn && !isTv && rows.isEmpty()) {
                    fullWidth("empty") {
                        MessageBox(stringResource(R.string.alerts_nothing_new), stringResource(R.string.alerts_check_now).takeIf { !checking }, check)
                    }
                }
            }
        }
    }
    menuFor?.let { row ->
        val bell = subscriptions.orEmpty().find { it.channelId == row.video.channelId }?.bell ?: Bell.OFF
        EntryMenu(row, bell) { menuFor = null }
    }
}

@Composable
private fun UnreadDot(modifier: Modifier) =
    Box(modifier.padding(start = 2.dp).size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))

/** Says what the page is for while nothing can arrive on it. */
@Composable
private fun Intro(channels: List<SubscriptionEntity>) {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val askPermission = rememberNotificationRequest()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.NotificationsActive, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        val paused = channels.any { it.rings }
        val text = when {
            channels.isEmpty() -> R.string.alerts_no_channels
            paused -> R.string.alerts_paused
            else -> R.string.alerts_intro
        }
        Text(stringResource(text), Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        when {
            channels.isEmpty() -> PrimaryButton(stringResource(R.string.subs_find_channels), { actions.open(SearchRoute()) })
            paused -> PrimaryButton(
                stringResource(R.string.alerts_resume),
                {
                    container.launch { this.settings.update { it.copy(newVideoAlerts = true) } }
                    askPermission()
                },
            )
            else -> {
                PrimaryButton(
                    stringResource(R.string.alerts_for_all),
                    {
                        val ids = channels.map { it.channelId }
                        container.launch { newVideos.setBell(ids, Bell.ALL) }
                        messages.show(resources.getString(R.string.alerts_are_on), resources.getString(R.string.undo)) {
                            container.launch { newVideos.setBell(ids, Bell.OFF) }
                        }
                        askPermission()
                    },
                )
                TonalButton(stringResource(R.string.alerts_choose), { actions.open(AllChannelsRoute) })
            }
        }
    }
}

@Composable
private fun EntryMenu(row: NotificationRow, bell: Bell, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val undo = stringResource(R.string.undo)
    val video = row.video.toModel()
    val entries = buildList {
        add(MenuEntry(stringResource(R.string.alerts_remove)) {
            container.launch { notifications.remove(video.id) }
            messages.show(resources.getString(R.string.alerts_removed), undo) { container.launch { notifications.restore(row) } }
        })
        if (bell != Bell.OFF) {
            add(MenuEntry(stringResource(R.string.alerts_channel_off, video.channelName), Icons.Outlined.NotificationsOff) {
                container.launch { library.setBell(video.channelId, Bell.OFF) }
                messages.show(resources.getString(R.string.bell_is_off, video.channelName), undo) {
                    container.launch { library.setBell(video.channelId, bell) }
                }
            })
        }
    }
    VideoMenu(video, entries, own = true, onDismiss)
}
