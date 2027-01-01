package io.github.heartsantor.mytube.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.CardShape
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import io.github.heartsantor.mytube.ui.components.TonalButton

/** How many of the addresses of YouTube open in this app. */
enum class OpenedLinks { ALL, SOME, NONE }

/** @param chosen for each address whether the user has given it to this app */
internal fun openedLinks(allowed: Boolean, chosen: List<Boolean>): OpenedLinks = when {
    !allowed || chosen.none { it } -> OpenedLinks.NONE
    chosen.all { it } -> OpenedLinks.ALL
    else -> OpenedLinks.SOME
}

/** Null where Android does not ask for it: before Android 12, and on televisions, which have no page for it. */
@Composable
fun rememberOpenedLinks(): OpenedLinks? {
    if (Build.VERSION.SDK_INT < 31 || LocalIsTv.current) return null
    val context = LocalContext.current
    var links by remember { mutableStateOf<OpenedLinks?>(null) }
    // It is changed outside of the app, so it is read again on the way back.
    LifecycleResumeEffect(context) {
        links = context.openedLinks()
        onPauseOrDispose { }
    }
    return links
}

@RequiresApi(31)
private fun Context.openedLinks(): OpenedLinks {
    val state = getSystemService(DomainVerificationManager::class.java)?.getDomainVerificationUserState(packageName) ?: return OpenedLinks.NONE
    return openedLinks(
        state.isLinkHandlingAllowed,
        state.hostToStateMap.values.map { it != DomainVerificationUserState.DOMAIN_STATE_NONE },
    )
}

@RequiresApi(31)
private fun Context.openLinkSettings() {
    val app = "package:$packageName".toUri()
    try {
        startActivity(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, app))
    } catch (_: ActivityNotFoundException) {
        // Some phones only have it behind the page about the app.
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
    }
}

@Composable
internal fun OpenLinksRow() {
    if (Build.VERSION.SDK_INT < 31) return
    val context = LocalContext.current
    val links = rememberOpenedLinks()
    SettingRow(
        stringResource(R.string.open_links),
        about = if (links == OpenedLinks.ALL) null else stringResource(R.string.open_links_about),
        value = when (links) {
            OpenedLinks.ALL -> stringResource(R.string.on)
            OpenedLinks.SOME -> stringResource(R.string.open_links_some)
            OpenedLinks.NONE -> stringResource(R.string.off)
            null -> ""
        },
    ) { context.openLinkSettings() }
}

/** Tells about the setting once. It goes away for good with either of the two: the permission or a no. */
@Composable
fun OpenLinksHint() {
    if (Build.VERSION.SDK_INT < 31) return
    val container = LocalContainer.current
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(CardShape).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.open_links_hint),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            stringResource(R.string.open_links_hint_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) {
            TonalButton(stringResource(R.string.open_links_no), { container.launch { settings.update { it.copy(linkHintClosed = true) } } })
            PrimaryButton(stringResource(R.string.open_links_allow), { context.openLinkSettings() })
        }
    }
}
