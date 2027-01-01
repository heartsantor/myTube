package io.github.heartsantor.mytube.data

import androidx.room.withTransaction
import io.github.heartsantor.mytube.data.local.AppDatabase
import io.github.heartsantor.mytube.data.local.NotificationEntity
import io.github.heartsantor.mytube.data.local.NotificationRow
import io.github.heartsantor.mytube.data.local.toModel
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.Video
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** The list behind the bell: new videos of channels the user wants to hear about. */
class Notifications(private val db: AppDatabase, filter: Flow<ContentFilter>) {
    /** Without what has been hidden since. */
    val all: Flow<List<NotificationRow>> = combine(db.notifications().observeAll(), filter) { rows, allowed ->
        rows.filter { allowed.allows(it.video.toModel(), ShortsPlace.SUBSCRIPTIONS) }
    }.flowOn(Dispatchers.Default)

    val unseen: Flow<Int> = all.map { rows -> rows.count { !it.seen } }

    suspend fun add(videos: List<Video>) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.videos().save(videos)
            db.notifications().insert(videos.map { NotificationEntity(it.id, now) })
            db.notifications().deleteOlderThan(now - TimeUnit.DAYS.toMillis(60))
        }
    }

    suspend fun markAllSeen() = db.notifications().markAllSeen()

    suspend fun remove(videoId: String) = db.notifications().delete(videoId)

    /** Takes back [remove]. */
    suspend fun restore(row: NotificationRow) =
        db.notifications().insert(listOf(NotificationEntity(row.video.id, row.createdAt, row.seen)))
}
