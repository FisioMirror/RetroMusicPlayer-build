package code.name.monkey.retromusic.service.djia

import android.app.Application
import android.content.Context
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.util.NvidiaAiKeyProvider
import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class CloudAiMetadataProviderTest {
    private lateinit var context: Context
    private lateinit var settings: AiProviderSettingsStore
    private lateinit var provider: CloudAiMetadataProvider

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(AiProviderSettingsStore.PREFERENCES, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("cloud_ai_credentials", Context.MODE_PRIVATE)
            .edit().clear().commit()
        settings = AiProviderSettingsStore(context)
        provider = CloudAiMetadataProvider(context, settings, AiProviderKeyStore(context))
    }

    @After
    fun tearDown() {
        context.getSharedPreferences(AiProviderSettingsStore.PREFERENCES, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("cloud_ai_credentials", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private fun song(id: Long = 7L) = Song(
        id = id,
        title = "Título",
        trackNumber = 1,
        year = 2024,
        duration = 180_000L,
        data = "/ruta/privada/cancion.mp3",
        dateModified = 0L,
        albumId = 3L,
        albumName = "Álbum",
        artistId = 4L,
        artistName = "Artista",
        composer = null,
        albumArtist = null
    )

    @Test
    fun requestsUseOfficialEndpointsAndNeverIncludeTheFilePath() {
        val expectations = mapOf(
            AiProviderId.GEMINI to "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent",
            AiProviderId.OPENROUTER to "https://openrouter.ai/api/v1/chat/completions",
            AiProviderId.HUGGING_FACE to "https://api-inference.huggingface.co/models/HuggingFaceH4/zephyr-7b-beta",
            AiProviderId.CLOUDFLARE to "https://api.cloudflare.com/client/v4/accounts/account-1/ai/run/@cf/meta/llama-3.1-8b-instruct"
        )
        for ((id, expectedUrl) in expectations) {
            val request = provider.buildRequest(
                id,
                id.defaultModel,
                "account-1",
                "test-key",
                song(),
                "Rock"
            )
            assertEquals(expectedUrl, request.url.toString())
            val body = Buffer()
            request.body!!.writeTo(body)
            assertFalse(body.readUtf8().contains("/ruta/privada"))
        }
    }

    @Test
    fun responseParsersCoverOfficialEnvelopeShapes() {
        assertEquals(
            "{\"title\":\"X\"}",
            provider.extractContent(
                AiProviderId.GEMINI,
                "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"{\\\"title\\\":\\\"X\\\"}\"}]}}]}"
            )
        )
        assertEquals(
            "{\"title\":\"X\"}",
            provider.extractContent(
                AiProviderId.OPENROUTER,
                "{\"choices\":[{\"message\":{\"content\":\"{\\\"title\\\":\\\"X\\\"}\"}}]}"
            )
        )
        assertEquals(
            "{\"title\":\"X\"}",
            provider.extractContent(
                AiProviderId.HUGGING_FACE,
                "[{\"generated_text\":\"{\\\"title\\\":\\\"X\\\"}\"}]"
            )
        )
        assertEquals(
            "{\"title\":\"X\"}",
            provider.extractContent(
                AiProviderId.CLOUDFLARE,
                "{\"result\":{\"response\":\"{\\\"title\\\":\\\"X\\\"}\"}}"
            )
        )
    }

    @Test
    fun vaultContentIsRejectedBeforeAnyNetworkRequest() = runBlocking {
        settings.configure(AiProviderId.OPENROUTER, "openrouter/auto:free", "")
        settings.setEnabled(true, consent = true)
        val vaultSong = song(VaultSong.syntheticIdFor(1L))

        val result = provider.suggest(vaultSong)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("baúl"))
    }

    @Test
    fun nvidiaFallbackRouteDoesNotRequireNvidiaKey() = runBlocking {
        settings.configure(AiProviderId.GEMINI, "gemini-2.0-flash", "")
        settings.setEnabled(true, consent = true)
        settings.select(AiProviderId.NVIDIA)

        assertFalse(provider.hasFallbackProviders())
        val result = provider.suggestFallback(song())

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("API key"))
    }

    @Test
    fun fallbackIgnoresProvidersWithoutConsent() = runBlocking {
        settings.configure(AiProviderId.GEMINI, "gemini-2.0-flash", "")
        settings.select(AiProviderId.NVIDIA)

        val result = provider.suggestFallback(song())

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("consentido"))
    }

    @Test
    fun cloudSelectionDoesNotRequireNvidiaKey() {
        val assistant = NvidiaAiMetadataAssistant(
            NvidiaAiKeyProvider(context),
            provider,
            context
        )
        settings.select(AiProviderId.OPENROUTER)
        assertFalse(assistant.requiresNvidiaKey())

        settings.select(AiProviderId.NVIDIA)
        assertTrue(assistant.requiresNvidiaKey())
    }
}
