package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NvidiaAiErrorMessagesTest {
    @Test
    fun httpDetailKeepsProviderCodeButHidesCredentialsAndUrls() {
        val detail = NvidiaAiErrorMessages.httpDetail(
            "{\"error\":{\"message\":\"invalid api_key=secret-token https://example.invalid\"}}"
        )

        assertTrue(detail.orEmpty().contains("[credencial oculta]"))
        assertTrue(detail.orEmpty().contains("[URL oculta]"))
        assertFalse(detail.orEmpty().contains("secret-token"))
        assertFalse(detail.orEmpty().contains("https://"))
    }

    @Test
    fun networkMessageDoesNotExposeRawExceptionText() {
        val message = NvidiaAiErrorMessages.networkMessage(
            IOException("https://user:password@example.invalid/private")
        )

        assertTrue(message.contains("IOException"))
        assertFalse(message.contains("user:password"))
        assertFalse(message.contains("example.invalid"))
    }

    @Test
    fun exceptionRetainsHttpStatusWithoutChangingMessageContract() {
        val error = NvidiaAiException("NVIDIA AI respondió HTTP 401", httpCode = 401)

        assertEquals(401, error.httpCode)
        assertEquals("NVIDIA AI respondió HTTP 401", error.message)
    }
}
