package code.name.monkey.retromusic.network.spotify

import android.app.Application
import code.name.monkey.retromusic.network.transfer.ConnectorOAuthErrorMessages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SpotifyOAuthServiceTest {

    private val context = RuntimeEnvironment.getApplication()
    private val service = SpotifyOAuthService(context)

    @Test
    fun `provider error keeps useful code but hides credentials and URLs`() {
        val detail = service.providerErrorDetail(
            "{\"error\":\"invalid_grant\",\"error_description\":\"https://example.invalid code=secret-token\"}"
        )

        assertTrue(detail.orEmpty().contains("[URL oculta]"))
        assertTrue(detail.orEmpty().contains("[credencial oculta]"))
        assertFalse(detail.orEmpty().contains("secret-token"))
        assertFalse(detail.orEmpty().contains("https://"))
    }

    @Test
    fun `network errors are classified without raw exception message`() {
        val message = ConnectorOAuthErrorMessages.describe(
            context,
            IOException("https://user:password@example.invalid/private")
        )

        assertTrue(message.contains("IOException"))
        assertFalse(message.contains("user:password"))
        assertFalse(message.contains("example.invalid"))
    }

    @Test
    fun `spotify http exception preserves status code`() {
        val error = SpotifyOAuthException("Spotify devolvió HTTP 400", httpCode = 400)

        assertEquals(400, error.httpCode)
        assertEquals("Spotify devolvió HTTP 400", error.message)
    }
}
