package code.name.monkey.retromusic.lyrics

import code.name.monkey.retromusic.lyrics.provider.LyricsCandidate
import code.name.monkey.retromusic.lyrics.provider.LyricsCandidateRanker
import code.name.monkey.retromusic.lyrics.provider.LyricsSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsFormatsTest {

    @Test
    fun lrcSimple_variasMarcasYOffset() {
        val lines = LyricsFormats.parseLrc("[ar:X]\n[offset:500]\n[00:10.00][00:20.00]Hola\n[00:15.50]Mundo")
        assertEquals(3, lines.size)
        assertEquals(9500L, lines[0].startMs)
        assertEquals("Hola", lines[0].text)
        assertEquals(15000L, lines[1].startMs)
        assertEquals(19500L, lines[2].startMs)
    }

    @Test
    fun lrcMejorado_idaYVuelta() {
        val src = "[00:01.00]<00:01.00>Woke <00:01.50>up"
        val lines = LyricsFormats.parseLrc(src)
        assertEquals("Woke up", lines[0].text)
        assertEquals(2, lines[0].words.size)
        assertEquals(1500L, lines[0].words[1].startMs)
        assertTrue(LyricsFormats.hasWordSync(lines))
        assertEquals(src, LyricsFormats.toLrc(lines))
        assertEquals("[00:01.00]Woke up", LyricsFormats.stripWordTags(src))
    }

    @Test
    fun lyricsfile_lineasYPalabras() {
        val yaml = """
            version: '1.0'
            metadata:
              title: Test
            lines:
            - text: Woke up underwater
              start_ms: 3720
              end_ms: 7017
              words:
              - text: 'Woke '
                start_ms: 3720
              - text: up underwater
                start_ms: 4100
            - text: 'It''s fine'
              start_ms: 8000
        """.trimIndent()
        assertEquals(LyricsFormat.LYRICSFILE, LyricsFormats.detect(yaml))
        val lines = LyricsfileParser.parse(yaml)
        assertEquals(2, lines.size)
        assertEquals("Woke up underwater", lines[0].text)
        assertEquals(7017L, lines[0].endMs)
        assertEquals(2, lines[0].words.size)
        assertEquals(4100L, lines[0].words[1].startMs)
        assertEquals("It's fine", lines[1].text)
    }

    @Test
    fun ttml_conSpans() {
        val xml = """<tt xmlns="http://www.w3.org/ns/ttml"><body><div>
            <p begin="00:00:01.000" end="00:00:03.000"><span begin="00:00:01.000">Hola</span> <span begin="1.5s">mundo</span></p>
            <p begin="4.2s">Sin spans</p></div></body></tt>"""
        assertEquals(LyricsFormat.TTML, LyricsFormats.detect(xml))
        val lines = TtmlParser.parse(xml)
        assertEquals(2, lines.size)
        assertEquals("Hola mundo", lines[0].text)
        assertEquals(1500L, lines[0].words[1].startMs)
        assertEquals(4200L, lines[1].startMs)
    }

    @Test
    fun validador_detectaYCorrige() {
        val bad = "[00:20.00]B\n[00:10.00]A\n[00:10.00]A\ntexto suelto\n[00:75.00]X"
        val r = LrcValidator.validate(bad, durationMs = 60_000)
        assertTrue(r.issues.any { it.kind == LrcValidator.Kind.UNSORTED })
        assertTrue(r.issues.any { it.kind == LrcValidator.Kind.DUPLICATE_TIME })
        assertTrue(r.issues.any { it.kind == LrcValidator.Kind.UNTIMED_TEXT })
        assertTrue(r.issues.any { it.kind == LrcValidator.Kind.MALFORMED_TIMESTAMP })
        assertTrue(r.hasErrors)
        val fixed = LrcValidator.autoFix("[ti:T]\n[00:20.00]B\n[00:10.00]A\n[00:10.00]A", 60_000)
        assertEquals("[ti:T]\n[00:10.00]A\n[00:20.00]B", fixed)
        assertTrue(LrcValidator.validate(fixed, 60_000).isClean)
    }

    @Test
    fun calidad_basuraEInstrumental() {
        assertTrue(LyricsQuality.assess("Lyrics provided by www.example.com").isSuspicious)
        assertTrue(LyricsQuality.assess("no lyrics").isSuspicious)
        assertFalse(LyricsQuality.assess("[Instrumental]").isSuspicious)
        assertFalse(LyricsQuality.assess("Línea uno de la canción\nLínea dos con más\nLínea tres final").isSuspicious)
    }

    @Test
    fun ranker_filtraPorDuracion() {
        fun c(id: Long, d: Double, synced: Boolean) = LyricsCandidate(
            LyricsSource.LRCLIB, id, "Canción", "Artista", null, d, true, synced, false, false
        )
        val ranked = LyricsCandidateRanker.rank(
            listOf(c(1, 200.0, false), c(2, 201.0, true), c(3, 240.0, true)),
            "Canción", "Artista", null, 200
        )
        assertEquals(listOf(2L, 1L), ranked.map { it.candidate.remoteId })
        assertEquals(1.0, LyricsCandidateRanker.similarity("Canción (feat. X)", "cancion"), 0.0)
    }
}
