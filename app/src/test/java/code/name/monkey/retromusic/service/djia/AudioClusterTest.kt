package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.service.djia.AudioCluster.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioClusterTest {

    private fun v(
        songId: Long,
        title: String = "Song",
        artist: String = "Artist",
        durationMs: Long = 200_000,
        bitrate: Int = -1,
        bpm: Int = 120,
        energy: Float = 0.8f,
        loudness: Float = -10f,
        key: String = "C",
        mood: String = "happy",
        genre: String = "rock"
    ): AudioCluster.TrackVector {
        return AudioCluster.trackVector(
            songId = songId, title = title, artist = artist, durationMs = durationMs,
            year = 2020, bitrate = bitrate, bpm = bpm, energy = energy, loudness = loudness,
            key = key, mood = mood, genre = genre
        )
    }

    private fun neutral(
        songId: Long,
        title: String = "Song",
        artist: String = "Artist",
        durationMs: Long = 200_000
    ): AudioCluster.TrackVector {
        return AudioCluster.trackVector(
            songId = songId, title = title, artist = artist, durationMs = durationMs,
            year = -1, bitrate = -1, bpm = -1, energy = -1f, loudness = -999f,
            key = "", mood = "", genre = ""
        )
    }

    @Test
    fun bibliotecaVaciaDevuelveSinClusters() {
        assertTrue(AudioCluster.cluster(emptyList()).isEmpty())
        assertTrue(AudioCluster.cluster(emptyList(), threshold = 0.5f).isEmpty())
    }

    @Test
    fun unSoloTemaDevuelveSinClusters() {
        assertTrue(AudioCluster.cluster(listOf(v(1))).isEmpty())
    }

    @Test
    fun dosCopiasMismaVersionDistintoBitrateSonDUPLICATE_BITRATE() {
        val clusters = AudioCluster.cluster(listOf(
            v(1, bitrate = 320),
            v(2, bitrate = 128)
        ))
        assertEquals(1, clusters.size)
        assertEquals(Reason.DUPLICATE_BITRATE, clusters[0].reason)
        assertEquals(listOf(1L, 2L), clusters[0].trackIds)
        assertEquals(1f, clusters[0].score, 0.001f)
    }

    @Test
    fun mismaCancionLiveVsOriginalEsVERSION_VARIANT() {
        val clusters = AudioCluster.cluster(listOf(
            v(1, title = "Song (Live)"),
            v(2, title = "Song")
        ))
        assertEquals(1, clusters.size)
        assertEquals(Reason.VERSION_VARIANT, clusters[0].reason)
        assertEquals(listOf(1L, 2L), clusters[0].trackIds)
    }

    @Test
    fun temposMuyDistintosNoClusterizan() {
        // Features neutras (salvo BPM): el score queda ~0.57 < 0.75 porque el BPM muy distinto
        // es la única señal fuerte y las demás no aportan similitud.
        fun neutralBpm(songId: Long, bpm: Int) = AudioCluster.trackVector(
            songId = songId, title = "Song", artist = "Artist", durationMs = 200_000,
            year = -1, bitrate = -1, bpm = bpm, energy = -1f, loudness = -999f,
            key = "", mood = "", genre = ""
        )
        val clusters = AudioCluster.cluster(listOf(
            neutralBpm(1, 60),
            neutralBpm(2, 160)
        ))
        assertTrue(clusters.isEmpty())
    }

    @Test
    fun featuresNeutralesNoExcluyenYClusterizanConUmbralPermisivo() {
        val porDefecto = AudioCluster.cluster(listOf(neutral(1), neutral(2)))
        assertTrue(porDefecto.isEmpty()) // score ~0.58 < 0.75: los neutros no fuerzan score 0 pero bajan el promedio

        val permisivo = AudioCluster.cluster(listOf(neutral(1), neutral(2)), threshold = 0.5f)
        assertEquals(1, permisivo.size)
        assertEquals(Reason.AUDIO_SIMILAR, permisivo[0].reason)
        assertEquals(listOf(1L, 2L), permisivo[0].trackIds)
    }

    @Test
    fun determinismoMismoInputMismoOutputIndependienteDelOrden() {
        val input = listOf(
            v(5, title = "Tema A"), v(1, title = "Tema A"),
            v(8, title = "Tema B"), v(2, title = "Tema B")
        )
        assertEquals(AudioCluster.cluster(input), AudioCluster.cluster(input.reversed()))
    }

    @Test
    fun bucketsNoMezclanArtistasDistintos() {
        val clusters = AudioCluster.cluster(listOf(
            v(1, title = "Song", artist = "Artista A"),
            v(2, title = "Song", artist = "Artista B")
        ))
        assertTrue(clusters.isEmpty())
    }

    @Test
    fun ordenEstablePorId() {
        val clusters = AudioCluster.cluster(listOf(
            v(3, title = "Tema C"), v(4, title = "Tema C"),
            v(1, title = "Tema A"), v(2, title = "Tema A"),
            v(5, title = "Tema B"), v(6, title = "Tema B")
        ))
        assertEquals(3, clusters.size)
        assertEquals(listOf(1L, 2L), clusters[0].trackIds)
        assertEquals(listOf(3L, 4L), clusters[1].trackIds)
        assertEquals(listOf(5L, 6L), clusters[2].trackIds)
        clusters.forEach { c ->
            assertTrue(c.trackIds == c.trackIds.sorted())
            assertNotNull(c.id)
        }
    }

    @Test
    fun umbralMasEstrictoReduceClusters() {
        // Score combinado ~0.88 (energia muy diferente, resto igual): clusteriza en 0.85 pero no en 0.95.
        val permisivo = AudioCluster.cluster(
            listOf(v(1, energy = 0.8f), v(2, energy = 0.1f)), threshold = 0.85f
        )
        assertEquals(1, permisivo.size)

        val estricto = AudioCluster.cluster(
            listOf(v(1, energy = 0.8f), v(2, energy = 0.1f)), threshold = 0.95f
        )
        assertTrue(estricto.isEmpty())
    }

    @Test
    fun titulosConMayusculasAcentosYSufijosNormalizan() {
        val clusters = AudioCluster.cluster(listOf(
            v(1, title = "Mi Canción (Official Video)"),
            v(2, title = "mi canción [320K]")
        ))
        assertEquals(1, clusters.size)
        assertEquals(listOf(1L, 2L), clusters[0].trackIds)
    }

    @Test
    fun duracionMuyDistintaNoClusterizaAunqueTituloCoincida() {
        val clusters = AudioCluster.cluster(listOf(
            neutral(1, durationMs = 120_000), // 2:00
            neutral(2, durationMs = 360_000)  // 6:00
        ))
        assertTrue(clusters.isEmpty())
    }

    @Test
    fun scoresSiempreFinitosYEnRango() {
        val clusters = AudioCluster.cluster(listOf(v(1), v(2), v(3, title = "Otro")))
        assertEquals(1, clusters.size)
        assertTrue(clusters[0].score.isFinite())
        assertTrue(clusters[0].score >= 0f && clusters[0].score <= 1f)
    }

    @Test
    fun listaConMenosDeDosPistasNoGeneraCluster() {
        assertTrue(AudioCluster.cluster(listOf(v(1))).isEmpty())
        assertTrue(AudioCluster.cluster(listOf(v(1), v(2, title = "Diferente"))).isEmpty())
    }
}
