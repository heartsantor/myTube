package io.github.heartsantor.mytube.ui.subscriptions

import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.serialization.saved
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.data.local.toModel
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.notify.CheckResult
import io.github.heartsantor.mytube.ui.ChannelRoute
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.OnReselect
import io.github.heartsantor.mytube.ui.SearchRoute
import io.github.heartsantor.mytube.ui.SubscriptionsRoute
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.CheckRow
import io.github.heartsantor.mytube.ui.components.CollapsingPage
import io.github.heartsantor.mytube.ui.components.LoadProblem
import io.github.heartsantor.mytube.ui.components.LocalEdgeToEdge
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.NotificationsButton
import io.github.heartsantor.mytube.ui.components.PillRow
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import io.github.heartsantor.mytube.ui.components.RefreshBox
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.SearchButton
import io.github.heartsantor.mytube.ui.components.ShortsShelf
import io.github.heartsantor.mytube.ui.components.SubscribeButton
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.components.TopBar
import io.github.heartsantor.mytube.ui.components.VideoCardSkeleton
import io.github.heartsantor.mytube.ui.components.allGroups
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.loadProblem
import io.github.heartsantor.mytube.ui.components.mediaItems
import io.github.heartsantor.mytube.ui.components.rememberBarScroll
import io.github.heartsantor.mytube.ui.components.shortsColumns
import io.github.heartsantor.mytube.ui.components.shortsLines
import io.github.heartsantor.mytube.ui.settings.ImportSheet
import io.github.heartsantor.mytube.ui.settings.rememberImport
import io.github.heartsantor.mytube.ui.settings.toggle
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** One filter or one group. A chosen channel goes before both, until it is given up again. */
@Serializable
data class FeedChoice(val filter: FeedFilter = FeedFilter.ALL, val group: String? = null, val channelId: String? = null)

data class CheckState(
    val running: Boolean = false,
    val byUser: Boolean = false,
    /** There is something to look at in the meantime. */
    val hasVideos: Boolean = false,
)

class SubscriptionsViewModel(private val container: AppContainer, savedState: SavedStateHandle) : ViewModel() {
    private val library = container.library

    private var savedChoice by savedState.saved { FeedChoice() }
    private val _choice = MutableStateFlow(savedChoice)
    val choice = _choice.asStateFlow()

    private val _check = MutableStateFlow(CheckState())
    val check = _check.asStateFlow()

    /** From 0 to 1. */
    private val _checked = MutableStateFlow(0f)
    val checked = _checked.asStateFlow()

    /** A check the user has to hear about, because channels are missing in it. */
    private val _problem = MutableStateFlow<CheckResult?>(null)
    val problem = _problem.asStateFlow()

    private val _seenUntil = MutableStateFlow(0L)
    val seenUntil = _seenUntil.asStateFlow()

    private val ranks = MutableStateFlow<Map<String, Int>?>(null)
    private var leftAt = 0L

    /** When a check last brought nothing at all. */
    private var failedAt = 0L

    private val everything = library.feed().flowOn(Dispatchers.Default)
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    /** Null until read. */
    val channels = combine(
        library.subscriptions, everything, library.progress, container.filter, ranks.filterNotNull(),
    ) { channels, stored, progress, allowed, ranks ->
        val withNews = channelsWithNews(channels, stored.filter { allowed.allows(it, ShortsPlace.SUBSCRIPTIONS) }, progress.keys)
        channels.map { StripChannel(it, it.channelId in withNews) }.sortedBy { ranks[it.id] ?: Int.MAX_VALUE }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null until read. */
    val feed = _choice.flatMapLatest { choice ->
        val stored = when {
            choice.channelId != null -> library.feed(channelId = choice.channelId)
            choice.group != null -> library.feed(group = choice.group)
            else -> everything
        }
        val filter = if (choice.channelId == null) choice.filter else FeedFilter.ALL
        val hiding = container.settings.settings.map { it.feedHiding }.distinctUntilChanged()
        combine(stored.calm(), library.progress, container.filter, hiding) { videos, progress, allowed, hiding ->
            val today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            feedOf(videos.filter { allowed.allows(it, ShortsPlace.SUBSCRIPTIONS) }, filter, progress, hiding, today)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** New videos come in together at the end of a check. One by one they would push away what the user is about to tap. */
    private fun Flow<List<Video>>.calm(): Flow<List<Video>> =
        combine(_check.map { it.running && it.hasVideos }.distinctUntilChanged(), ::Pair)
            .runningReduce { (shown, _), (videos, busy) -> (if (busy) shown else videos) to busy }
            .map { (shown, _) -> shown }

    private var newChannels: Job? = null

    /** The page comes into view. */
    fun show() {
        // Coming back from a channel a moment later is still the same visit.
        val now = System.currentTimeMillis()
        val isNewVisit = now - leftAt > PAUSE_MS
        viewModelScope.launch {
            if (isNewVisit) _seenUntil.value = container.feedMarks.seenUntil()
            // Without a connection, trying each time somebody comes back would only repeat the same message.
            if (now - failedAt > PAUSE_MS && container.newVideos.isDue()) refresh(byUser = false)
            // Last, because the page appears with it and must not say that it is empty when a check is about to start.
            if (isNewVisit) rank()
        }
        newChannels = viewModelScope.launch {
            // Somebody who imports channels from here waits for their videos.
            library.subscriptions.map { it.size }.distinctUntilChanged().drop(1).collectLatest {
                delay(SETTLED_MS)
                if (container.newVideos.isDue()) refresh(byUser = false)
            }
        }
    }

    fun hide() {
        newChannels?.cancel()
        leftAt = System.currentTimeMillis()
        container.launch { feedMarks.setSeenUntil(feedMarks.checkedAt()) }
    }

    fun refresh(byUser: Boolean = true) {
        if (_check.value.running) return _check.update { it.copy(byUser = it.byUser || byUser) }
        _check.value = CheckState(running = true, byUser)
        _checked.value = 0f
        viewModelScope.launch {
            val hasVideos = everything.first().isNotEmpty()
            _check.update { it.copy(hasVideos = hasVideos) }
            val onProgress = { done: Int, total: Int -> if (total > 0) _checked.value = done.toFloat() / total }
            val result = if (byUser) container.newVideos.check(onProgress = onProgress) else container.newVideos.checkIfDue(onProgress) ?: CheckResult(0, 0)
            if (result.allFailed) failedAt = System.currentTimeMillis()
            // A single channel that no longer exists is not worth a message every time.
            if (result.failed > if (_check.value.byUser) 0 else result.channels / 2) _problem.value = result
            _check.value = CheckState()
            if (_choice.value.channelId == null) rank()
        }
    }

    fun problemShown() {
        _problem.value = null
    }

    /** Sorts the channels. Not done all the time, so that they keep their places while somebody uses them. */
    private suspend fun rank() {
        ranks.value = withContext(Dispatchers.Default) {
            val channels = library.subscriptions.first()
            val watched = library.watchedChannels()
            val withNews = channelsWithNews(channels, library.feed().first().filter { container.filter.value.allows(it, ShortsPlace.SUBSCRIPTIONS) }, watched.keys)
            stripOrder(channels, withNews, countByChannel(watched), library.newestUploads.first())
                .withIndex().associate { (place, id) -> id to place }
        }
    }

    fun choose(choice: FeedChoice) {
        _choice.value = choice
        savedChoice = choice
    }

    /** Choosing a channel again gives it up. */
    fun toggle(channelId: String) {
        if (_choice.value.channelId == channelId) return showAllChannels()
        choose(_choice.value.copy(channelId = channelId))
        viewModelScope.launch { library.markVisited(channelId) }
    }

    fun showAllChannels() = choose(_choice.value.copy(channelId = null))

    private companion object {
        val PAUSE_MS = TimeUnit.MINUTES.toMillis(10)
        /** An import adds many channels one after the other. */
        const val SETTLED_MS = 500L
    }
}

@Composable
fun SubscriptionsScreen() {
    val container = LocalContainer.current
    val isTv = LocalIsTv.current
    val model = viewModel { SubscriptionsViewModel(container, createSavedStateHandle()) }
    val channels by model.channels.collectAsStateWithLifecycle()
    val feed by model.feed.collectAsStateWithLifecycle()
    val choice by model.choice.collectAsStateWithLifecycle()
    val check by model.check.collectAsStateWithLifecycle()
    val seenUntil by model.seenUntil.collectAsStateWithLifecycle()
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val grid = rememberLazyGridState()
    val bar = rememberBarScroll()
    val columns by remember { derivedStateOf { grid.layoutInfo.maxSpan.coerceAtLeast(1) } }
    val shortsColumns = shortsColumns()
    var pulled by remember { mutableStateOf(false) }

    LifecycleStartEffect(model) {
        model.show()
        onStopOrDispose { model.hide() }
    }
    ProblemMessage(model)
    OnReselect(SubscriptionsRoute, grid, model::refresh)
    LaunchedEffect(model) {
        // Another list begins at its top. In a coroutine of its own, because a finger on the list cancels it.
        model.choice.drop(1).collect { launch { grid.scrollToItem(0) } }
    }
    LaunchedEffect(grid) {
        // The bar follows the finger. When the list is taken to its top in another way, it would stay away.
        snapshotFlow { grid.canScrollBackward }.collect { scrolled -> if (!scrolled) bar.reset() }
    }
    LaunchedEffect(pulled) {
        // After a moment the thin line is sign enough, and nothing covers the first video any more.
        if (pulled) delay(1_000)
        pulled = false
    }

    val loaded = channels
    val chosen = loaded?.find { it.id == choice.channelId }?.subscription
    val isGone = when {
        loaded == null -> false
        choice.channelId != null -> chosen == null
        choice.group != null -> loaded.none { choice.group in it.subscription.groups }
        else -> choice.filter == FeedFilter.SHORTS && ShortsPlace.SUBSCRIPTIONS in settings.hideShortsIn
    }
    LaunchedEffect(isGone) { if (isGone) model.choose(FeedChoice()) }
    BackHandler(chosen != null, model::showAllChannels)

    CollapsingPage(
        bar = {
            Column {
                if (!isTv) {
                    TopBar(stringResource(R.string.nav_subscriptions)) {
                        NotificationsButton()
                        SearchButton()
                    }
                }
                CheckLine(model, check.running)
            }
        },
        scroll = bar,
    ) { top ->
        RefreshBox(pulled, { pulled = true; model.refresh() }, top = top) {
            MediaGrid(state = grid, top = top) {
                if (loaded == null) return@MediaGrid
                if (loaded.isEmpty()) {
                    fullWidth("none") { NoSubscriptions() }
                    return@MediaGrid
                }
                fullWidth("channels", bleed = true) {
                    val shown = remember(loaded, choice.group) { loaded.filter { choice.group == null || choice.group in it.subscription.groups } }
                    ChannelStrip(shown, chosen?.channelId) { model.toggle(it.channelId) }
                }
                fullWidth("filters", bleed = true) {
                    if (chosen != null) ChosenChannel(chosen, model::showAllChannels)
                    else Filters(remember(loaded) { loaded.map { it.subscription }.allGroups() }, choice, settings, model)
                }
                val current = feed ?: return@MediaGrid
                if (current.isEmpty) {
                    if (check.running && !current.allHidden && choice.filter == FeedFilter.ALL) {
                        items(columns * 2, key = { "skeleton$it" }, contentType = { "skeleton" }) { VideoCardSkeleton() }
                    } else {
                        fullWidth("empty") { NothingToShow(current, choice, settings.feedHiding, model) }
                    }
                } else if (choice.filter == FeedFilter.SHORTS && chosen == null) {
                    shortsLines(current.shorts, shortsColumns)
                } else {
                    val showsAll = choice.filter == FeedFilter.ALL && chosen == null
                    parts(current.arrange(few = if (columns == 1) 3 else columns * 2, seenUntil = if (showsAll) seenUntil else 0), progress)
                }
            }
        }
    }
}

private fun LazyGridScope.parts(parts: List<FeedPart>, progress: Map<String, VideoProgress>) =
    parts.forEach { part ->
        when (part) {
            is FeedPart.Videos -> mediaItems(part.videos, progress)
            is FeedPart.Planned -> fullWidth("planned", bleed = true) { PlannedRow(part.videos) }
            is FeedPart.Shorts -> fullWidth("shorts", bleed = true) { ShortsShelf(part.videos) }
            FeedPart.UpToDate -> fullWidth("upToDate") { UpToDateLine() }
        }
    }

/** Thin enough to overlook. What is stored can be used while it grows. */
@Composable
private fun CheckLine(model: SubscriptionsViewModel, running: Boolean) {
    Box(Modifier.fillMaxWidth().height(2.dp)) {
        if (!running) return@Box
        val checked by model.checked.collectAsStateWithLifecycle()
        val shown = animateFloatAsState(checked.coerceAtLeast(0.03f), label = "checked")
        LinearProgressIndicator({ shown.value }, Modifier.fillMaxWidth(), trackColor = Color.Transparent, gapSize = 0.dp, drawStopIndicator = {})
    }
}

@Composable
private fun ProblemMessage(model: SubscriptionsViewModel) {
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val problem by model.problem.collectAsStateWithLifecycle()
    LaunchedEffect(problem) {
        val result = problem ?: return@LaunchedEffect
        // The background rests for a while then, so another try would not even be made.
        val canRetry = loadProblem(result.reason) != LoadProblem.REFUSED
        messages.show(result.problem(resources), if (canRetry) resources.getString(R.string.try_again) else null) { model.refresh() }
        model.problemShown()
    }
}

/** What to say when at least one channel failed. */
fun CheckResult.problem(resources: Resources): String =
    if (allFailed) resources.getString(loadProblem(reason).text)
    else resources.getQuantityString(R.plurals.subs_channels_failed, failed, failed)

@Composable
private fun Filters(groups: List<String>, choice: FeedChoice, settings: Settings, model: SubscriptionsViewModel) {
    var showOptions by remember { mutableStateOf(false) }
    val filters = FeedFilter.entries.filter { it != FeedFilter.SHORTS || ShortsPlace.SUBSCRIPTIONS !in settings.hideShortsIn }

    Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        PillRow(
            items = filters.map { FeedChoice(it) } + groups.map { FeedChoice(group = it) },
            selected = choice,
            label = { it.group ?: stringResource(it.filter.label) },
            onSelect = model::choose,
            modifier = Modifier.weight(1f),
            padding = if (LocalEdgeToEdge.current) 12.dp else 4.dp,
        )
        // Nothing can be pulled down with a remote.
        if (LocalIsTv.current) {
            RoundIconButton(Icons.Filled.Refresh, stringResource(R.string.refresh), { model.refresh() })
        }
        RoundIconButton(
            Icons.Filled.Tune, stringResource(R.string.subs_options), { showOptions = true },
            tint = if (settings.feedHiding != FeedHiding()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
    if (showOptions) FeedOptions(settings) { showOptions = false }
}

@Composable
private fun FeedOptions(settings: Settings, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    fun change(change: (Settings) -> Settings) = container.launch { this.settings.update(change) }
    AppSheet(onDismiss, stringResource(R.string.subs_options)) {
        CheckRow(stringResource(R.string.subs_hide_watched), settings.hideWatchedInFeed, { change { it.copy(hideWatchedInFeed = !it.hideWatchedInFeed) } })
        CheckRow(stringResource(R.string.subs_hide_started), settings.hideStartedInFeed, { change { it.copy(hideStartedInFeed = !it.hideStartedInFeed) } })
        CheckRow(stringResource(R.string.subs_hide_live), settings.hideLiveInFeed, { change { it.copy(hideLiveInFeed = !it.hideLiveInFeed) } })
        CheckRow(stringResource(R.string.subs_hide_planned), settings.hidePlannedInFeed, { change { it.copy(hidePlannedInFeed = !it.hidePlannedInFeed) } })
        CheckRow(stringResource(R.string.hide_shorts), ShortsPlace.SUBSCRIPTIONS in settings.hideShortsIn, { change { it.copy(hideShortsIn = it.hideShortsIn.toggle(ShortsPlace.SUBSCRIPTIONS)) } })
    }
}

/** Takes the place of the filters while the feed shows a single channel. */
@Composable
private fun ChosenChannel(channel: SubscriptionEntity, onClose: () -> Unit) {
    val actions = LocalActions.current
    Row(Modifier.padding(start = if (LocalEdgeToEdge.current) 12.dp else 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalButton(stringResource(R.string.subs_view_channel), { actions.open(ChannelRoute(channel.channelId)) })
            SubscribeButton(channel.toModel(), known = channel)
        }
        RoundIconButton(Icons.Filled.Close, stringResource(R.string.subs_show_all), onClose)
    }
}

@Composable
private fun NothingToShow(feed: Feed, choice: FeedChoice, hiding: FeedHiding, model: SubscriptionsViewModel) {
    val container = LocalContainer.current
    when {
        feed.allHidden -> MessageBox(
            stringResource(if (hiding.onlyWatched) R.string.subs_all_watched else R.string.subs_all_hidden),
            stringResource(if (hiding.onlyWatched) R.string.subs_show_watched else R.string.subs_show_hidden),
        ) {
            container.launch {
                settings.update { it.copy(hideWatchedInFeed = false, hideStartedInFeed = false, hideLiveInFeed = false, hidePlannedInFeed = false) }
            }
        }
        choice.channelId != null -> MessageBox(stringResource(R.string.subs_channel_empty))
        choice == FeedChoice() -> MessageBox(stringResource(R.string.subs_empty), stringResource(R.string.refresh)) { model.refresh() }
        else -> MessageBox(stringResource(R.string.subs_filter_empty), stringResource(R.string.subs_show_everything)) { model.choose(FeedChoice()) }
    }
}

@Composable
private fun NoSubscriptions() {
    val actions = LocalActions.current
    val import = rememberImport("subscriptions")
    ImportSheet(import)
    Column(
        Modifier.fillMaxWidth().padding(vertical = 64.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.subs_none),
            Modifier.padding(bottom = 12.dp),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        PrimaryButton(stringResource(R.string.subs_find_channels), { actions.open(SearchRoute()) })
        TonalButton(stringResource(R.string.subs_import), import::showGuide)
    }
}
