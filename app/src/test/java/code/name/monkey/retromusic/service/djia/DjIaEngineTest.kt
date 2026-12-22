package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DjIaEngineTest {
    @Test
    fun liveCommandsIncreaseAndDecreaseEnergy() {
        val rules = DjIaEngine.MixRules(targetEnergy = 0.5f)
        val more = DjIaEngine.applyLiveCommand(rules, "más energía")
        val lower = DjIaEngine.applyLiveCommand(rules, "baja el ritmo")

        assertTrue(more.targetEnergy > rules.targetEnergy)
        assertTrue(lower.targetEnergy < rules.targetEnergy)
    }

    @Test
    fun detectsVersionLabelsWithoutUsingNetwork() {
        val live = DjIaEngine.detectVersion("Song", "Live at Arena")
        val acoustic = DjIaEngine.detectVersion("Song (Acoustic)")

        assertEquals("Live", live.label)
        assertEquals("Acoustic", acoustic.label)
    }

    @Test
    fun keywordAnalysisReturnsKnownMood() {
        val insight = DjIaEngine.analyzeLyrics("dance party happy feliz bailando")

        assertEquals(DjIaEngine.Mood.HAPPY, insight.mood)
        assertTrue(insight.energy > 0.5f)
    }

    @Test
    fun storedAudioEnergyChangesMixOrdering() {
        val acoustic = song(1, "Acoustic")
        val remix = song(2, "Remix")
        val result = DjIaEngine.buildMix(
            candidates = listOf(acoustic, remix),
            rules = DjIaEngine.MixRules(
                targetEnergy = 0.9f,
                maxMinutes = 10,
                avoidSameArtist = false,
                avoidSameAlbum = false
            ),
            featuresBySongId = mapOf(
                acoustic.id to DjIaEngine.MixAudioFeatures(energy = 0.1f),
                remix.id to DjIaEngine.MixAudioFeatures(energy = 0.9f)
            )
        )

        assertEquals(remix.id, result.songs.first().id)
    }

    @Test
    fun mixBuildsEnergyBlocksWithinDurationLimit() {
        val songs = listOf(
            song(1, "Very low", 120_000L),
            song(2, "Low", 120_000L),
            song(3, "Warm", 120_000L),
            song(4, "Lift", 120_000L),
            song(5, "High", 120_000L),
            song(6, "Peak", 120_000L)
        )
        val result = DjIaEngine.buildMix(
            candidates = songs,
            rules = DjIaEngine.MixRules(
                targetEnergy = 0.8f,
                maxMinutes = 10,
                avoidSameArtist = false,
                avoidSameAlbum = false
            ),
            featuresBySongId = mapOf(
                1L to DjIaEngine.MixAudioFeatures(energy = 0.15f),
                2L to DjIaEngine.MixAudioFeatures(energy = 0.2f),
                3L to DjIaEngine.MixAudioFeatures(energy = 0.35f),
                4L to DjIaEngine.MixAudioFeatures(energy = 0.7f),
                5L to DjIaEngine.MixAudioFeatures(energy = 0.85f),
                6L to DjIaEngine.MixAudioFeatures(energy = 0.95f)
            )
        )

        assertEquals(
            listOf(
                DjIaEngine.MixPhase.WARM_UP,
                DjIaEngine.MixPhase.MAIN_SET,
                DjIaEngine.MixPhase.WIND_DOWN
            ),
            result.blocks.map { it.phase }
        )
        assertEquals(5, result.songs.size)
        assertTrue(result.totalMinutes <= 10)
        assertEquals(result.songs, result.blocks.flatMap { it.songs })
        val energyById = mapOf(
            1L to 0.15f,
            2L to 0.2f,
            3L to 0.35f,
            4L to 0.7f,
            5L to 0.85f,
            6L to 0.95f
        )
        val warmUpEnergy = result.blocks[0].songs.map { energyById.getValue(it.id) }.average()
        val mainSetEnergy = result.blocks[1].songs.map { energyById.getValue(it.id) }.average()
        val windDownEnergy = result.blocks[2].songs.map { energyById.getValue(it.id) }.average()
        assertTrue(warmUpEnergy < mainSetEnergy)
        assertTrue(windDownEnergy < mainSetEnergy)
    }

    @Test
    fun continuousAlbumsDisableCrossfadeBetweenTracks() {
        val liveOne = song(1, "First Song")
        val liveTwo = Song(
            id = 2,
            title = "Second Song",
            trackNumber = 2,
            year = 2020,
            duration = 60_000L,
            data = "",
            dateModified = 0L,
            albumName = "Live at Arena",
            albumId = 10,
            artistId = 1,
            artistName = "Live Artist",
            composer = null,
            albumArtist = null
        )
        val liveStart = Song(
            id = liveOne.id,
            title = liveOne.title,
            trackNumber = liveOne.trackNumber,
            year = liveOne.year,
            duration = liveOne.duration,
            data = liveOne.data,
            dateModified = liveOne.dateModified,
            albumName = "Live at Arena",
            albumId = 10,
            artistId = liveOne.artistId,
            artistName = liveOne.artistName,
            composer = liveOne.composer,
            albumArtist = liveOne.albumArtist
        )

        assertTrue(!DjIaEngine.shouldCrossfade(liveStart, liveTwo))
    }

    @Test
    fun differentAlbumsKeepCrossfadeEnabled() {
        val first = song(1, "First")
        val second = Song(
            id = 2,
            title = "Second",
            trackNumber = 1,
            year = 2020,
            duration = 60_000L,
            data = "",
            dateModified = 0L,
            albumId = 20,
            albumName = "Second album",
            artistId = 2,
            artistName = "Second Artist",
            composer = null,
            albumArtist = null
        )

        assertTrue(DjIaEngine.shouldCrossfade(first, second))
    }

    private fun song(id: Long, title: String, duration: Long = 60_000L) = Song(
        id = id,
        title = title,
        trackNumber = 1,
        year = 2020,
        duration = duration,
        data = "",
        dateModified = 0L,
        albumId = id,
        albumName = title,
        artistId = id,
        artistName = title,
        composer = null,
        albumArtist = null
    )
}
