package io.github.heartsantor.mytube.ui.channel

import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.LoadFailed
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.components.rememberTextLinks
import io.github.heartsantor.mytube.ui.components.shareLink
import io.github.heartsantor.mytube.ui.components.withLinkColor
import io.github.heartsantor.mytube.ui.counted
import io.github.heartsantor.mytube.ui.formatDate

/** What the channel tells about itself. The text is here at once, the rest is asked for when the sheet opens. */
@Composable
fun AboutSheet(content: ChannelContent, onDismiss: () -> Unit) {
    val details = content.details
    val state by content.about.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val links = rememberTextLinks { onDismiss() }
    LaunchedEffect(content) { content.loadAbout() }

    AppSheet(onDismiss, details.channel.name) {
        if (details.description.isNotBlank()) {
            CompositionLocalProvider(LocalUriHandler provides links) { Description(details.description) }
        }
        val about = state.about
        val shownLinks = about?.links?.ifEmpty { null } ?: listOfNotNull(details.link)
        if (shownLinks.isNotEmpty()) {
            Heading(R.string.channel_page_links)
            shownLinks.forEach { link ->
                ChoiceRow(
                    link.title,
                    { links.openUri(link.url) },
                    icon = Icons.Filled.Link,
                    detail = remember(link) { shortAddress(link.url) }.takeIf { it != link.title },
                )
            }
        }
        Heading(R.string.channel_page_more_info)
        details.handle?.let { Fact(Icons.Filled.AlternateEmail, it.removePrefix("@")) }
        channelCounts(details).takeIf(String::isNotEmpty)?.let { Fact(Icons.Outlined.Group, it) }
        about?.views?.takeIf { it >= 0 }?.let { Fact(Icons.Outlined.Visibility, counted(R.plurals.views, it)) }
        about?.joinedAt?.let { at -> Fact(Icons.Outlined.CalendarMonth, stringResource(R.string.channel_page_joined, remember(at) { formatDate(at) })) }
        about?.country?.let { Fact(Icons.Outlined.Public, it) }
        when {
            state.isLoading -> LoadingBox()
            else -> state.error?.let { LoadFailed(it, content::loadAbout) }
        }
        if (!LocalIsTv.current) {
            ChoiceRow(
                stringResource(R.string.share),
                {
                    onDismiss()
                    shareLink(context, details.channel.name, YouTubeIds.channelUrl(details.channel.id))
                },
                icon = Icons.Outlined.Share,
            )
        }
    }
}

@Composable
private fun Description(text: String) {
    val parts = remember(text) { text.split(Regex("\\n\\s*\\n")).filter(String::isNotBlank).map { withLinks(it.trim()) } }
    val paragraphs = @Composable { Column(Modifier.padding(horizontal = 8.dp)) { parts.forEach { Paragraph(it) } } }
    // Selecting needs a finger, and would take the focus from the single paragraphs.
    if (LocalIsTv.current) paragraphs() else SelectionContainer { paragraphs() }
}

/** A remote moves from one focusable thing to the next, so a long text needs steps to be read. */
@Composable
private fun Paragraph(text: AnnotatedString) {
    val interaction = remember { MutableInteractionSource() }
    // Links take the focus themselves.
    val isStep = LocalIsTv.current && !text.hasLinkAnnotations(0, text.length)
    Text(
        text.withLinkColor(),
        Modifier.focusFrame(interaction, RoundedCornerShape(8.dp)).focusable(isStep, interaction).padding(horizontal = 8.dp, vertical = 6.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun Heading(text: Int) = Text(
    stringResource(text),
    Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun Fact(icon: ImageVector, text: String) {
    Row(
        Modifier.heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 4.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}
