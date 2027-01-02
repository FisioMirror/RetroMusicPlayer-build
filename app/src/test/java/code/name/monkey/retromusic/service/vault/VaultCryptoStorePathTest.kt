/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package code.name.monkey.retromusic.service.vault

import android.app.Application
import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class VaultCryptoStorePathTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun vaultPathDetectsMissingBlobAndIgnoresPublicPath() {
        val missingVaultBlob = File(context.filesDir, "vault/missing.vault")
        val publicAudio = File(context.filesDir, "public.mp3")

        assertTrue(VaultCryptoStore.isVaultPath(context, missingVaultBlob.absolutePath))
        assertFalse(VaultCryptoStore.isVaultPath(context, publicAudio.absolutePath))
        assertFalse(VaultCryptoStore.isVaultPath(context, null))
    }

    @Test
    fun clearPlaybackCacheRemovesStalePlaintextCopiesOnly() {
        val dir = File(context.cacheDir, "vault-playback").apply { mkdirs() }
        val staleCopy = File(dir, "vault-123.playback").apply { writeText("plaintext") }
        val sibling = File(context.cacheDir, "unrelated.tmp").apply { writeText("keep") }
        assertTrue(staleCopy.exists())

        VaultCryptoStore.clearPlaybackCache(context)

        assertFalse(staleCopy.exists())
        assertTrue(sibling.exists())
        assertTrue(dir.isDirectory)

        // Llamar de nuevo sin directorio o vacío no debe fallar.
        VaultCryptoStore.clearPlaybackCache(context)
        dir.delete()
        VaultCryptoStore.clearPlaybackCache(context)
    }
}
