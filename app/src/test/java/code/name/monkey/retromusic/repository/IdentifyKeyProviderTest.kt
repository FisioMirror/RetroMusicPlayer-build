package code.name.monkey.retromusic.repository

import code.name.monkey.retromusic.util.IdentifyKeyProvider
import code.name.monkey.retromusic.util.IdentifyProvider
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class IdentifyKeyProviderTest {

    private lateinit var keys: IdentifyKeyProvider

    @Before
    fun setUp() {
        keys = IdentifyKeyProvider(RuntimeEnvironment.getApplication())
        keys.clear()
        keys.provider = IdentifyProvider.AUDD
        keys.auddToken = ""
        keys.auddAudioConsent = false
        keys.appKey = ""
        keys.userKey = ""
        keys.fallbackEnabled = false
    }

    @After
    fun tearDown() {
        keys.clear()
    }

    @Test
    fun fallbackRequiereOptInYCredenciales() {
        keys.auddToken = "token-de-prueba"
        keys.auddAudioConsent = true
        keys.appKey = "app-de-prueba"

        assertFalse(keys.canUseAuddAsFallback())
        assertFalse(keys.canUseAcoustidAsFallback())

        keys.fallbackEnabled = true

        assertTrue(keys.canUseAuddAsFallback())
        assertTrue(keys.canUseAcoustidAsFallback())
        assertTrue(keys.canUploadAudioForIdentification())
        assertTrue(keys.hasIdentificationConfiguration())
    }

    @Test
    fun fallbackAuddExigeConsentimientoDeSubida() {
        keys.provider = IdentifyProvider.ACOUSTID
        keys.appKey = "app-de-prueba"
        keys.auddToken = "token-de-prueba"
        keys.auddAudioConsent = false
        keys.fallbackEnabled = true

        assertTrue(keys.canIdentifyWithAcoustid())
        assertFalse(keys.canUseAuddAsFallback())
        assertFalse(keys.canUploadAudioForIdentification())
    }

    @Test
    fun seleccionPrincipalNoSePierdeAlActivarFallback() {
        keys.auddToken = "token-de-prueba"
        keys.auddAudioConsent = true
        keys.appKey = "app-de-prueba"
        keys.fallbackEnabled = true

        assertTrue(keys.canIdentifyWithAudd())
        assertFalse(keys.canIdentifyWithAcoustid())

        keys.provider = IdentifyProvider.ACOUSTID

        assertFalse(keys.canIdentifyWithAudd())
        assertTrue(keys.canIdentifyWithAcoustid())
        assertTrue(keys.canUseAuddAsFallback())
    }

    @Test
    fun configuracionPuedeVenirDelProveedorDeRespaldo() {
        keys.provider = IdentifyProvider.AUDD
        keys.auddToken = ""
        keys.appKey = "app-de-prueba"
        keys.fallbackEnabled = true

        assertFalse(keys.canIdentifyWithAudd())
        assertTrue(keys.canUseAcoustidAsFallback())
        assertTrue(keys.hasIdentificationConfiguration())
    }
}
