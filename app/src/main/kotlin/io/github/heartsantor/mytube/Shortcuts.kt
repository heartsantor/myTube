package io.github.heartsantor.mytube

import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.HistoryRoute
import io.github.heartsantor.mytube.ui.LocalPlaylistRoute
import io.github.heartsantor.mytube.ui.SearchRoute
import io.github.heartsantor.mytube.ui.SubscriptionsRoute
import io.github.heartsantor.mytube.widget.loadPicture

/** Pages that open directly when the icon of the app is held down. */
enum class Shortcut(val route: Any, @StringRes private val label: Int, @DrawableRes private val icon: Int) {
    SEARCH(SearchRoute(), R.string.nav_search, R.drawable.ic_shortcut_search),
    SUBSCRIPTIONS(SubscriptionsRoute, R.string.nav_subscriptions, R.drawable.ic_shortcut_subscriptions),
    WATCH_LATER(LocalPlaylistRoute(PlaylistEntity.WATCH_LATER_ID), R.string.watch_later, R.drawable.ic_shortcut_later),
    HISTORY(HistoryRoute, R.string.history, R.drawable.ic_shortcut_history),
    ;

    private fun info(context: Context) = ShortcutInfoCompat.Builder(context, name)
        .setShortLabel(context.getString(label))
        .setIcon(IconCompat.createWithResource(context, icon))
        .setIntent(Intent(context, MainActivity::class.java).setAction(ACTION).putExtra(EXTRA_NAME, name))
        .build()

    companion object {
        private const val ACTION = "io.github.heartsantor.mytube.SHORTCUT"
        private const val EXTRA_NAME = "shortcut"
        private const val LAST_VIDEO = "LAST_VIDEO"

        fun from(intent: Intent): Shortcut? =
            if (intent.action != ACTION) null else entries.find { it.name == intent.getStringExtra(EXTRA_NAME) }

        /**
         * Set again at every start, because the language may have changed. Not for the main thread.
         *
         * @param last the video to go on with
         */
        suspend fun publish(context: Context, last: Video?) {
            val all = listOfNotNull(last?.let { info(context, it) }) + entries.map { it.info(context) }
            ShortcutManagerCompat.setDynamicShortcuts(context, all.take(ShortcutManagerCompat.getMaxShortcutCountPerActivity(context)))
        }

        private suspend fun info(context: Context, video: Video): ShortcutInfoCompat {
            val size = (108 * context.resources.displayMetrics.density).toInt()
            val picture = loadPicture(context, video.thumbnail, size, size)
            return ShortcutInfoCompat.Builder(context, LAST_VIDEO)
                .setShortLabel(video.title.ifEmpty { video.id })
                .setIcon(picture?.let(IconCompat::createWithAdaptiveBitmap) ?: IconCompat.createWithResource(context, R.drawable.ic_shortcut_history))
                .setIntent(Intent(Intent.ACTION_VIEW, video.url.toUri(), context, MainActivity::class.java))
                .build()
        }
    }
}
