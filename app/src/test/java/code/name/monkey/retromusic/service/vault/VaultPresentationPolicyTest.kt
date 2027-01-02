package code.name.monkey.retromusic.service.vault

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultPresentationPolicyTest {

    @Test
    fun bibliotecaPublicaSiemprePermiteMetadata() {
        assertTrue(VaultPresentationPolicy.allowRealMetadata(isVault = false, panoScrobbleOptIn = false))
        assertTrue(VaultPresentationPolicy.allowRealMetadata(isVault = false, panoScrobbleOptIn = true))
    }

    @Test
    fun vaultSinPermisoBloqueaMetadataReal() {
        assertFalse(VaultPresentationPolicy.allowRealMetadata(isVault = true, panoScrobbleOptIn = false))
    }

    @Test
    fun vaultConPermisoExplicitoPermiteMetadataReal() {
        assertTrue(VaultPresentationPolicy.allowRealMetadata(isVault = true, panoScrobbleOptIn = true))
    }
}
