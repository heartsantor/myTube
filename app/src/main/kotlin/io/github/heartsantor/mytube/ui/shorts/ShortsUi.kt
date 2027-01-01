package io.github.heartsantor.mytube.ui.shorts

import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties

/** What covers a part of the page. There is never more than one of these. */
internal enum class ShortsSheet { COMMENTS, DESCRIPTION, MENU }

/** Faster as long as a finger is held down, or until the end of the Short. */
internal enum class ShortsBoost { OFF, HELD, LOCKED }

/** What the page shows besides the Shorts themselves. */
@Stable
internal class ShortsUi {
    var sheet by mutableStateOf<ShortsSheet?>(null)

    /** Without texts and buttons. */
    var clear by mutableStateOf(false)

    var boost by mutableStateOf(ShortsBoost.OFF)

    /** Where the finger is on the progress line, -1 while there is none. */
    var scrubMs by mutableLongStateOf(-1)

    val scrubbing by derivedStateOf { scrubMs >= 0 }

    /** Comments and the description lie below the picture, which makes room for them. */
    val panel get() = sheet?.takeIf { it != ShortsSheet.MENU }
}

/** Where the focus of a remote can go. The keys for up and down only change the video while it is on the picture. */
@Stable
internal class ShortsFocus {
    val picture = FocusRequester()
    val buttons = FocusRequester()
    val channel = FocusRequester()
}

/** Returns false when that is not on the page at the moment. */
internal fun FocusRequester.request(): Boolean = runCatching { requestFocus() }.getOrDefault(false)

/** A group that up and down do not leave. Behind its ends the focus would jump to some other page. */
internal fun Modifier.verticalFocusGroup(): Modifier = focusProperties {
    onExit = { if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) cancelFocusChange() }
}.focusGroup()
