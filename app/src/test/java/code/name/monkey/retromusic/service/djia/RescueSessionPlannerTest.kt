package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RescueSessionPlannerTest {

    private val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)

    private fun song(
        id: Long,
        title: String = "Track",
        year: Int = 2020,
        albumName: String = "Album",
        artistName: String = "Artist",
        duration: Long = 60_000L
    ): Song = Song(
        id = id,
        title = title,
        trackNumber = 1,
        year = year,
        duration = duration,
        data = "/path/$id.mp3",
        dateModified = 0L,
        albumId = id,
        albumName = albumName,
        artistId = id,
        artistName = artistName,
        composer = null,
        albumArtist = null
    )

    private fun rules(
        targetGenre: String = "rock",
        targetLanguage: String = "es",
        targetDecade: Int? = 2000,
        minBpm: Int? = 100,
        maxBpm: Int? = 140
    ): DjIaEngine.MixRules = DjIaEngine.MixRules(
        targetMood = DjIaEngine.Mood.HAPPY,
        targetEnergy = 0.7f,
        maxMinutes = 45,
        targetGenre = targetGenre,
        targetLanguage = targetLanguage,
        targetDecade = targetDecade,
        minBpm = minBpm,
        maxBpm = maxBpm
    )

    // ------------------------------------------------------------------
    // Severidad
    // ------------------------------------------------------------------

    @Test
    fun cancionLimpiaTieneSeveridadCero() {
        val s = song(1, "Buena Cancion", year = 2020, albumName = "Album", artistName = "Artist")

        assertEquals(0, RescueSessionPlanner.severityOf(s))
    }

    @Test
    fun tituloSucioSumaSeveridad() {
        val limpia = song(1, "Buena Cancion")
        val sucia = song(2, "Buena Cancion (Official Video)")

        assertTrue(RescueSessionPlanner.severityOf(sucia) > RescueSessionPlanner.severityOf(limpia))
    }

    @Test
    fun sinAnioSumaSeveridad() {
        val conAnio = song(1, "Track", year = 2020)
        val sinAnio = song(2, "Track", year = 0)

        assertEquals(
            RescueSessionPlanner.severityOf(conAnio) + 3,
            RescueSessionPlanner.severityOf(sinAnio)
        )
    }

    @Test
    fun anioFueraDeRangoSumaSeveridad() {
        val normal = song(1, "Track", year = 2020)
        val antiguo = song(2, "Track", year = 1800)
        val futuro = song(3, "Track", year = 2100)

        assertTrue(RescueSessionPlanner.severityOf(antiguo) > RescueSessionPlanner.severityOf(normal))
        assertTrue(RescueSessionPlanner.severityOf(futuro) > RescueSessionPlanner.severityOf(normal))
    }

    @Test
    fun sinAlbumYSumaSeveridad() {
        val conAlbum = song(1, "Track", albumName = "Album")
        val sinAlbum = song(2, "Track", albumName = "")

        assertEquals(
            RescueSessionPlanner.severityOf(conAlbum) + 2,
            RescueSessionPlanner.severityOf(sinAlbum)
        )
    }

    @Test
    fun sinArtistaSumaSeveridad() {
        val conArtista = song(1, "Track", artistName = "Artist")
        val sinArtista = song(2, "Track", artistName = "")

        assertEquals(
            RescueSessionPlanner.severityOf(conArtista) + 2,
            RescueSessionPlanner.severityOf(sinArtista)
        )
    }

    @Test
    fun tituloBlancoEsElMasSevero() {
        val limpia = song(1, "Buena Cancion")
        val enBlanco = song(2, "")

        assertTrue(RescueSessionPlanner.severityOf(enBlanco) > RescueSessionPlanner.severityOf(limpia))
    }

    // ------------------------------------------------------------------
    // Plan: biblioteca vacía
    // ------------------------------------------------------------------

    @Test
    fun bibliotecaVaciaDevuelvePlanVacioConNoCandidates() {
        val plan = RescueSessionPlanner.plan(
            candidates = emptyList(),
            rules = rules()
        )

        assertEquals(RescueSessionPlanner.RescueReason.NO_CANDIDATES, plan.reason)
        assertEquals(0, plan.totalCandidates)
        assertEquals(0, plan.relaxedStage)
        assertTrue(plan.songs.isEmpty())
    }

    // ------------------------------------------------------------------
    // Plan: rescate con filtros estrictos
    // ------------------------------------------------------------------

    @Test
    fun filtrosEstrictosSinMatchesPeroConCandidatasRescataCanciones() {
        val candidatas = listOf(
            song(1, "Cancion A", year = 1970, albumName = "A", artistName = "A"),
            song(2, "Cancion B", year = 1980, albumName = "B", artistName = "B"),
            song(3, "Cancion C", year = 1990, albumName = "C", artistName = "C")
        )
        val reglasEstrictas = rules(targetGenre = "jazz", targetDecade = 2020, minBpm = 200, maxBpm = 220)

        val plan = RescueSessionPlanner.plan(candidatas, reglasEstrictas)

        assertFalse(plan.songs.isEmpty())
        assertEquals(RescueSessionPlanner.RescueReason.EMPTY_MIX, plan.reason)
        assertEquals(1, plan.relaxedStage)
        assertEquals(3, plan.totalCandidates)
    }

    @Test
    fun planRespectaLimiteDeCanciones() {
        val candidatas = (1..10).map { song(it.toLong(), "Cancion $it") }
        val plan = RescueSessionPlanner.plan(candidatas, rules(), limit = 4)

        assertTrue(plan.songs.size <= 4)
    }

    @Test
    fun planNoTieneIdsRepetidos() {
        val candidatas = listOf(
            song(1, "A"), song(1, "A"), song(2, "B"), song(2, "B"), song(3, "C")
        )
        val plan = RescueSessionPlanner.plan(candidatas, rules())

        val ids = plan.songs.map { it.id }
        assertEquals(ids.distinct().size, ids.size)
    }

    @Test
    fun planEsDeterminista() {
        val candidatas = listOf(
            song(1, "A", year = 0),
            song(2, "B (Official Video)", year = 2020),
            song(3, "C", albumName = "", artistName = "")
        )
        val reglas = rules()

        val p1 = RescueSessionPlanner.plan(candidatas, reglas)
        val p2 = RescueSessionPlanner.plan(candidatas, reglas)

        assertEquals(p1.songs.map { it.id }, p2.songs.map { it.id })
        assertEquals(p1.reason, p2.reason)
        assertEquals(p1.relaxedStage, p2.relaxedStage)
    }

    // ------------------------------------------------------------------
    // Orden por severidad
    // ------------------------------------------------------------------

    @Test
    fun ordenPorSeveridadMasProblemasPrimero() {
        val limpia = song(1, "Limpia", year = 2020, albumName = "Album", artistName = "Artist")
        val sinAnio = song(2, "Sin Anio", year = 0, albumName = "Album", artistName = "Artist")

        // Reglas que excluyen todo para forzar orden por severidad en etapa 2/3.
        val reglas = rules(targetGenre = "genero-inexistente", targetDecade = 3000)

        val plan = RescueSessionPlanner.plan(listOf(limpia, sinAnio), reglas)

        assertFalse(plan.songs.isEmpty())
        // sinAnio (severidad 3 por año) antes que limpia (severidad 0).
        val indices = plan.songs.map { it.id }
        val limpiaIndex = indices.indexOf(limpia.id)
        val sinAnioIndex = indices.indexOf(sinAnio.id)
        assertTrue(sinAnioIndex < limpiaIndex)
    }

    @Test
    fun empateDeSeveridadSeDesempataPorIdAscendente() {
        val a = song(10, "A", year = 0)
        val b = song(5, "B", year = 0)
        // Ambas severidad 3 (sin año). Empate: se desempata por id ascendente.

        val reglas = rules(targetGenre = "genero-inexistente")
        val plan = RescueSessionPlanner.plan(listOf(a, b), reglas)

        assertFalse(plan.songs.isEmpty())
        assertEquals(5L, plan.songs.first().id) // id 5 antes que id 10
    }

    @Test
    fun cancionLimpiaNoQuedaDelanteDeConProblemas() {
        val limpia = song(1, "Limpia", year = 2020, albumName = "Album", artistName = "Artist")
        val problema = song(2, "Problema (Official Video)", year = 0, albumName = "", artistName = "")

        val reglas = rules(targetGenre = "genero-inexistente", targetDecade = 3000)
        val plan = RescueSessionPlanner.plan(listOf(limpia, problema), reglas)

        assertFalse(plan.songs.isEmpty())
        // Problema: título sucio +3, año 0 +3, sin álbum +2, sin artista +2 = 10. Limpia: 0.
        assertEquals(problema.id, plan.songs.first().id)
    }

    // ------------------------------------------------------------------
    // Etapa 1 conserva anti-fatiga
    // ------------------------------------------------------------------

    @Test
    fun etapa1ConservaAntiFatigaNoMismoArtista() {
        val candidatas = listOf(
            song(1, "Tema 1", year = 2020, artistName = "Mismo Artista", albumName = "Album 1"),
            song(2, "Tema 2", year = 2020, artistName = "Mismo Artista", albumName = "Album 2"),
            song(3, "Tema 3", year = 2020, artistName = "Otro Artista", albumName = "Album 3")
        )
        val reglas = rules(targetGenre = "genero-inexistente")

        val plan = RescueSessionPlanner.plan(candidatas, reglas)

        assertFalse(plan.songs.isEmpty())
        val artistas = plan.songs.map { it.artistName }
        for (i in 1 until artistas.size) {
            assertNotEquals(artistas[i - 1], artistas[i])
        }
    }

    // ------------------------------------------------------------------
    // Etapa 2 relaja género/BPM
    // ------------------------------------------------------------------

    @Test
    fun etapa2RelajaGeneroYBpm() {
        val candidatas = listOf(
            song(1, "Rock suave", year = 2020, albumName = "A", artistName = "A"),
            song(2, "Pop", year = 2020, albumName = "B", artistName = "B")
        )
        val reglasEstrictas = rules(targetGenre = "jazz", minBpm = 200, maxBpm = 220)

        val plan = RescueSessionPlanner.plan(candidatas, reglasEstrictas)

        assertFalse(plan.songs.isEmpty())
        assertEquals(2, plan.totalCandidates)
        assertTrue(plan.relaxedStage == 1 || plan.relaxedStage == 2)
    }

    // ------------------------------------------------------------------
    // Features ausentes no excluyen
    // ------------------------------------------------------------------

    @Test
    fun featuresAusentesNoExcluyenCanciones() {
        val candidatas = listOf(
            song(1, "Sin features", year = 2020),
            song(2, "Con features", year = 2020)
        )
        val reglas = rules(targetGenre = "rock", targetLanguage = "es", targetDecade = 2000, minBpm = 100, maxBpm = 140)

        val plan = RescueSessionPlanner.plan(candidatas, reglas, featuresBySongId = emptyMap())

        assertFalse(plan.songs.isEmpty())
    }

    // ------------------------------------------------------------------
    // TOO_FEW_SONGS
    // ------------------------------------------------------------------

    @Test
    fun unaSolaCandidataSeRescata() {
        val candidatas = listOf(song(1, "Solo una", year = 2020))
        val reglas = rules(targetGenre = "genero-inexistente")

        val plan = RescueSessionPlanner.plan(candidatas, reglas)

        assertFalse(plan.songs.isEmpty())
        assertEquals(1, plan.totalCandidates)
    }
}
