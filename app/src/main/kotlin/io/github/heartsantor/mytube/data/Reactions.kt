package io.github.heartsantor.mytube.data

import androidx.room.withTransaction
import io.github.heartsantor.mytube.data.local.AppDatabase
import io.github.heartsantor.mytube.data.local.NotInterestedEntity
import io.github.heartsantor.mytube.data.local.RatingEntity
import io.github.heartsantor.mytube.data.local.VideoEntity
import io.github.heartsantor.mytube.data.local.toModel
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Likes, dislikes and "not interested". They steer the suggestions on this device and go nowhere else. */
class Reactions(private val db: AppDatabase, scope: CoroutineScope) {

    val liked: Flow<List<Video>> = db.ratings().observeLiked().map { rows -> rows.map(VideoEntity::toModel) }

    /** True for a like, false for a dislike, null for neither. */
    fun rating(videoId: String): Flow<Boolean?> = db.ratings().observe(videoId)

    suspend fun rate(video: Video, liked: Boolean?) {
        if (liked == null) return db.ratings().delete(video.id)
        db.withTransaction {
            db.videos().save(listOf(video))
            db.ratings().upsert(listOf(RatingEntity(video.id, liked, System.currentTimeMillis())))
        }
    }

    /** Returns what was there, for [restoreRating], which also keeps its place among the liked videos. */
    suspend fun removeRating(videoId: String): RatingEntity? {
        val rating = db.ratings().get(videoId)
        db.ratings().delete(videoId)
        return rating
    }

    suspend fun restoreRating(rating: RatingEntity) = db.ratings().upsert(listOf(rating))

    val notInterested: StateFlow<List<NotInterestedEntity>> =
        db.notInterested().observeAll().stateIn(scope, SharingStarted.Eagerly, emptyList())

    suspend fun setNotInterested(video: Video, notInterested: Boolean) {
        if (notInterested) db.notInterested().upsert(listOf(NotInterestedEntity(video.id, video.title, System.currentTimeMillis())))
        else db.notInterested().delete(video.id)
    }

    suspend fun clearNotInterested() = db.notInterested().clear()
}
