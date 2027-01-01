package io.github.heartsantor.mytube.player

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.source.BaseMediaSource
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.Allocator

/** Never becomes ready. It is replaced by the real source, or removed when there is none. */
@OptIn(UnstableApi::class)
internal class PendingMediaSource(private val item: MediaItem) : BaseMediaSource() {
    override fun getMediaItem() = item
    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) = Unit
    override fun maybeThrowSourceInfoRefreshError() = Unit
    override fun releasePeriod(mediaPeriod: MediaPeriod) = Unit
    override fun releaseSourceInternal() = Unit

    override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod =
        error("A pending source has nothing to play")
}
