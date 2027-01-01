package io.github.heartsantor.mytube.ui.channel

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.ChannelSettingsEntity
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.PillRow
import io.github.heartsantor.mytube.ui.formatSpeed

/** What the videos of one channel do differently. Some people talk slowly, others speak a foreign language. */
@Composable
internal fun ChannelPreferences(channelId: String, name: String) {
    val container = LocalContainer.current
    val own = channelPreferences(channelId)
    fun change(block: (ChannelSettingsEntity) -> ChannelSettingsEntity) = container.launch { channelSettings.update(channelId, name, block) }

    Text(
        stringResource(R.string.for_this_channel_about, name), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
    )
    Preference(R.string.speed, speedChoices(own?.speed), own?.speed, { if (it == 1f) stringResource(R.string.speed_normal) else formatSpeed(it) }) { speed ->
        change { it.copy(speed = speed) }
    }
    Preference(R.string.subtitles, ON_OFF, own?.subtitles, { onOff(it) }) { on -> change { it.copy(subtitles = on) } }
    Preference(R.string.settings_sponsorblock, ON_OFF, own?.sponsorBlock, { onOff(it) }) { on -> change { it.copy(sponsorBlock = on) } }
}

private val ON_OFF = listOf(null, true, false)

@Composable
private fun onOff(on: Boolean) = stringResource(if (on) R.string.on else R.string.off)

/** One line of choices. The first one, null, is what all other videos do. */
@Composable
private fun <T : Any> Preference(title: Int, choices: List<T?>, selected: T?, label: @Composable (T) -> String, onSelect: (T?) -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        Text(
            stringResource(title), Modifier.padding(horizontal = 16.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
        )
        // A list cannot tell "nothing is selected" from "null is selected", so the choices go by their place.
        PillRow(
            choices.indices.toList(), choices.indexOf(selected),
            { at -> choices[at]?.let { label(it) } ?: stringResource(R.string.as_other_videos) },
            { onSelect(choices[it]) },
            padding = 16.dp,
        )
    }
}

@Composable
internal fun channelPreferences(channelId: String): ChannelSettingsEntity? {
    val container = LocalContainer.current
    val own by remember(channelId) { container.channelSettings.observe(channelId) }.collectAsStateWithLifecycle(null)
    return own
}

/** Such as "Speed 1.5× · Captions on". */
@Composable
internal fun channelSummary(channel: ChannelSettingsEntity?): String = listOfNotNull(
    channel?.speed?.let { stringResource(R.string.channel_speed, formatSpeed(it)) },
    channel?.subtitles?.let { stringResource(if (it) R.string.channel_captions_on else R.string.channel_captions_off) },
    channel?.sponsorBlock?.let { stringResource(if (it) R.string.channel_sponsorblock_on else R.string.channel_sponsorblock_off) },
).joinToString(" · ").ifEmpty { stringResource(R.string.as_other_videos) }

/** The player has finer steps, so what was chosen there is one of the choices too. Null means: as everywhere. */
internal fun speedChoices(current: Float?): List<Float?> =
    listOf(null) + (listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f) + listOfNotNull(current)).distinct().sorted()
