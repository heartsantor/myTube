package io.github.heartsantor.mytube.data.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.heartsantor.mytube.App
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Google's playlist files only hold the ids of the videos. This looks up the titles in the background,
 * one after another and without hurry, with the small answer YouTube gives to pages that embed a video.
 */
class TitleLookup(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    /** How many answers in a row were a plain no. One is normal for a private video, several mean that YouTube has had enough. */
    private var refused = 0

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        // Not in the constructor: WorkManager can call that before the app is ready.
        val container = App.container(applicationContext)
        for (id in container.backup.untitled()) {
            if (!container.lookUp(id)) return@withContext Result.retry()
            delay(PAUSE_MS)
        }
        Result.success()
    }

    /** Returns false when it is better to go on later: without a connection, or when YouTube has had enough. */
    private suspend fun AppContainer.lookUp(id: String): Boolean =
        try {
            val response = youTube.embedding(id)
            when (response.responseCode()) {
                200 -> parse(response.responseBody()).let { backup.setTitle(id, it.title, it.channelName) }
                // Private and deleted videos, and those that may not be embedded. The note keeps them from being asked again.
                in NO_ANSWER -> backup.setTitle(id, applicationContext.getString(R.string.import_no_title, LINK_TITLE + id), "")
            }
            refused = if (response.responseCode() == 403) refused + 1 else 0
            refused < MAX_REFUSED && response.responseCode() < 500
        } catch (_: IOException) {
            false
        } catch (_: ReCaptchaException) {
            false
        } catch (_: SerializationException) {
            true
        }

    @Serializable
    internal data class VideoInfo(val title: String, @SerialName("author_name") val channelName: String = "")

    companion object {
        private const val PAUSE_MS = 1_000L
        private const val MAX_REFUSED = 3
        private val NO_ANSWER = setOf(400, 401, 404)
        private val json = Json { ignoreUnknownKeys = true }

        internal fun parse(body: String): VideoInfo = json.decodeFromString(body)

        fun start(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "titles",
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<TitleLookup>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.HOURS)
                    .build(),
            )
        }
    }
}
