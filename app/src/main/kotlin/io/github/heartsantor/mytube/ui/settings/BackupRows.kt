package io.github.heartsantor.mytube.ui.settings

import android.content.res.Resources
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.backup.BackupFolder
import io.github.heartsantor.mytube.data.backup.ChannelFormat
import io.github.heartsantor.mytube.data.backup.VideoFormat
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.Messages
import io.github.heartsantor.mytube.ui.components.playlistName
import io.github.heartsantor.mytube.ui.formatDate
import java.text.NumberFormat
import java.time.LocalDate
import kotlinx.coroutines.CancellationException

/** Writes a file and tells whether that worked. */
private fun AppContainer.save(messages: Messages, resources: Resources, done: Int, write: suspend AppContainer.() -> Unit) = launch {
    val result = try {
        write()
        done
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // What a broken storage app throws is not defined.
        R.string.file_failed
    }
    messages.show(resources.getString(result))
}

@Composable
internal fun CreateBackup() {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val pick = rememberFilePicker(NewFile) { to ->
        container.save(messages, resources, R.string.backup_saved) { backup.export(to) }
    }
    SettingRow(stringResource(R.string.backup_create), about = stringResource(R.string.backup_create_about)) {
        pick(NewFile.Request("mytube-backup-${LocalDate.now()}.json", "application/json"))
    }
}

@Composable
internal fun AutomaticBackup() {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    var changes by remember { mutableIntStateOf(0) }
    val folder by produceState<BackupFolder?>(null, changes) { value = container.autoBackup.folder() }
    val pick = rememberFilePicker(OpenDocumentTree()) { chosen ->
        container.save(messages, resources, R.string.backup_saved) {
            try {
                autoBackup.turnOn(chosen)
            } finally {
                changes++
            }
        }
    }
    Column {
        SwitchRow(
            stringResource(R.string.backup_auto),
            folder != null,
            { on ->
                if (on) pick(null)
                else container.launch {
                    autoBackup.turnOff()
                    changes++
                }
            },
            about = stringResource(R.string.backup_auto_about),
        )
        folder?.let {
            val name = it.name
            val lastAt = it.lastAt
            SettingRow(
                stringResource(R.string.backup_folder),
                value = if (name == null || lastAt == null) name else stringResource(R.string.backup_folder_value, name, formatDate(lastAt)),
                about = if (name == null) stringResource(R.string.backup_folder_gone) else null,
            ) { pick(null) }
            BackupChoice(R.string.backup_every, listOf(1, 7, 30), { backupEveryDays }, { copy(backupEveryDays = it) }) { days ->
                getString(if (days <= 1) R.string.backup_daily else if (days <= 7) R.string.backup_weekly else R.string.backup_monthly)
            }
            BackupChoice(R.string.backup_keep, listOf(3, 5, 10, 20, 50), { backupsKept }, { copy(backupsKept = it) }) { NumberFormat.getInstance().format(it) }
        }
    }
}

@Composable
private fun BackupChoice(@StringRes title: Int, options: List<Int>, get: Settings.() -> Int, set: Settings.(Int) -> Settings, label: Resources.(Int) -> String) {
    val container = LocalContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    SettingRow(stringResource(title), value = LocalResources.current.label(settings.get())) { choosing = true }
    if (choosing) ChoiceSheet(stringResource(title), options, settings.get(), label, { choosing = false }) { chosen ->
        container.launch { this.settings.update { it.set(chosen) } }
    }
}

@Composable
internal fun ExportSubscriptions() {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val channels by container.library.subscriptions.collectAsStateWithLifecycle(null)
    var choosing by remember { mutableStateOf(false) }
    var format by rememberSaveable { mutableStateOf(ChannelFormat.NEWPIPE) }
    val pick = rememberFilePicker(NewFile) { to ->
        container.save(messages, resources, R.string.export_done) { backup.exportSubscriptions(to, format) }
    }
    val title = stringResource(R.string.export_subscriptions)
    SettingRow(
        title,
        about = stringResource(if (channels?.isEmpty() == true) R.string.nothing_here else R.string.export_subscriptions_about),
        enabled = !channels.isNullOrEmpty(),
    ) { choosing = true }
    if (choosing) {
        AppSheet({ choosing = false }, title) {
            ChannelFormat.entries.forEach {
                val label = when (it) {
                    ChannelFormat.NEWPIPE -> R.string.export_newpipe
                    ChannelFormat.OPML -> R.string.export_opml
                }
                ChoiceRow(
                    stringResource(label),
                    {
                        choosing = false
                        format = it
                        pick(NewFile.Request("subscriptions.${it.extension}", it.mimeType))
                    },
                )
            }
        }
    }
}

@Composable
internal fun ExportPlaylist() {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val playlists by container.library.playlists.collectAsStateWithLifecycle(emptyList())
    var choosing by remember { mutableStateOf(false) }
    var id by rememberSaveable { mutableStateOf<Long?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var format by rememberSaveable { mutableStateOf<VideoFormat?>(null) }
    val pick = rememberFilePicker(NewFile) { to ->
        val playlist = id
        val chosen = format
        if (playlist != null && chosen != null) {
            container.save(messages, resources, R.string.export_done) { backup.exportPlaylist(to, playlist, name, chosen) }
        }
    }
    val title = stringResource(R.string.export_playlist)
    val filled = playlists.filter { it.videoCount > 0 }
    SettingRow(
        title,
        about = stringResource(if (filled.isEmpty()) R.string.export_playlist_none else R.string.export_playlist_about),
        enabled = filled.isNotEmpty(),
    ) {
        id = null
        choosing = true
    }
    if (!choosing) return
    if (id == null) {
        AppSheet({ choosing = false }, title) {
            filled.forEach { playlist ->
                val label = playlistName(playlist)
                ChoiceRow(
                    label,
                    { id = playlist.id; name = label },
                    detail = pluralStringResource(R.plurals.video_count, playlist.videoCount, playlist.videoCount),
                )
            }
        }
    } else {
        AppSheet({ choosing = false }, name) {
            VideoFormat.entries.forEach {
                val (label, about) = when (it) {
                    VideoFormat.TEXT -> R.string.export_text to R.string.export_text_about
                    VideoFormat.CSV -> R.string.export_csv to R.string.export_csv_about
                }
                ChoiceRow(
                    stringResource(label),
                    {
                        choosing = false
                        format = it
                        pick(NewFile.Request("$name.${it.extension}", it.mimeType))
                    },
                    detail = stringResource(about),
                )
            }
        }
    }
}

@Composable
internal fun RestoreBackup() {
    val import = rememberImport("restore")
    val pick = rememberFilePicker(OpenDocument()) { import.read(it) }
    SettingRow(stringResource(R.string.backup_restore), about = stringResource(R.string.backup_restore_about)) { pick(ANY_FILE) }
    ImportSheet(import)
}

@Composable
internal fun ImportRow() {
    val import = rememberImport("import")
    SettingRow(stringResource(R.string.import_row), about = stringResource(R.string.import_row_about)) { import.showGuide() }
    ImportSheet(import)
}
