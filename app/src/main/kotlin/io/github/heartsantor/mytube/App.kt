package io.github.heartsantor.mytube

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.backup.BackupManager
import io.github.heartsantor.mytube.data.local.AppDatabase
import io.github.heartsantor.mytube.data.remote.SponsorBlock
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.player.MediaSources
import io.github.heartsantor.mytube.player.PlaybackController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.TimeUnit

class App : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.http })) }
        .crossfade(true)
        .build()

    companion object {
        fun container(context: Context): AppContainer = (context.applicationContext as App).container
    }
}

/** Creates and connects the long-lived objects. Small enough not to need a DI framework. */
class AppContainer(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val database = AppDatabase.create(context)
    val settings = SettingsStore(context, scope)
    val youTube = YouTubeRepository(http)
    val library = LibraryRepository(database, youTube, settings, scope)
    val backup = BackupManager(database, settings)
    val playback = PlaybackController(
        context = context,
        youTube = youTube,
        library = library,
        settings = settings,
        sponsorBlock = SponsorBlock(http),
        mediaSources = MediaSources(context, http),
        scope = scope,
    )

    /** For work that has to finish even when the screen that started it is gone. */
    fun launch(block: suspend AppContainer.() -> Unit) {
        scope.launch { block() }
    }

    init {
        scope.launch {
            settings.settings
                .distinctUntilChangedBy { it.contentLanguage to it.contentCountry }
                .collect { youTube.applyLocale(it, Locale.getDefault()) }
        }
    }
}
