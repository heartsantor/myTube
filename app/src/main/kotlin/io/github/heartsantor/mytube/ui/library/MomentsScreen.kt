package io.github.heartsantor.mytube.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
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
import io.github.heartsantor.mytube.data.local.MomentEntity
import io.github.heartsantor.mytube.data.local.MomentRow
import io.github.heartsantor.mytube.data.local.toModel
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.SearchRoute
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.CardShape
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MenuButton
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.MetaLine
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.StayAtTop
import io.github.heartsantor.mytube.ui.components.SwipeToRemove
import io.github.heartsantor.mytube.ui.components.TextDialog
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.components.shareLink
import io.github.heartsantor.mytube.ui.formatMillis
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

class MomentsViewModel(container: AppContainer) : ViewModel() {
    /** Newest first; null while loading. */
    val moments = container.moments.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

private val MomentRow.entity get() = MomentEntity(momentId, video.id, momentMs, note, createdAt)

/** A link that starts at a position also ignores how far the video was watched. It counts in seconds, and 0 would mean none. */
private val MomentRow.link get() = YouTubeIds.Link.Video(video.id, startSec = (momentMs / 1000).coerceAtLeast(1))

/** Places in videos the user wants to find again. */
@Composable
fun MomentsScreen() {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val context = LocalContext.current
    val model = viewModel { MomentsViewModel(container) }
    val rows = model.moments.collectAsStateWithLifecycle().value
    var menuFor by remember { mutableStateOf<MomentRow?>(null) }
    var editing by remember { mutableStateOf<MomentRow?>(null) }

    fun remove(moment: MomentRow) {
        container.launch { moments.remove(moment.momentId) }
        messages.show(resources.getString(R.string.moment_deleted), resources.getString(R.string.undo)) {
            container.launch { moments.update(moment.entity) }
        }
    }

    editing?.let { moment ->
        TextDialog(stringResource(R.string.note), stringResource(R.string.note_hint), moment.note, allowEmpty = true, { editing = null }) { note ->
            container.launch { moments.update(moment.entity.copy(note = note)) }
        }
    }
    menuFor?.let { moment ->
        fun done(action: () -> Unit): () -> Unit = {
            menuFor = null
            action()
        }
        AppSheet({ menuFor = null }, moment.video.title) {
            ChoiceRow(
                stringResource(R.string.play_from, formatMillis(moment.momentMs)), done { actions.playFrom(moment.video.toModel(), moment.momentMs) },
                icon = Icons.Filled.PlayArrow,
            )
            ChoiceRow(
                stringResource(if (moment.note.isEmpty()) R.string.add_note else R.string.edit_note), done { editing = moment },
                icon = Icons.Outlined.EditNote,
            )
            if (!LocalIsTv.current) {
                ChoiceRow(
                    stringResource(R.string.share_from_here),
                    done { shareLink(context, moment.video.title, "${YouTubeIds.videoUrl(moment.video.id)}&t=${moment.link.startSec}s") },
                    icon = Icons.Outlined.Share,
                )
            }
            if (moment.video.channelId.isNotEmpty()) {
                ChoiceRow(
                    stringResource(R.string.go_to_channel), done { actions.openChannel(moment.video.channelId) },
                    icon = Icons.Outlined.AccountCircle,
                )
            }
            ChoiceRow(stringResource(R.string.delete), done { remove(moment) }, icon = Icons.Outlined.Delete)
        }
    }
    Column {
        ScreenBar(stringResource(R.string.moments))
        if (rows == null) return@Column
        val grid = rememberLazyGridState()
        StayAtTop(rows.firstOrNull()?.momentId, grid) { grid.requestScrollToItem(0) }
        MediaGrid(state = grid, minColumnWidth = 400.dp) {
            if (rows.isEmpty()) {
                fullWidth("empty") {
                    MessageBox(stringResource(R.string.moments_empty), stringResource(R.string.find_video)) { actions.open(SearchRoute()) }
                }
            }
            items(rows, key = { it.momentId }) { moment ->
                SwipeToRemove({ remove(moment) }, Modifier.animateItem()) {
                    Moment(moment, { actions.playFrom(moment.video.toModel(), moment.momentMs) }, { menuFor = moment }, Modifier.remembersFocus("m:${moment.momentId}"))
                }
            }
        }
    }
}

@Composable
private fun Moment(moment: MomentRow, onClick: () -> Unit, onMenu: () -> Unit, modifier: Modifier) {
    val time = formatMillis(moment.momentMs)
    Row(modifier.fillMaxWidth().cardClickable(CardShape, onMenu, onClick).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Box(
            Modifier.width(160.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(moment.video.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Row(
                Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(5.dp))
                    .background(Color.Black.copy(alpha = 0.7f)).padding(start = 2.dp, top = 1.dp, end = 6.dp, bottom = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(16.dp), tint = Color.White)
                Text(time, style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                moment.note.ifEmpty { moment.video.title },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (moment.note.isNotEmpty()) MetaLine(moment.video.title)
            MetaLine(moment.video.channelName)
        }
        MenuButton(onMenu)
    }
}
