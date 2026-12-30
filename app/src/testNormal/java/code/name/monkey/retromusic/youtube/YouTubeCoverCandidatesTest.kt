package code.name.monkey.retromusic.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeCoverCandidatesTest {

    @Test
    fun `mantiene prioridad de portadas remotas y agrega miniatura al final`() {
        val result = YouTubeCoverCandidates.select(
            listOf("https://img/cover.jpg", "https://img/alternate.jpg"),
            "https://img/youtube.jpg"
        )

        assertEquals(
            listOf(
                "https://img/cover.jpg",
                "https://img/alternate.jpg",
                "https://img/youtube.jpg"
            ),
            result
        )
    }

    @Test
    fun `elimina blanks y duplicados sin perder el fallback`() {
        val result = YouTubeCoverCandidates.select(
            listOf(" https://img/cover.jpg ", "", "https://img/cover.jpg"),
            " https://img/youtube.jpg "
        )

        assertEquals(
            listOf("https://img/cover.jpg", "https://img/youtube.jpg"),
            result
        )
    }

    @Test
    fun `sin candidatas validas devuelve lista vacia`() {
        assertTrue(YouTubeCoverCandidates.select(listOf(" ", ""), null).isEmpty())
        assertTrue(YouTubeCoverCandidates.select(emptyList(), "  ").isEmpty())
    }
}
