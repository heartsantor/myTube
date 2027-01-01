package io.github.heartsantor.mytube

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.gif.AnimatedImageDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import io.github.heartsantor.mytube.data.ChannelSettings
import io.github.heartsantor.mytube.data.ContentFilter
import io.github.heartsantor.mytube.data.IncognitoEnd
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.Moments
import io.github.heartsantor.mytube.data.Notifications
import io.github.heartsantor.mytube.data.Reactions
import io.github.heartsantor.mytube.data.ShortsLimit
import io.github.heartsantor.mytube.data.WatchTime
import io.github.heartsantor.mytube.data.backup.AutoBackup
import io.github.heartsantor.mytube.data.backup.BackupManager
import io.github.heartsantor.mytube.data.feed.FeedFile
import io.github.heartsantor.mytube.data.feed.Feeds
import io.github.heartsantor.mytube.data.local.AppDatabase
import io.github.heartsantor.mytube.data.remote.DeArrow
import io.github.heartsantor.mytube.data.remote.ReturnYouTubeDislike
import io.github.heartsantor.mytube.data.remote.SponsorBlock
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.notify.FeedMarks
import io.github.heartsantor.mytube.notify.NewVideos
import io.github.heartsantor.mytube.notify.NewVideosWorker
import io.github.heartsantor.mytube.notify.Notifier
import io.github.heartsantor.mytube.notify.VideoReminders
import io.github.heartsantor.mytube.player.MediaSources
import io.github.heartsantor.mytube.player.MobileDataNotice
import io.github.heartsantor.mytube.player.Network
import io.github.heartsantor.mytube.player.PlaybackController
import io.github.heartsantor.mytube.player.Reminders
import io.github.heartsantor.mytube.player.ShortsPlayers
import io.github.heartsantor.mytube.player.StreamLoader
import io.github.heartsantor.mytube.player.continueQueue
import io.github.heartsantor.mytube.ui.AppLock
import io.github.heartsantor.mytube.widget.HomeScreen
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.OkHttpClient

class App : Application(), SingletonImageLoader.Factory, Configuration.Provider {
    lateinit var container: AppContainer
        private set

    /** With this, WorkManager starts when it is first needed and not with the app. */
    override val workManagerConfiguration: Configuration get() = Configuration.Builder().build()

    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppLanguage.localized(base))

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    /** Also called when the language of the device was changed. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        container.launch { applyToRequests() }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        // All thumbnails come from one server. With the usual five at a time they would wait for each other.
        val http = container.http.newBuilder().dispatcher(Dispatcher().apply { maxRequestsPerHost = 16 }).build()
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { http }))
                if (Build.VERSION.SDK_INT >= 28) add(AnimatedImageDecoder.Factory())
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache"))
                    .maxSizeBytes(IMAGE_CACHE_BYTES)
                    .build()
            }
            .crossfade(100)
            .build()
    }

    companion object {
        private const val IMAGE_CACHE_BYTES = 150L * 1024 * 1024

        fun container(context: Context): AppContainer = (context.applicationContext as App).container
    }
}

/**
 * Creates and connects the long-lived objects. Small enough not to need a DI framework. Most of them are only
 * created when somebody asks for them, so that the app starts quickly.
 */
class AppContainer(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Comes first, because it reads the settings in the background while everything else starts. */
    val settings = SettingsStore(context, scope)

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
    private val database by lazy { AppDatabase.create(context) }
    val network by lazy { Network(context) }
    val mobileDataNotice by lazy { MobileDataNotice(context) }
    val youTube by lazy { YouTubeRepository(http).apply { apply(settings.current, Locale.getDefault()) } }
    val library by lazy { LibraryRepository(database, youTube, settings, scope) }
    val reactions by lazy { Reactions(database, scope) }
    val watchTime by lazy { WatchTime(database, settings) }
    val shortsLimit by lazy { ShortsLimit(settings, watchTime) }
    val channelSettings by lazy { ChannelSettings(database) }
    val moments by lazy { Moments(database) }
    private val loadedFilter by lazy { ContentFilter.flow(database, settings) }

    /** Hides nothing until it has been read, a moment after the start of the app. */
    val filter: StateFlow<ContentFilter> by lazy { loadedFilter.stateIn(scope, SharingStarted.Eagerly, ContentFilter()) }
    val notifications by lazy { Notifications(database, filter) }
    val feedMarks by lazy { FeedMarks(context) }
    val reminders by lazy { VideoReminders(context) }
    internal val watchReminders = Reminders()
    val notifier by lazy { Notifier(context, settings) }
    val newVideos by lazy { NewVideos(library, notifications, reminders, feedMarks, settings, loadedFilter) }
    val homeScreen by lazy { HomeScreen(context, library, loadedFilter, settings) { appLock.isOn } }
    val backup by lazy { BackupManager(context, database, settings) }
    val autoBackup by lazy { AutoBackup(context, backup, settings) }
    val feeds by lazy {
        Feeds(library, youTube, settings, { filter.value }, FeedFile(context.cacheDir.resolve("home.json"))) {
            // Goes on when Home does not want to wait any longer.
            scope.launch { newVideos.checkIfDue() }.join()
        }
    }

    val incognitoEnd by lazy { IncognitoEnd(settings.incognito, { settings.current.incognitoMin }, { playback.isPlaying }, { playback.stop() }) }
    val appLock by lazy {
        // Without a screen lock nobody could open the app again.
        AppLock({ settings.current.appLockMin }, { context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true })
    }

    /** Counts of a volunteer service, because YouTube no longer tells how many people dislike a video. */
    val votes by lazy { ReturnYouTubeDislike(http) }
    val deArrow by lazy { DeArrow(http) }

    val mediaSources by lazy { MediaSources(context, http) }
    private val loader by lazy { StreamLoader(mediaSources, network, youTube::cachedWatch) { id, onStreams -> youTube.watch(id, onStreams) } }
    val playback by lazy {
        PlaybackController(
            context = context,
            loader = loader,
            sponsorBlock = SponsorBlock(http),
            library = library,
            watchTime = watchTime,
            channelSettings = channelSettings,
            filter = { filter.value },
            network = network,
            reminders = watchReminders,
            settings = settings,
            mediaSources = mediaSources,
            translate = youTube::translatedCaptions,
            scope = scope,
        ).also { playback ->
            scope.launch {
                continueQueue(
                    playback.state,
                    ask = { list -> youTube.listAfter(list.id, list.last).filter(filter.value::allows) },
                    add = playback::continueQueue,
                )
            }
        }
    }

    /** A new one for each screen, which has to release it. Cheap devices have no decoder left for the main player. */
    fun shortsPlayers() = ShortsPlayers(context, loader, library, watchTime, settings, network, scope) {
        playback.unload()
    }

    /** For what starts together with the app and cannot wait for [filter]. */
    suspend fun isHidden(video: Video) = !loadedFilter.first().allows(video)

    /** For work that has to finish even when the screen that started it is gone. */
    fun launch(block: suspend AppContainer.() -> Unit) {
        scope.launch { block() }
    }

    suspend fun applyToRequests() = withContext(Dispatchers.IO) { youTube.apply(settings.current, Locale.getDefault()) }

    init {
        scope.launch(Dispatchers.IO) {
            // The first screen needs both, and this way the main thread does not have to create them.
            library.deleteOldHistory()
            settings.settings
                .distinctUntilChangedBy { it.contentCountry to it.restrictedMode }
                .drop(1)
                .collect { applyToRequests() }
        }
        scope.launch(Dispatchers.IO) {
            settings.settings.map { it.backupEveryDays }.distinctUntilChanged().drop(1).collect { autoBackup.reschedule() }
        }
        scope.launch { incognitoEnd.watch() }
        scope.launch(Dispatchers.Default) { NewVideosWorker.schedule(context, settings.settings) }
        scope.launch(Dispatchers.IO) {
            // Nobody waits for it, so the first screen goes first.
            delay(3.seconds)
            library.deleteUnusedVideos()
            homeScreen.watch()
        }
    }
}
