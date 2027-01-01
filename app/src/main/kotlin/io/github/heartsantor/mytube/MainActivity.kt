package io.github.heartsantor.mytube

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.UiModeManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.heartsantor.mytube.data.settings.BackgroundMode
import io.github.heartsantor.mytube.data.settings.ThemeMode
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.notify.Notifier
import io.github.heartsantor.mytube.player.PlaybackService
import io.github.heartsantor.mytube.ui.AppRequest
import io.github.heartsantor.mytube.ui.AppRoot
import io.github.heartsantor.mytube.ui.HideFromRecents
import io.github.heartsantor.mytube.ui.LockScreen
import io.github.heartsantor.mytube.ui.NotificationsRoute
import io.github.heartsantor.mytube.ui.theme.MyTubeTheme
import io.github.heartsantor.mytube.ui.theme.isDarkTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container get() = App.container(this)
    private val playback get() = container.playback
    private val isTv by lazy { getSystemService(UiModeManager::class.java).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION }

    private val requests = Channel<AppRequest>(Channel.BUFFERED)
    private val requestFlow = requests.receiveAsFlow()
    private var inPip by mutableStateOf(false)
    private var playerVisible by mutableStateOf(false)
    private var darkTheme = true

    /** Somebody who chooses a file, or where to send a link, has not left the app. */
    private var awaitsAnswer = false

    private val pipSupported by lazy {
        Build.VERSION.SDK_INT >= 26 && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    private val pipListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_VIDEO_SIZE_CHANGED)) updatePip()
        }
    }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppLanguage.localized(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        styleSystemBars()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                playback.state.map { it.video != null }.distinctUntilChanged().collectLatest { if (it) stayConnected() }
            }
        }

        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle()
            val dark = isDarkTheme(settings.theme)
            LaunchedEffect(settings.theme) { rememberTheme(settings.theme) }
            LaunchedEffect(Unit) {
                withFrameNanos { }
                playback.warmUp()
            }
            LaunchedEffect(dark, playerVisible) {
                darkTheme = dark
                styleSystemBars()
            }
            HideFromRecents(settings.appLockMin != null)
            val lock = container.appLock
            // After a start there is nothing behind the lock that could be seen for a moment.
            var opened by remember { mutableStateOf(!lock.isLocked) }
            if (!lock.isLocked) opened = true
            // The small window of a video goes on, and asks once it is enlarged.
            if (lock.isLocked && !inPip) MyTubeTheme(settings.theme) { LockScreen(lock::unlock) }
            if (opened) MyTubeTheme(settings.theme) {
                // On the way back the page would be there before the lock.
                Box(Modifier.drawWithContent { if (!lock.isLocked || inPip) drawContent() }) {
                    AppRoot(
                        container = container,
                        isTv = isTv,
                        inPip = inPip,
                        requests = remember { requestFlow.onEach { snapshotFlow { lock.isLocked }.first { !it } } },
                        onPlayerVisible = {
                            playerVisible = it
                            if (it) playback.loadWaiting()
                            // On a TV the picture is the point, so leaving it pauses.
                            if (isTv && !it) playback.playerOrNull()?.pause()
                            updateVideoSize()
                            updatePip()
                        },
                        onEnterPip = if (pipSupported) ({ enterPip() }) else null,
                    )
                }
            }
        }
    }

    /** The system draws the start screen before the app runs, so it has to know the theme. */
    private fun rememberTheme(theme: ThemeMode) {
        if (Build.VERSION.SDK_INT < 31) return
        getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (theme) {
                ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                ThemeMode.DARK, ThemeMode.BLACK -> UiModeManager.MODE_NIGHT_YES
            },
        )
    }

    /** The system asks the lambdas again after changes such as picture in picture, so they must read the fields. */
    private fun styleSystemBars() {
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(
            // The status bar lies on the black area of the player.
            statusBarStyle = SystemBarStyle.auto(clear, clear) { darkTheme || playerVisible },
            navigationBarStyle = SystemBarStyle.auto(clear, clear) { darkTheme },
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        intent.getStringExtra(Notifier.EXTRA_TAG)?.let(container.notifier::dismiss)
        Shortcut.from(intent)?.let { requests.trySend(AppRequest.Open(it.route)) }
        when (intent.action) {
            ACTION_OPEN_PLAYER -> requests.trySend(AppRequest.ShowPlayer)
            ACTION_OPEN_NOTIFICATIONS -> requests.trySend(AppRequest.Open(NotificationsRoute))
            Intent.ACTION_VIEW -> intent.dataString?.let(::openText)
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { openText(it, shared = true) }
            Intent.ACTION_SEARCH, MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> intent.getStringExtra("query")?.let { requests.trySend(AppRequest.Search(it)) }
        }
    }

    private fun openText(text: String, shared: Boolean = false) {
        val link = YouTubeIds.parse(text)
        requests.trySend(
            when {
                link == null -> AppRequest.Search(text)
                shared && link is YouTubeIds.Link.Video && !container.settings.current.playShared -> AppRequest.Share(link)
                else -> AppRequest.OpenLink(link)
            },
        )
    }

    override fun onStart() {
        super.onStart()
        container.appLock.returned()
        container.incognitoEnd.check()
        playback.setInBackground(false)
        // While nobody was looking, the notification may have been swiped away, and the video with it.
        if (playerVisible) playback.loadWaiting()
    }

    override fun onResume() {
        super.onResume()
        if (!awaitsAnswer) return
        awaitsAnswer = false
        updatePip()
    }

    override fun onStop() {
        playback.saveProgress()
        // The small window also stops when the screen turns off; its sound goes on.
        if (!isInPip()) pauseInBackground()
        playback.setInBackground(true)
        if (!isChangingConfigurations) container.appLock.left()
        super.onStop()
    }

    /** Nothing can be seen any more. The sound goes on for those who want that, with a notification to end it. */
    private fun pauseInBackground() {
        // On a TV the picture is the point, and sound from nowhere would only confuse.
        val goesOn = playback.playsInBackground && (!isTv || playback.state.value.audioOnly)
        if (!goesOn) playback.playerOrNull()?.pause()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        playback.userIsActive()
        container.incognitoEnd.userIsActive()
    }

    /**
     * Connecting starts the service, which shows the notification and handles media keys. That is only needed
     * once there is something to play.
     */
    private suspend fun stayConnected() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        // It is let go a while after the activity is gone, so it must not belong to it.
        val controller = MediaController.Builder(applicationContext, token).buildAsync()
        val player = playback.player
        player.addListener(pipListener)
        try {
            // Somebody who only listens does not want a small window without a picture.
            combine(playback.state.map { it.audioOnly }, container.settings.settings.map { it.backgroundMode }, ::Pair)
                .distinctUntilChanged().collect { updatePip() }
        } finally {
            player.removeListener(pipListener)
            MediaController.releaseFuture(controller)
        }
    }

    private fun updateVideoSize() = playback.setVideoSizeLimit(if (playerVisible && !inPip) null else SMALL_PLAYER_LINES)

    // Picture in picture

    private fun isInPip() = Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode

    private fun wantsPip() = pipSupported && playback.isPlaying && !awaitsAnswer && !container.appLock.isLocked &&
        !playback.state.value.audioOnly &&
        container.settings.current.backgroundMode == BackgroundMode.PICTURE_IN_PICTURE

    @RequiresApi(26)
    private fun pipParams(): PictureInPictureParams {
        val size = playback.playerOrNull()?.videoSize ?: VideoSize.UNKNOWN
        val ratio = if (size.width > 0 && size.height > 0) size.width.toFloat() / size.height else 16f / 9f
        return PictureInPictureParams.Builder()
            // Android refuses anything narrower or wider than this.
            .setAspectRatio(Rational((ratio.coerceIn(0.42f, 2.39f) * 1000).toInt(), 1000))
            .apply { if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(wantsPip()) }
            .build()
    }

    private fun updatePip() {
        if (pipSupported && Build.VERSION.SDK_INT >= 31) setPictureInPictureParams(pipParams())
    }

    private fun enterPip() {
        if (pipSupported && Build.VERSION.SDK_INT >= 26) enterPictureInPictureMode(pipParams())
    }

    /** Every other page is opened through this one, whether it gives an answer or not. */
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        if (requestCode >= 0 || intent.action == Intent.ACTION_CHOOSER) {
            awaitsAnswer = true
            updatePip()
        }
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // From Android 12 on, the system does this by itself.
        if (Build.VERSION.SDK_INT < 31 && wantsPip()) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        // It was closed and not enlarged. Depending on the version of Android, onStop has come before this.
        val isClosed = !isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED
        if (isClosed) pauseInBackground()
        // Somebody with the small window open is in another app.
        if (isInPictureInPictureMode) container.appLock.left() else if (!isClosed) container.appLock.returned()
        inPip = isInPictureInPictureMode
        updateVideoSize()
    }

    companion object {
        const val ACTION_OPEN_PLAYER = "io.github.heartsantor.mytube.OPEN_PLAYER"
        const val ACTION_OPEN_NOTIFICATIONS = "io.github.heartsantor.mytube.OPEN_NOTIFICATIONS"

        /** For places outside of the app. Two of them differ by their action or their address, never by an extra alone. */
        fun opening(context: Context, intent: Intent): PendingIntent = PendingIntent.getActivity(
            context, 0,
            intent.setClass(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** More cannot be seen in the small player. */
        private const val SMALL_PLAYER_LINES = 360
    }
}
