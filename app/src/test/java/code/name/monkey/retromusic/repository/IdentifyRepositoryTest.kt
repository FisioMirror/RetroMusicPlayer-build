package code.name.monkey.retromusic.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class IdentifyRepositoryTest {

    @Test
    fun identificacionSinContextoFallaCerrado() {
        assertTrue(isVaultIdentificationFile(null, File("public.mp3")))
    }

    @Test
    fun identificacionBloqueaRutaDelBaul() {
        val context = RuntimeEnvironment.getApplication()
        val file = File(context.filesDir, "vault/private.mp3")

        assertTrue(isVaultIdentificationFile(context, file))
    }

    @Test
    fun identificacionPermiteRutaPublica() {
        val context = RuntimeEnvironment.getApplication()
        val file = File(context.filesDir, "public.mp3")

        assertFalse(isVaultIdentificationFile(context, file))
    }
}
