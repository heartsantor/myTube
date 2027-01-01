package io.github.heartsantor.mytube.ui.components

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.BadAnswerException
import io.github.heartsantor.mytube.ui.LocalContainer
import java.io.IOException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException

/** Why something from YouTube did not load, as far as it makes a difference for what to do about it. */
enum class LoadProblem(@StringRes val text: Int, val icon: ImageVector? = null) {
    OFFLINE(R.string.problem_offline, Icons.Outlined.CloudOff),

    /** YouTube does not want to answer any more for now. Only waiting helps. */
    REFUSED(R.string.problem_refused, Icons.Outlined.HourglassEmpty),
    GONE(R.string.problem_gone),
    OTHER(R.string.problem_other),
}

fun loadProblem(error: Throwable?): LoadProblem = when (error) {
    is ReCaptchaException, is SignInConfirmNotBotException -> LoadProblem.REFUSED
    is ContentNotAvailableException -> LoadProblem.GONE
    is BadAnswerException -> LoadProblem.OTHER
    is IOException -> LoadProblem.OFFLINE
    else -> LoadProblem.OTHER
}

/**
 * Takes the place of what did not load: says why, with the button that helps. Without a connection it tries again by
 * itself as soon as there is one.
 *
 * @param onLeave where to go from a page that does not exist
 */
@Composable
fun LoadFailed(error: Throwable, onRetry: () -> Unit, onLeave: (() -> Unit)? = null) {
    val problem = loadProblem(error)
    if (problem == LoadProblem.OFFLINE) RetryWhenConnected(error, onRetry)
    val text = stringResource(problem.text)
    when {
        problem != LoadProblem.GONE -> MessageBox(problem.icon, text, stringResource(R.string.try_again), onRetry)
        onLeave != null -> MessageBox(text, stringResource(R.string.go_back), onLeave)
        else -> MessageBox(text)
    }
}

@Composable
fun RetryWhenConnected(error: Throwable, onRetry: () -> Unit) {
    val network = LocalContainer.current.network
    val retry by rememberUpdatedState(onRetry)
    LaunchedEffect(error) {
        network.awaitNewConnection()
        retry()
    }
}
