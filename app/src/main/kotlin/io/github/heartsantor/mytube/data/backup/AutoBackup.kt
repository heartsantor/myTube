package io.github.heartsantor.mytube.data.backup

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.heartsantor.mytube.App
import io.github.heartsantor.mytube.data.settings.SettingsStore
import java.io.FileNotFoundException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * @param name null when the folder is gone or may not be used any more
 * @param lastAt null when it holds no automatic backup, or when its storage does not tell
 */
data class BackupFolder(val name: String?, val lastAt: Long?)

/**
 * Saves a backup now and then into a folder chosen by the user and keeps the last few.
 *
 * The permission for the folder is the setting itself: it lasts until the user switches this off or
 * deletes the app. What was saved and when is read from the folder, so it is always the truth.
 */
class AutoBackup(private val context: Context, private val backup: BackupManager, private val settings: SettingsStore) {
    private val resolver: ContentResolver = context.contentResolver

    private fun trees(): List<Uri> =
        resolver.persistedUriPermissions.filter { it.isWritePermission && DocumentsContract.isTreeUri(it.uri) }.map { it.uri }

    private fun release(tree: Uri) = resolver.releasePersistableUriPermission(tree, ACCESS)

    /** Null when this is switched off. */
    suspend fun folder(): BackupFolder? = withContext(Dispatchers.IO) {
        val tree = trees().firstOrNull() ?: return@withContext null
        try {
            BackupFolder(query(folderDocument(tree), Document.COLUMN_DISPLAY_NAME) { it.getString(0) }.single(), files(tree).maxOfOrNull { it.changedAt }?.takeIf { it > 0 })
        } catch (_: Exception) {
            // What a broken storage app throws is not defined.
            BackupFolder(null, null)
        }
    }

    /**
     * Saves the first backup at once, which also shows whether the folder can be used. If not, a folder
     * that was chosen before stays.
     */
    suspend fun turnOn(folder: Uri) = withContext(Dispatchers.IO) {
        val before = trees()
        resolver.takePersistableUriPermission(folder, ACCESS)
        try {
            save(folder)
        } catch (e: Exception) {
            if (folder !in before) release(folder)
            throw e
        }
        (before - folder).forEach(::release)
        schedule(System.currentTimeMillis())
    }

    /** To be called when the time between two backups has changed. */
    suspend fun reschedule() {
        folder()?.let { schedule(it.lastAt) }
    }

    private fun schedule(lastAt: Long?) {
        val days = settings.current.backupEveryDays
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK,
            ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
            PeriodicWorkRequestBuilder<BackupWorker>(days.toLong(), TimeUnit.DAYS)
                .setInitialDelay(untilBackup(lastAt, days, System.currentTimeMillis()), TimeUnit.MILLISECONDS)
                .build(),
        )
    }

    suspend fun turnOff() = withContext(Dispatchers.IO) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        trees().forEach(::release)
    }

    /** @throws FileNotFoundException when the folder cannot be used */
    suspend fun run() = withContext(Dispatchers.IO) { save(trees().firstOrNull() ?: throw FileNotFoundException()) }

    private suspend fun save(tree: Uri) {
        val name = PREFIX + LocalDateTime.now().format(TIME) + ".json"
        val file = DocumentsContract.createDocument(resolver, folderDocument(tree), "application/json", name) ?: throw FileNotFoundException()
        try {
            backup.export(file)
        } catch (e: Exception) {
            // Half a backup would push out a good one.
            DocumentsContract.deleteDocument(resolver, file)
            throw e
        }
        files(tree).sortedByDescending { it.name }.drop(settings.current.backupsKept).forEach { DocumentsContract.deleteDocument(resolver, it.uri) }
    }

    private class SavedFile(val uri: Uri, val name: String, val changedAt: Long)

    /** Only what was saved by this class; the user may keep other files in the folder. */
    private fun files(tree: Uri): List<SavedFile> = query(
        DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)),
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_LAST_MODIFIED,
    ) { SavedFile(DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0)), it.getString(1).orEmpty(), it.getLong(2)) }
        .filter { it.name.startsWith(PREFIX) }

    private fun folderDocument(tree: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun <T> query(uri: Uri, vararg columns: String, read: (Cursor) -> T): List<T> =
        resolver.query(uri, columns, null, null, null)?.use { cursor -> List(cursor.count) { cursor.moveToNext(); read(cursor) } }.orEmpty()

    private companion object {
        const val WORK = "backup"
        const val PREFIX = "mytube-auto-"
        const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        /** Sorted by name, the files are also sorted by time. */
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")
    }
}

/** How many milliseconds to wait when one was saved at [lastAt] and the next one is due some [days] later. */
internal fun untilBackup(lastAt: Long?, days: Int, now: Long): Long {
    val pause = TimeUnit.DAYS.toMillis(days.toLong())
    return ((lastAt ?: 0) + pause - now).coerceIn(0, pause)
}

class BackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        App.container(applicationContext).autoBackup.run()
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // The page in the settings shows when the folder is gone; next time it is tried again.
        Result.failure()
    }
}
