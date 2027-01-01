package io.github.heartsantor.mytube.data

import androidx.room.withTransaction
import io.github.heartsantor.mytube.data.local.AppDatabase
import io.github.heartsantor.mytube.data.local.MomentEntity
import io.github.heartsantor.mytube.data.local.MomentRow
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.flow.Flow

/** Bookmarks inside videos. */
class Moments(private val db: AppDatabase) {
    val all: Flow<List<MomentRow>> = db.moments().observeAll()

    fun of(videoId: String): Flow<List<MomentEntity>> = db.moments().observe(videoId)

    suspend fun add(video: Video, positionMs: Long, note: String = "") {
        db.withTransaction {
            db.videos().save(listOf(video))
            db.moments().upsert(listOf(MomentEntity(videoId = video.id, positionMs = positionMs, note = note, createdAt = System.currentTimeMillis())))
        }
    }

    suspend fun update(moment: MomentEntity) = db.moments().upsert(listOf(moment))

    suspend fun remove(id: Long) = db.moments().delete(id)
}
