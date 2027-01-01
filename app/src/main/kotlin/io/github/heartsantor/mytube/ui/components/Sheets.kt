package io.github.heartsantor.mytube.ui.components

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalIsTv

/**
 * A menu or a set of choices: slides up from the bottom on a touch screen, where the thumb is, and opens
 * in the middle on a television.
 *
 * @param scroll false when [content] brings its own scrolling list
 * @param page another value means that other rows have taken the place of the old ones
 */
@Composable
fun AppSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    scroll: Boolean = true,
    page: Any? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val body: @Composable ColumnScope.() -> Unit = {
        if (title != null) {
            Text(
                title,
                Modifier.padding(horizontal = 20.dp, vertical = 10.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(
            Modifier.weight(1f, fill = false)
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
            content = content,
        )
    }
    if (LocalIsTv.current) {
        Dialog(onDismiss) {
            Surface(
                Modifier.widthIn(max = 420.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                FocusKeeper(rememberFocusKeeperState(), page) { Column(Modifier.padding(vertical = 12.dp), content = body) }
            }
        }
        return
    }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var height by remember { mutableIntStateOf(0) }
    // A sheet that grows while it is still coming up would otherwise stop too low.
    LaunchedEffect(height) { if (height != 0) state.expand() }
    val activityBars = LocalActivity.current?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
    ModalBottomSheet(
        onDismiss,
        // A card with a small distance to the edges, above the gesture bar.
        Modifier.navigationBarsPadding().padding(horizontal = 8.dp).padding(bottom = 8.dp),
        sheetState = state,
        sheetMaxWidth = 480.dp,
        shape = RoundedCornerShape(12.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = { SheetHandle() },
        contentWindowInsets = { WindowInsets(0) },
        // The sheet has a window of its own, which has to show the same bars as the page below it.
        properties = ModalBottomSheetProperties(
            isAppearanceLightStatusBars = activityBars?.isAppearanceLightStatusBars ?: false,
            isAppearanceLightNavigationBars = activityBars?.isAppearanceLightNavigationBars ?: false,
        ),
    ) {
        HideBarsLikePage()
        Column(Modifier.onSizeChanged { height = it.height }, content = body)
    }
}

/** The title of a page inside a sheet, with the way back to the page before. */
@Composable
fun SheetPageTitle(title: String, onBack: () -> Unit) {
    val isTv = LocalIsTv.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        // A remote has a key for it.
        if (!isTv) RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onBack)
        Text(
            title,
            Modifier.padding(start = if (isTv) 16.dp else 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun HideBarsLikePage() {
    val page = LocalActivity.current?.window ?: return
    val view = LocalView.current
    DisposableEffect(page, view) {
        val hidden = ViewCompat.getRootWindowInsets(page.decorView)?.isVisible(WindowInsetsCompat.Type.statusBars()) == false
        val own = generateSequence(view.parent) { it.parent }.filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
        if (hidden && own != null) {
            val bars = WindowCompat.getInsetsController(own, own.decorView)
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { }
    }
}

@Composable
fun SheetHandle(modifier: Modifier = Modifier) {
    Box(modifier.padding(vertical = 8.dp), Alignment.Center) {
        Box(
            Modifier.size(width = 36.dp, height = 4.dp)
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), CircleShape),
        )
    }
}
