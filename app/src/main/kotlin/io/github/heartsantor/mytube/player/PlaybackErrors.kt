package io.github.heartsantor.mytube.player

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import java.io.IOException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ContentNotSupportedException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException

/** Why a video could not be looked up. Some reasons can only be told apart by their text. */
internal fun Throwable.toPlaybackError(): PlaybackError = when (this) {
    is PlaybackException -> when (errorCode) {
        PlaybackException.ERROR_CODE_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        -> PlaybackError.NETWORK
        // With fresh links this is not about expired ones: YouTube does not want to send any more for now.
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> PlaybackError.BOT_CHECK
        in 4000..4999 -> PlaybackError.UNSUPPORTED
        else -> PlaybackError.UNKNOWN
    }
    is AgeRestrictedContentException -> PlaybackError.AGE_RESTRICTED
    is PrivateContentException -> PlaybackError.PRIVATE
    is PaidContentException -> if (says("members")) PlaybackError.MEMBERS_ONLY else PlaybackError.PAID
    is YoutubeMusicPremiumContentException -> PlaybackError.PAID
    is GeographicRestrictionException -> PlaybackError.NOT_IN_COUNTRY
    is SignInConfirmNotBotException, is ReCaptchaException -> PlaybackError.BOT_CHECK
    is ContentNotSupportedException -> PlaybackError.UNSUPPORTED
    is ContentNotAvailableException -> when {
        says("LIVE_STREAM_OFFLINE") -> PlaybackError.UPCOMING
        // Without an account, this is the answer for videos made for kids. Deleted ones get another text.
        says("UNPLAYABLE") && says("This video is not available") -> PlaybackError.KIDS
        else -> PlaybackError.UNAVAILABLE
    }
    is IOException -> PlaybackError.NETWORK
    else -> PlaybackError.UNKNOWN
}

private fun Throwable.says(text: String) = message.orEmpty().contains(text, ignoreCase = true)

/** What was being loaded. */
@OptIn(UnstableApi::class)
@get:OptIn(UnstableApi::class)
internal val PlaybackException.link: String? get() = (cause as? HttpDataSource.HttpDataSourceException)?.dataSpec?.uri?.toString()

/** With the other two the next video would fail as well. */
internal val PlaybackError.isOnlyThisVideo get() = this != PlaybackError.NETWORK && this != PlaybackError.BOT_CHECK
