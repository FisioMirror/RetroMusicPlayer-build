package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DJ-B4 — Pruebas puras de [EnergyBpmAntiFatigue.pick()].
 *
 * Sin imports de Android: ejecuta en JVM con JUnit 4.
 */
class EnergyBpmAntiFatigueTest {

    private fun tf(songId: Long, bpm: Int = 120, energy: Float = 0.5f) =
        EnergyBpmAntiFatigue.TrackFeatures(songId = songId, bpm = bpm, energy = energy)

    // ---------- primera canción ----------

    @Test
    fun pick_sinCancionActual_devuelvePrimeraValida() {
        val candidates = listOf(tf(1, 120, 0.5f), tf(2, 140, 0.8f))
        val pick = EnergyBpmAntiFatigue.pick(candidates, current = null)

        assertEquals("primera canción", 1L, pick.songId)
        assertTrue("motivo menciona primera", pick.reason.contains("primera"))
    }

    @Test
    fun pick_candidatosVacios_devuelvePickVacioSinLanzar() {
        val pick = EnergyBpmAntiFatigue.pick(emptyList(), current = tf(1))
        assertEquals("songId -1", -1L, pick.songId)
        assertEquals("deltas cero", 0f, pick.energyDelta, 0.001f)
        assertEquals("deltas cero", 0, pick.bpmDelta)
    }

    // ---------- salto mínimo de energía ----------

    @Test
    fun pick_energiaMuyCercana_noEsCambioReal() {
        val current = tf(1, 120, 0.5f)
        val candidates = listOf(
            tf(2, 120, 0.51f), // energía casi igual (0.01 < 0.15 umbral)
            tf(3, 130, 0.7f)   // energía diferente (0.2 >= 0.15)
        )
        val pick = EnergyBpmAntiFatigue.pick(candidates, current = current)

        assertEquals("elige la de energía diferente", 3L, pick.songId)
    }

    @Test
    fun pick_umbralEnergiaNoCumplido_fallbackACercano() {
        val current = tf(1, 120, 0.5f)
        val candidates = listOf(
            tf(2, 120, 0.51f), // energía 0.01 (umbral 0.15)
            tf(3, 120, 0.52f)  // energía 0.02 (umbral 0.15)
        )
        val pick = EnergyBpmAntiFatigue.pick(candidates, current = current)

        // Nadie cumple el salto mínimo: fallback al más cercano.
        assertTrue("fallback devuelve una candidata", pick.songId == 2L || pick.songId == 3L)
    }

    // ---------- salto mínimo de BPM ----------

    @Test
    fun pick_bpmMuyCercano_noEsCambioReal() {
        val current = tf(1, 120, 0.5f)
        val candidates = listOf(
            tf(2, 125, 0.5f), // BPM +5 (umbral 20)
            tf(3, 150, 0.5f)  // BPM +30 (umbral 20)
        )
        val pick = EnergyBpmAntiFatigue.pick(candidates, current = current)

        assertEquals("elige el de BPM diferente", 3L, pick.songId)
    }

    // ---------- tope máximo de salto ----------

    @Test
    fun pick_saltoBpmExcedeMax_noSeSelecciona() {
        val current = tf(1, 120, 0.5f)
        val config = EnergyBpmAntiFatigue.Config(maxBpmDelta = 20)
        val candidates = listOf(
            tf(2, 130, 0.5f), // BPM +10 (dentro de 20)
            tf(3, 160, 0.5f)  // BPM +40 (fuera de 20)
        )
        val pick = EnergyBpmAntiFatigue.pick(candidates, current = current, config = config)

        assertEquals("respeta tope máximo BPM: no elige 160", 2L, pick.songId)
    }

    @Test
    fun pick_saltoEnergiaExcedeMax_noSeSelecciona() {
        val current = tf(1, 120, 0.5f)
        val config = EnergyBpmAntiFatigue.Config(maxEnergyDelta = 0.2f)
        val candidates = listOf(
            tf(2, 120, 0.6f), // energía +0.1 (dentro de 0.2)
            tf(3, 120, 0.9f)  // energía +0.4 (fuera de 0.2)
        )
        val pick = EnergyBpmAntiFatigue.pick(candidates, current = current, config = config)

        assertEquals("respeta tope máximo energía: no elige 0.9", 2L, pick.songId)
    }

    // ---------- campos desconocidos ----------

    @Test
    fun pick_bpmDesconocido_noExcluye() {
        val current = tf(1, 120, 0.5f)
        val candidates = listOf(
            tf(2, -1, 0.8f), // BPM desconocido, energía diferente
            tf(3, 120, 0.5f) // BPM igual, energía igual
        )
        val pick = EnergyBpmAntiFatigue.pick(candidates, current = current)

        assertEquals("elige el de energía diferente aunque BPM sea desconocido", 2L, pick.songId)
    }

    @Test
    fun pick_energiaDesconocida_noExcluye() {
        val current = tf(1, 120, -1f) // energía desconocida
        val candidates = listOf(
            tf(2, 150, 0.5f),
            tf(3, 150, 0.5f)
        )
        val pick = EnergyBpmAntiFatigue.pick(candidates, current = current)

        // Con energía desconocida, no hay delta de energía; elige por BPM.
        assertTrue("no lanza con energía desconocida", pick.songId == 2L || pick.songId == 3L)
    }

    // ---------- determinismo ----------

    @Test
    fun pick_determinista_mismoInputMismoResultado() {
        val current = tf(1, 120, 0.5f)
        val candidates = listOf(tf(2, 140, 0.7f), tf(3, 100, 0.3f), tf(4, 160, 0.9f))
        val p1 = EnergyBpmAntiFatigue.pick(candidates, current = current)
        val p2 = EnergyBpmAntiFatigue.pick(candidates, current = current)

        assertEquals("mismo songId", p1.songId, p2.songId)
        assertEquals("mismo energyDelta", p1.energyDelta, p2.energyDelta, 0.001f)
        assertEquals("mismo bpmDelta", p1.bpmDelta, p2.bpmDelta)
        assertEquals("mismo reason", p1.reason, p2.reason)
    }

    // ---------- reason no vacío ----------

    @Test
    fun pick_reasonNoVacio() {
        val current = tf(1, 120, 0.5f)
        val candidates = listOf(tf(2, 140, 0.8f))
        val pick = EnergyBpmAntiFatigue.pick(candidates, current = current)

        assertTrue("reason no vacío", pick.reason.isNotBlank())
    }
}
