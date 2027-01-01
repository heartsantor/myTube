package io.github.heartsantor.mytube.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/** Android has no official name for it, but sends it on every version. */
private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"

/** Whether the volume of videos is turned all the way down. */
internal fun Context.volumeIsOff(): Flow<Boolean> = callbackFlow {
    val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    fun tell() = trySend(audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0)
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            tell()
        }
    }
    ContextCompat.registerReceiver(this@volumeIsOff, receiver, IntentFilter(VOLUME_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
    tell()
    awaitClose { unregisterReceiver(receiver) }
}.conflate().distinctUntilChanged()
