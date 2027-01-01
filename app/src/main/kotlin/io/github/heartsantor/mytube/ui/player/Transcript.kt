package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.Caption
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.FilterPill
import io.github.heartsantor.mytube.ui.components.KeyboardOnOk
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.startsFocus
import io.github.heartsantor.mytube.ui.formatLanguage
import io.github.heartsantor.mytube.ui.formatMillis
import io.github.heartsantor.mytube.ui.playlist.OnNewResults
import io.github.heartsantor.mytube.ui.playlist.SearchField

/** The spoken text, which runs along with the video. */
@Composable
internal fun ColumnScope.TranscriptPanel(frame: PanelFrame, page: VideoPage, clock: PlayerClock) {
    val transcript = page.transcript
    val state = transcript.state
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    val languages = listOfNotNull(settings.subtitleLanguage, LocalConfiguration.current.locales[0].language)
    val copy = rememberCopy()
    LaunchedEffect(transcript) { transcript.open(languages) }

    PanelHeader(frame, stringResource(R.string.watch_transcript)) {
        if (state is TranscriptText.State.Ready && !LocalIsTv.current) {
            RoundIconButton(Icons.Outlined.ContentCopy, stringResource(R.string.watch_copy_text), { copy(state.lines.joinToString("\n") { it.text }) })
        }
    }
    Column(Modifier.weight(1f).imePadding()) {
        Captions(transcript)
        when (state) {
            is TranscriptText.State.Ready -> {
                KeyboardOnOk { modifier, readOnly ->
                    SearchField(
                        transcript.query,
                        { transcript.query = it },
                        stringResource(R.string.watch_search_transcript),
                        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        readOnly,
                    )
                }
                Lines(state.lines, page, clock)
            }
            TranscriptText.State.Loading -> LoadingBox()
            TranscriptText.State.NotAvailable ->
                MessageBox(stringResource(R.string.watch_transcript_not_now), stringResource(R.string.try_again)) { transcript.retry(languages) }
            TranscriptText.State.Failed ->
                MessageBox(stringResource(R.string.load_failed), stringResource(R.string.try_again)) { transcript.retry(languages) }
        }
    }
}

/** The language that is shown, and the way to the others. */
@Composable
private fun Captions(transcript: TranscriptText) {
    val chosen = transcript.chosen ?: return
    var choosing by remember { mutableStateOf(false) }
    var translating by remember { mutableStateOf(false) }
    val translation = transcript.translation
    val shown = if (translation == null) captionLabel(chosen) else formatLanguage(translation)
    FilterPill(shown, false, { choosing = true }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Icons.Outlined.Language)
    if (choosing) {
        AppSheet({ choosing = false }, stringResource(R.string.watch_transcript_language)) {
            transcript.captions.forEach { caption ->
                ChoiceRow(captionLabel(caption), { choosing = false; transcript.choose(caption) }, selected = caption == chosen && translation == null)
            }
            ChoiceRow(
                stringResource(R.string.translate_to), { choosing = false; translating = true },
                icon = Icons.Outlined.Translate, detail = translation?.let(::formatLanguage),
            )
        }
    }
    if (translating) TranslationSheet(translation, { translating = false }, transcript::translate)
}

@Composable
private fun captionLabel(caption: Caption): String =
    if (caption.automatic) stringResource(R.string.watch_automatic_captions, caption.label) else caption.label

@Composable
private fun Lines(lines: List<TranscriptLine>, page: VideoPage, clock: PlayerClock) {
    val player = LocalContainer.current.playback.player
    val query = page.transcript.query.trim()
    val following = page.transcript.following
    val shown = remember(lines, query) { if (query.isEmpty()) lines else lines.filter { it.text.contains(query, ignoreCase = true) } }
    val current by remember(lines, clock) { derivedStateOf { lines.indexAt(clock.positionMs, TranscriptLine::startMs) } }
    val list = rememberListState(page.place("transcript"))
    // In this order, so that the end of a search leads back to what is being said.
    OnNewResults(query) { list.requestScrollToItem(0) }
    FollowRow(list, if (query.isEmpty()) current else -1, following)

    if (shown.isEmpty()) return MessageBox(stringResource(R.string.watch_not_said))
    Box {
        LazyColumn(
            Modifier.fillMaxSize().stopsFollowing(following),
            list,
            contentPadding = PaddingValues(start = 4.dp, top = 4.dp, end = 4.dp, bottom = 72.dp),
        ) {
            itemsIndexed(shown, key = { i, line -> "${line.startMs} $i" }, contentType = { _, _ -> "line" }) { i, line ->
                val isCurrent = if (query.isEmpty()) i == current else line === lines.getOrNull(current)
                LineRow(line, isCurrent, {
                    player.seekTo(line.startMs)
                    following.value = true
                }, Modifier.startsFocus(i == maxOf(current, 0)))
            }
        }
        // With a remote the list follows the focus instead.
        if (!following.value && query.isEmpty() && !LocalIsTv.current) {
            PrimaryButton(
                stringResource(R.string.watch_follow_video),
                { following.value = true },
                Modifier.align(Alignment.BottomCenter).padding(12.dp),
                Icons.Filled.ArrowDownward,
            )
        }
    }
}

@Composable
private fun LineRow(line: TranscriptLine, current: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().cardClickable(RoundedCornerShape(8.dp), onClick = onClick)
            .background(if (current) colors.primaryContainer else Color.Transparent)
            .semantics { selected = current }
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Text(
            formatMillis(line.startMs),
            Modifier.widthIn(min = 44.dp),
            style = MaterialTheme.typography.labelLarge,
            color = if (current) colors.onPrimaryContainer else colors.onSurfaceVariant,
            maxLines = 1,
        )
        Text(line.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = if (current) colors.onPrimaryContainer else colors.onSurface)
    }
}
