package io.github.heartsantor.mytube.player

import androidx.media3.common.PlaybackException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.ParsingException

class PlaybackErrorsTest {
    @Test
    fun `reasons that only the text tells apart`() {
        assertEquals(PlaybackError.MEMBERS_ONLY, PaidContentException("This video is only available for members of the channel").toPlaybackError())
        assertEquals(PlaybackError.PAID, PaidContentException("This video is a paid video").toPlaybackError())
        assertEquals(
            PlaybackError.UPCOMING,
            ContentNotAvailableException("Got error LIVE_STREAM_OFFLINE: \"This live event will begin in 3 hours.\"").toPlaybackError(),
        )
        assertEquals(
            PlaybackError.KIDS,
            ContentNotAvailableException("Got error UNPLAYABLE: \"This video is not available\"").toPlaybackError(),
        )
        assertEquals(
            PlaybackError.UNAVAILABLE,
            ContentNotAvailableException("Got error ERROR: \"This video has been removed by the uploader\"").toPlaybackError(),
        )
    }

    @Test
    fun `other reasons`() {
        assertEquals(PlaybackError.AGE_RESTRICTED, AgeRestrictedContentException("").toPlaybackError())
        assertEquals(PlaybackError.NETWORK, UnknownHostException().toPlaybackError())
        assertEquals(PlaybackError.UNKNOWN, ParsingException("").toPlaybackError())
    }

    @Test
    fun `errors of the player`() {
        fun error(code: Int) = PlaybackException(null, null, code).toPlaybackError()
        assertEquals(PlaybackError.NETWORK, error(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertEquals(PlaybackError.UNSUPPORTED, error(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))
        assertEquals(PlaybackError.BOT_CHECK, error(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertEquals(PlaybackError.UNKNOWN, error(PlaybackException.ERROR_CODE_UNSPECIFIED))
    }

    @Test
    fun `a queue goes on only if the next video has a chance`() {
        assertTrue(PlaybackError.PRIVATE.isOnlyThisVideo)
        assertTrue(PlaybackError.UNKNOWN.isOnlyThisVideo)
        assertFalse(PlaybackError.NETWORK.isOnlyThisVideo)
        assertFalse(PlaybackError.BOT_CHECK.isOnlyThisVideo)
    }
}
