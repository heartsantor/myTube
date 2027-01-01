package io.github.heartsantor.mytube.ui.player

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.fromHtml
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.TextLink
import io.github.heartsantor.mytube.ui.components.rememberTextLinks
import io.github.heartsantor.mytube.ui.components.textLink

/** The times in a text that lead to other moments of the video, in the order they are written. */
internal fun AnnotatedString.jumps(videoId: String?): List<Long> = getLinkAnnotations(0, length)
    .mapNotNull { range -> (range.item as? LinkAnnotation.Url)?.let { textLink(it.url, videoId) as? TextLink.Jump }?.positionMs }
    .distinct()

private val HASHTAG = Regex("""<a [^>]*/hashtag/[^>]*>(#[^<]+)</a>""")

/** What a description is mainly about: like YouTube, its first three hashtags. */
internal fun hashtags(descriptionHtml: String): List<String> =
    HASHTAG.findAll(descriptionHtml).map { it.groupValues[1] }.distinctBy(String::lowercase).take(3).toList()

/** Reading HTML takes a while, so this belongs on a background thread. Its links go through [LocalUriHandler]. */
internal fun htmlText(html: String): AnnotatedString = AnnotatedString.fromHtml(html)

/** Opens the links in texts about the video that plays. */
@Composable
internal fun rememberVideoLinks(onOtherVideo: () -> Unit): UriHandler {
    val playback = LocalContainer.current.playback
    return rememberTextLinks({ playback.state.value.video?.id }, playback.player::seekTo) { link ->
        if (link is TextLink.InApp && link.link is YouTubeIds.Link.Video) onOtherVideo()
    }
}

@Composable
internal fun rememberCopy(): (String) -> Unit {
    val context = LocalContext.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    return remember(context, messages, resources) {
        { text ->
            // Extremely long texts are refused by the system.
            val copied = runCatching { copy(context, text) }.isSuccess
            // Newer versions of Android confirm it themselves.
            if (!copied) messages.show(resources.getString(R.string.watch_copy_failed))
            else if (Build.VERSION.SDK_INT < 33) messages.show(resources.getString(R.string.watch_copied))
        }
    }
}

private fun copy(context: Context, text: String) =
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, text))
