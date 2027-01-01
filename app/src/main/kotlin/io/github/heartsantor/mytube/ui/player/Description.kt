package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Chapter
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.player.VideoDetails
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.CardShape
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.components.withLinkColor
import io.github.heartsantor.mytube.ui.formatCount
import io.github.heartsantor.mytube.ui.formatDate
import io.github.heartsantor.mytube.ui.formatMillis
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun DescriptionPanel(frame: PanelFrame, state: PlaybackState, page: VideoPage, ui: PlayerUi) {
    val video = state.video ?: return
    val details = state.details
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    val plainTitle = plainTitle(video, settings.deArrow)
    val text = page.description ?: rememberLoaded(details) {
        details?.let { withContext(Dispatchers.Default) { htmlText(it.descriptionHtml) } }?.also { page.description = it }
    }
    val list = rememberListState(page.place(Panel.DESCRIPTION))

    PanelHeader(frame, stringResource(R.string.description))
    LazyColumn(
        Modifier.fillMaxSize(),
        list,
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item("title") {
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp)) {
                Text(plainTitle ?: video.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                if (plainTitle != null) {
                    Text(
                        stringResource(R.string.watch_original_title, video.title),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item("numbers") { Numbers(video, details) }
        when {
            text != null -> if (text.isNotBlank()) description(text)
            !state.isLoadingDetails -> item("error") { MessageBox(stringResource(R.string.watch_no_description)) }
            else -> item("loading") { LoadingBox() }
        }
        if (details != null) {
            if (details.chapters.isNotEmpty()) item("chapters") { ChapterShelf(details) { ui.panel = Panel.CHAPTERS } }
            if (!video.isLive && state.tracks.subtitles.isNotEmpty()) {
                item("transcript") {
                    TonalButton(
                        stringResource(R.string.watch_transcript),
                        { ui.panel = Panel.TRANSCRIPT },
                        Modifier.padding(horizontal = 16.dp),
                        Icons.Outlined.Subtitles,
                    )
                }
            }
        }
        item("channel") { VideoChannel(video, details, Modifier.padding(vertical = 8.dp)) }
    }
}

/** Likes, views and the day next to each other. What is not known is left out. */
@Composable
private fun Numbers(video: Video, details: VideoDetails?) {
    val likes = details?.likes?.takeIf { it > 0 }
    val views = video.views.takeIf { it >= 0 }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        if (likes != null) {
            Number(remember(likes) { formatCount(likes) }, pluralStringResource(R.plurals.watch_likes, likes.coerceAtMost(1000).toInt()), Modifier.weight(1f))
        }
        if (views != null) {
            val label = if (video.isLive) R.plurals.watch_viewers else R.plurals.watch_views
            val exact = remember(views) { NumberFormat.getIntegerInstance().format(views) }
            Number(exact, pluralStringResource(label, views.coerceAtMost(1000).toInt()), Modifier.weight(1f))
        }
        val day = remember(video) { video.publishedAt?.let(::formatDate) ?: video.publishedText }
        if (day != null) Number(day, stringResource(if (video.isUpcoming) R.string.upcoming else R.string.watch_published), Modifier.weight(1f))
    }
}

@Composable
private fun Number(value: String, label: String, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun LazyListScope.description(text: AnnotatedString) {
    item("text") {
        if (LocalIsTv.current) Column(Modifier.padding(horizontal = 8.dp)) { Paragraphs(text) }
        else SelectionContainer(Modifier.padding(horizontal = 16.dp)) { Text(text.withLinkColor(), style = MaterialTheme.typography.bodyMedium) }
    }
}

/** A remote moves from one focusable thing to the next, so a long text needs steps to be read. */
@Composable
private fun Paragraphs(text: AnnotatedString) {
    val parts = remember(text) { text.paragraphs() }
    parts.forEach { part ->
        val interaction = remember { MutableInteractionSource() }
        val shape = RoundedCornerShape(8.dp)
        // The links take the focus themselves.
        val step = if (part.hasLinkAnnotations(0, part.length)) Modifier else Modifier.focusFrame(interaction, shape).focusable(interactionSource = interaction)
        Text(part.withLinkColor(), step.padding(8.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

internal fun AnnotatedString.paragraphs(): List<AnnotatedString> {
    val breaks = Regex("\\n\\s*\\n").findAll(text).toList()
    val starts = listOf(0) + breaks.map { it.range.last + 1 }
    val ends = breaks.map { it.range.first } + length
    return starts.zip(ends).filter { (start, end) -> text.substring(start, end).isNotBlank() }.map { (start, end) -> subSequence(start, end) }
}

@Composable
private fun ChapterShelf(details: VideoDetails, onAll: () -> Unit) {
    val player = LocalContainer.current.playback.player
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.chapters), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            TonalButton(stringResource(R.string.view_all), onAll)
        }
        LazyRow(Modifier.focusGroup(), contentPadding = PaddingValues(horizontal = 12.dp)) {
            items(details.chapters) { ChapterCard(it) { player.seekTo(it.startMs) } }
        }
    }
}

@Composable
private fun ChapterCard(chapter: Chapter, onClick: () -> Unit) {
    Column(Modifier.width(148.dp).cardClickable(CardShape, onClick = onClick).padding(4.dp), Arrangement.spacedBy(4.dp)) {
        if (chapter.thumbnail != null) ChapterPicture(chapter.thumbnail, Modifier.fillMaxWidth())
        Text(chapter.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(formatMillis(chapter.startMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
