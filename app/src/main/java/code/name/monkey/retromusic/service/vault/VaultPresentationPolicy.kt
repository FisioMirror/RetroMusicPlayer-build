package code.name.monkey.retromusic.service.vault

object VaultPresentationPolicy {
    fun allowRealMetadata(isVault: Boolean, panoScrobbleOptIn: Boolean): Boolean =
        !isVault || panoScrobbleOptIn
}
