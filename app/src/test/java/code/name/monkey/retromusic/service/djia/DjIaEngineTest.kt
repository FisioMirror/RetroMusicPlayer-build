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
    fun recognizesTextAndVoiceLiveCommands() {
        assertEquals("más energía", DjIaEngine.recognizeLiveCommand("Por favor, más energía"))
        assertEquals("baja el ritmo", DjIaEngine.recognizeLiveCommand("Can we calm down"))
        assertEquals("cambia de vibra", DjIaEngine.recognizeLiveCommand("cambia de vibra"))
        assertEquals("siguiente bloque", DjIaEngine.recognizeLiveCommand("siguiente bloque ahora"))
        assertEquals(null, DjIaEngine.recognizeLiveCommand("pon una canción romántica"))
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
    fun vibeCommandCyclesMoodDeterministicallyAndNeverRepeats() {
        val rules = DjIaEngine.MixRules(targetMood = DjIaEngine.Mood.HAPPY)
        val next = DjIaEngine.applyLiveCommand(rules, "cambia de vibra")

        assertEquals(DjIaEngine.Mood.SAD, next.targetMood)
        assertTrue(next.targetMood != rules.targetMood)

        // Tras recorrer todo el ciclo se vuelve al mood inicial (sin random).
        var current = rules
        repeat(DjIaEngine.Mood.values().count { it != DjIaEngine.Mood.UNKNOWN }) {
            current = DjIaEngine.applyLiveCommand(current, "cambia de vibra")
        }
        assertEquals(DjIaEngine.Mood.HAPPY, current.targetMood)

        // Desde UNKNOWN (mood por defecto) arranca en el primer mood del ciclo.
        val fromUnknown = DjIaEngine.applyLiveCommand(
            DjIaEngine.MixRules(targetMood = DjIaEngine.Mood.UNKNOWN),
            "change vibe"
        )
        assertEquals(DjIaEngine.Mood.HAPPY, fromUnknown.targetMood)
    }

    @Test
    fun sessionTitleCombinesMoodExtrasDurationAndCount() {
        val title = DjIaEngine.sessionTitle(
            DjIaEngine.MixRules(
                targetMood = DjIaEngine.Mood.ENERGETIC,
                maxMinutes = 30,
                deepCuts = true
            ),
            songCount = 5
        )

        assertEquals("Sube la energía · Deep cuts · 30 min · 5 canciones", title)
    }

    @Test
    fun deepCutsPreferLessPlayedSongsWhenPlayCountsAreKnown() {
        val hit = song(1, "Hit")
        val deep = song(2, "Deep")
        val rules = DjIaEngine.MixRules(
            targetEnergy = 0.6f,
            maxMinutes = 5,
            avoidSameArtist = false,
            avoidSameAlbum = false,
            deepCuts = true
        )
        val result = DjIaEngine.buildMix(
            candidates = listOf(hit, deep),
            rules = rules,
            playCountBySongId = mapOf(hit.id to 25)
        )
        assertEquals(deep.id, result.songs.first().id)
    }

    @Test
    fun throwbacksPreferOlderYearsWhenScoresTie() {
        val modern = songWithYear(1, "Modern", 2020)
        val classic = songWithYear(2, "Classic", 1980)
        val base = DjIaEngine.MixRules(
            targetEnergy = 0.6f,
            maxMinutes = 5,
            avoidSameArtist = false,
            avoidSameAlbum = false
        )
        val without = DjIaEngine.buildMix(
            candidates = listOf(modern, classic),
            rules = base
        )
        assertEquals(modern.id, without.songs.first().id)

        val withThrowbacks = DjIaEngine.buildMix(
            candidates = listOf(modern, classic),
            rules = base.copy(throwbacks = true)
        )
        assertEquals(classic.id, withThrowbacks.songs.first().id)
    }

    @Test
    fun artistFatiguePushesRecentlyPlayedArtistDown() {
        val recent = song(1, "Recent")
        val fresh = song(2, "Fresh")
        val rules = DjIaEngine.MixRules(
            targetEnergy = 0.6f,
            maxMinutes = 5,
            avoidSameArtist = false,
            avoidSameAlbum = false
        )
        val withoutFatigue = DjIaEngine.buildMix(
            candidates = listOf(recent, fresh),
            rules = rules
        )
        assertEquals(recent.id, withoutFatigue.songs.first().id)

        val withFatigue = DjIaEngine.buildMix(
            candidates = listOf(recent, fresh),
            rules = rules,
            artistFatigue = mapOf("recent" to 0.5f)
        )
        assertEquals(fresh.id, withFatigue.songs.first().id)
    }

    @Test
    fun buildMixHandlesEmptyLibraryAndZeroMinutes() {
        val empty = DjIaEngine.buildMix(
            candidates = emptyList(),
            rules = DjIaEngine.MixRules(maxMinutes = 45)
        )
        assertTrue(empty.songs.isEmpty())
        assertTrue(empty.blocks.isEmpty())
        assertTrue(empty.title.endsWith("45 min · 0 canciones"))

        val noTime = DjIaEngine.buildMix(
            candidates = listOf(song(1, "One"), song(2, "Two")),
            rules = DjIaEngine.MixRules(maxMinutes = 0)
        )
        assertTrue(noTime.songs.isEmpty())
        assertTrue(noTime.blocks.isEmpty())
        assertTrue(noTime.title.contains("0 min · 0 canciones"))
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
    fun smartMixRanksKnownMatchesAndKeepsUnknownMetadataNeutral() {
        val rules = DjIaEngine.MixRules(
            targetMood = DjIaEngine.Mood.HAPPY,
            targetGenre = "rock",
            targetDecade = 1990,
            minBpm = 110,
            maxBpm = 130
        )
        val matching = songWithYear(10, "Happy", 1996)
        val unknown = songWithYear(11, "Unknown tags", -1)
        val mismatching = songWithYear(12, "Triste", 1984)

        val scores = with(DjIaEngine) {
            listOf(
                matching.mixScore(
                    rules,
                    targetEnergy = 0.65f,
                    features = DjIaEngine.MixAudioFeatures(
                        bpm = 120,
                        mood = "happy",
                        genre = "alternative rock"
                    )
                ),
                unknown.mixScore(rules, 0.65f, null),
                mismatching.mixScore(
                    rules,
                    targetEnergy = 0.65f,
                    features = DjIaEngine.MixAudioFeatures(
                        bpm = 90,
                        mood = "sad",
                        genre = "pop"
                    )
                )
            )
        }

        assertTrue(scores[0] > scores[1])
        assertTrue(scores[1] > scores[2])
    }

    @Test
    fun smartMixDoesNotExcludeTracksWithUnknownRequestedTags() {
        val unknown = songWithYear(20, "Unknown tags", -1)
        val result = DjIaEngine.buildMix(
            candidates = listOf(unknown),
            rules = DjIaEngine.MixRules(
                targetMood = DjIaEngine.Mood.ROMANTIC,
                targetGenre = "jazz",
                targetDecade = 1980,
                minBpm = 100,
                maxBpm = 140,
                maxMinutes = 5,
                avoidSameArtist = false,
                avoidSameAlbum = false
            )
        )

        assertEquals(listOf(unknown.id), result.songs.map { it.id })
    }

    @Test
    fun learnedGenreWeightInfluencesMixOrdering() {
        val rock = song(1, "Rock")
        val pop = song(2, "Pop")
        val result = DjIaEngine.buildMix(
            candidates = listOf(pop, rock),
            rules = DjIaEngine.MixRules(
                targetEnergy = 0.5f,
                maxMinutes = 1,
                avoidSameArtist = false,
                avoidSameAlbum = false
            ),
            featuresBySongId = mapOf(
                rock.id to DjIaEngine.MixAudioFeatures(energy = 0.5f, genre = "Rock"),
                pop.id to DjIaEngine.MixAudioFeatures(energy = 0.5f, genre = "Pop")
            ),
            learnedWeights = LearnedTasteWeights.adjust(
                emptyMap(),
                LearnedTasteWeights.genreKey("Rock"),
                "Rock",
                0.5f
            )
        )

        assertEquals(rock.id, result.songs.first().id)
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

    @Test
    fun smartMixLanguageMatchScoresFull() {
        val rules = DjIaEngine.MixRules(
            targetLanguage = "es",
            maxMinutes = 5,
            avoidSameArtist = false,
            avoidSameAlbum = false
        )
        val song = song(1, "Cancion")
        val scores = with(DjIaEngine) {
            listOf(
                song.mixScore(rules, 0.5f, DjIaEngine.MixAudioFeatures(language = "es")),
                song.mixScore(rules, 0.5f, DjIaEngine.MixAudioFeatures(language = "en")),
                song.mixScore(rules, 0.5f, null),
                song.mixScore(rules, 0.5f, DjIaEngine.MixAudioFeatures(language = "ES-ES"))
            )
        }
        // Igualdad completa (ignoreCase) y prefijo de 2 letras "ES" == "ES": senal 1f
        assertEquals(1f, scores[0], 0.001f)
        assertEquals(1f, scores[3], 0.001f)
        // Idioma distinto: senal 0f
        assertEquals(0.6f, scores[1], 0.001f)
        // Idioma desconocido: senal neutra 0.5f, nunca excluye
        assertEquals(0.8f, scores[2], 0.001f)
        assertTrue(scores[0] > scores[2] && scores[2] > scores[1])
    }

    @Test
    fun targetLanguageBlancoNoAfectaScoreNiPonderacion() {
        val song = song(1, "Track")
        val reglas = DjIaEngine.MixRules(
            targetEnergy = 0.9f,
            maxMinutes = 5,
            avoidSameArtist = false,
            avoidSameAlbum = false
        )
        // targetLanguage = "" (default): no se agrega senal de idioma ni cambia el peso
        val (sinLenguaje, conLenguaje) = with(DjIaEngine) {
            song.mixScore(reglas, 0.9f, DjIaEngine.MixAudioFeatures(language = "es")) to
                song.mixScore(
                    reglas.copy(targetLanguage = "es"),
                    0.9f,
                    DjIaEngine.MixAudioFeatures(language = "es")
                )
        }
        assertEquals(0.6f, sinLenguaje, 0.001f)
        assertEquals(0.76f, conLenguaje, 0.001f)
    }

    @Test
    fun mixRulesPorDefectoNoCambiaScoresExistentes() {
        val song = song(1, "Track")
        val features = DjIaEngine.MixAudioFeatures(bpm = 120, energy = 0.8f, mood = "happy", genre = "rock", year = 2000)
        val reglas = DjIaEngine.MixRules(
            targetEnergy = 0.7f,
            targetMood = DjIaEngine.Mood.HAPPY,
            targetGenre = "rock",
            targetDecade = 2000,
            minBpm = 100,
            maxBpm = 140
        )
        // Features con lenguaje pero reglas en blanco: el lenguaje se ignora por completo
        val conLenguaje = DjIaEngine.MixAudioFeatures(
            bpm = 120, energy = 0.8f, mood = "happy", genre = "rock", year = 2000, language = "es"
        )
        with(DjIaEngine) {
            // targetLanguage en blanco: misma senal y mismo peso que antes del campo
            assertEquals(
                song.mixScore(reglas, 0.7f, features),
                song.mixScore(reglas.copy(targetLanguage = ""), 0.7f, features),
                0.001f
            )
            assertEquals(
                song.mixScore(reglas, 0.7f, conLenguaje),
                song.mixScore(reglas, 0.7f, features),
                0.001f
            )
        }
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

    private fun songWithYear(id: Long, title: String, year: Int) = Song(
        id = id,
        title = title,
        trackNumber = 1,
        year = year,
        duration = 60_000L,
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
