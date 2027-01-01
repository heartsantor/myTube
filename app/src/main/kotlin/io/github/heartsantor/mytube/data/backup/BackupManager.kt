package io.github.heartsantor.mytube.data.backup

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import io.github.heartsantor.mytube.data.local.AppDatabase
import io.github.heartsantor.mytube.data.local.toModel
import io.github.heartsantor.mytube.data.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/** Writes the library to files and brings files of this and other apps into it. */
class BackupManager(private val context: Context, private val db: AppDatabase, private val settings: SettingsStore) {

    suspend fun export(to: Uri) = withContext(Dispatchers.IO) {
        val backup = snapshot().withNeededVideos().copy(createdAt = System.currentTimeMillis())
        write(to) { Backup.write(backup, it) }
    }

    suspend fun exportSubscriptions(to: Uri, format: ChannelFormat) = withContext(Dispatchers.IO) {
        val text = format.write(db.subscriptions().all().sortedBy { it.name.lowercase() })
        write(to) { it.write(text.toByteArray()) }
    }

    suspend fun exportPlaylist(to: Uri, id: Long, name: String, format: VideoFormat) = withContext(Dispatchers.IO) {
        val addedAt = db.playlists().observeItems(id).first().associate { it.videoId to it.addedAt }
        val text = format.write(name, db.playlists().observeVideos(id).first().map { ListedVideo(it.toModel(), addedAt[it.id] ?: 0) })
        write(to) { it.write(text.toByteArray()) }
    }

    /** Only called when the content is ready, because opening the file already deletes what was in it. */
    private fun write(to: Uri, content: (OutputStream) -> Unit) {
        // "wt" also shortens an existing file; plain "w" can leave old content at the end.
        val file = context.contentResolver.openOutputStream(to, "wt") ?: throw FileNotFoundException()
        file.buffered().use(content)
    }

    /** @throws ImportException when nothing in the file can be used */
    suspend fun read(from: Uri): ImportFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        // Playlists from Google Takeout are named after their file.
        val name = resolver.query(from, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
        val input = resolver.openInputStream(from) ?: throw FileNotFoundException()
        WhileActive(input, coroutineContext.job).use { Importer(context.cacheDir).read(it, name) }
    }

    /**
     * Brings the chosen parts of a file into the library.
     *
     * @param replace deletes those parts here first; otherwise nothing that is here gets lost
     * @return what has really changed
     */
    suspend fun restore(file: Backup, parts: Set<BackupPart>, replace: Boolean = false): Backup = withContext(Dispatchers.IO) {
        val chosen = file.only(parts).let { chosen ->
            // Older entries would only be there until the next start of the app.
            val days = (chosen.settings ?: settings.current).keepHistoryDays
            if (days > 0) chosen.watchedSince(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())) else chosen
        }
        val changes = db.withTransaction {
            if (replace) parts.forEach { clear(it) }
            val mine = snapshot().run { if (replace) copy(settings = null) else this }
            (mine + chosen - mine).also { insert(it) }
        }
        changes.settings?.let { new -> settings.update { new } }
        if (changes.videos.any { it.lacksTitle }) TitleLookup.start(context)
        changes
    }

    private suspend fun snapshot(): Backup = db.withTransaction {
        Backup(
            settings = settings.current,
            videos = db.videos().all(),
            history = db.history().all(),
            subscriptions = db.subscriptions().all(),
            playlists = db.playlists().all(),
            playlistItems = db.playlists().allItems(),
            savedPlaylists = db.playlists().allSaved(),
            searches = db.searches().all(),
            hiddenChannels = db.hiddenChannels().all(),
            ratings = db.ratings().all(),
            watchTime = db.watchTime().all(),
            channelSettings = db.channelSettings().all(),
            notInterested = db.notInterested().all(),
            moments = db.moments().all(),
            suggestions = db.backup().suggestions(),
        )
    }

    private suspend fun insert(changes: Backup) {
        db.videos().upsert(changes.videos)
        db.history().upsert(changes.history)
        db.subscriptions().upsert(changes.subscriptions)
        db.backup().upsertPlaylists(changes.playlists)
        db.backup().upsertItems(changes.playlistItems)
        db.playlists().save(changes.savedPlaylists)
        db.searches().upsert(changes.searches)
        db.hiddenChannels().upsert(changes.hiddenChannels)
        db.ratings().upsert(changes.ratings)
        db.watchTime().upsert(changes.watchTime)
        db.channelSettings().upsert(changes.channelSettings)
        db.notInterested().upsert(changes.notInterested)
        db.moments().upsert(changes.moments)
        db.suggestions().upsert(changes.suggestions)
    }

    private suspend fun clear(part: BackupPart) = when (part) {
        BackupPart.SUBSCRIPTIONS -> db.backup().clearSubscriptions()
        BackupPart.PLAYLISTS -> db.backup().clearPlaylists()
        BackupPart.HISTORY -> {
            db.history().clear()
            db.watchTime().clear()
            db.suggestions().clear()
        }
        BackupPart.RATINGS -> db.backup().clearRatings()
        BackupPart.MOMENTS -> db.backup().clearMoments()
        BackupPart.HIDDEN -> {
            db.backup().clearHiddenChannels()
            db.notInterested().clear()
        }
        BackupPart.SEARCHES -> db.searches().clear()
        BackupPart.SETTINGS -> db.backup().clearChannelSettings()
    }

    /** Videos that came from a file without their titles. */
    suspend fun untitled(): List<String> = db.backup().untitled(LINK_TITLE)

    suspend fun setTitle(id: String, title: String, channelName: String) = db.backup().setTitle(id, title, channelName)
}

/** Stops reading a large file as soon as nobody waits for it any more. */
private class WhileActive(file: InputStream, private val job: Job) : FilterInputStream(file) {
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        job.ensureActive()
        return super.read(buffer, offset, length)
    }
}
