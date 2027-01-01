package io.github.heartsantor.mytube.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.formatSpan
import java.util.concurrent.TimeUnit

/** One sign for it in the whole app. */
val IncognitoIcon: ImageVector get() = Icons.Filled.VisibilityOff

/**
 * A sign that is there only while nothing is saved. Pressing it tells what that means and can end it.
 *
 * @param sign gets what has to happen when it is pressed
 */
@Composable
fun WhileIncognito(sign: @Composable (onClick: () -> Unit) -> Unit) {
    val settings = LocalContainer.current.settings
    val on by settings.incognito.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    if (!on) return
    sign { open = true }
    if (open) {
        val limit = settings.current.incognitoMin
        val end = if (limit == 0) stringResource(R.string.incognito_ends) else stringResource(R.string.incognito_ends_after, formatSpan(TimeUnit.MINUTES.toMillis(limit.toLong())))
        ConfirmDialog(stringResource(R.string.incognito_on_about) + "\n\n" + end, stringResource(R.string.turn_off), { open = false }) {
            settings.incognito.value = false
        }
    }
}

/** For the bars on top of the pages. On a television the main menu has it, which is always there. */
@Composable
internal fun IncognitoMark(modifier: Modifier = Modifier) {
    if (LocalIsTv.current) return
    WhileIncognito { onClick ->
        IconButton(onClick, modifier) { Icon(IncognitoIcon, stringResource(R.string.incognito_on), tint = MaterialTheme.colorScheme.primary) }
    }
}
