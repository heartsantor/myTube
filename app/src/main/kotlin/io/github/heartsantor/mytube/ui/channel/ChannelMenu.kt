package io.github.heartsantor.mytube.ui.channel

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.rememberChannelHiding
import io.github.heartsantor.mytube.ui.components.shareLink

@Composable
fun ChannelMenu(channel: Channel, isHidden: Boolean, onAbout: () -> Unit, onRefresh: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val hideChannel = rememberChannelHiding()
    val isTv = LocalIsTv.current
    var showPreferences by remember { mutableStateOf(false) }

    if (showPreferences) {
        return AppSheet(onDismiss, stringResource(R.string.for_this_channel)) { ChannelPreferences(channel.id, channel.name) }
    }
    AppSheet(onDismiss, channel.name) {
        if (!isTv) {
            ChoiceRow(
                stringResource(R.string.share),
                {
                    onDismiss()
                    shareLink(context, channel.name, YouTubeIds.channelUrl(channel.id))
                },
                icon = Icons.Outlined.Share,
            )
        }
        ChoiceRow(
            stringResource(R.string.for_this_channel),
            { showPreferences = true },
            icon = Icons.Outlined.Tune,
            detail = channelSummary(channelPreferences(channel.id)),
        )
        ChoiceRow(stringResource(R.string.channel_page_about), { onDismiss(); onAbout() }, icon = Icons.Outlined.Info)
        // Elsewhere the page is pulled down for this.
        if (isTv) ChoiceRow(stringResource(R.string.refresh), { onDismiss(); onRefresh() }, icon = Icons.Filled.Refresh)
        ChoiceRow(
            stringResource(if (isHidden) R.string.show_again else R.string.hide_channel),
            {
                onDismiss()
                hideChannel(channel.id, channel.name, !isHidden)
            },
            icon = if (isHidden) Icons.Outlined.Visibility else Icons.Outlined.Block,
        )
    }
}
