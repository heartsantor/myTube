package io.github.heartsantor.mytube.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.ResizeMode
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.player.QualityMode
import io.github.heartsantor.mytube.player.RepeatMode
import io.github.heartsantor.mytube.player.SubtitleOption
import io.github.heartsantor.mytube.player.TrackOptions
import io.github.heartsantor.mytube.player.qualityLines
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.channel.ChannelPreferences
import io.github.heartsantor.mytube.ui.channel.channelPreferences
import io.github.heartsantor.mytube.ui.channel.channelSummary
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.CheckRow
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.FilterPill
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.SheetPageTitle
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.formatBitrate
import io.github.heartsantor.mytube.ui.formatLanguage
import io.github.heartsantor.mytube.ui.formatMillis
import io.github.heartsantor.mytube.ui.formatSpeed
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

private val SPEED_RANGE = 0.25f..4f
private val SPEEDS = listOf(0.5f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f)
private val SLEEP_MINUTES = listOf(10, 15, 20, 30, 45, 60)

/** The captions a single tap switches on: the language used last, the one of the device, or the first. */
fun TrackOptions.preferredSubtitle(language: String?): SubtitleOption? {
    fun of(code: String?) = code?.let { wanted -> subtitles.find { it.language?.substringBefore('-') == wanted.substringBefore('-') } }
    return of(language) ?: of(Locale.getDefault().language) ?: subtitles.firstOrNull()
}

/** The languages somebody is likely to want come first, because popular videos have captions in dozens of them. */
fun TrackOptions.subtitlesInOrder(language: String?): List<SubtitleOption> {
    val likely = listOfNotNull(language, Locale.getDefault().language, "en").map { it.substringBefore('-') }.distinct()
    return subtitles.sortedBy { likely.indexOf(it.language?.substringBefore('-')).takeIf { at -> at >= 0 } ?: likely.size }
}

/** Everything behind the gear. Each line shows its present value and leads to a page of its own. */
@Composable
fun PlayerSettings(state: PlaybackState, clock: PlayerClock, ui: PlayerUi, settings: Settings, onEnterPip: (() -> Unit)?) {
    val page = ui.settingsPage ?: return
    val close = { ui.settingsPage = null }
    // A page with a button of its own on the picture is left at once.
    val opened = remember { page }
    // A long list that scrolls by itself needs a sheet of its own.
    if (page == SettingsPage.TRANSLATE) return TranslationSheet(state.translation?.language, close, LocalContainer.current.playback::translateCaptions)
    val context = LocalContext.current
    val controller = LocalContainer.current.playback
    fun openIn(player: OtherPlayer) {
        close()
        player.open(context, controller)
    }
    AppSheet(close, page = page) {
        val parent = when (page) {
            SettingsPage.ALL_QUALITIES -> SettingsPage.QUALITY
            SettingsPage.PITCH -> SettingsPage.SPEED
            SettingsPage.REPEAT, SettingsPage.LOOP, SettingsPage.RESIZE, SettingsPage.CHANNEL, SettingsPage.OTHER_PLAYERS -> SettingsPage.MORE
            else -> SettingsPage.MAIN
        }
        if (page != SettingsPage.MAIN) {
            BackHandler(page != opened) { ui.settingsPage = parent }
            SheetPageTitle(stringResource(page.title)) { ui.settingsPage = parent }
        }
        when (page) {
            SettingsPage.MAIN -> MainPage(state, clock, ui, settings, onEnterPip)
            SettingsPage.QUALITY -> QualityPage(state, ui, close)
            SettingsPage.ALL_QUALITIES -> AllQualitiesPage(state, close)
            SettingsPage.SPEED -> SpeedPage(state, ui)
            SettingsPage.PITCH -> PitchPage(state)
            SettingsPage.CAPTIONS -> CaptionsPage(state, ui, settings, close)
            SettingsPage.TRANSLATE -> Unit
            SettingsPage.AUDIO -> AudioPage(state, close)
            SettingsPage.SLEEP -> SleepPage(state, settings, close)
            SettingsPage.MORE -> MorePage(state, clock, ui, settings, ::openIn)
            SettingsPage.LOOP -> LoopPage(state, clock, ui)
            SettingsPage.REPEAT -> RepeatPage(state, close)
            SettingsPage.RESIZE -> ResizePage(settings, close)
            SettingsPage.OTHER_PLAYERS -> OtherPlayersPage(state.video, ::openIn)
            SettingsPage.CHANNEL -> state.video?.let { ChannelPreferences(it.channelId, it.channelName) }
        }
    }
}

private val SettingsPage.title: Int
    get() = when (this) {
        SettingsPage.MAIN -> R.string.nav_settings
        SettingsPage.QUALITY -> R.string.quality
        SettingsPage.ALL_QUALITIES -> R.string.all_qualities
        SettingsPage.SPEED -> R.string.speed
        SettingsPage.PITCH -> R.string.pitch
        SettingsPage.CAPTIONS -> R.string.subtitles
        SettingsPage.TRANSLATE -> R.string.translate_to
        SettingsPage.AUDIO -> R.string.audio_track
        SettingsPage.SLEEP -> R.string.sleep_timer
        SettingsPage.MORE -> R.string.more_settings
        SettingsPage.REPEAT -> R.string.repeat
        SettingsPage.LOOP -> R.string.repeat_part
        SettingsPage.RESIZE -> R.string.resize
        SettingsPage.CHANNEL -> R.string.for_this_channel
        SettingsPage.OTHER_PLAYERS -> R.string.open_in_other_player
    }

/** A line with its present value, which opens another page. */
@Composable
private fun ValueRow(icon: ImageVector, label: String, value: String?, onClick: () -> Unit, leads: Boolean = true, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().focusFrame(interaction, shape).clip(shape)
            .clickable(interaction, ripple(), enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.5f)
            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 6.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp))
        Text(label, if (value == null) Modifier.weight(1f) else Modifier, style = MaterialTheme.typography.bodyLarge)
        if (value != null) {
            Text(
                value, Modifier.weight(1f), color = secondary, style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End,
            )
        }
        if (leads) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = secondary)
    }
}

@Composable
private fun MainPage(state: PlaybackState, clock: PlayerClock, ui: PlayerUi, settings: Settings, onEnterPip: (() -> Unit)?) {
    val tracks = state.tracks
    fun goTo(page: SettingsPage): () -> Unit = { ui.settingsPage = page }
    fun closing(action: () -> Unit): () -> Unit = {
        ui.settingsPage = null
        action()
    }
    if (!state.audioOnly) ValueRow(Icons.Outlined.Tune, stringResource(R.string.quality), qualityLabel(state), goTo(SettingsPage.QUALITY))
    if (!clock.atLiveEdge) ValueRow(Icons.Outlined.Speed, stringResource(R.string.speed), speedLabel(state.speed), goTo(SettingsPage.SPEED))
    val captions = tracks.subtitles.isNotEmpty()
    ValueRow(
        Icons.Outlined.ClosedCaption, stringResource(R.string.subtitles),
        state.translation?.let { formatLanguage(it.language) } ?: tracks.subtitles.find { it.selected }?.label ?: stringResource(if (captions) R.string.off else R.string.none),
        goTo(SettingsPage.CAPTIONS), enabled = captions,
    )
    if (tracks.audio.size > 1) {
        ValueRow(Icons.Outlined.Audiotrack, stringResource(R.string.audio_track), tracks.audio.find { it.selected }?.label, goTo(SettingsPage.AUDIO))
    }
    val minutes = state.sleepAtMs?.let { ((it - System.currentTimeMillis()) / 60_000).toInt() + 1 }
    ValueRow(
        Icons.Outlined.Bedtime, stringResource(R.string.sleep_timer),
        when {
            state.sleepAtEnd -> stringResource(R.string.sleep_end)
            minutes != null -> stringResource(R.string.sleep_active, minutes)
            else -> stringResource(R.string.off)
        },
        goTo(SettingsPage.SLEEP),
    )
    if (!LocalIsTv.current) {
        if (onEnterPip != null && !state.audioOnly) {
            ValueRow(Icons.Outlined.PictureInPictureAlt, stringResource(R.string.picture_in_picture), null, closing(onEnterPip), leads = false)
        }
        ValueRow(
            Icons.Outlined.Lock, stringResource(R.string.lock_screen), null,
            closing {
                ui.controlsVisible = false
                ui.locked = true
            },
            leads = false,
        )
    }
    ValueRow(Icons.Outlined.MoreHoriz, stringResource(R.string.more_settings), null, goTo(SettingsPage.MORE))
}

@Composable
private fun qualityLabel(state: PlaybackState): String {
    val size = LocalContainer.current.playback.player.videoSize
    val now = if (minOf(size.width, size.height) > 0) "${qualityLines(size.width, size.height)}p" else null
    val mode = when (state.tracks.qualityMode) {
        QualityMode.AUTO -> stringResource(R.string.quality_auto)
        QualityMode.HIGH -> stringResource(R.string.quality_high)
        QualityMode.SAVER -> stringResource(R.string.quality_saver)
        QualityMode.FIXED -> return state.tracks.selectedQuality?.label.orEmpty()
    }
    return if (now == null) mode else stringResource(R.string.quality_now, mode, now)
}

@Composable
private fun speedLabel(speed: Float) = if (speed == 1f) stringResource(R.string.speed_normal) else formatSpeed(speed)

@Composable
private fun QualityPage(state: PlaybackState, ui: PlayerUi, close: () -> Unit) {
    val controller = LocalContainer.current.playback
    val tracks = state.tracks

    @Composable
    fun Mode(mode: QualityMode, label: Int, about: Int) =
        ChoiceRow(stringResource(label), { controller.setQualityMode(mode); close() }, selected = tracks.qualityMode == mode, detail = stringResource(about))
    Mode(QualityMode.AUTO, R.string.quality_auto, R.string.quality_auto_about)
    Mode(QualityMode.HIGH, R.string.quality_high, R.string.quality_high_about)
    Mode(QualityMode.SAVER, R.string.quality_saver, R.string.quality_saver_about)
    HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
    val fixed = tracks.selectedQuality.takeIf { tracks.qualityMode == QualityMode.FIXED }
    tracks.qualities.forEach { ChoiceRow(it.label, { controller.setQuality(it); close() }, selected = it.lines == fixed?.lines) }
    if (tracks.allQualities.size > tracks.qualities.size) {
        ValueRow(Icons.Outlined.Tune, stringResource(R.string.all_qualities), null, { ui.settingsPage = SettingsPage.ALL_QUALITIES })
    }
}

/** For people who know what a codec is. */
@Composable
private fun AllQualitiesPage(state: PlaybackState, close: () -> Unit) {
    val controller = LocalContainer.current.playback
    state.tracks.allQualities.forEach {
        ChoiceRow(
            it.label, { controller.setQuality(it); close() },
            selected = state.tracks.qualityMode == QualityMode.FIXED && it == state.tracks.selectedQuality,
            detail = if (it.bitrate > 0) "${it.codec} · ${formatBitrate(it.bitrate)}" else it.codec,
        )
    }
}

@Composable
private fun SpeedPage(state: PlaybackState, ui: PlayerUi) {
    val container = LocalContainer.current
    val controller = container.playback
    Column(Modifier.padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(formatSpeed(state.speed), style = MaterialTheme.typography.headlineMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.Filled.Remove, stringResource(R.string.slower), { controller.setSpeed(state.speed - 0.05f) })
            // A remote could not get past a slider to the button behind it, because left and right move its handle.
            if (LocalIsTv.current) Spacer(Modifier.width(24.dp))
            else Slider(
                state.speed, controller::setSpeed, Modifier.weight(1f), valueRange = SPEED_RANGE,
                colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant),
            )
            RoundIconButton(Icons.Filled.Add, stringResource(R.string.faster), { controller.setSpeed(state.speed + 0.05f) })
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            SPEEDS.forEach { FilterPill(speedLabel(it), it == state.speed, { controller.setSpeed(it) }) }
        }
    }
    ValueRow(Icons.Outlined.MusicNote, stringResource(R.string.pitch), pitchLabel(state.pitch), { ui.settingsPage = SettingsPage.PITCH })
    val video = state.video ?: return
    if (video.channelId.isEmpty()) return
    val forChannel = channelPreferences(video.channelId)?.speed != null
    CheckRow(
        stringResource(R.string.speed_for_channel, video.channelName),
        forChannel,
        {
            val speed = state.speed
            container.launch { channelSettings.update(video.channelId, video.channelName) { it.copy(speed = if (forChannel) null else speed) } }
        },
    )
}

@Composable
private fun pitchLabel(halfTones: Int) = if (halfTones == 0) stringResource(R.string.speed_normal) else signed(halfTones)

private fun signed(number: Int) = (if (number > 0) "+" else "−") + NumberFormat.getInstance().format(abs(number))

/** For singing and playing along. */
@Composable
private fun PitchPage(state: PlaybackState) {
    val controller = LocalContainer.current.playback
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.Filled.Remove, stringResource(R.string.lower), { controller.setPitch(state.pitch - 1) })
            Text(pitchLabel(state.pitch), Modifier.widthIn(min = 96.dp), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            RoundIconButton(Icons.Filled.Add, stringResource(R.string.higher), { controller.setPitch(state.pitch + 1) })
        }
        FilterPill(stringResource(R.string.speed_normal), state.pitch == 0, { controller.setPitch(0) })
        Text(
            stringResource(R.string.pitch_about), Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun CaptionsPage(state: PlaybackState, ui: PlayerUi, settings: Settings, close: () -> Unit) {
    val controller = LocalContainer.current.playback
    val subtitles = state.tracks.subtitlesInOrder(settings.subtitleLanguage)
    val translation = state.translation
    ChoiceRow(stringResource(R.string.off), { controller.setSubtitle(null); close() }, selected = !state.hasCaptionsOn)
    if (subtitles.isNotEmpty()) {
        ValueRow(
            Icons.Outlined.Translate, stringResource(R.string.translate_to), translation?.let { formatLanguage(it.language) },
            { ui.settingsPage = SettingsPage.TRANSLATE },
        )
    }
    subtitles.forEach { ChoiceRow(it.label, { controller.setSubtitle(it); close() }, selected = it.selected && translation == null) }
}

@Composable
private fun AudioPage(state: PlaybackState, close: () -> Unit) {
    val controller = LocalContainer.current.playback
    state.tracks.audio.forEach { ChoiceRow(it.label, { controller.setAudio(it); close() }, selected = it.selected) }
}

@Composable
private fun SleepPage(state: PlaybackState, settings: Settings, close: () -> Unit) {
    val container = LocalContainer.current
    val controller = container.playback
    ChoiceRow(stringResource(R.string.off), { controller.setSleepTimer(null); close() }, selected = state.sleepAtMs == null && !state.sleepAtEnd)
    if (state.sleepAtMs != null) ChoiceRow(pluralStringResource(R.plurals.sleep_longer, 15, 15), { controller.extendSleepTimer(15); close() })
    SLEEP_MINUTES.forEach { ChoiceRow(pluralStringResource(R.plurals.sleep_minutes, it, it), { controller.setSleepTimer(it); close() }, selected = false) }
    ChoiceRow(stringResource(R.string.sleep_end), { controller.sleepAtEndOfVideo(); close() }, selected = state.sleepAtEnd)
    CheckRow(
        stringResource(R.string.sleep_after_video),
        settings.sleepAfterVideo,
        { container.launch { this.settings.update { it.copy(sleepAfterVideo = !it.sleepAfterVideo) } } },
        detail = stringResource(R.string.sleep_after_video_about),
    )
}

@Composable
private fun MorePage(state: PlaybackState, clock: PlayerClock, ui: PlayerUi, settings: Settings, openIn: (OtherPlayer) -> Unit) {
    val container = LocalContainer.current
    fun change(block: (Settings) -> Settings) = container.launch { this.settings.update(block) }
    state.video?.channelId?.takeIf { it.isNotEmpty() }?.let { channelId ->
        ValueRow(Icons.Outlined.Person, stringResource(R.string.for_this_channel), channelSummary(channelPreferences(channelId)), { ui.settingsPage = SettingsPage.CHANNEL })
    }
    ValueRow(Icons.Filled.Repeat, stringResource(R.string.repeat), stringResource(state.repeatMode.label), { ui.settingsPage = SettingsPage.REPEAT })
    if (!clock.isLive) {
        ValueRow(
            Icons.Filled.RepeatOne, stringResource(R.string.repeat_part),
            state.loop?.let { formatMillis(it.startMs) + " – " + formatMillis(it.endMs) } ?: stringResource(R.string.off),
            { ui.settingsPage = SettingsPage.LOOP },
        )
    }
    ValueRow(Icons.Filled.AspectRatio, stringResource(R.string.resize), stringResource(settings.resizeMode.label), { ui.settingsPage = SettingsPage.RESIZE })
    if (!LocalIsTv.current) {
        CheckRow(stringResource(R.string.ambient_mode), settings.ambientMode, { change { it.copy(ambientMode = !it.ambientMode) } }, detail = stringResource(R.string.ambient_mode_about))
    }
    CheckRow(stringResource(R.string.mute), state.muted, { container.playback.setMuted(!state.muted) })
    CheckRow(stringResource(R.string.stable_volume), settings.stableVolume, { change { it.copy(stableVolume = !it.stableVolume) } }, detail = stringResource(R.string.stable_volume_about))
    CheckRow(stringResource(R.string.skip_silence), settings.skipSilence, { change { it.copy(skipSilence = !it.skipSilence) } }, detail = stringResource(R.string.skip_silence_about))
    CheckRow(stringResource(R.string.stats), ui.showStats, { ui.showStats = !ui.showStats })
    val players = rememberOtherPlayers(state.video)
    if (players.isNotEmpty()) {
        val only = players.singleOrNull()
        ValueRow(
            Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.open_in_other_player), only?.name,
            { if (only == null) ui.settingsPage = SettingsPage.OTHER_PLAYERS else openIn(only) },
            leads = only == null,
        )
    }
}

@Composable
private fun RepeatPage(state: PlaybackState, close: () -> Unit) {
    val controller = LocalContainer.current.playback
    RepeatMode.entries.forEach { mode ->
        ChoiceRow(
            stringResource(mode.label),
            { controller.setRepeatMode(mode); close() },
            selected = mode == state.repeatMode,
        )
    }
}

/** For a song, a dance step or a sentence in another language: two taps while the video plays. */
@Composable
private fun LoopPage(state: PlaybackState, clock: PlayerClock, ui: PlayerUi) {
    val controller = LocalContainer.current.playback
    val start = ui.loopStartMs ?: state.loop?.startMs
    Text(
        stringResource(R.string.repeat_part_about), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
    )
    ValueRow(Icons.Outlined.Flag, stringResource(R.string.repeat_from_here), start?.let(::formatMillis), {
        controller.clearLoop()
        ui.loopStartMs = clock.positionMs
    }, leads = false)
    ValueRow(Icons.Filled.RepeatOne, stringResource(R.string.repeat_to_here), state.loop?.endMs?.let(::formatMillis), {
        controller.setLoop(start ?: 0, clock.positionMs)
        ui.loopStartMs = null
    }, leads = false, enabled = state.loop != null || clock.positionMs - (start ?: 0) >= 1_000)
    if (state.loop != null) ValueRow(Icons.Filled.Close, stringResource(R.string.repeat_part_stop), null, controller::clearLoop, leads = false)
}

@Composable
private fun ResizePage(settings: Settings, close: () -> Unit) {
    val container = LocalContainer.current
    ResizeMode.entries.forEach { mode ->
        ChoiceRow(
            stringResource(mode.label),
            { container.launch { this.settings.update { it.copy(resizeMode = mode) } }; close() },
            selected = mode == settings.resizeMode,
        )
    }
}

private val RepeatMode.label: Int
    get() = when (this) {
        RepeatMode.OFF -> R.string.repeat_off
        RepeatMode.ONE -> R.string.repeat_one
        RepeatMode.ALL -> R.string.repeat_all
    }

private val ResizeMode.label: Int
    get() = when (this) {
        ResizeMode.FIT -> R.string.resize_fit
        ResizeMode.ZOOM -> R.string.resize_zoom
        ResizeMode.STRETCH -> R.string.resize_stretch
    }
