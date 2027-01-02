/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** N14: el registro de salidas guarda solo host, propósito y contadores. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NetworkOutgoingLogTest {

    @Before
    fun setUp() {
        NetworkOutgoingLog.init(RuntimeEnvironment.getApplication())
        NetworkOutgoingLog.clear()
    }

    @Test
    fun agrupaPorHostYCuentaPermitidosYBloqueados() {
        NetworkOutgoingLog.recordHost("API.AUDD.IO", allowed = true)
        NetworkOutgoingLog.recordHost("api.audd.io", allowed = true)
        NetworkOutgoingLog.recordHost("api.audd.io", allowed = false)

        val entry = NetworkOutgoingLog.snapshot().single()
        assertEquals("api.audd.io", entry.host)
        assertEquals("Identificación de audio (AudD)", entry.purpose)
        assertEquals(2, entry.allowedCount)
        assertEquals(1, entry.blockedCount)
    }

    @Test
    fun clearVaciaElRegistro() {
        NetworkOutgoingLog.recordHost("api.acoustid.org", allowed = true)
        NetworkOutgoingLog.clear()
        assertTrue(NetworkOutgoingLog.snapshot().isEmpty())
    }

    @Test
    fun hostDesconocidoUsaPropositoGenerico() {
        assertEquals("Otro servicio", NetworkOutgoingLog.purposeFor("example.invalid"))
    }
}
