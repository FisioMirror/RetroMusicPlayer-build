package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.repository.PlayEventRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class TasteProfileTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val dayMs = 86_400_000L

    /** Medianoche UTC de un día de referencia (20 000 días después de 1970). */
    private val dayStart = 20_000L * dayMs

    private fun event(
        artist: String = "Artista",
        genre: String = "Rock",
        day: Int = 0,
        hourUtc: Int = 12,
        completed: Boolean = true,
        skipped: Boolean = false,
        msPlayed: Long = 180_000L,
        inVault: Boolean = false
    ) = PlayEventRow(
        songId = 1L,
        title = "Tema",
        artist = artist,
        album = "Album",
        genre = genre,
        startedAt = dayStart + day * dayMs + hourUtc * 3_600_000L,
        msPlayed = msPlayed,
        completed = completed,
        skipped = skipped,
        inVault = inVault,
        source = "queue"
    )

    private fun nowAt(day: Int, hourUtc: Int = 12) =
        dayStart + day * dayMs + hourUtc * 3_600_000L

    @Test
    fun eventoCompletoPesaUnoYOrdenaTopArtistas() {
        val profile = TasteProfile.fromEvents(
            listOf(
                event(artist = "Banda B", genre = "Pop"),
                event(artist = "Banda A", genre = "Rock"),
                event(artist = "Banda A", genre = "Rock")
            ),
            nowMs = nowAt(0),
            timeZone = utc
        )

        assertEquals(3, profile.totalEvents)
        assertEquals(3, profile.completedEvents)
        assertEquals(listOf("Banda A", "Banda B"), profile.topArtists.map { it.name })
        assertEquals(2.0f, profile.topArtists[0].weight, 0.001f)
        assertEquals(1.0f, profile.topArtists[1].weight, 0.001f)
    }

    @Test
    fun skipRapidoPenalizaSuaveYExcluyePesosNegativos() {
        val quick = event(
            artist = "Banda B",
            completed = false,
            skipped = true,
            msPlayed = 5_000L
        )
        assertEquals(-0.5f, TasteProfile.weightOf(quick), 0.001f)

        val profile = TasteProfile.fromEvents(
            listOf(event(artist = "Banda A"), quick),
            nowMs = nowAt(0),
            timeZone = utc
        )

        assertEquals(2, profile.totalEvents)
        assertEquals(1, profile.completedEvents)
        assertEquals(1, profile.skippedEvents)
        assertEquals(1, profile.quickSkippedEvents)
        // Banda B quedó en -0.5: no entra al top de afinidad.
        assertEquals(listOf("Banda A"), profile.topArtists.map { it.name })
    }

    @Test
    fun skipLentoNoSumaNiResta() {
        val slow = event(
            artist = "Banda B",
            completed = false,
            skipped = true,
            msPlayed = 45_000L
        )
        assertEquals(0f, TasteProfile.weightOf(slow), 0.001f)

        val profile = TasteProfile.fromEvents(
            listOf(slow),
            nowMs = nowAt(0),
            timeZone = utc
        )

        assertEquals(1, profile.skippedEvents)
        assertEquals(0, profile.quickSkippedEvents)
        assertTrue(profile.topArtists.isEmpty())
        assertNull(profile.mainDayPart)
    }

    @Test
    fun pausaParcialPesaMedio() {
        val partial = event(
            artist = "Banda C",
            completed = false,
            skipped = false,
            msPlayed = 40_000L
        )
        assertEquals(0.5f, TasteProfile.weightOf(partial), 0.001f)

        val profile = TasteProfile.fromEvents(
            listOf(partial),
            nowMs = nowAt(0),
            timeZone = utc
        )

        assertEquals(0.5f, profile.topArtists[0].weight, 0.001f)
        assertEquals(0, profile.skippedEvents)
    }

    @Test
    fun generoVacioSeExcluyeYSeAgrupaSinMayusculas() {
        val profile = TasteProfile.fromEvents(
            listOf(
                event(artist = "A", genre = "Rock"),
                event(artist = "A", genre = " rock "),
                event(artist = "A", genre = "")
            ),
            nowMs = nowAt(0),
            timeZone = utc
        )

        assertEquals(1, profile.topGenres.size)
        assertEquals("Rock", profile.topGenres[0].name)
        assertEquals(2.0f, profile.topGenres[0].weight, 0.001f)
    }

    @Test
    fun franjasHorariasCompletasYPrincipal() {
        val profile = TasteProfile.fromEvents(
            listOf(
                event(artist = "A", hourUtc = 10),
                event(artist = "A", hourUtc = 11),
                event(artist = "A", hourUtc = 23)
            ),
            nowMs = nowAt(0),
            timeZone = utc
        )

        assertEquals(DayPart.MANANA, profile.mainDayPart)
        assertEquals(4, profile.dayParts.size)
        assertEquals(2.0f, profile.dayParts[DayPart.MANANA] ?: 0f, 0.001f)
        assertEquals(1.0f, profile.dayParts[DayPart.NOCHE] ?: 0f, 0.001f)
        assertEquals(0f, profile.dayParts[DayPart.MADRUGADA] ?: 0f, 0.001f)
        assertEquals(0f, profile.dayParts[DayPart.TARDE] ?: 0f, 0.001f)
    }

    @Test
    fun limitesDeFranjaHoraria() {
        assertEquals(DayPart.MADRUGADA, TasteProfile.dayPartOf(0))
        assertEquals(DayPart.MADRUGADA, TasteProfile.dayPartOf(5))
        assertEquals(DayPart.MANANA, TasteProfile.dayPartOf(6))
        assertEquals(DayPart.MANANA, TasteProfile.dayPartOf(11))
        assertEquals(DayPart.TARDE, TasteProfile.dayPartOf(12))
        assertEquals(DayPart.TARDE, TasteProfile.dayPartOf(17))
        assertEquals(DayPart.NOCHE, TasteProfile.dayPartOf(18))
        assertEquals(DayPart.NOCHE, TasteProfile.dayPartOf(23))
    }

    @Test
    fun rachaActualYMasLargaConDiasConsecutivos() {
        val profile = TasteProfile.fromEvents(
            listOf(event(day = 0), event(day = 1), event(day = 2)),
            nowMs = nowAt(2),
            timeZone = utc
        )

        assertEquals(3, profile.activeDays)
        assertEquals(3, profile.currentStreakDays)
        assertEquals(3, profile.longestStreakDays)
    }

    @Test
    fun rachaActualSigueVivaSiElUltimoDiaFueAyer() {
        val profile = TasteProfile.fromEvents(
            listOf(event(day = 0), event(day = 1), event(day = 2)),
            nowMs = nowAt(3),
            timeZone = utc
        )

        assertEquals(3, profile.currentStreakDays)
        assertEquals(3, profile.longestStreakDays)
    }

    @Test
    fun rachaSeCortaConHuecosYSiEsVieja() {
        val profile = TasteProfile.fromEvents(
            listOf(
                event(day = 0),
                event(day = 1),
                event(day = 2),
                event(day = 5)
            ),
            nowMs = nowAt(10),
            timeZone = utc
        )

        assertEquals(4, profile.activeDays)
        assertEquals(0, profile.currentStreakDays)
        assertEquals(3, profile.longestStreakDays)
    }

    @Test
    fun eventosDelBaulSeIgnoranPorDefecto() {
        val profile = TasteProfile.fromEvents(
            listOf(
                event(artist = "Publica"),
                event(artist = "Privada", inVault = true)
            ),
            nowMs = nowAt(0),
            timeZone = utc
        )

        assertEquals(1, profile.totalEvents)
        assertEquals(listOf("Publica"), profile.topArtists.map { it.name })
    }

    @Test
    fun includeVaultTrueLosIncluyeSoloSiSePide() {
        val profile = TasteProfile.fromEvents(
            listOf(
                event(artist = "Publica"),
                event(artist = "Privada", inVault = true)
            ),
            nowMs = nowAt(0),
            timeZone = utc,
            includeVault = true
        )

        assertEquals(2, profile.totalEvents)
    }

    @Test
    fun limiteDelTop() {
        val events = (0 until 5).flatMap { count ->
            val name = ('A' + count).toString()
            (0..count).map { event(artist = name) }
        }
        val profile = TasteProfile.fromEvents(
            events,
            nowMs = nowAt(0),
            timeZone = utc,
            limit = 3
        )

        assertEquals(listOf("E", "D", "C"), profile.topArtists.map { it.name })
        assertEquals(3, profile.topArtists.size)
    }

    @Test
    fun listaVaciaDevuelveTodoEnCero() {
        val profile = TasteProfile.fromEvents(
            emptyList<PlayEventRow>(),
            nowMs = nowAt(0),
            timeZone = utc
        )

        assertEquals(0, profile.totalEvents)
        assertEquals(0, profile.completedEvents)
        assertEquals(0, profile.skippedEvents)
        assertEquals(0, profile.quickSkippedEvents)
        assertTrue(profile.topArtists.isEmpty())
        assertTrue(profile.topGenres.isEmpty())
        assertNull(profile.mainDayPart)
        assertEquals(0, profile.activeDays)
        assertEquals(0, profile.currentStreakDays)
        assertEquals(0, profile.longestStreakDays)
        assertEquals(4, profile.dayParts.size)
    }
}
