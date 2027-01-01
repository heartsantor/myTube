package io.github.heartsantor.mytube

import android.app.PictureInPictureParams
import android.app.UiModeManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.heartsantor.mytube.data.settings.BackgroundMode
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.player.PlaybackService
import io.github.heartsantor.mytube.ui.AppRequest
import io.github.heartsantor.mytube.ui.AppRoot
import io.github.heartsantor.mytube.ui.theme.MyTubeTheme
import io.github.heartsantor.mytube.ui.theme.isDarkTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

class MainActivity : ComponentActivity() {
    private val container get() = App.container(this)
    private val player get() = container.playback.player

    private val requests = Channel<AppRequest>(Channel.BUFFERED)
    private val requestFlow = requests.receiveAsFlow()
    private var inPip by mutableStateOf(false)
    private var playerVisible by mutableStateOf(false)
    private var darkTheme = true
    private var mediaController: ListenableFuture<MediaController>? = null

    private val pipSupported by lazy {
        Build.VERSION.SDK_INT >= 26 && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    private val pipListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = updatePip()
        override fun onVideoSizeChanged(videoSize: VideoSize) = updatePip()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        styleSystemBars()
        super.onCreate(savedInstanceState)
        player.addListener(pipListener)
        if (savedInstanceState == null) handle(intent)

        val isTv = getSystemService(UiModeManager::class.java).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle()
            val dark = isDarkTheme(settings.theme)
            LaunchedEffect(dark, playerVisible) {
                darkTheme = dark
                styleSystemBars()
            }
            MyTubeTheme(settings.theme) {
                AppRoot(
                    container = container,
                    isTv = isTv,
                    inPip = inPip,
                    requests = requestFlow,
                    onPlayerVisible = {
                        playerVisible = it
                        // On a TV the picture is the point, so leaving it pauses.
                        if (isTv && !it) player.pause()
                        updatePip()
                    },
                    onEnterPip = if (pipSupported) ({ enterPip() }) else null,
                )
            }
        }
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
        when (intent.action) {
            ACTION_OPEN_PLAYER -> requests.trySend(AppRequest.ShowPlayer)
            Intent.ACTION_VIEW -> intent.dataString?.let(::openText)
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let(::openText)
            Intent.ACTION_SEARCH -> intent.getStringExtra("query")?.let { requests.trySend(AppRequest.Search(it)) }
        }
    }

    private fun openText(text: String) {
        val request = YouTubeIds.parse(text)?.let(AppRequest::OpenLink) ?: AppRequest.Search(text)
        requests.trySend(request)
    }

    override fun onStart() {
        super.onStart()
        container.playback.setInBackground(false)
        // Connecting starts the service, which then shows the notification and handles media keys.
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        mediaController = MediaController.Builder(this, token).buildAsync()
    }

    override fun onStop() {
        container.playback.saveProgress()
        val pipClosed = !isInPip() && inPip
        when {
            isInPip() -> Unit
            container.settings.current.backgroundMode == BackgroundMode.STOP || pipClosed -> player.pause()
            else -> container.playback.setInBackground(true)
        }
        mediaController?.let(MediaController::releaseFuture)
        mediaController = null
        super.onStop()
    }

    override fun onDestroy() {
        player.removeListener(pipListener)
        super.onDestroy()
    }

    // Picture in picture

    private fun isInPip() = Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode

    private fun wantsPip() = pipSupported && playerVisible && player.isPlaying &&
        !container.playback.state.value.audioOnly &&
        container.settings.current.backgroundMode == BackgroundMode.PICTURE_IN_PICTURE

    @RequiresApi(26)
    private fun pipParams(): PictureInPictureParams {
        val size = player.videoSize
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

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // From Android 12 on, the system does this by itself.
        if (Build.VERSION.SDK_INT < 31 && wantsPip()) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        // Closing the small window ends playback; enlarging it does not.
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) player.pause()
        inPip = isInPictureInPictureMode
    }

    companion object {
        const val ACTION_OPEN_PLAYER = "io.github.heartsantor.mytube.OPEN_PLAYER"
    }
}
