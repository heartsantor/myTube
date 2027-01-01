package io.github.heartsantor.mytube.ui.shorts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import io.github.heartsantor.mytube.ui.components.TonalButton

/** Comes when the time for today is used up. */
@Composable
internal fun ShortsBreakPage(model: ShortsViewModel, onBack: (() -> Unit)?) {
    val today by model.today.collectAsStateWithLifecycle()
    val known = today ?: return
    val limit = LocalContainer.current.shortsLimit
    val leave = onBack ?: LocalActions.current.back
    if (known.done) {
        return CalmPage(Icons.Outlined.SelfImprovement, stringResource(R.string.shorts_break_done), stringResource(R.string.shorts_break_done_text)) {
            if (onBack != null) PrimaryButton(stringResource(R.string.back), onBack, it)
        }
    }
    val minutes = (known.watchedMs / 60_000).toInt()
    CalmPage(
        Icons.Outlined.SelfImprovement, stringResource(R.string.shorts_break_title),
        pluralStringResource(R.plurals.shorts_break_text, minutes, minutes),
    ) {
        PrimaryButton(stringResource(R.string.shorts_break_done), { limit.finishToday(); leave() }, it)
        TonalButton(
            pluralStringResource(R.plurals.shorts_break_more, ShortsViewModel.MORE_MINUTES, ShortsViewModel.MORE_MINUTES),
            model::allowMoreTime,
        )
    }
}

/** The tab after Shorts have been switched off. */
@Composable
internal fun ShortsHiddenPage() {
    val container = LocalContainer.current
    CalmPage(Icons.Outlined.Bolt, stringResource(R.string.shorts_hidden), stringResource(R.string.shorts_hidden_text)) {
        PrimaryButton(stringResource(R.string.shorts_hidden_show), { container.launch { settings.update { it.copy(hideShortsIn = emptySet()) } } }, it)
    }
}

/** @param buttons get the modifier for the one that a remote reaches first */
@Composable
private fun CalmPage(icon: ImageVector, title: String, text: String, buttons: @Composable (first: Modifier) -> Unit) {
    val focus = remember { FocusRequester() }
    if (LocalIsTv.current) LaunchedEffect(title) { focus.request() }
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Column(
            Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(32.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(text, Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            buttons(Modifier.focusRequester(focus))
        }
    }
}
