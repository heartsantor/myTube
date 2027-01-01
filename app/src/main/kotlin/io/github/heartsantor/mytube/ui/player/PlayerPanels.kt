package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.RepeatMode
import io.github.heartsantor.mytube.data.settings.ResizeMode
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.PlaylistPicker
import io.github.heartsantor.mytube.ui.components.VideoRow
import io.github.heartsantor.mytube.ui.components.shareLink
import io.github.heartsantor.mytube.ui.formatBitrate
import io.github.heartsantor.mytube.ui.formatMillis
import io.github.heartsantor.mytube.ui.formatSpeed
import io.github.heartsantor.mytube.ui.visible

private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
private val SLEEP_MINUTES = listOf(15, 30, 45, 60, 90)

/** The side panel in full screen, or the area below the video in portrait. */
@Composable
fun PlayerPanel(panel: Panel, state: PlaybackState, ui: PlayerUi, settings: Settings, comments: PlayerViewModel, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    val close = { ui.panel = null }
    LaunchedEffect(panel) { runCatching { focus.requestFocus() } }

    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(start = 20.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(panel.title(state)), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(close) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
            }
            Column(Modifier.weight(1f).focusRequester(focus).focusGroup()) {
                when (panel) {
                    Panel.COMMENTS -> CommentsPanel(state, comments)
                    Panel.DESCRIPTION -> DescriptionPanel(state)
                    Panel.CHAPTERS -> ChaptersPanel(state, close)
                    Panel.RELATED -> Options { relatedItems(state) }
                    Panel.QUEUE -> QueuePanel(state)
                    Panel.MORE -> MorePanel(state, ui, settings, close)
                    else -> ChoicePanel(panel, state, settings, close)
                }
            }
        }
    }
}

private fun Panel.title(state: PlaybackState): Int = when (this) {
    Panel.QUALITY -> R.string.quality
    Panel.SPEED -> R.string.speed
    Panel.SUBTITLES -> R.string.subtitles
    Panel.AUDIO -> R.string.audio_track
    Panel.CHAPTERS -> R.string.chapters
    Panel.COMMENTS -> if (state.video?.isLive == true) R.string.live_chat else R.string.comments
    Panel.RELATED -> R.string.related
    Panel.QUEUE -> R.string.queue
    Panel.DESCRIPTION -> R.string.description
    Panel.SLEEP -> R.string.sleep_timer
    Panel.REPEAT -> R.string.repeat
    Panel.RESIZE -> R.string.resize
    Panel.MORE -> R.string.more_options
}

@Composable
private fun Options(content: LazyListScope.() -> Unit) =
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), content = content)

@Composable
private fun ChoicePanel(panel: Panel, state: PlaybackState, settings: Settings, close: () -> Unit) {
    val container = LocalContainer.current
    val controller = container.playback
    val tracks = state.tracks
    fun done(action: () -> Unit): () -> Unit = {
        action()
        close()
    }
    Options {
        when (panel) {
            Panel.QUALITY -> {
                item {
                    val current = controller.player.videoSize.let { minOf(it.width, it.height) }
                    ChoiceRow(
                        if (current > 0 && tracks.selectedQuality == null) stringResource(R.string.quality_auto_current, "${current}p")
                        else stringResource(R.string.quality_auto),
                        done { controller.setQuality(null) },
                        selected = tracks.selectedQuality == null,
                    )
                }
                items(tracks.qualities) {
                    ChoiceRow(
                        it.label,
                        done { controller.setQuality(it) },
                        selected = it == tracks.selectedQuality,
                        detail = if (it.bitrate > 0) "${it.codec} · ${formatBitrate(it.bitrate)}" else it.codec,
                    )
                }
            }
            Panel.SPEED -> items(SPEEDS) {
                ChoiceRow(formatSpeed(it), done { controller.setSpeed(it) }, selected = it == settings.speed)
            }
            Panel.SUBTITLES -> {
                item {
                    ChoiceRow(stringResource(R.string.off), done { controller.setSubtitle(null) }, selected = tracks.subtitles.none { it.selected })
                }
                items(tracks.subtitles) { ChoiceRow(it.label, done { controller.setSubtitle(it) }, selected = it.selected) }
            }
            Panel.AUDIO -> items(tracks.audio) { ChoiceRow(it.label, done { controller.setAudio(it) }, selected = it.selected) }
            Panel.SLEEP -> {
                item {
                    ChoiceRow(
                        stringResource(R.string.off),
                        done { controller.setSleepTimer(null) },
                        selected = state.sleepAtMs == null && !state.sleepAtEnd,
                    )
                }
                items(SLEEP_MINUTES) { ChoiceRow(stringResource(R.string.sleep_minutes, it), done { controller.setSleepTimer(it) }) }
                item { ChoiceRow(stringResource(R.string.sleep_end), done(controller::sleepAtEndOfVideo), selected = state.sleepAtEnd) }
            }
            Panel.REPEAT -> items(RepeatMode.entries) { mode ->
                ChoiceRow(
                    stringResource(mode.label),
                    done { container.launch { this.settings.update { it.copy(repeatMode = mode) } } },
                    selected = mode == settings.repeatMode,
                )
            }
            Panel.RESIZE -> items(ResizeMode.entries) { mode ->
                ChoiceRow(
                    stringResource(mode.label),
                    done { container.launch { this.settings.update { it.copy(resizeMode = mode) } } },
                    selected = mode == settings.resizeMode,
                )
            }
            else -> Unit
        }
    }
}

private val RepeatMode.label get() = when (this) {
    RepeatMode.OFF -> R.string.repeat_off
    RepeatMode.ONE -> R.string.repeat_one
    RepeatMode.ALL -> R.string.repeat_all
}

private val ResizeMode.label get() = when (this) {
    ResizeMode.FIT -> R.string.resize_fit
    ResizeMode.ZOOM -> R.string.resize_zoom
    ResizeMode.STRETCH -> R.string.resize_stretch
}

@Composable
private fun MorePanel(state: PlaybackState, ui: PlayerUi, settings: Settings, close: () -> Unit) {
    val context = LocalContext.current
    val controller = LocalContainer.current.playback
    val video = state.video ?: return
    var choosePlaylist by remember { mutableStateOf(false) }
    if (choosePlaylist) PlaylistPicker(video) { choosePlaylist = false }

    Options {
        item { ChoiceRow(stringResource(R.string.description), { ui.panel = Panel.DESCRIPTION }, icon = Icons.Filled.Description) }
        item { ChoiceRow(stringResource(R.string.add_to_playlist), { choosePlaylist = true }, icon = Icons.AutoMirrored.Filled.PlaylistAdd) }
        if (state.tracks.audio.size > 1) {
            item {
                ChoiceRow(
                    stringResource(R.string.audio_track),
                    { ui.panel = Panel.AUDIO },
                    icon = Icons.Filled.Audiotrack,
                    detail = state.tracks.audio.find { it.selected }?.label,
                )
            }
        }
        item {
            ChoiceRow(
                stringResource(R.string.audio_only),
                { controller.setAudioOnly(!state.audioOnly); close() },
                icon = Icons.Filled.Headphones,
                selected = state.audioOnly,
            )
        }
        item {
            ChoiceRow(
                stringResource(R.string.repeat),
                { ui.panel = Panel.REPEAT },
                icon = Icons.Filled.Repeat,
                detail = stringResource(settings.repeatMode.label),
            )
        }
        item {
            ChoiceRow(
                stringResource(R.string.resize),
                { ui.panel = Panel.RESIZE },
                icon = Icons.Filled.AspectRatio,
                detail = stringResource(settings.resizeMode.label),
            )
        }
        item {
            val minutes = state.sleepAtMs?.let { ((it - System.currentTimeMillis()) / 60_000).toInt() + 1 }
            ChoiceRow(
                stringResource(R.string.sleep_timer),
                { ui.panel = Panel.SLEEP },
                icon = Icons.Filled.Bedtime,
                detail = when {
                    state.sleepAtEnd -> stringResource(R.string.sleep_end)
                    minutes != null -> stringResource(R.string.sleep_active, minutes)
                    else -> stringResource(R.string.off)
                },
            )
        }
        item { ChoiceRow(stringResource(R.string.share), { shareLink(context, video.title, video.url) }, icon = Icons.Filled.Share) }
        item {
            ChoiceRow(
                stringResource(R.string.stats),
                { ui.showStats = !ui.showStats; close() },
                icon = Icons.Filled.Info,
                selected = ui.showStats,
            )
        }
    }
}

@Composable
private fun ChaptersPanel(state: PlaybackState, close: () -> Unit) {
    val player = LocalContainer.current.playback.player
    val chapters = state.details?.chapters.orEmpty()
    val current = remember(chapters) { chapters.indexOfLast { it.startMs <= player.currentPosition } }
    val listState = rememberLazyListState((current - 1).coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), listState) {
        itemsIndexed(chapters) { i, chapter ->
            ChoiceRow(chapter.title, { player.seekTo(chapter.startMs); close() }, selected = i == current, detail = formatMillis(chapter.startMs))
        }
    }
}

fun LazyListScope.relatedItems(state: PlaybackState) {
    item(key = "related", contentType = "related") {
        val container = LocalContainer.current
        val actions = LocalActions.current
        val progress by container.library.progress.collectAsStateWithLifecycle()
        Column {
            state.details?.related.orEmpty().distinctBy { it.id }.visible().forEach { video ->
                VideoRow(
                    video,
                    progress[video.id],
                    onClick = { container.playback.play(video, state.queue.take(state.queueIndex + 1) + video) },
                    onMenu = { actions.showMenu(video, null) },
                )
            }
        }
    }
}

@Composable
private fun QueuePanel(state: PlaybackState) {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val removeLabel = stringResource(R.string.remove)
    val listState = rememberLazyListState(state.queueIndex)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), listState) {
        itemsIndexed(state.queue) { i, video ->
            VideoRow(
                video,
                progress[video.id],
                onClick = { container.playback.play(video, state.queue) },
                onMenu = {
                    actions.showMenu(video, io.github.heartsantor.mytube.ui.MenuEntry(removeLabel) { container.playback.removeFromQueue(i) })
                },
                highlighted = i == state.queueIndex,
            )
        }
    }
}
