package code.name.monkey.retromusic.service.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchConfidenceTest {

    private val perfect = MatchSignals(
        fingerprintScore = 98f,
        localTitle = "Gasolina",
        localArtist = "Daddy Yankee",
        localDurationSeconds = 192,
        candidateTitle = "Gasolina",
        candidateArtist = "Daddy Yankee",
        candidateAlbum = "Barrio Fino",
        candidateDurationSeconds = 193,
        siblingAlbumVotes = 4,
        siblingCount = 5,
        hasCover = true
    )

    @Test
    fun perfectMatchIsHigh() {
        val report = MatchConfidence.score(perfect)
        assertTrue(report.score >= 90)
        assertEquals(ConfidenceLevel.HIGH, report.level)
        assertTrue(report.passes(MatchConfidence.DEFAULT_THRESHOLD))
    }

    @Test
    fun durationVetoForcesReviewEvenWithStrongFingerprint() {
        val report = MatchConfidence.score(perfect.copy(candidateDurationSeconds = 320))
        assertTrue(SignalKind.DURATION in report.vetoes)
        assertEquals(ConfidenceLevel.LOW, report.level)
        assertFalse(report.passes(0))
    }

    @Test
    fun weakFingerprintIsVetoed() {
        val report = MatchConfidence.score(perfect.copy(fingerprintScore = 30f))
        assertTrue(SignalKind.FINGERPRINT in report.vetoes)
        assertFalse(report.passes(MatchConfidence.DEFAULT_THRESHOLD))
    }

    @Test
    fun wrongTitleAndArtistLowersScore() {
        val good = MatchConfidence.score(perfect).score
        val bad = MatchConfidence.score(
            perfect.copy(candidateTitle = "Lo Que Pasó, Pasó", candidateArtist = "Don Omar")
        ).score
        assertTrue(bad < good - 20)
    }

    @Test
    fun missingSignalsAreRenormalized() {
        val report = MatchConfidence.score(
            MatchSignals(
                localTitle = "Despacito",
                localArtist = "Luis Fonsi",
                candidateTitle = "Despacito",
                candidateArtist = "Luis Fonsi feat. Daddy Yankee"
            )
        )
        assertTrue(report.score >= 90)
        assertTrue(report.contributions.none { it.kind == SignalKind.FINGERPRINT })
        assertEquals(1.0, report.contributions.sumOf { it.weight }, 1e-9)
    }

    @Test
    fun singleTextSignalIsCapped() {
        val report = MatchConfidence.score(MatchSignals(localTitle = "Tema", candidateTitle = "Tema"))
        assertTrue(report.score <= 60)
    }

    @Test
    fun emptySignalsGiveZero() {
        val report = MatchConfidence.score(MatchSignals())
        assertEquals(0, report.score)
        assertEquals(ConfidenceLevel.LOW, report.level)
    }

    @Test
    fun unknownArtistIsIgnoredNotPenalized() {
        val withUnknown = MatchConfidence.score(perfect.copy(localArtist = "<unknown>"))
        assertTrue(withUnknown.contributions.none { it.kind == SignalKind.ARTIST })
        assertTrue(withUnknown.score >= 90)
    }

    @Test
    fun fileNameFallbackMatchesArtistDashTitle() {
        val report = MatchConfidence.score(
            MatchSignals(
                localTitle = "",
                fileName = "Daddy Yankee - Gasolina (Official Video)",
                candidateTitle = "Gasolina",
                fingerprintScore = 90f
            )
        )
        assertEquals(1.0, report.valueOf(SignalKind.TITLE)!!, 1e-9)
    }

    @Test
    fun accentsAndCaseAreNormalized() {
        assertEquals(1.0, MatchConfidence.similarity("Canción Ñandú", "cancion nandu"), 1e-9)
    }

    @Test
    fun folderMatchOnlyCountsWhenItHits() {
        val generic = MatchConfidence.score(perfect.copy(folderName = "Download"))
        assertTrue(generic.contributions.none { it.kind == SignalKind.FOLDER })
        val hit = MatchConfidence.score(perfect.copy(folderName = "Daddy Yankee - Barrio Fino (2004)"))
        assertEquals(1.0, hit.valueOf(SignalKind.FOLDER)!!, 1e-9)
    }

    @Test
    fun siblingsVoteThroughFactory() {
        val siblings = listOf(
            SiblingInfo("/m/Barrio Fino/02.mp3", "Barrio Fino"),
            SiblingInfo("/m/Barrio Fino/03.mp3", null, candidateAlbum = "Barrio Fino"),
            SiblingInfo("/m/Barrio Fino/04.mp3", "Otro"),
            SiblingInfo("/m/Otra carpeta/01.mp3", "Barrio Fino")
        )
        val signals = MatchSignalsFactory.build(
            local = LocalTrackInfo("/m/Barrio Fino/01.mp3", "Gasolina", "Daddy Yankee", null, 192),
            fingerprintScore = 95f,
            candidateTitle = "Gasolina",
            candidateArtist = "Daddy Yankee",
            candidateAlbum = "Barrio Fino",
            candidateDurationSeconds = 192,
            siblings = siblings
        )
        assertEquals(3, signals.siblingCount)
        assertEquals(2, signals.siblingAlbumVotes)
        assertEquals("Barrio Fino", signals.folderName)
    }

    @Test
    fun syncedLyricsDetection() {
        assertTrue(MatchSignalsFactory.looksSynced("[00:12.34]Hola"))
        assertFalse(MatchSignalsFactory.looksSynced("Hola\nmundo"))
    }
}
