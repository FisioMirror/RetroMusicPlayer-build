package code.name.monkey.retromusic.repository

import android.content.Context
import code.name.monkey.retromusic.network.HttpRateLimiter
import code.name.monkey.retromusic.network.MbArtist
import code.name.monkey.retromusic.network.ReleaseRadarService
import code.name.monkey.retromusic.service.metadata.ReleaseRadarPlanner
import code.name.monkey.retromusic.service.metadata.ReleaseRadarRelease
import code.name.monkey.retromusic.service.metadata.ReleaseRadarResult
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.PreferenceUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ReleaseRadarRepository(
    private val context: Context,
    private val songRepository: SongRepository,
    private val service: ReleaseRadarService,
    private val enabled: () -> Boolean
) {
    suspend fun loadArtists(): List<String> = withContext(Dispatchers.IO) {
        publicArtists()
    }

    suspend fun search(artists: List<String>): ReleaseRadarResult = withContext(Dispatchers.IO) {
        if (!canSearch()) {
            return@withContext ReleaseRadarResult(emptyList(), 0, 0)
        }
        val available = publicArtists()
        val selected = ReleaseRadarPlanner.publicArtistNames(artists)
            .filter { available.contains(it) }
            .take(ReleaseRadarPlanner.MAX_ARTISTS)
        val releases = mutableListOf<ReleaseRadarRelease>()
        var failed = 0
        for (artist in selected) {
            if (!canSearch()) break
            val mapped = try {
                val search = rateLimited {
                    service.searchArtist(ReleaseRadarPlanner.artistQuery(artist))
                }
                val mbid = selectArtistMbid(search?.artists.orEmpty(), artist)
                if (mbid == null) {
                    null
                } else {
                    val response = rateLimited { service.getArtistReleases(mbid) }
                    if (response == null) {
                        null
                    } else {
                        response.releases.orEmpty().mapNotNull { item ->
                            val title = item.title?.takeIf { it.isNotBlank() }
                                ?: item.releaseGroup?.title?.takeIf { it.isNotBlank() }
                                ?: return@mapNotNull null
                            ReleaseRadarRelease(
                                id = item.id,
                                title = title,
                                artist = artist,
                                date = item.date?.takeIf { it.isNotBlank() }
                                    ?: item.releaseGroup?.firstReleaseDate,
                                type = item.releaseGroup?.primaryType,
                                releaseGroupId = item.releaseGroup?.id
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (mapped == null) {
                failed++
                continue
            }
            releases += ReleaseRadarPlanner.plan(artist, mapped)
        }
        val unique = releases.distinctBy { release ->
            release.id?.takeIf { it.isNotBlank() }
                ?: "${release.artist.lowercase()}|${release.title.lowercase()}|${release.date}"
        }.sortedWith(
            compareByDescending<ReleaseRadarRelease> { ReleaseRadarPlanner.parseDate(it.date)?.time ?: 0L }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
        ).take(ReleaseRadarPlanner.MAX_RELEASES)
        ReleaseRadarResult(unique, selected.size, failed)
    }

    private fun publicArtists(): List<String> = songRepository.songs()
        .filterNot { it.isVaultContent(context) }
        .map { it.artistName }
        .let { ReleaseRadarPlanner.publicArtistNames(it) }

    private fun canSearch(): Boolean = enabled() && PreferenceUtil.networkMetadataEnabled

    private suspend fun <T> rateLimited(block: suspend () -> T): T? = try {
        HttpRateLimiter.withRetryOnRateLimit {
            HttpRateLimiter.acquire(
                HttpRateLimiter.MUSICBRAINZ,
                HttpRateLimiter.MUSICBRAINZ_INTERVAL_MS
            )
            block()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun selectArtistMbid(artists: List<MbArtist>, requested: String): String? {
        val candidates = artists.filter { !it.id.isNullOrBlank() }
        val exact = candidates.firstOrNull { ReleaseRadarPlanner.artistNamesEqual(it.name, requested) }
        return (exact ?: candidates.singleOrNull())?.id
    }
}
