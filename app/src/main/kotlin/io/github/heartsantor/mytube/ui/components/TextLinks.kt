package io.github.heartsantor.mytube.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.core.net.toUri
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.LocalActions

/** Where a link in a text from YouTube leads. */
internal sealed interface TextLink {
    /** To another moment of the video that plays. */
    data class Jump(val positionMs: Long) : TextLink
    data class InApp(val link: YouTubeIds.Link) : TextLink
    data class Web(val url: String) : TextLink
}

internal fun textLink(url: String, videoId: String?): TextLink {
    val link = YouTubeIds.parse(url)
    return when {
        link is YouTubeIds.Link.Video && link.id == videoId -> TextLink.Jump(link.startSec * 1000)
        link == null || link is YouTubeIds.Link.Other -> TextLink.Web(url)
        else -> TextLink.InApp(link)
    }
}

@Composable
internal fun AnnotatedString.withLinkColor(): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    return remember(this, colors) {
        if (!hasLinkAnnotations(0, length)) return@remember this
        // Only a remote puts the focus on a link, and it has to be seen there.
        val style = TextLinkStyles(SpanStyle(colors.primary), focusedStyle = SpanStyle(colors.inverseOnSurface, background = colors.inverseSurface))
        mapAnnotations { range ->
            when (val link = range.item) {
                is LinkAnnotation.Url -> AnnotatedString.Range(LinkAnnotation.Url(link.url, style), range.start, range.end)
                else -> range
            }
        }
    }
}

/**
 * Opens the links in texts from YouTube. Most of them stay in the app.
 *
 * @param videoId the video whose moments a text can lead to
 * @param onOpen for example closes a sheet that would otherwise cover what opens
 */
@Composable
internal fun rememberTextLinks(videoId: () -> String? = { null }, onJump: (positionMs: Long) -> Unit = {}, onOpen: (TextLink) -> Unit = {}): UriHandler {
    val actions = LocalActions.current
    val context = LocalContext.current
    val system = LocalUriHandler.current
    val video by rememberUpdatedState(videoId)
    val jump by rememberUpdatedState(onJump)
    val open by rememberUpdatedState(onOpen)
    return remember(actions, context, system) {
        object : UriHandler {
            override fun openUri(uri: String) {
                val link = textLink(uri, video())
                open(link)
                when (link) {
                    is TextLink.Jump -> jump(link.positionMs)
                    is TextLink.InApp -> actions.openLink(link.link)
                    // A link without any app to open it is not worth a crash.
                    is TextLink.Web -> runCatching {
                        // This app answers links to YouTube itself, also those it has no page for.
                        val toBrowser = if (uri.toUri().host.orEmpty().endsWith("youtube.com")) browserIntent(context, uri) else null
                        if (toBrowser != null) context.startActivity(toBrowser) else system.openUri(uri)
                    }
                }
            }
        }
    }
}

/** Names the browser, because this app answers links to YouTube itself. */
fun browserIntent(context: Context, url: String): Intent? {
    val manager = context.packageManager
    val anyPage = Intent(Intent.ACTION_VIEW, "https://example.com".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    val browser = (listOfNotNull(manager.resolveActivity(anyPage, 0)) + manager.queryIntentActivities(anyPage, 0))
        .map { it.activityInfo.packageName }
        .firstOrNull { it != context.packageName && it != "android" } ?: return null
    return Intent(Intent.ACTION_VIEW, url.toUri()).setPackage(browser).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
