package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.repository.PlayEventRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistFatigueDecayTest {

    private val now = 10_000_000L

    private fun event(
        artist: String,
        startedAt: Long = now,
        msPlayed: Long = 60_000L,
        completed: Boolean = true,
        skipped: Boolean = false,
        inVault: Boolean = false
    ) = PlayEventRow(
        songId = 1L,
        title = "T",
        artist = artist,
        album = "A",
        startedAt = startedAt,
        msPlayed = msPlayed,
        completed = completed,
        skipped = skipped,
        inVault = inVault,
        source = "test"
    )

    @Test
    fun emptyEventsProduceNoPenalties() {
        assertTrue(ArtistFatigueDecay.penalties(emptyList(), now).isEmpty())
    }

    @Test
    fun completedPlayNowGetsBasePenalty() {
        val penalties = ArtistFatigueDecay.penalties(listOf(event("Daft Punk")), now)
        assertEquals(0.25f, penalties["daft punk"] ?: 0f, 0.0001f)
    }

    @Test
    fun partialPlayCountsHalfAndZeroPlayedIsIgnored() {
        val penalties = ArtistFatigueDecay.penalties(
            listOf(
                event("Daft Punk", msPlayed = 10_000L, completed = false, skipped = false),
                event("Daft Punk", msPlayed = 0L, completed = false, skipped = false)
            ),
            now
        )
        assertEquals(0.125f, penalties["daft punk"] ?: 0f, 0.0001f)
    }

    @Test
    fun quickSkipDoesNotPenalize() {
        val penalties = ArtistFatigueDecay.penalties(
            listOf(event("Daft Punk", msPlayed = 5_000L, completed = false, skipped = true)),
            now
        )
        assertTrue(penalties.isEmpty())
    }

    @Test
    fun slowSkipDoesNotPenalize() {
        val penalties = ArtistFatigueDecay.penalties(
            listOf(event("Daft Punk", msPlayed = 40_000L, completed = false, skipped = true)),
            now
        )
        assertTrue(penalties.isEmpty())
    }

    @Test
    fun decaysWithHalfLife() {
        val config = ArtistFatigueDecay.Config(windowMs = 10_000L, halfLifeMs = 1_000L)
        val oneHalfLife = ArtistFatigueDecay.penalties(
            listOf(event("Daft Punk", startedAt = now - 1_000L)),
            now,
            config = config
        )
        val twoHalfLives = ArtistFatigueDecay.penalties(
            listOf(event("Daft Punk", startedAt = now - 2_000L)),
            now,
            config = config
        )
        assertEquals(0.125f, oneHalfLife["daft punk"] ?: 0f, 0.0001f)
        assertEquals(0.0625f, twoHalfLives["daft punk"] ?: 0f, 0.0001f)
    }

    @Test
    fun ignoresEventsOutsideWindowAndFutureEvents() {
        val config = ArtistFatigueDecay.Config(windowMs = 10_000L)
        val old = ArtistFatigueDecay.penalties(
            listOf(event("Daft Punk", startedAt = now - 20_000L)),
            now,
            config = config
        )
        val future = ArtistFatigueDecay.penalties(
            listOf(event("Daft Punk", startedAt = now + 1_000L)),
            now,
            config = config
        )
        assertTrue(old.isEmpty())
        assertTrue(future.isEmpty())
    }

    @Test
    fun vaultEventsIgnoredByDefaultAndIncludedOnRequest() {
        val events = listOf(event("Daft Punk", inVault = true))
        assertTrue(ArtistFatigueDecay.penalties(events, now).isEmpty())
        val included = ArtistFatigueDecay.penalties(events, now, includeVault = true)
        assertEquals(0.25f, included["daft punk"] ?: 0f, 0.0001f)
    }

    @Test
    fun capsPenaltyAtMaxPenalty() {
        val events = (1..20).map { event("Daft Punk") }
        val penalties = ArtistFatigueDecay.penalties(events, now)
        assertEquals(0.5f, penalties["daft punk"] ?: 0f, 0.0001f)
    }

    @Test
    fun normalizesArtistNamesAndAccumulates() {
        val config = ArtistFatigueDecay.Config(penaltyScale = 0.1f, maxPenalty = 1f)
        val penalties = ArtistFatigueDecay.penalties(
            listOf(event("  Daft Punk "), event("daft punk")),
            now,
            config = config
        )
        assertEquals(0.2f, penalties["daft punk"] ?: 0f, 0.0001f)
    }

    @Test
    fun blankArtistIsIgnored() {
        assertTrue(ArtistFatigueDecay.penalties(listOf(event("   ")), now).isEmpty())
    }

    @Test
    fun penaltyForNormalizesLookup() {
        val penalties = ArtistFatigueDecay.penalties(listOf(event("Daft Punk")), now)
        assertEquals(0.25f, ArtistFatigueDecay.penaltyFor(penalties, " DAFT PUNK "), 0.0001f)
        assertEquals(0f, ArtistFatigueDecay.penaltyFor(penalties, "Other"), 0.0001f)
        assertEquals(0f, ArtistFatigueDecay.penaltyFor(penalties, "  "), 0.0001f)
    }

    @Test
    fun invalidConfigReturnsEmpty() {
        val noWindow = ArtistFatigueDecay.Config(windowMs = 0L)
        val noScale = ArtistFatigueDecay.Config(penaltyScale = 0f)
        assertTrue(ArtistFatigueDecay.penalties(listOf(event("Daft Punk")), now, config = noWindow).isEmpty())
        assertTrue(ArtistFatigueDecay.penalties(listOf(event("Daft Punk")), now, config = noScale).isEmpty())
    }
}
