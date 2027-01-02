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

import android.app.Activity
import android.app.Application
import android.content.Context
import android.view.WindowManager
import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** F4/N12 — FLAG_SECURE automático para pistas del baúl (decisión y aplicación a la ventana). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class VaultScreenSecurityTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    private fun song(id: Long, title: String = "Tema", data: String = "/music/$id.mp3") = Song(
        id = id,
        title = title,
        trackNumber = 0,
        year = 0,
        duration = 1_000L,
        data = data,
        dateModified = 0L,
        albumId = 0L,
        albumName = "Álbum",
        artistId = 0L,
        artistName = "Artista",
        composer = null,
        albumArtist = null
    )

    private fun vaultSong() = VaultSong(
        vaultItemId = 7L,
        id = VaultSong.syntheticIdFor(7L),
        title = "Privado",
        blobPath = "/data/vault/7.vault",
        duration = 1_000L,
        dateModified = 0L,
        albumName = "Álbum",
        artistName = "Artista"
    )

    @Test
    fun shouldSecureOnlyForVaultTracks() {
        assertFalse(VaultScreenSecurity.shouldSecure(null, context))
        assertFalse(VaultScreenSecurity.shouldSecure(Song.emptySong, context))
        assertFalse(VaultScreenSecurity.shouldSecure(song(42L), context))
        assertTrue(VaultScreenSecurity.shouldSecure(vaultSong(), context))
        // Un Song cualquiera con id sintético del baúl también queda protegido.
        assertTrue(VaultScreenSecurity.shouldSecure(song(VaultSong.syntheticIdFor(2L)), context))
    }

    @Test
    fun shouldSecureDetectsVaultPathWhenParcelableTypeIsLost() {
        val path = File(context.filesDir, "vault/private.mp3").absolutePath

        assertTrue(VaultScreenSecurity.shouldSecure(song(42L, data = path), context))
    }

    @Test
    fun applySetsAndClearsFlagSecure() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val mask = WindowManager.LayoutParams.FLAG_SECURE

        VaultScreenSecurity.apply(activity, true)
        assertEquals(mask, activity.window.attributes.flags and mask)

        VaultScreenSecurity.apply(activity, false)
        assertEquals(0, activity.window.attributes.flags and mask)
    }

    @Test
    fun applyAcceptsNullActivity() {
        VaultScreenSecurity.apply(null, true)
    }
}
