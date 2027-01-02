/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.service.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** C3 — Pruebas puras de SceneVolumePolicy (sin Android). */
class SceneVolumePolicyTest {

    @Test
    fun factorCuandoDesactivadoEsUno() {
        assertEquals(1.0f, SceneVolumePolicy.factorWhenDisabled(), 0.001f)
    }

    @Test
    fun configDeshabilitadoIgnoraLaEscenaYDevuelveUno() {
        // Aunque el detector entregue VOICE con confianza alta, con C3 apagado no se atenúa.
        val config = SceneConfig(enabled = false)
        val (factor, escena) = SceneVolumePolicy.volumeFactorFor(
            AudioScene.VOICE, AudioScene.MUSIC, 1.0f, config
        )
        assertEquals(1.0f, factor, 0.001f)
        assertEquals(AudioScene.MUSIC, escena)
    }

    @Test
    fun pisoMinimoRespetoSiempre() {
        val config = SceneConfig(
            enabled = true,
            volumeMappings = mapOf(
                AudioScene.STREET_NOISE to VolumeMapping(AudioScene.STREET_NOISE, 0.05f, 1200)
            )
        )
        val (factor, _) = SceneVolumePolicy.volumeFactorFor(
            AudioScene.STREET_NOISE, AudioScene.SILENCE, 1.0f, config
        )
        assertTrue(factor >= SceneVolumePolicy.MIN_VOLUME_FACTOR)
    }

    @Test
    fun silencioVolumenNormal() {
        val config = SceneConfig(enabled = true)
        val (factor, _) = SceneVolumePolicy.volumeFactorFor(
            AudioScene.SILENCE, AudioScene.SILENCE, 1.0f, config
        )
        assertEquals(1.0f, factor, 0.001f)
    }

    @Test
    fun vozAtenua() {
        val config = SceneConfig(enabled = true)
        val (factor, _) = SceneVolumePolicy.volumeFactorFor(
            AudioScene.VOICE, AudioScene.SILENCE, 1.0f, config
        )
        assertEquals(0.70f, factor, 0.001f)
    }

    @Test
    fun musicaAtenuaMas() {
        val config = SceneConfig(enabled = true)
        val (factor, _) = SceneVolumePolicy.volumeFactorFor(
            AudioScene.MUSIC, AudioScene.SILENCE, 1.0f, config
        )
        assertEquals(0.60f, factor, 0.001f)
    }

    @Test
    fun histereseConfianzaBajaMantieneEscenaPrevia() {
        val config = SceneConfig(enabled = true, minConfidence = 0.8f)
        // Confianza 0.5 < 0.8 → mantener escena previa (MUSIC = 0.60f)
        val (factor, escena) = SceneVolumePolicy.volumeFactorFor(
            AudioScene.VOICE, AudioScene.MUSIC, 0.5f, config
        )
        assertEquals(AudioScene.MUSIC, escena)
        assertEquals(0.60f, factor, 0.001f)
    }

    @Test
    fun confianzaAlcanzadaCambiaEscena() {
        val config = SceneConfig(enabled = true, minConfidence = 0.5f)
        // Confianza 0.9 >= 0.5 → aceptar escena nueva (VOICE = 0.70f)
        val (factor, escena) = SceneVolumePolicy.volumeFactorFor(
            AudioScene.VOICE, AudioScene.MUSIC, 0.9f, config
        )
        assertEquals(AudioScene.VOICE, escena)
        assertEquals(0.70f, factor, 0.001f)
    }

    @Test
    fun escenaDesconocidaMantieneVolumenNormal() {
        val config = SceneConfig(enabled = true)
        val (factor, _) = SceneVolumePolicy.volumeFactorFor(
            AudioScene.UNKNOWN, AudioScene.SILENCE, 1.0f, config
        )
        assertEquals(1.0f, factor, 0.001f)
    }
}
