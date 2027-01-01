package io.github.heartsantor.mytube.ui.settings

import android.content.res.Resources
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.backup.Backup
import io.github.heartsantor.mytube.data.backup.BackupPart
import io.github.heartsantor.mytube.data.backup.ImportException
import io.github.heartsantor.mytube.data.backup.ImportFile
import io.github.heartsantor.mytube.data.backup.ImportProblem
import io.github.heartsantor.mytube.data.backup.ImportSource
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.CheckRow
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.ConfirmDialog
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.formatDate
import java.text.NumberFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What a file is called says nothing about its type after it went through a mail app, so all are offered. */
internal val ANY_FILE = arrayOf("*/*")

internal sealed interface ImportStep {
    data object Guide : ImportStep
    data object Reading : ImportStep
    class Failed(@StringRes val message: Int) : ImportStep
    class Preview(val file: ImportFile) : ImportStep
    data object Saving : ImportStep
}

internal class ImportViewModel(private val container: AppContainer) : ViewModel() {
    /** Null while there is nothing to show. */
    var step by mutableStateOf<ImportStep?>(null)
        private set
    private var reading: Job? = null

    fun showGuide() {
        step = ImportStep.Guide
    }

    fun fail(@StringRes message: Int) {
        step = ImportStep.Failed(message)
    }

    fun read(from: Uri) {
        reading?.cancel()
        step = ImportStep.Reading
        reading = viewModelScope.launch {
            step = try {
                ImportStep.Preview(container.backup.read(from))
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportException) {
                ImportStep.Failed(e.problem.text)
            } catch (_: Exception) {
                // What a broken storage app throws is not defined.
                ImportStep.Failed(R.string.file_failed)
            }
        }
    }

    /** @param onDone gets what has changed, or null when it did not work; also called after the sheet or the page was left */
    fun save(file: ImportFile, parts: Set<BackupPart>, replace: Boolean, onDone: (changes: Backup?) -> Unit) {
        step = ImportStep.Saving
        container.launch {
            val changes = try {
                // The restored channels have no videos yet, so the last check says nothing about them.
                backup.restore(file.content, parts, replace).also { if (it.subscriptions.isNotEmpty()) feedMarks.setCheckedAt(0) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (step == ImportStep.Saving) step = null
            onDone(changes)
        }
    }

    /** What is being saved goes on all the same. */
    fun close() {
        reading?.cancel()
        step = null
    }
}

/** @param key two rows on one page must not open each other's sheet */
@Composable
internal fun rememberImport(key: String): ImportViewModel {
    val container = LocalContainer.current
    return viewModel(key = key) { ImportViewModel(container) }
}

/** Shows what is in a file before anything is changed. */
@Composable
internal fun ImportSheet(import: ImportViewModel) {
    // Comes first: when Android ends the app while the user looks for a file, the answer still arrives here.
    // A message at the bottom of the screen would be hidden behind the sheet, so a missing picker is explained in it.
    val pick = rememberFilePicker(OpenDocument(), onMissing = { import.fail(R.string.no_file_picker) }) { import.read(it) }
    val step = import.step ?: return
    val messages = LocalMessages.current
    val resources = LocalResources.current
    AppSheet(
        import::close,
        when (step) {
            is ImportStep.Preview -> resources.sourceName(step.file)
            else -> stringResource(R.string.import_row)
        },
        page = step,
    ) {
        when (step) {
            ImportStep.Guide -> Guide { pick(ANY_FILE) }
            ImportStep.Reading -> {
                LoadingBox()
                NoteText(stringResource(R.string.import_reading))
            }
            ImportStep.Saving -> LoadingBox()
            is ImportStep.Failed -> {
                NoteText(stringResource(step.message))
                TonalButton(stringResource(R.string.import_choose_other), { pick(ANY_FILE) }, ButtonPlace)
            }
            is ImportStep.Preview -> Preview(step.file) { parts, replace ->
                import.save(step.file, parts, replace) { changes ->
                    messages.show(changes?.let(resources::summary) ?: resources.getString(R.string.file_failed))
                }
            }
        }
    }
}

private val ButtonPlace = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)

@Composable
private fun Guide(onChoose: () -> Unit) {
    val open = rememberOpener()
    NoteText(stringResource(R.string.import_intro))
    PrimaryButton(stringResource(R.string.import_choose), onChoose, ButtonPlace)
    GroupTitle(stringResource(R.string.import_youtube))
    val steps = listOf(R.string.import_step_1, R.string.import_step_2, R.string.import_step_3, R.string.import_step_4, R.string.import_step_5)
    steps.forEachIndexed { i, step -> NoteText(stringResource(R.string.import_step, i + 1, stringResource(step))) }
    // Televisions have no browser for it.
    if (!LocalIsTv.current) TonalButton(stringResource(R.string.import_open_takeout), { open("https://takeout.google.com") }, ButtonPlace)
    GroupTitle(stringResource(R.string.import_apps))
    NoteText(stringResource(R.string.import_apps_text))
}

@Composable
private fun Preview(file: ImportFile, onSave: (Set<BackupPart>, replace: Boolean) -> Unit) {
    val resources = LocalResources.current
    val isBackup = file.source == ImportSource.MYTUBE
    val parts = remember(file) { BackupPart.entries.filter { file.content.count(it) > 0 } }
    var chosen by remember(file) { mutableStateOf(parts.toSet()) }
    var replace by remember(file) { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }

    parts.forEach { part ->
        val isChosen = part in chosen
        CheckRow(
            stringResource(part.label),
            isChosen,
            { chosen = if (isChosen) chosen - part else chosen + part },
            detail = when {
                part == BackupPart.SETTINGS -> stringResource(R.string.part_settings_about)
                part == BackupPart.HISTORY && file.isLimited -> stringResource(
                    R.string.part_history_limited,
                    resources.count(file.content, part),
                    NumberFormat.getInstance().format(file.watched),
                )
                else -> resources.count(file.content, part)
            },
        )
    }
    if (file.lacksTitles) NoteText(stringResource(R.string.import_titles_follow))
    if (file.hasHtmlHistory) NoteText(stringResource(R.string.import_html_skipped))
    if (chosen.isEmpty()) return
    if (isBackup) {
        GroupTitle(stringResource(R.string.restore_how))
        ChoiceRow(stringResource(R.string.restore_merge), { replace = false }, selected = !replace, detail = stringResource(R.string.restore_merge_about))
        ChoiceRow(stringResource(R.string.restore_replace), { replace = true }, selected = replace, detail = stringResource(R.string.restore_replace_about))
    }
    PrimaryButton(
        stringResource(if (isBackup) R.string.restore_button else R.string.import_row),
        { if (replace) confirming = true else onSave(chosen, false) },
        ButtonPlace,
    )
    if (confirming) {
        ConfirmDialog(stringResource(R.string.restore_replace_confirm), stringResource(R.string.restore_replace_button), { confirming = false }) {
            onSave(chosen, true)
        }
    }
}

private fun Resources.sourceName(file: ImportFile): String = when (file.source) {
    // Backups of the first version do not know when they were made.
    ImportSource.MYTUBE -> if (file.content.createdAt == 0L) getString(R.string.import_from_old_backup)
    else getString(R.string.import_from_backup, formatDate(file.content.createdAt))
    ImportSource.TAKEOUT -> getString(R.string.import_from_takeout)
    ImportSource.NEWPIPE -> getString(R.string.import_from_app, "NewPipe")
    ImportSource.FREETUBE -> getString(R.string.import_from_app, "FreeTube")
    ImportSource.LIBRETUBE -> getString(R.string.import_from_app, "LibreTube")
    ImportSource.OPML -> getString(R.string.import_from_opml)
    ImportSource.LINKS -> getString(R.string.import_from_links)
}

private fun Resources.count(content: Backup, part: BackupPart): String {
    if (part == BackupPart.SETTINGS) return getString(R.string.nav_settings)
    val count = content.count(part)
    return getQuantityString(
        when (part) {
            BackupPart.SUBSCRIPTIONS -> R.plurals.count_channels
            BackupPart.PLAYLISTS -> R.plurals.count_playlists
            BackupPart.HISTORY -> R.plurals.count_watched
            BackupPart.RATINGS -> R.plurals.count_ratings
            BackupPart.MOMENTS -> R.plurals.count_moments
            BackupPart.HIDDEN -> R.plurals.count_hidden
            else -> R.plurals.count_searches
        },
        count,
        NumberFormat.getInstance().format(count),
    )
}

/** What has really changed; most of a file can have been here already. */
private fun Resources.summary(changes: Backup): String {
    val parts = BackupPart.entries.filter { changes.count(it) > 0 }
    return if (parts.isEmpty()) getString(R.string.import_nothing_new)
    else getString(R.string.import_done, parts.joinToString { count(changes, it) })
}

private val BackupPart.label: Int
    get() = when (this) {
        BackupPart.SUBSCRIPTIONS -> R.string.nav_subscriptions
        BackupPart.PLAYLISTS -> R.string.playlists
        BackupPart.HISTORY -> R.string.part_history
        BackupPart.RATINGS -> R.string.part_ratings
        BackupPart.MOMENTS -> R.string.moments
        BackupPart.HIDDEN -> R.string.part_hidden
        BackupPart.SEARCHES -> R.string.part_searches
        BackupPart.SETTINGS -> R.string.nav_settings
    }

private val ImportProblem.text: Int
    get() = when (this) {
        ImportProblem.UNKNOWN_FILE -> R.string.import_problem_unknown
        ImportProblem.NOTHING_INSIDE -> R.string.import_problem_empty
        ImportProblem.HTML_HISTORY -> R.string.import_problem_html
        ImportProblem.NEWER_VERSION -> R.string.import_problem_newer
        ImportProblem.BROKEN -> R.string.import_problem_broken
    }
