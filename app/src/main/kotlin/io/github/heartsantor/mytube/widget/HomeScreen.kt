package io.github.heartsantor.mytube.widget

import android.content.Context
import io.github.heartsantor.mytube.Shortcut
import io.github.heartsantor.mytube.data.ContentFilter
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.WatchedVideo
import io.github.heartsantor.mytube.data.settings.SettingsStore
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** What the app shows outside of itself: its widget, and the last video in the menu of its icon. */
class HomeScreen(
    private val context: Context,
    library: LibraryRepository,
    filter: Flow<ContentFilter>,
    settings: SettingsStore,
    hasLock: () -> Boolean,
) {
    /** Null while the app is locked, because everybody can see the home screen. */
    private val videos: Flow<List<WatchedVideo>?> = combine(
        library.unfinished(), filter, settings.settings.map { it.appLockMin }.distinctUntilChanged(),
    ) { unfinished, allowed, _ -> if (hasLock()) null else unfinished.filter { allowed.allows(it.video) }.take(WidgetRows.MAX) }

    /** Keeps both up to date for as long as the app runs. */
    suspend fun watch() {
        videos.distinctUntilChangedBy(::whatIsSeen).collectLatest {
            // While something plays, its position is stored again and again.
            delay(2.seconds)
            Shortcut.publish(context, it?.firstOrNull()?.video)
            ContinueWidget.show(context, it)
        }
    }

    suspend fun updateWidget() = ContinueWidget.show(context, videos.first())
}

/** The line below a picture is so short that a few seconds more make no difference. */
internal fun whatIsSeen(videos: List<WatchedVideo>?) = videos?.map { Triple(it.video.id, it.video.title, (it.progress.fraction * 20).toInt()) }

internal object WidgetRows {
    const val MAX = 5
    private const val ROW_DP = 66
    private const val EDGES_DP = 16
    private const val TITLE_DP = 32

    /** @param height of the widget in dp; some home screens do not tell it */
    fun fitting(height: Int): Int = if (height <= 0) 2 else ((height - EDGES_DP - if (hasTitle(height)) TITLE_DP else 0) / ROW_DP).coerceIn(1, MAX)

    /** With room for a single video, that one is more important. */
    fun hasTitle(height: Int) = height <= 0 || height >= EDGES_DP + TITLE_DP + ROW_DP
}
