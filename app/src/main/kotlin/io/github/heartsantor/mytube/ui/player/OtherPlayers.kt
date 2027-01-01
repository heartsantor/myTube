package io.github.heartsantor.mytube.ui.player

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.util.Log
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.PlaybackController
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Another app that can play a video from its address. */
internal class OtherPlayer(val name: String, val component: ComponentName)

@Composable
internal fun rememberOtherPlayers(video: Video?): List<OtherPlayer> {
    val context = LocalContext.current
    val players by produceState(emptyList<OtherPlayer>(), video?.url) {
        value = video?.let { withContext(Dispatchers.IO) { otherPlayers(context, it.url) } }.orEmpty()
    }
    return players
}

private fun otherPlayers(context: Context, url: String): List<OtherPlayer> {
    val manager = context.packageManager
    fun openers(address: String): List<ResolveInfo> = manager.queryIntentActivities(
        Intent(Intent.ACTION_VIEW, address.toUri()).addCategory(Intent.CATEGORY_BROWSABLE),
        // Otherwise Android only names the apps that links open in by themselves.
        PackageManager.MATCH_ALL,
    ).filter { it.activityInfo.exported }

    val found = openers(url).associateBy { it.activityInfo.packageName }
    return playersAmong(found.keys, openers("https://example.com").map { it.activityInfo.packageName }, context.packageName)
        .map { found.getValue(it) }
        .map { OtherPlayer(it.loadLabel(manager).toString(), ComponentName(it.activityInfo.packageName, it.activityInfo.name)) }
        .sortedBy { it.name.lowercase() }
}

/** An app that opens every page is a browser. */
internal fun playersAmong(openVideo: Collection<String>, openAnything: Collection<String>, own: String): List<String> =
    openVideo.filter { it != own && it !in openAnything }

/** Goes on in the other app at the same place. This one is quiet before that, so it does not stay as a small window either. */
internal fun OtherPlayer.open(context: Context, controller: PlaybackController) {
    val video = controller.state.value.video ?: return
    val startSec = if (video.isLive) 0 else controller.player.currentPosition / 1000
    controller.player.pause()
    val address = if (startSec > 0) "${video.url}&t=${startSec}s" else video.url
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, address.toUri()).setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Log.w("OtherPlayers", "$component is gone", e)
    } catch (e: SecurityException) {
        Log.w("OtherPlayers", "$component cannot be opened", e)
    }
}

@Composable
internal fun OtherPlayersPage(video: Video?, onChoose: (OtherPlayer) -> Unit) =
    rememberOtherPlayers(video).forEach { ChoiceRow(it.name, { onChoose(it) }, icon = Icons.Outlined.PlayCircle) }
