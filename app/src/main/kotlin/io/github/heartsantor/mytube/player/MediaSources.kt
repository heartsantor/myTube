package io.github.heartsantor.mytube.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import io.github.heartsantor.mytube.data.remote.HttpDownloader
import io.github.heartsantor.mytube.model.Video
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.File

/** Turns a [PlaybackSource] into something ExoPlayer can play. */
@OptIn(UnstableApi::class)
class MediaSources(context: Context, client: OkHttpClient) {
    private val cache = SimpleCache(
        File(context.cacheDir, "media"),
        LeastRecentlyUsedCacheEvictor(CACHE_BYTES),
        StandaloneDatabaseProvider(context),
    )

    /** The servers expect the same client that asked for the stream to also download it. */
    private val network: DataSource.Factory = DefaultDataSource.Factory(
        context,
        ResolvingDataSource.Factory(
            OkHttpDataSource.Factory(client).setUserAgent(HttpDownloader.USER_AGENT),
        ) { spec ->
            if (YoutubeParsingHelper.isVisionOsStreamingUrl(spec.uri.toString())) {
                spec.withAdditionalHeaders(mapOf("User-Agent" to YoutubeParsingHelper.getVisionOsUserAgent(null)))
            } else {
                spec
            }
        },
    )

    /** Stream URLs change on every visit, but these parameters identify the file behind them. */
    private val cacheKeys = CacheKeyFactory { spec ->
        spec.key ?: spec.uri.let { uri ->
            val id = uri.getQueryParameter("id")
            val itag = uri.getQueryParameter("itag")
            if (id == null || itag == null) uri.toString()
            else listOf(id, itag, uri.getQueryParameter("lmt"), uri.getQueryParameter("xtags")).joinToString("|")
        }
    }

    private val cached: DataSource.Factory = CacheDataSource.Factory()
        .setCache(cache)
        .setCacheKeyFactory(cacheKeys)
        .setUpstreamDataSourceFactory(network)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    fun create(source: PlaybackSource, video: Video): MediaSource {
        val item = MediaItem.Builder()
            .setMediaId(video.id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(video.title)
                    .setArtist(video.channelName)
                    .setArtworkUri(video.thumbnail?.let(Uri::parse))
                    .build(),
            )
        return when (source) {
            is PlaybackSource.Dash -> {
                val uri = Uri.parse(video.url)
                DashMediaSource.Factory(cached).createMediaSource(
                    DashManifestParser().parse(uri, source.manifest.byteInputStream()),
                    item.setUri(uri).build(),
                )
            }
            is PlaybackSource.DashUrl -> DashMediaSource.Factory(network)
                .createMediaSource(item.setUri(source.url).setLiveConfiguration(liveConfiguration).build())
            is PlaybackSource.Hls -> HlsMediaSource.Factory(network)
                .createMediaSource(item.setUri(source.url).setLiveConfiguration(liveConfiguration).build())
            is PlaybackSource.Progressive -> ProgressiveMediaSource.Factory(cached)
                .createMediaSource(item.setUri(source.url).build())
        }
    }

    private val liveConfiguration = MediaItem.LiveConfiguration.Builder()
        .setTargetOffsetMs(LIVE_OFFSET_MS)
        .setMinPlaybackSpeed(C.RATE_UNSET)
        .build()

    private companion object {
        const val CACHE_BYTES = 256L * 1024 * 1024
        const val LIVE_OFFSET_MS = 10_000L
    }
}
