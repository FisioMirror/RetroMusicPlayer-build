package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixAudioFeatures

/**
 * DJ-B2 — Pruebas puras de [SmartMixGenerator.generate()].
 *
 * Sin imports de Android ni Room: ejecuta en JVM con JUnit 4.
 */
class SmartMixGeneratorTest {

    // ---------- helpers ----------

    private fun song(
        id: Long,
        title: String = "Track $id",
        artistName: String = "Artista $id",
        albumName: String = "Álbum $id",
        artistId: Long = id,
        albumId: Long = id,
        year: Int = 2000,
        duration: Long = 200_000,
        genre: String = "",
        mood: String = "",
        bpm: Int = 120,
        energy: Float = 0.5f,
        language: String = ""
    ): Song {
        val s = Song(
            id = id,
            title = title,
            trackNumber = 1,
            year = year,
            duration = duration,
            data = "/path/$id.mp3",
            dateModified = 0L,
            albumId = albumId,
            albumName = albumName,
            artistId = artistId,
            artistName = artistName,
            composer = null,
            albumArtist = null
        )
        // Inyectar features de audio para scoring.
        featuresById[id] = MixAudioFeatures(
            bpm = bpm,
            energy = energy,
            mood = mood,
            genre = genre,
            year = year,
            language = language
        )
        return s
    }

    private val featuresById = mutableMapOf<Long, MixAudioFeatures>()

    private fun rules(
        targetMood: DjIaEngine.Mood = DjIaEngine.Mood.UNKNOWN,
        targetEnergy: Float = 0.5f,
        maxMinutes: Int = 45,
        deepCuts: Boolean = false,
        throwbacks: Boolean = false,
        targetGenre: String = "",
        targetDecade: Int? = null,
        minBpm: Int? = null,
        maxBpm: Int? = null,
        targetLanguage: String = ""
    ): DjIaEngine.MixRules =
        DjIaEngine.MixRules(
            targetMood = targetMood,
            targetEnergy = targetEnergy,
            maxMinutes = maxMinutes,
            avoidSameArtist = true,
            avoidSameAlbum = true,
            deepCuts = deepCuts,
            throwbacks = throwbacks,
            targetGenre = targetGenre,
            targetDecade = targetDecade,
            minBpm = minBpm,
            maxBpm = maxBpm,
            targetLanguage = targetLanguage
        )

    // ---------- mezcla básica ----------

    @Test
    fun generate_devuelveMezclaOrdenadaYConTitulo() {
        val candidates = listOf(
            song(1, "A", "Artista 1", "Álbum 1", 1, 1, 2000, 200_000),
            song(2, "B", "Artista 2", "Álbum 2", 2, 2, 2001, 180_000),
            song(3, "C", "Artista 3", "Álbum 3", 3, 3, 2002, 220_000)
        )
        val result = SmartMixGenerator.generate(candidates, rules())

        assertTrue("mezcla no vacía", result.songs.isNotEmpty())
        assertTrue("título no vacío", result.title.isNotBlank())
        assertTrue("duración >= 0", result.totalMinutes >= 0)
        assertTrue("seed usado", result.seedUsed > 0L)
    }

    @Test
    fun generate_cortaPorMaxMinutosSinExceder() {
        val candidates = listOf(
            song(1, "A", "Artista 1", "Álbum 1", 1, 1, 2000, 1_200_000), // 20 min
            song(2, "B", "Artista 2", "Álbum 2", 2, 2, 2001, 1_200_000), // 20 min
            song(3, "C", "Artista 3", "Álbum 3", 3, 3, 2002, 1_200_000)  // 20 min
        )
        val result = SmartMixGenerator.generate(candidates, rules(maxMinutes = 30))

        // La duración real (suma de canciones seleccionadas) no debe exceder maxMinutes,
        // y totalMinutes debe ser consistente con esa duración real (no falso positivo).
        val realMs = result.songs.sumOf { it.duration }
        assertTrue("no excede 30 min: ${result.totalMinutes}", result.totalMinutes <= 30)
        assertTrue("duración real <= 30 min: ${realMs / 1000 / 60} min", realMs <= 30 * 60_000L)
        assertTrue("algo se seleccionó", result.songs.isNotEmpty())
        assertEquals("totalMinutes coincide con duración real", result.totalMinutes, (realMs / 60_000L).toInt())
    }

    @Test
    fun generate_noRepiteArtistaConsecutivo() {
        val candidates = listOf(
            song(1, "A", "Misma Artista", "Álbum 1", 1, 1, 2000, 200_000),
            song(2, "B", "Misma Artista", "Álbum 2", 1, 2, 2001, 200_000),
            song(3, "C", "Otra Artista", "Álbum 3", 3, 3, 2002, 200_000)
        )
        val result = SmartMixGenerator.generate(candidates, rules())

        val songs = result.songs
        for (i in 1 until songs.size) {
            assertNotEquals(songs[i - 1].artistId, songs[i].artistId)
        }
    }

    @Test
    fun generate_determinista_mismoInputMismoResultado() {
        val candidates = listOf(
            song(1, "A", "Artista 1", "Álbum 1", 1, 1, 2000, 200_000),
            song(2, "B", "Artista 2", "Álbum 2", 2, 2, 2001, 180_000),
            song(3, "C", "Artista 3", "Álbum 3", 3, 3, 2002, 220_000)
        )
        val r1 = SmartMixGenerator.generate(candidates, rules(), seed = 42L)
        val r2 = SmartMixGenerator.generate(candidates, rules(), seed = 42L)

        assertEquals("mismos ids en orden", r1.songs.map { it.id }, r2.songs.map { it.id })
        assertEquals("mismo título", r1.title, r2.title)
    }

    @Test
    fun generate_semillaDistintaPuedeCambiarOrden() {
        val candidates = (1..10).map { i -> song(id = i.toLong(), title = "T$i", artistName = "Artista $i", year = 2000 + i) }
        val r1 = SmartMixGenerator.generate(candidates, rules(), seed = 1L)
        val r2 = SmartMixGenerator.generate(candidates, rules(), seed = 2L)

        // Al menos no fallan; pueden coincidir o no según el scoring.
        assertTrue("r1 no vacía", r1.songs.isNotEmpty())
        assertTrue("r2 no vacía", r2.songs.isNotEmpty())
    }

    @Test
    fun generate_semillasDistintasProducenVariantesConFeaturesIguales() {
        val candidates = (1..12).map { i ->
            song(id = i.toLong(), title = "T$i", duration = 60_000L)
        }
        val variants = (1L..8L).map { seed ->
            SmartMixGenerator.generate(
                candidates = candidates,
                rules = rules(maxMinutes = 1),
                seed = seed
            ).songs.map { it.id }
        }

        assertTrue("las semillas deben producir al menos dos variantes", variants.distinct().size > 1)
    }

    @Test
    fun generate_listaVacia_devuelveVacia() {
        val result = SmartMixGenerator.generate(emptyList(), rules())
        assertTrue("mezcla vacía", result.songs.isEmpty())
        assertEquals("total 0 min", 0, result.totalMinutes)
    }

    @Test
    fun generate_excluyeIdsPedidos() {
        val candidates = listOf(
            song(1, "A", "Artista 1", "Álbum 1", 1, 1, 2000, 200_000),
            song(2, "B", "Artista 2", "Álbum 2", 2, 2, 2001, 200_000)
        )
        val result = SmartMixGenerator.generate(candidates, rules(), excludeSongIds = setOf(1L))
        assertTrue("no incluye el id 1", result.songs.none { it.id == 1L })
    }
}
