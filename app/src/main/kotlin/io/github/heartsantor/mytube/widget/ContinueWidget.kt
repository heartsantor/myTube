package io.github.heartsantor.mytube.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.net.toUri
import coil3.transform.RoundedCornersTransformation
import io.github.heartsantor.mytube.App
import io.github.heartsantor.mytube.MainActivity
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.WatchedVideo
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The videos that were not watched to the end, on the home screen. */
class ContinueWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = update(context)

    private fun update(context: Context) {
        val result = goAsync()
        App.container(context).launch {
            try {
                homeScreen.updateWidget()
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        fun component(context: Context) = ComponentName(context, ContinueWidget::class.java)

        /** @param videos null when they are nobody's business */
        suspend fun show(context: Context, videos: List<WatchedVideo>?) = withContext(Dispatchers.Default) {
            val manager = AppWidgetManager.getInstance(context) ?: return@withContext
            val ids = manager.getAppWidgetIds(component(context))
            if (ids.isEmpty()) return@withContext
            // The lower one is for the home screen on its side. Which one counts, only the home screen knows:
            // the app itself can be a small window at the same time.
            val heights = ids.associateWith {
                val options = manager.getAppWidgetOptions(it)
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) to options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            }
            val rows = videos.orEmpty().take(heights.values.maxOf { (wide, upright) -> maxOf(WidgetRows.fitting(wide), WidgetRows.fitting(upright)) })
            // Android gives a widget only a few seconds, and without a network a picture can take longer.
            val pictures = HashMap<String, Bitmap>()
            withTimeoutOrNull(6.seconds) { rows.forEach { row -> picture(context, row)?.let { pictures[row.video.id] = it } } }
            heights.forEach { (id, height) ->
                val (wide, upright) = height
                manager.updateAppWidget(id, RemoteViews(views(context, videos, wide, pictures), views(context, videos, upright, pictures)))
            }
        }

        private suspend fun picture(context: Context, row: WatchedVideo): Bitmap? {
            val dp = context.resources.displayMetrics.density
            return loadPicture(context, row.video.thumbnail, (96 * dp).toInt(), (54 * dp).toInt(), RoundedCornersTransformation(8 * dp))
        }

        private fun views(context: Context, videos: List<WatchedVideo>?, height: Int, pictures: Map<String, Bitmap>): RemoteViews {
            val widget = RemoteViews(context.packageName, R.layout.widget_continue)
            widget.setOnClickPendingIntent(android.R.id.background, MainActivity.opening(context, Intent(Intent.ACTION_MAIN)))
            widget.setViewVisibility(R.id.title, if (WidgetRows.hasTitle(height)) View.VISIBLE else View.GONE)
            widget.setTextViewText(R.id.title, context.getString(R.string.continue_watching))
            widget.removeAllViews(R.id.rows)
            videos.orEmpty().take(WidgetRows.fitting(height)).forEach { widget.addView(R.id.rows, row(context, it, pictures[it.video.id])) }
            widget.setViewVisibility(R.id.message, if (videos.isNullOrEmpty()) View.VISIBLE else View.GONE)
            widget.setTextViewText(R.id.message, context.getString(if (videos == null) R.string.widget_locked else R.string.widget_empty))
            return widget
        }

        private fun row(context: Context, row: WatchedVideo, picture: Bitmap?) = RemoteViews(context.packageName, R.layout.widget_video).apply {
            setImageViewBitmap(R.id.picture, picture)
            setTextViewText(R.id.title, row.video.title)
            setTextViewText(R.id.channel, row.video.channelName)
            setProgressBar(R.id.progress, 100, (row.progress.fraction * 100).toInt(), false)
            setOnClickPendingIntent(R.id.video, MainActivity.opening(context, Intent(Intent.ACTION_VIEW, row.video.url.toUri())))
        }
    }
}
