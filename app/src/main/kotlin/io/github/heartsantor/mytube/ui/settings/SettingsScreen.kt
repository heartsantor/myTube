package io.github.heartsantor.mytube.ui.settings

import android.appwidget.AppWidgetManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.SettingsRoute
import io.github.heartsantor.mytube.ui.components.KeyboardOnOk
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.components.startsFocus
import io.github.heartsantor.mytube.ui.playlist.SearchField

/** What a setting can rely on. Some make no sense on a television, others need something the device may not have. */
data class Device(
    val isTv: Boolean,
    val hasPip: Boolean,
    val hasMovingPictures: Boolean,
    /** Android asks the user which links may open here. */
    val asksForLinks: Boolean,
    /** The app can offer its widget to the home screen. */
    val takesWidgets: Boolean,
)

/**
 * The pages, in the order of the overview. Those with a [parent] are opened from there.
 *
 * Other screens open one with its name in small letters, such as `SettingsRoute("backup")`.
 */
enum class SettingsPage(
    @StringRes val title: Int,
    @StringRes val about: Int? = null,
    val icon: ImageVector? = null,
    val parent: SettingsPage? = null,
    val items: (Device) -> List<Item> = { emptyList() },
) {
    GENERAL(R.string.settings_general, R.string.settings_general_about, Icons.Outlined.Tune, items = ::generalPage),
    PLAYBACK(R.string.settings_playback, R.string.settings_playback_about, Icons.Outlined.PlayCircle, items = ::playbackPage),
    QUALITY(R.string.settings_quality, R.string.settings_quality_about, Icons.Outlined.HighQuality, items = ::qualityPage),
    CAPTIONS(R.string.subtitles, R.string.settings_captions_about, Icons.Outlined.ClosedCaption, items = { captionsPage() }),
    SPONSORBLOCK(R.string.settings_sponsorblock, R.string.settings_sponsorblock_about, Icons.Outlined.FastForward, items = { sponsorBlockPage() }),
    NOTIFICATIONS(R.string.notifications, R.string.settings_notifications_about, Icons.Outlined.Notifications, items = ::notificationsPage),
    PRIVACY(R.string.settings_privacy, R.string.settings_privacy_about, Icons.Outlined.Lock, items = ::privacyPage),
    CONTENT(R.string.settings_content, R.string.settings_content_about, Icons.Outlined.VisibilityOff, items = { contentPage() }),
    TIME(R.string.settings_time, R.string.settings_time_about, Icons.Outlined.Schedule, items = { timePage() }),
    BACKUP(R.string.settings_data, R.string.settings_data_about, Icons.Outlined.Save, items = { backupPage() }),
    ABOUT(R.string.settings_about, R.string.settings_about_about, Icons.Outlined.Info, items = { aboutPage() }),

    CHANNELS(R.string.channel_settings, parent = PLAYBACK),
    HIDDEN_CHANNELS(R.string.hidden_channels, parent = CONTENT),
    HIDDEN_VIDEOS(R.string.hidden_videos, parent = CONTENT),
    HIDDEN_WORDS(R.string.blocked_words, parent = CONTENT),
    LICENSES(R.string.licenses, parent = ABOUT),
    ;

    /** @param line id of the line that should be in view */
    fun route(line: Int? = null) = SettingsRoute(listOfNotNull(name.lowercase(), line).joinToString("/"))

    companion object {
        fun main(device: Device) = entries.filter { it.parent == null && it.items(device).isNotEmpty() }

        fun of(route: String?): SettingsPage? = route?.substringBefore('/')?.let { name -> entries.find { it.name.equals(name, ignoreCase = true) } }
    }
}

/** @param page see [SettingsPage.route]; null is the overview */
@Composable
fun SettingsScreen(page: String? = null) {
    val start = SettingsPage.of(page)
    val actions = LocalActions.current
    val device = rememberDevice()
    // Another page can be chosen beside the overview, and it has to stay when the screen becomes narrow.
    var shown by rememberSaveable { mutableStateOf(start) }
    var line by rememberSaveable { mutableStateOf(page?.substringAfter('/', "")?.toIntOrNull()) }
    val current = shown
    if (device.isTv || LocalConfiguration.current.screenWidthDp >= 840) {
        SideBySide(current, line, device) { found, target ->
            shown = found
            line = target
        }
    } else if (current == null) {
        Overview(device) { found, target -> actions.open(found.route(target)) }
    } else {
        fun close() = if (start == null) shown = null else actions.back()
        BackHandler(start == null, ::close)
        Column {
            ScreenBar(stringResource(current.title), ::close)
            PageContent(current, line, device)
        }
    }
}

@Composable
private fun rememberDevice(): Device {
    val context = LocalContext.current
    val isTv = LocalIsTv.current
    return remember(context, isTv) {
        Device(
            isTv,
            hasPip = Build.VERSION.SDK_INT >= 26 && context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE),
            hasMovingPictures = Build.VERSION.SDK_INT >= 28,
            asksForLinks = Build.VERSION.SDK_INT >= 31 && !isTv,
            takesWidgets = Build.VERSION.SDK_INT >= 26 && !isTv && AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true,
        )
    }
}

@Composable
private fun PageContent(page: SettingsPage, line: Int?, device: Device) = when (page) {
    SettingsPage.CHANNELS -> ChannelSettingsPage()
    SettingsPage.HIDDEN_CHANNELS -> HiddenChannelsPage()
    SettingsPage.HIDDEN_VIDEOS -> HiddenVideosPage()
    SettingsPage.HIDDEN_WORDS -> HiddenWordsPage()
    SettingsPage.LICENSES -> LicensesPage()
    else -> SettingsList(remember(page, device) { page.items(device) }, line)
}

/**
 * Wide screens have room for the overview and a page.
 *
 * @param chosen null as long as the user has not chosen one
 */
@Composable
private fun SideBySide(chosen: SettingsPage?, line: Int?, device: Device, onOpen: (SettingsPage, line: Int?) -> Unit) {
    val page = chosen ?: SettingsPage.GENERAL
    var inPage by remember { mutableStateOf(false) }
    val selected = remember { FocusRequester() }
    // With a remote, Back first returns from the page to the overview, or to the page this one was opened from.
    val focusManager = LocalFocusManager.current
    BackHandler(device.isTv && inPage && page.parent == null) { focusManager.moveFocus(FocusDirection.Left) }
    Row {
        Overview(
            device,
            // The line can be out of sight, or search results can be in its place.
            Modifier.width(320.dp).focusProperties { onEnter = { runCatching { selected.requestFocus() } } }.focusGroup(),
            selected = page.parent ?: page,
            selectedFocus = selected,
            onOpen = onOpen,
        )
        Column(
            Modifier.weight(1f).padding(start = 16.dp)
                // Who comes from another page goes on in this one and not in the overview. A single line asks for the focus itself.
                .startsFocus(chosen != null && line == null)
                .onFocusChanged { inPage = it.hasFocus }.focusGroup(),
        ) {
            Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(page.title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            }
            key(page, line) { PageContent(page, line, device) }
        }
    }
}

@Composable
private fun Overview(
    device: Device,
    modifier: Modifier = Modifier,
    selected: SettingsPage? = null,
    selectedFocus: FocusRequester? = null,
    onOpen: (SettingsPage, line: Int?) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val resources = LocalResources.current
    val pages = remember(device) { SettingsPage.main(device) }
    val index = remember(pages, resources) { SearchIndex(pages, device, resources) }
    BackHandler(query.isNotEmpty()) { query = "" }
    val results = remember(query, index) { if (query.isBlank()) null else index.find(query) }

    Column(modifier) {
        ScreenBar(stringResource(R.string.nav_settings))
        KeyboardOnOk { modifier, readOnly ->
            SearchField(query, { query = it }, stringResource(R.string.settings_search), modifier.padding(horizontal = 12.dp), readOnly)
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
            if (results == null) {
                items(pages, key = { it.name }) { page ->
                    PageRow(
                        page, device,
                        isSelected = selected?.let { it == page },
                        modifier = if (page == selected && selectedFocus != null) Modifier.focusRequester(selectedFocus) else Modifier,
                    ) { onOpen(page, null) }
                }
            } else {
                items(results) { result ->
                    SettingRow(result.title, value = if (result.line == null) null else stringResource(result.page.title)) { onOpen(result.page, result.line) }
                }
                if (results.isEmpty()) item { MessageBox(stringResource(R.string.settings_search_empty)) }
            }
        }
    }
}

@Composable
private fun PageRow(page: SettingsPage, device: Device, isSelected: Boolean?, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().focusFrame(interaction, shape).clip(shape)
            .background(if (isSelected == true) colors.surfaceVariant else Color.Transparent)
            .clickable(interaction, ripple(), role = if (isSelected == null) Role.Button else Role.Tab, onClick = onClick)
            .semantics { if (isSelected != null) selected = isSelected }
            .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (page.icon != null) Icon(page.icon, null, Modifier.size(24.dp), tint = colors.onSurface)
        Column(Modifier.weight(1f)) {
            Text(stringResource(page.title), style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
            val about = if (device.isTv) page.aboutOnTv else page.about
            if (about != null) Text(stringResource(about), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

/** Some lines name settings that a television does not have. */
private val SettingsPage.aboutOnTv: Int?
    get() = when (this) {
        SettingsPage.PLAYBACK -> R.string.settings_playback_about_tv
        SettingsPage.QUALITY -> R.string.settings_quality_about_tv
        else -> about
    }
