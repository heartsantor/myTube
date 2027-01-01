package io.github.heartsantor.mytube.player

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver

/** Starts playback for a headset key or the media controls of the system after the app was ended. */
@OptIn(UnstableApi::class)
class ResumeReceiver : MediaButtonReceiver() {
    /** Android ends an app that starts its service this way and then has nothing to play. */
    override fun shouldStartForegroundService(context: Context, intent: Intent) = SessionFile.of(context).isRecent
}
