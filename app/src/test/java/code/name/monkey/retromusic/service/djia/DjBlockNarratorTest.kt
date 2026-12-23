/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DjBlockNarratorTest {

    // ---------- Helpers ----------

    private fun song(id: Long, year: Int = 2000, duration: Long = 240_000L): Song =
        Song(
            id = id,
            title = "Cancion $id",
            trackNumber = 1,
            year = year,
            duration = duration,
            data = "/storage/$id.mp3",
            dateModified = 0L,
            albumId = 0L,
            albumName = "Album",
            artistId = 0L,
            artistName = "Artista",
            composer = null,
            albumArtist = null
        )

    private fun features(bpm: Int = 120, energy: Float = 0.6f, genre: String = "Rock"):
        DjIaEngine.MixAudioFeatures =
        DjIaEngine.MixAudioFeatures(
            bpm = bpm,
            energy = energy,
            mood = "",
            genre = genre,
            year = -1,
            language = ""
        )

    private fun blockOf(vararg songs: Song): DjIaEngine.MixBlock =
        DjIaEngine.MixBlock(phase = DjIaEngine.MixPhase.WARM_UP, songs = listOf(*songs))

    private fun facts(
        phase: DjIaEngine.MixPhase = DjIaEngine.MixPhase.WARM_UP,
        songCount: Int = 5,
        totalMinutes: Long = 30,
        avgEnergy: Float? = 0.6f,
        avgBpm: Int? = 120,
        topGenre: String? = "Rock",
        deepCutCount: Int = 0,
        throwbackCount: Int = 0,
        dayPart: DayPart? = null
    ): DjBlockNarrator.BlockFacts =
        DjBlockNarrator.BlockFacts(
            phase = phase,
            songCount = songCount,
            totalMinutes = totalMinutes,
            avgEnergy = avgEnergy,
            avgBpm = avgBpm,
            topGenre = topGenre,
            deepCutCount = deepCutCount,
            throwbackCount = throwbackCount,
            dayPart = dayPart
        )

    // ---------- WARM_UP: energía cambia el título ----------

    @Test
    fun warmUp_energiaBaja_tituloSuave() {
        val n = DjBlockNarrator.narrate(facts(phase = DjIaEngine.MixPhase.WARM_UP, avgEnergy = 0.2f))
        assertTrue("título no vacío", n.title.isNotEmpty())
        assertTrue("título suave", n.title.contains("Calentamiento suave"))
        assertEquals("source template", DjBlockNarrator.SOURCE_TEMPLATE, n.source)
        assertTrue("justificación con conteo", n.justification.contains("5 canciones"))
        assertTrue("justificación en español", n.justification.contains("min"))
    }

    @Test
    fun warmUp_energiaMedia_tituloNormal() {
        val n = DjBlockNarrator.narrate(facts(phase = DjIaEngine.MixPhase.WARM_UP, avgEnergy = 0.5f))
        assertTrue("título medio", n.title.contains("Calentamiento") && !n.title.contains("suave"))
    }

    @Test
    fun warmUp_energiaAlta_tituloSubiendoMotor() {
        val n = DjBlockNarrator.narrate(facts(phase = DjIaEngine.MixPhase.WARM_UP, avgEnergy = 0.8f))
        assertTrue("título alto", n.title.contains("Subiendo el motor"))
    }

    // ---------- WARM_UP: dayPart cambia el título ----------

    @Test
    fun warmUp_dayPart_madrugada() {
        val n = DjBlockNarrator.narrate(
            facts(phase = DjIaEngine.MixPhase.WARM_UP, dayPart = DayPart.MADRUGADA)
        )
        assertTrue(n.title.contains("Calentamiento de madrugada"))
    }

    @Test
    fun warmUp_dayPart_manana() {
        val n = DjBlockNarrator.narrate(
            facts(phase = DjIaEngine.MixPhase.WARM_UP, dayPart = DayPart.MANANA)
        )
        assertTrue(n.title.contains("Calentamiento matinal"))
    }

    @Test
    fun warmUp_dayPart_tarde() {
        val n = DjBlockNarrator.narrate(
            facts(phase = DjIaEngine.MixPhase.WARM_UP, dayPart = DayPart.TARDE)
        )
        assertTrue(n.title.contains("Calentamiento de tarde"))
    }

    @Test
    fun warmUp_dayPart_noche() {
        val n = DjBlockNarrator.narrate(
            facts(phase = DjIaEngine.MixPhase.WARM_UP, dayPart = DayPart.NOCHE)
        )
        assertTrue(n.title.contains("Calentamiento nocturno"))
    }

    @Test
    fun warmUp_dayPart_cambiaElTitulo() {
        val partes = listOf(DayPart.MADRUGADA, DayPart.MANANA, DayPart.TARDE, DayPart.NOCHE)
        val titulos = partes.map { part ->
            DjBlockNarrator.narrate(
                facts(phase = DjIaEngine.MixPhase.WARM_UP, dayPart = part)
            ).title
        }
        assertTrue("cuatro títulos distintos", titulos.distinct().size == 4)
    }

    // ---------- MAIN_SET: energía ----------

    @Test
    fun mainSet_energiaAlta_pico() {
        val n = DjBlockNarrator.narrate(
            facts(phase = DjIaEngine.MixPhase.MAIN_SET, avgEnergy = 0.8f)
        )
        assertTrue(n.title.contains("Pico de energía"))
    }

    @Test
    fun mainSet_energiaMedia_meollo() {
        val n = DjBlockNarrator.narrate(
            facts(phase = DjIaEngine.MixPhase.MAIN_SET, avgEnergy = 0.6f)
        )
        assertTrue(n.title.contains("En el meollo de la mezcla"))
    }

    @Test
    fun mainSet_energiaBaja_principal() {
        val n = DjBlockNarrator.narrate(
            facts(phase = DjIaEngine.MixPhase.MAIN_SET, avgEnergy = 0.3f)
        )
        assertTrue(n.title.contains("Bloque principal"))
    }

    // ---------- WIND_DOWN: energía y noche ----------

    @Test
    fun windDown_energiaBaja_tranquilo() {
        val n = DjBlockNarrator.narrate(
            facts(phase = DjIaEngine.MixPhase.WIND_DOWN, avgEnergy = 0.2f)
        )
        assertTrue(n.title.contains("Cierre tranquilo"))
    }

    @Test
    fun windDown_energiaMedia_bajarRevoluciones() {
        val n = DjBlockNarrator.narrate(
            facts(phase = DjIaEngine.MixPhase.WIND_DOWN, avgEnergy = 0.5f)
        )
        assertTrue(n.title.contains("Para bajar las revoluciones"))
    }

    @Test
    fun windDown_energiaAlta_cierre() {
        val n = DjBlockNarrator.narrate(
            facts(phase = DjIaEngine.MixPhase.WIND_DOWN, avgEnergy = 0.8f)
        )
        assertTrue(n.title.contains("Cierre"))
    }

    @Test
    fun windDown_noche_cierreNocturno() {
        val n = DjBlockNarrator.narrate(
            facts(phase = DjIaEngine.MixPhase.WIND_DOWN, avgEnergy = 0.8f, dayPart = DayPart.NOCHE)
        )
        assertTrue(n.title.contains("Cierre nocturno"))
    }

    // ---------- Justificación: conteo y opcionales ----------

    @Test
    fun justificacion_contieneConteoCanciones() {
        val n = DjBlockNarrator.narrate(facts(songCount = 7, totalMinutes = 35))
        assertTrue("conteo de canciones", n.justification.contains("7 canciones"))
        assertTrue("minutos", n.justification.contains("35 min"))
    }

    @Test
    fun justificacion_opcionalesAusentes_noRompen() {
        val n = DjBlockNarrator.narrate(
            facts(avgEnergy = null, avgBpm = null, topGenre = null, deepCutCount = 0, throwbackCount = 0)
        )
        assertNotNull("título no nulo", n.title)
        assertTrue("título no vacío", n.title.isNotEmpty())
        assertNotNull("justificación no nula", n.justification)
        assertTrue("justificación no vacía", n.justification.isNotEmpty())
        assertEquals("source template", "template", n.source)
        assertTrue("tiene conteo base", n.justification.contains("canciones"))
    }

    @Test
    fun justificacion_avgBpmCeroOMenor_noSeMuestra() {
        val f = facts(avgEnergy = 0.5f, avgBpm = -1)
        val n = DjBlockNarrator.narrate(f)
        assertFalse("sin BPM cuando <= 0", n.justification.contains("BPM"))
        assertTrue("tiene energía", n.justification.contains("energía"))
    }

    @Test
    fun justificacion_deepCuts_aparecen() {
        val n = DjBlockNarrator.narrate(facts(deepCutCount = 2))
        assertTrue(n.justification.contains("2 deep cuts"))
    }

    @Test
    fun justificacion_throwbacks_aparecen() {
        val n = DjBlockNarrator.narrate(facts(throwbackCount = 3))
        assertTrue(n.justification.contains("3 throwbacks"))
    }

    @Test
    fun justificacion_conBpmEnergiaYGenero() {
        val n = DjBlockNarrator.narrate(facts(avgBpm = 124, avgEnergy = 0.7f, topGenre = "Jazz"))
        assertTrue("bpm", n.justification.contains("124 BPM"))
        assertTrue("energía", n.justification.contains("energía"))
        assertTrue("género", n.justification.contains("Jazz"))
    }

    // ---------- Determinismo ----------

    @Test
    fun determinismo_mismosFacts_mismaNarrativa() {
        val f = facts(avgEnergy = 0.55f, avgBpm = 110, topGenre = "Pop", deepCutCount = 1, throwbackCount = 1)
        val n1 = DjBlockNarrator.narrate(f)
        val n2 = DjBlockNarrator.narrate(f)
        assertEquals(n1, n2)
    }

    // ---------- factsFrom ----------

    @Test
    fun factsFrom_promediaEnergy_conFeatures() {
        val s1 = song(1)
        val s2 = song(2)
        val block = blockOf(s1, s2).copy(phase = DjIaEngine.MixPhase.MAIN_SET)
        val feats = mapOf(
            1L to features(bpm = 100, energy = 0.4f, genre = "Rock"),
            2L to features(bpm = 140, energy = 0.8f, genre = "Rock")
        )
        val f = DjBlockNarrator.factsFrom(
            block = block,
            phase = block.phase,
            featuresBySongId = feats,
            deepCutIds = emptySet(),
            throwbackIds = emptySet(),
            dayPart = null
        )
        assertEquals(2, f.songCount)
        // (0.4 + 0.8) / 2 = 0.6
        assertEquals(0.6f, f.avgEnergy!!, 0.001f)
        // (100 + 140) / 2 = 120
        assertEquals(120, f.avgBpm)
        assertEquals("Rock", f.topGenre)
    }

    @Test
    fun factsFrom_featuresAusentes_promediosNulos() {
        val s1 = song(1)
        val block = blockOf(s1)
        val f = DjBlockNarrator.factsFrom(
            block = block,
            phase = block.phase,
            featuresBySongId = emptyMap(),
            deepCutIds = emptySet(),
            throwbackIds = emptySet(),
            dayPart = null
        )
        assertNull("avgEnergy nulo sin features", f.avgEnergy)
        assertNull("avgBpm nulo sin features", f.avgBpm)
        assertNull("topGenre nulo sin features", f.topGenre)
        assertEquals(0, f.deepCutCount)
        assertEquals(0, f.throwbackCount)
    }

    @Test
    fun factsFrom_topGenre_empate_ganaAlfabeticoPrimero() {
        val s1 = song(1); val s2 = song(2); val s3 = song(3); val s4 = song(4); val s5 = song(5)
        val block = blockOf(s1, s2, s3, s4, s5)
        val feats = mapOf(
            1L to features(genre = "Rock"),
            2L to features(genre = "Rock"),
            3L to features(genre = "Jazz"),
            4L to features(genre = "Jazz"),
            5L to features(genre = "Pop")
        )
        val f = DjBlockNarrator.factsFrom(
            block = block, phase = block.phase,
            featuresBySongId = feats,
            deepCutIds = emptySet(), throwbackIds = emptySet(), dayPart = null
        )
        // Rock=2, Jazz=2, Pop=1 -> empate Rock/Jazz, gana alfabético primero: Jazz
        assertEquals("Jazz", f.topGenre)
    }

    @Test
    fun factsFrom_topGenre_nulo_sinGeneros() {
        val s1 = song(1); val s2 = song(2)
        val block = blockOf(s1, s2)
        val feats = mapOf(
            1L to features(genre = ""),
            2L to features(genre = "   ")
        )
        val f = DjBlockNarrator.factsFrom(
            block = block, phase = block.phase,
            featuresBySongId = feats,
            deepCutIds = emptySet(), throwbackIds = emptySet(), dayPart = null
        )
        assertNull("topGenre nulo sin géneros", f.topGenre)
    }

    @Test
    fun factsFrom_deepCutsYThrowbacks_porInterseccion() {
        val s1 = song(1); val s2 = song(2); val s3 = song(3)
        val block = blockOf(s1, s2, s3)
        val deepCutIds = setOf(1L, 99L)   // solo el 1 está en el bloque
        val throwbackIds = setOf(2L, 3L)   // 2 y 3 están en el bloque
        val f = DjBlockNarrator.factsFrom(
            block = block, phase = block.phase,
            featuresBySongId = emptyMap(),
            deepCutIds = deepCutIds,
            throwbackIds = throwbackIds,
            dayPart = null
        )
        assertEquals(1, f.deepCutCount)
        assertEquals(2, f.throwbackCount)
    }

    @Test
    fun tituloYJustificacion_sonEspanol() {
        val n = DjBlockNarrator.narrate(facts())
        val texto = (n.title + " " + n.justification).lowercase()
        assertTrue("contiene palabra clave en español", texto.contains("canción") || texto.contains("calentamiento"))
    }
}
