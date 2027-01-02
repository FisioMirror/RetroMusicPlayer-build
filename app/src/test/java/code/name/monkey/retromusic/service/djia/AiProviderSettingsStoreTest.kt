package code.name.monkey.retromusic.service.djia

import android.app.Application
import android.content.Context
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
class AiProviderSettingsStoreTest {
    private lateinit var context: Context
    private lateinit var store: AiProviderSettingsStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(AiProviderSettingsStore.PREFERENCES, Context.MODE_PRIVATE)
            .edit().clear().commit()
        store = AiProviderSettingsStore(context)
    }

    @Test
    fun defaultsToNvidiaAndDisabled() {
        val settings = store.snapshot()

        assertEquals(AiProviderId.NVIDIA, settings.provider)
        assertFalse(settings.enabled)
        assertFalse(settings.consent)
    }

    @Test
    fun activationRequiresExplicitConsent() {
        store.select(AiProviderId.OPENROUTER)
        store.configure(AiProviderId.OPENROUTER, "openrouter/auto:free", "")
        store.setEnabled(true)

        assertFalse(store.snapshot().consent)
        assertTrue(store.snapshot().enabled)

        store.setEnabled(true, consent = true)
        assertTrue(store.snapshot().consent)
        assertEquals("openrouter/auto:free", store.snapshot().model)
    }

    @Test
    fun fallbackIncludesOnlyPreviouslyConsentedProviders() {
        store.configure(AiProviderId.GEMINI, "gemini-2.0-flash", "")
        store.setEnabled(true, consent = true)
        store.select(AiProviderId.OPENROUTER)
        store.configure(AiProviderId.OPENROUTER, "openrouter/auto:free", "")
        store.setEnabled(true, consent = true)

        assertEquals(listOf(AiProviderId.GEMINI), store.fallbackProviders())
        assertEquals("gemini-2.0-flash", store.settingsFor(AiProviderId.GEMINI).model)
    }

    @Test
    fun selectingAnotherProviderRevokesPreviousActivation() {
        store.configure(AiProviderId.GEMINI, "gemini-2.0-flash", "")
        store.setEnabled(true, consent = true)
        store.select(AiProviderId.CLOUDFLARE)

        assertFalse(store.snapshot().enabled)
        assertFalse(store.snapshot().consent)
        assertEquals(AiProviderId.CLOUDFLARE, store.snapshot().provider)
    }
}
