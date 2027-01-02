/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.vault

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
class VaultSessionPreferencesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("vault_session_options", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("retro_scrobble_keys", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun defaultsSonDiscretosYConservanFavoritos() {
        val options = VaultSessionPreferences(context).options

        assertEquals(VaultSessionOptions(), options)
        assertTrue(options.showInLibrary)
        assertTrue(options.allowFavorites)
        assertFalse(options.showTitle)
        assertFalse(options.publicNotification)
    }

    @Test
    fun modeLegacyCompleteSeConservaAlLeerPorPrimeraVez() {
        context.getSharedPreferences("retro_scrobble_keys", Context.MODE_PRIVATE)
            .edit().putString("vault_notification_mode", "complete").commit()

        val options = VaultSessionPreferences(context).options

        assertTrue(options.showTitle)
        assertTrue(options.showArtist)
        assertTrue(options.showAlbum)
        assertTrue(options.showArtwork)
        assertTrue(options.publicNotification)
    }

    @Test
    fun opcionesPersonalizadasSePersisten() {
        val preferences = VaultSessionPreferences(context)
        val expected = VaultSessionOptions(
            showInLibrary = false,
            showInNotifications = false,
            showTitle = true,
            showArtist = false,
            showAlbum = true,
            showArtwork = false,
            publicNotification = false,
            allowFavorites = false
        )

        preferences.options = expected

        assertEquals(expected, VaultSessionPreferences(context).options)
    }
}
