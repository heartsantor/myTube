package io.github.heartsantor.mytube.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import io.github.heartsantor.mytube.App
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.model.Video

/** "Watch later" in a notification, which works without opening the app. */
class NotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val video = videoFromJson(intent.getStringExtra(EXTRA_VIDEO) ?: return)
        val pending = goAsync()
        App.container(context).launch {
            library.addToPlaylist(PlaylistEntity.WATCH_LATER_ID, listOf(video))
            intent.getStringExtra(Notifier.EXTRA_TAG)?.let(notifier::dismiss)
            Toast.makeText(context, context.getString(R.string.saved_to, context.getString(R.string.watch_later)), Toast.LENGTH_SHORT).show()
            pending.finish()
        }
    }

    companion object {
        private const val EXTRA_VIDEO = "video"

        fun watchLater(context: Context, video: Video, tag: String): PendingIntent = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, NotificationReceiver::class.java)
                // Two intents are only different if their addresses are.
                .setData(video.url.toUri())
                .putExtra(EXTRA_VIDEO, video.toJson())
                .putExtra(Notifier.EXTRA_TAG, tag),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
