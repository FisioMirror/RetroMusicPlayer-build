package code.name.monkey.retromusic.service.tagclean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleCleanEngineTest {

    private val all = TitleCleanRules(enabledMarkers = CleanMarker.values().toSet())

    private fun tag(title: String, rules: TitleCleanRules = all) =
        TitleCleanEngine.clean(title, rules, includeVersionMarkers = true).title

    @Test
    fun legacyRulesBehaveAsBefore() {
        val legacy = TitleCleanRules.LEGACY
        assertEquals("Tema", TitleCleanEngine.clean("Tema (Official Video) [HD]", legacy).title)
        assertEquals("Mi Audio", TitleCleanEngine.clean("Mi Audio", legacy).title)
        assertEquals("(Official Video)", TitleCleanEngine.clean("(Official Video)", legacy).title)
        assertEquals("Tema (Remix)", TitleCleanEngine.clean("Tema (Remix)", legacy).title)
    }

    @Test
    fun defaultJunkMarkersAreRemoved() {
        assertEquals("Tema", TitleCleanEngine.clean("Tema (Preview)").title)
        assertEquals("Tema", TitleCleanEngine.clean("Tema [YouTube]").title)
        assertEquals("Tema", TitleCleanEngine.clean("Tema - Free Download").title)
        // «Spotify Singles» / «Spotify Sessions» son lanzamientos reales.
        assertEquals("Tema - Spotify Singles", TitleCleanEngine.clean("Tema - Spotify Singles").title)
    }

    @Test
    fun versionMarkersOnlyWhenEnabledAndWritingTags() {
        assertEquals("Tema", tag("Tema (Nightcore)"))
        assertEquals("Tema", tag("Nightcore - Tema"))
        assertEquals("Tema", tag("[Nightcore] Tema (Official Video)"))
        assertEquals("Tema", tag("Tema (8D Audio)"))
        assertEquals("Tema", tag("Tema (Slowed + Reverb)"))
        assertEquals("Tema", tag("Tema [sped up]"))
        assertEquals("Tema", tag("Tema - 2011 Remaster"))
        assertEquals("Tema", tag("Tema (Remastered 2009)"))
        assertEquals("Tema", tag("Tema (DJ Snake Remix)"))
        assertEquals("Tema", tag("Tema - Radio Edit"))
        assertEquals("Tema", tag("Tema (Live at Wembley)"))
        assertEquals("Tema", tag("Tema (En vivo)"))
        assertEquals("Tema", tag("Tema (Acústico)"))
        // Búsqueda/DJ: aunque estén activas, las versiones se conservan.
        assertEquals(
            "Tema (Slowed + Reverb)",
            TitleCleanEngine.clean("Tema (Slowed + Reverb)", all, includeVersionMarkers = false).title
        )
        // Desactivadas: no se tocan.
        assertEquals("Tema (Remix)", tag("Tema (Remix)", TitleCleanRules.DEFAULT))
    }

    @Test
    fun edgeCasesNeverMutilateTitles() {
        assertEquals("Live Forever", tag("Live Forever"))
        assertEquals("Remix", tag("Remix"))
        assertEquals("Nightcore", tag("Nightcore"))
        assertEquals("Lift", tag("Lift", all.copy(featMode = FeatMode.MOVE_TO_ARTIST)))
        assertEquals("", tag("   "))
    }

    @Test
    fun featCanBeKeptRemovedOrMovedToArtist() {
        assertEquals("Tema (feat. Bad Bunny)", tag("Tema (feat. Bad Bunny) [Official Video]"))

        val moved = TitleCleanEngine.clean(
            "Tema (feat. Bad Bunny) [Official Video]",
            all.copy(featMode = FeatMode.MOVE_TO_ARTIST)
        )
        assertEquals("Tema", moved.title)
        assertEquals(listOf("Bad Bunny"), moved.featuredArtists)

        val trailing = TitleCleanEngine.clean(
            "Tema ft. Rosalía (Remix)",
            TitleCleanRules.LEGACY.copy(featMode = FeatMode.MOVE_TO_ARTIST)
        )
        assertEquals("Tema (Remix)", trailing.title)
        assertEquals(listOf("Rosalía"), trailing.featuredArtists)

        val removed = TitleCleanEngine.clean(
            "Tema feat. A & B",
            TitleCleanRules.LEGACY.copy(featMode = FeatMode.REMOVE)
        )
        assertEquals("Tema", removed.title)
        assertTrue(removed.featuredArtists.isEmpty())
        assertTrue(removed.changed)
    }

    @Test
    fun mergeArtistDoesNotDuplicateGuests() {
        assertEquals("A feat. B", TitleCleanEngine.mergeArtist("A", listOf("B")))
        assertEquals("A feat. B", TitleCleanEngine.mergeArtist("A feat. B", listOf("B")))
        assertEquals("A feat. B, C", TitleCleanEngine.mergeArtist("A", listOf("B & C")))
        assertEquals("Rosalía", TitleCleanEngine.mergeArtist("", listOf("Rosalía")))
        assertEquals("A, Rosalia", TitleCleanEngine.mergeArtist("A, Rosalia", listOf("Rosalía")))
        // Comparación por nombre completo, no por subcadena.
        assertEquals("Abba feat. B", TitleCleanEngine.mergeArtist("Abba", listOf("B")))
    }

    @Test
    fun customMarkersAndExceptions() {
        val custom = TitleCleanRules.DEFAULT.copy(customMarkers = listOf("Prod. by X", "re:prod\\.?\\s+\\w+"))
        assertEquals("Tema", TitleCleanEngine.clean("Tema (Prod. by X)", custom).title)
        assertEquals("Tema", TitleCleanEngine.clean("Tema [prod Y]", custom).title)

        val protected = TitleCleanRules.DEFAULT.copy(exceptions = listOf("audio"))
        val result = TitleCleanEngine.clean("Audio (Official Video)", protected)
        assertEquals("Audio (Official Video)", result.title)
        assertTrue(result.protectedByException)
        assertFalse(result.changed)
    }

    @Test
    fun invalidCustomRegexIsRejectedAndIgnored() {
        assertNotNull(TitleCleanEngine.validateCustomMarker("re:(abc"))
        assertNotNull(TitleCleanEngine.validateCustomMarker("re:.*"))
        assertNull(TitleCleanEngine.validateCustomMarker("Prod. by X"))
        val broken = TitleCleanRules.DEFAULT.copy(customMarkers = listOf("re:(abc"))
        assertEquals("Tema", TitleCleanEngine.clean("Tema (HD)", broken).title)
    }

    @Test
    fun reportsRemovedFragmentsForPreview() {
        val result = TitleCleanEngine.clean("Tema (Official Video) [HD]")
        assertEquals(listOf("[HD]", "(Official Video)"), result.removed)
    }
}
