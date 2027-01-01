package io.github.heartsantor.mytube.ui.components

import io.github.heartsantor.mytube.data.remote.BadAnswerException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException

class LoadFailedTest {
    @Test
    fun `only a missing connection is blamed on the connection`() {
        val problems = mapOf(
            UnknownHostException() to LoadProblem.OFFLINE,
            SocketTimeoutException() to LoadProblem.OFFLINE,
            ReCaptchaException("429", "") to LoadProblem.REFUSED,
            SignInConfirmNotBotException("") to LoadProblem.REFUSED,
            ContentNotAvailableException("gone") to LoadProblem.GONE,
            BadAnswerException("browse answered 500") to LoadProblem.OTHER,
            SerializationException() to LoadProblem.OTHER,
            ParsingException("") to LoadProblem.OTHER,
        )
        problems.forEach { (error, problem) -> assertEquals(error.toString(), problem, loadProblem(error)) }
    }
}
