package io.github.heartsantor.mytube.data.backup

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import io.github.heartsantor.mytube.model.YouTubeIds
import java.io.File

/** Reads the library inside a full export of NewPipe or Tubular. Their service 0 is YouTube. */
internal fun readNewPipeDatabase(file: File, found: Findings) {
    found.source = ImportSource.NEWPIPE
    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
        db.rows("SELECT url, name, avatar_url FROM subscriptions WHERE service_id = 0") {
            found.channel(it.getString(0), it.getString(1), it.getString(2))
        }
        db.rows(
            """SELECT s.url, s.name, g.name FROM feed_group_subscription_join j JOIN feed_group g ON g.uid = j.group_id
               JOIN subscriptions s ON s.uid = j.subscription_id WHERE s.service_id = 0 ORDER BY g.sort_order""",
        ) { found.channel(it.getString(0), it.getString(1), group = it.getString(2)) }
        db.rows(
            """SELECT s.url, s.title, s.uploader_url, s.uploader, s.duration, p.name FROM playlist_stream_join j
               JOIN playlists p ON p.uid = j.playlist_id JOIN streams s ON s.uid = j.stream_id
               WHERE s.service_id = 0 ORDER BY j.playlist_id, j.join_index""",
        ) { found.listed(it.getString(5), found.video(it) ?: return@rows) }
        db.rows(
            """SELECT s.url, s.title, s.uploader_url, s.uploader, s.duration, MAX(h.access_date), p.progress_time
               FROM stream_history h JOIN streams s ON s.uid = h.stream_id LEFT JOIN stream_state p ON p.stream_id = s.uid
               WHERE s.service_id = 0 GROUP BY s.uid""",
        ) { found.watched(found.video(it) ?: return@rows, it.getLong(5), if (it.isNull(6)) null else it.getLong(6)) }
        db.rows("SELECT url, name, thumbnail_url, uploader, stream_count FROM remote_playlists WHERE service_id = 0") {
            found.savedPlaylist(
                it.getString(0).orEmpty().substringAfter("list=", "").substringBefore('&'),
                it.getString(1), it.getString(2), it.getString(3), it.getLong(4),
            )
        }
    }
}

private fun Findings.video(row: Cursor) = (YouTubeIds.parse(row.getString(0).orEmpty()) as? YouTubeIds.Link.Video)
    ?.let { video(it.id, row.getString(1), row.getString(2), row.getString(3), durationSec = row.getLong(4)) }

private fun SQLiteDatabase.rows(query: String, action: (Cursor) -> Unit) {
    val cursor = try {
        rawQuery(query, null)
    } catch (_: SQLiteException) {
        // Exports of older versions lack some of the tables.
        return
    }
    cursor.use { while (it.moveToNext()) action(it) }
}
