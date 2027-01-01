package io.github.heartsantor.mytube.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import io.github.heartsantor.mytube.App
import io.github.heartsantor.mytube.AppLanguage
import io.github.heartsantor.mytube.MainActivity
import io.github.heartsantor.mytube.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps playback alive in the background and connects it to the notification, headset and TV keys. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private val scope = MainScope()
    private val container get() = App.container(this)
    private val playback get() = container.playback
    private val tree by lazy { MediaTree(this, container) }
    private var session: MediaLibrarySession? = null

    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppLanguage.localized(base))

    override fun onCreate() {
        super.onCreate()
        val openApp = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_PLAYER)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        session = MediaLibrarySession.Builder(this, QueuePlayer(playback), Callback())
            .setSessionActivity(PendingIntent.getActivity(this, 0, openApp, PendingIntent.FLAG_IMMUTABLE))
            .setMediaButtonPreferences(buttons(liked = false))
            .build()
        scope.launch {
            playback.state.map { it.video?.id }.distinctUntilChanged()
                .flatMapLatest { id -> if (id == null) flowOf(null) else container.reactions.rating(id) }
                .collect { rating -> session?.setMediaButtonPreferences(buttons(liked = rating == true)) }
        }
        scope.launch {
            playback.state.map { it.queue }.distinctUntilChanged().collect { session?.notifyChildrenChanged(MediaTree.QUEUE, it.size, null) }
        }
    }

    /** The system adds these to "previous", "play" and "next", as far as it has room. */
    private fun buttons(liked: Boolean): List<CommandButton> = listOf(
        CommandButton.Builder(CommandButton.ICON_SKIP_BACK_10)
            .setPlayerCommand(Player.COMMAND_SEEK_BACK)
            .setDisplayName(getString(R.string.media_back_10))
            .setSlots(CommandButton.SLOT_BACK_SECONDARY)
            .build(),
        CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_10)
            .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
            .setDisplayName(getString(R.string.media_forward_10))
            .setSlots(CommandButton.SLOT_FORWARD_SECONDARY)
            .build(),
        CommandButton.Builder(if (liked) CommandButton.ICON_THUMB_UP_FILLED else CommandButton.ICON_THUMB_UP_UNFILLED)
            .setSessionCommand(LIKE)
            .setDisplayName(getString(if (liked) R.string.remove_like else R.string.like))
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build(),
    )

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!playback.playsInBackground || !playback.isPlaying) {
            playback.closeForLater()
            stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        session?.release()
        session = null
        super.onDestroy()
    }

    private fun isCar(controller: MediaSession.ControllerInfo) =
        session?.run { isAutoCompanionController(controller) || isAutomotiveController(controller) } == true

    /** Any app can connect, but what somebody watches is only for the car and for the system. */
    private fun mayBrowse(browser: MediaSession.ControllerInfo) = isCar(browser) || browser.isTrusted

    private fun <T : Any> answer(browser: MediaSession.ControllerInfo, find: suspend () -> LibraryResult<T>): ListenableFuture<LibraryResult<T>> {
        if (!mayBrowse(browser)) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
        val result = SettableFuture.create<LibraryResult<T>>()
        scope.launch {
            try {
                result.set(find())
            } catch (e: CancellationException) {
                result.cancel(false)
                throw e
            } catch (_: Exception) {
                result.set(LibraryResult.ofError(SessionError.ERROR_IO))
            }
        }
        return result
    }

    private inner class Callback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?) =
            answer(browser) { LibraryResult.ofItem(tree.root, params) }

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String) =
            answer(browser) { tree.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE) }

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?,
        ) = answer(browser) { LibraryResult.ofItemList(tree.children(parentId).page(page, pageSize), params) }

        override fun onSearch(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?) =
            answer(browser) {
                session.notifySearchResultChanged(browser, query, tree.search(query, again = true).size, params)
                LibraryResult.ofVoid(params)
            }

        override fun onGetSearchResult(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, page: Int, pageSize: Int, params: LibraryParams?,
        ) = answer(browser) { LibraryResult.ofItemList(tree.search(query, again = false).page(page, pageSize), params) }

        /** Our own queue gets the video together with the list it is from, so there is nothing left for the session to set. */
        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaItemsWithStartPosition>()
            scope.launch {
                val chosen = mediaItems.getOrNull(startIndex) ?: mediaItems.firstOrNull()
                val plays = try {
                    chosen != null && tree.play(chosen)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
                if (isCar(controller)) playback.setAudioOnly(true)
                if (plays) result.set(MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs))
                else result.setException(UnsupportedOperationException("Nothing to play"))
            }
            return result
        }

        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): ConnectionResult =
            ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(
                    ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(LIKE).build(),
                )
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            val video = playback.state.value.video
            if (customCommand != LIKE || video == null) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            container.launch {
                val liked = reactions.rating(video.id).first() == true
                reactions.rate(video, if (liked) null else true)
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onPlaybackResumption(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaItemsWithStartPosition>()
            scope.launch {
                playback.restoreLastSession()
                val player = playback.player
                val item = player.currentMediaItem
                if (item == null) result.setException(UnsupportedOperationException("Nothing was playing"))
                else result.set(MediaItemsWithStartPosition(listOf(item), 0, player.currentPosition))
            }
            return result
        }
    }

    /** ExoPlayer knows two videos at most, so everything about the order is handed to our own queue. */
    private class QueuePlayer(private val playback: PlaybackController) : ForwardingPlayer(playback.player) {
        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
            .addAll(COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()

        override fun isCommandAvailable(command: Int) = availableCommands.contains(command)

        override fun seekToNext() = byUser { playback.next() }
        override fun seekToNextMediaItem() = byUser { playback.next() }
        override fun seekToPrevious() = byUser { playback.previous() }
        override fun seekToPreviousMediaItem() = byUser { playback.previous() }
        override fun play() = byUser { super.play() }

        private inline fun byUser(action: () -> Unit) {
            playback.userIsActive()
            action()
        }

        override fun prepare() = if (playback.state.value.error == null) super.prepare() else playback.retry()

        /** Comes when the notification is swiped away. */
        override fun stop() = playback.onNotificationDismissed()

        /** What the system wants to go on with is in the player already, see `onPlaybackResumption`. */
        override fun setMediaItems(mediaItems: List<MediaItem>) = Unit
        override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) = Unit
        override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) = Unit
    }

    private companion object {
        fun <T> List<T>.page(page: Int, size: Int): List<T> = drop((page.toLong() * size).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).take(size)

        val LIKE = SessionCommand("io.github.heartsantor.mytube.LIKE", Bundle.EMPTY)
    }
}
