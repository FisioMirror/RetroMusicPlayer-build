package code.name.monkey.retromusic.service.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ReleaseRadarPlannerTest {
    private val nowMillis: Long = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        set(2027, Calendar.JANUARY, 15, 12, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun release(
        id: String? = null,
        title: String = "Álbum",
        date: String? = "2027-01-10"
    ) = ReleaseRadarRelease(id, title, "Artista", date, "Album")

    @Test
    fun publicArtistNamesFiltersUnknownAndDeduplicatesWithoutAccents() {
        val result = ReleaseRadarPlanner.publicArtistNames(
            listOf(" Björk ", "bjork", "Unknown Artist", "Various Artists", "", "Adele")
        )
        assertEquals(listOf("Adele", "Björk"), result)
    }

    @Test
    fun publicArtistNamesKeepsNonLatinNamesAndDropsPunctuationOnlyNames() {
        val result = ReleaseRadarPlanner.publicArtistNames(
            listOf("---", "Björk", "bjork", "芸術家", "芸術家")
        )
        assertEquals(listOf("Björk", "芸術家"), result)
    }

    @Test
    fun artistNamesEqualNormalizesAccentsWithoutMatchingDifferentArtists() {
        assertTrue(ReleaseRadarPlanner.artistNamesEqual("Björk", "bjork"))
        assertFalse(ReleaseRadarPlanner.artistNamesEqual("Adele", "Adele Live"))
        assertFalse(ReleaseRadarPlanner.artistNamesEqual(null, "Adele"))
    }

    @Test
    fun artistQueryEscapesQuotesAndBackslashes() {
        assertEquals("artist:\"A\\\\B\\\"C\"", ReleaseRadarPlanner.artistQuery("A\\B\"C"))
        assertEquals("artist:\"Adele\"", ReleaseRadarPlanner.artistQuery(" Adele "))
    }

    @Test
    fun planKeepsOnlyRecentValidFullDatesAndSortsNewestFirst() {
        val result = ReleaseRadarPlanner.plan(
            "Artista",
            listOf(
                release("old", title = "Viejo", date = "2026-01-01"),
                release("new", title = "Nuevo", date = "2027-01-14"),
                release("invalid", title = "Inválido", date = "2027-02-30"),
                release("future", title = "Futuro", date = "2027-02-01"),
                release("partial", title = "Parcial", date = "2027-01")
            ),
            nowMillis = nowMillis
        )
        assertEquals(listOf("Nuevo"), result.map { it.title })
    }

    @Test
    fun planDeduplicatesByReleaseId() {
        val result = ReleaseRadarPlanner.plan(
            "Artista",
            listOf(release("same", title = "Uno"), release("same", title = "Dos")),
            nowMillis = nowMillis
        )
        assertEquals(1, result.size)
        assertEquals("Uno", result.single().title)
    }

    @Test
    fun parseDateRejectsInvalidAndUnsupportedValues() {
        assertNull(ReleaseRadarPlanner.parseDate("2027-02-30"))
        assertNull(ReleaseRadarPlanner.parseDate("10/01/2027"))
        assertNull(ReleaseRadarPlanner.parseDate(null))
        assertTrue(ReleaseRadarPlanner.parseDate("2027-01") != null)
    }
}
