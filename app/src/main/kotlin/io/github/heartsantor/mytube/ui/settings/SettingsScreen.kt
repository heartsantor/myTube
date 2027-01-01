package io.github.heartsantor.mytube.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.BuildConfig
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.BackgroundMode
import io.github.heartsantor.mytube.data.settings.CodecPreference
import io.github.heartsantor.mytube.data.settings.SegmentAction
import io.github.heartsantor.mytube.data.settings.SegmentCategory
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.data.settings.ThemeMode
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.ListDialog
import io.github.heartsantor.mytube.ui.components.focusFrame
import org.schabi.newpipe.extractor.ServiceList
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.Locale

private const val SOURCE_URL = "https://github.com/heartsantor/myTube"
private val HEIGHTS = listOf(0, 2160, 1440, 1080, 720, 480, 360, 240)

@Composable
fun SettingsScreen() {
    val container = LocalContainer.current
    val s by container.settings.settings.collectAsStateWithLifecycle()
    fun set(change: (Settings) -> Settings) = container.launch { settings.update(change) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 720.dp).padding(horizontal = 8.dp).padding(bottom = 32.dp)) {
            Group(R.string.settings_playback)
            Choice(R.string.max_quality_wifi, HEIGHTS, s.maxHeightWifi, { heightLabel(it) }) { v -> set { it.copy(maxHeightWifi = v) } }
            Choice(R.string.max_quality_mobile, HEIGHTS, s.maxHeightMobile, { heightLabel(it) }) { v -> set { it.copy(maxHeightMobile = v) } }
            Choice(R.string.codec, CodecPreference.entries, s.codec, {
                when (it) {
                    CodecPreference.AUTO -> stringResource(R.string.codec_auto)
                    CodecPreference.AVC -> "H.264 (AVC)"
                    else -> it.name
                }
            }) { v -> set { it.copy(codec = v) } }
            Choice(R.string.background_mode, BackgroundMode.entries, s.backgroundMode, {
                stringResource(
                    when (it) {
                        BackgroundMode.STOP -> R.string.background_stop
                        BackgroundMode.AUDIO -> R.string.background_audio
                        BackgroundMode.PICTURE_IN_PICTURE -> R.string.background_pip
                    },
                )
            }) { v -> set { it.copy(backgroundMode = v) } }
            Choice(R.string.seek_step, listOf(5, 10, 15, 20, 30, 60), s.seekStepSec, { stringResource(R.string.seconds, it) }) { v ->
                set { it.copy(seekStepSec = v) }
            }
            Choice(R.string.subtitle_size, listOf(0.75f, 1f, 1.25f, 1.5f, 2f), s.subtitleScale, { "${(it * 100).toInt()}%" }) { v ->
                set { it.copy(subtitleScale = v) }
            }
            Toggle(R.string.autoplay, s.autoplayNext) { v -> set { it.copy(autoplayNext = v) } }
            Toggle(R.string.resume, s.resumePlayback) { v -> set { it.copy(resumePlayback = v) } }
            Toggle(R.string.gestures, s.gestures) { v -> set { it.copy(gestures = v) } }

            Group(R.string.settings_sponsorblock)
            Toggle(R.string.sponsorblock_enable, s.sponsorBlock, R.string.sponsorblock_about) { v -> set { it.copy(sponsorBlock = v) } }
            if (s.sponsorBlock) {
                SegmentCategory.entries.forEach { category ->
                    Choice(category.label, SegmentAction.entries, s.actionFor(category), {
                        stringResource(
                            when (it) {
                                SegmentAction.SKIP -> R.string.segment_skip
                                SegmentAction.ASK -> R.string.segment_ask
                                SegmentAction.OFF -> R.string.off
                            },
                        )
                    }) { v -> set { it.copy(segmentActions = it.segmentActions + (category to v)) } }
                }
            }

            Group(R.string.settings_look)
            Choice(R.string.theme, ThemeMode.entries, s.theme, {
                stringResource(
                    when (it) {
                        ThemeMode.SYSTEM -> R.string.theme_system
                        ThemeMode.LIGHT -> R.string.theme_light
                        ThemeMode.DARK -> R.string.theme_dark
                        ThemeMode.BLACK -> R.string.theme_black
                    },
                )
            }) { v -> set { it.copy(theme = v) } }
            val countries = remember {
                listOf(null) + ServiceList.YouTube.supportedCountries.map { it.countryCode }.sortedBy(::countryName)
            }
            Choice(R.string.content_country, countries, s.contentCountry, { code ->
                code?.let(::countryName) ?: stringResource(R.string.same_as_device)
            }) { v -> set { it.copy(contentCountry = v) } }
            val languages = remember {
                listOf(null) + ServiceList.YouTube.supportedLocalizations.map { it.languageCode }.distinct()
                    .sortedBy { Locale.forLanguageTag(it).displayLanguage }
            }
            Choice(R.string.content_language, languages, s.contentLanguage, { code ->
                code?.let { Locale.forLanguageTag(it).displayLanguage } ?: stringResource(R.string.same_as_device)
            }) { v -> set { it.copy(contentLanguage = v) } }

            Group(R.string.settings_privacy)
            Toggle(R.string.save_history, s.saveHistory, R.string.save_history_about) { v -> set { it.copy(saveHistory = v) } }
            Toggle(R.string.save_searches, s.saveSearches) { v -> set { it.copy(saveSearches = v) } }
            ChoiceRow(stringResource(R.string.clear_searches), { container.launch { library.clearSearches() } })
            Toggle(R.string.hide_shorts, s.hideShorts) { v -> set { it.copy(hideShorts = v) } }
            Toggle(R.string.hide_watched, s.hideWatchedInFeed) { v -> set { it.copy(hideWatchedInFeed = v) } }
            HiddenChannels()

            Group(R.string.settings_data)
            DataRows()

            Group(R.string.settings_about)
            About()
        }
    }
}

@Composable
private fun HiddenChannels() {
    val container = LocalContainer.current
    val hidden by container.library.hiddenChannels.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    ChoiceRow(stringResource(R.string.hidden_channels), { if (hidden.isNotEmpty()) open = true }, detail = hidden.size.toString())
    if (open) {
        ListDialog(stringResource(R.string.hidden_channels), { open = false }) {
            hidden.forEach { channel ->
                ChoiceRow(
                    channel.name,
                    { container.launch { library.unhideChannel(channel.channelId) } },
                    detail = stringResource(R.string.unhide),
                )
            }
        }
    }
}

@Composable
private fun DataRows() {
    val container = LocalContainer.current
    val context = LocalContext.current.applicationContext

    fun report(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    /** Runs to the end even if the screen is left, and tells the user how it went. */
    fun run(action: suspend () -> String) = container.launch {
        val message = try {
            action()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            context.getString(R.string.file_failed)
        }
        report(message)
    }

    fun input(uri: Uri): InputStream = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException()
    // "wt" also shortens an existing file; plain "w" can leave old content at the end.
    fun output(uri: Uri): OutputStream = context.contentResolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException()

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) run { container.backup.export(output(uri)); context.getString(R.string.done_export) }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run { container.backup.restore(input(uri)); context.getString(R.string.done_import) }
    }
    val subscriptions = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run {
            context.getString(R.string.done_subscriptions, container.backup.importSubscriptions(input(uri)))
        }
    }
    fun open(launch: () -> Unit) = try {
        launch()
    } catch (_: ActivityNotFoundException) {
        // Some TV boxes come without a file picker.
        report(context.getString(R.string.file_failed))
    }

    Note(R.string.data_about)
    ChoiceRow(stringResource(R.string.export_backup), { open { export.launch("mytube-${LocalDate.now()}.json") } })
    ChoiceRow(stringResource(R.string.import_backup), { open { restore.launch(arrayOf("*/*")) } })
    ChoiceRow(
        stringResource(R.string.import_subscriptions),
        { open { subscriptions.launch(arrayOf("*/*")) } },
        detail = stringResource(R.string.import_subscriptions_about),
    )
}

@Composable
private fun About() {
    val context = LocalContext.current
    ChoiceRow(stringResource(R.string.source_code), {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_URL)))
        } catch (_: ActivityNotFoundException) {
            // No browser, which is normal on a TV. The address is on screen anyway.
        }
    }, detail = SOURCE_URL)
    Note(R.string.about_text)
    Text(
        stringResource(R.string.version, BuildConfig.VERSION_NAME),
        Modifier.padding(horizontal = 16.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Group(@StringRes title: Int) {
    Text(
        stringResource(title),
        Modifier.padding(start = 16.dp, top = 24.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun Note(@StringRes text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun <T> Choice(
    @StringRes title: Int,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    ChoiceRow(stringResource(title), { open = true }, detail = label(selected))
    if (open) {
        ListDialog(stringResource(title), { open = false }) {
            options.forEach { option ->
                ChoiceRow(label(option), { onSelect(option); open = false }, selected = option == selected)
            }
        }
    }
}

@Composable
private fun Toggle(@StringRes title: Int, checked: Boolean, @StringRes detail: Int? = null, onChange: (Boolean) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .focusFrame(interaction, shape)
            .clip(shape)
            .toggleable(checked, interaction, ripple(), role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(
                    stringResource(detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked, onCheckedChange = null)
    }
}

private fun countryName(code: String): String = Locale.Builder().setRegion(code).build().displayCountry

@Composable
private fun heightLabel(height: Int): String = if (height == 0) stringResource(R.string.no_limit) else "${height}p"

val SegmentCategory.label: Int
    @StringRes get() = when (this) {
        SegmentCategory.SPONSOR -> R.string.segment_sponsor
        SegmentCategory.SELF_PROMO -> R.string.segment_selfpromo
        SegmentCategory.INTERACTION -> R.string.segment_interaction
        SegmentCategory.INTRO -> R.string.segment_intro
        SegmentCategory.OUTRO -> R.string.segment_outro
        SegmentCategory.PREVIEW -> R.string.segment_preview
        SegmentCategory.FILLER -> R.string.segment_filler
        SegmentCategory.MUSIC_OFFTOPIC -> R.string.segment_music
    }
