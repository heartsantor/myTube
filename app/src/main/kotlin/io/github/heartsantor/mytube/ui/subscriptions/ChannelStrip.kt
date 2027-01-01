package io.github.heartsantor.mytube.ui.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.ui.AllChannelsRoute
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.SubscriptionSheet
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.remembersFocus

@Immutable
data class StripChannel(val subscription: SubscriptionEntity, val hasNew: Boolean) {
    val id get() = subscription.channelId
}

/** The round pictures above the feed. The way to all channels stays in its place at the end. */
@Composable
fun ChannelStrip(channels: List<StripChannel>, selectedId: String?, onSelect: (SubscriptionEntity) -> Unit) {
    val actions = LocalActions.current
    val list = rememberLazyListState()
    var menuFor by remember { mutableStateOf<SubscriptionEntity?>(null) }

    // The list holds on to the picture it shows first, so one that moves before it would stay out of sight.
    val first = channels.firstOrNull()?.id
    DisposableEffect(first) {
        if (list.firstVisibleItemIndex == 0) list.requestScrollToItem(0)
        onDispose {}
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), list, contentPadding = PaddingValues(start = 4.dp)) {
            items(channels, key = { it.id }) { channel ->
                StripItem(
                    channel,
                    selected = selectedId?.let { it == channel.id },
                    onClick = { onSelect(channel.subscription) },
                    onMenu = { menuFor = channel.subscription },
                )
            }
        }
        val description = stringResource(R.string.all_channels)
        Box(
            Modifier
                .cardClickable(ItemShape) { actions.open(AllChannelsRoute) }
                .semantics { contentDescription = description }
                .heightIn(min = 72.dp)
                .padding(horizontal = 16.dp),
            Alignment.Center,
        ) { Text(stringResource(R.string.filter_all), style = MaterialTheme.typography.labelLarge) }
    }
    menuFor?.let { SubscriptionSheet(it) { menuFor = null } }
}

/** @param selected null while no channel is chosen */
@Composable
private fun StripItem(channel: StripChannel, selected: Boolean?, onClick: () -> Unit, onMenu: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val hasNewText = stringResource(R.string.home_new_videos)
    Column(
        Modifier
            .width(72.dp)
            .graphicsLayer { alpha = if (selected == false) 0.45f else 1f }
            .remembersFocus("strip:${channel.id}")
            .cardClickable(ItemShape, onMenu, onClick)
            .semantics {
                this.selected = selected == true
                if (channel.hasNew) stateDescription = hasNewText
            }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box {
            Avatar(
                channel.subscription.avatar, 56.dp,
                if (selected == true) Modifier.border(3.dp, colors.onSurface, CircleShape) else Modifier,
                name = channel.subscription.name,
            )
            if (channel.hasNew) {
                // A ring in the color of the page separates the dot from the picture.
                Box(
                    Modifier.align(Alignment.BottomEnd).size(16.dp)
                        .background(colors.background, CircleShape).padding(2.dp).background(colors.primary, CircleShape),
                )
            }
        }
        Text(
            channel.subscription.name,
            Modifier.padding(horizontal = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (selected == true) FontWeight.Bold else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private val ItemShape = RoundedCornerShape(12.dp)
