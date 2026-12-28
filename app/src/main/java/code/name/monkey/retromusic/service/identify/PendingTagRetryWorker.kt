/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.identify

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import code.name.monkey.retromusic.network.CoverArtService
import code.name.monkey.retromusic.repository.PendingTagQueueRepository
import code.name.monkey.retromusic.repository.PendingTagReviewCandidate
import code.name.monkey.retromusic.repository.PendingTagRetryPolicy
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.util.logE
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import org.koin.core.context.GlobalContext

/**
 * C5 — busca candidatos para items vencidos, pero nunca escribe etiquetas.
 * El item queda en awaitingReview hasta que el usuario elige una coincidencia.
 */
class PendingTagRetryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!PreferenceUtil.networkMetadataEnabled) return Result.success()
        val queue = runCatching { GlobalContext.get().get<PendingTagQueueRepository>() }
            .getOrNull() ?: return Result.failure()
        val covers = runCatching { GlobalContext.get().get<CoverArtService>() }
            .getOrNull() ?: return Result.failure()

        for (item in queue.dueSnapshot()) {
            if (VaultSong.isVaultId(item.songId)) continue
            try {
                val candidates = covers.searchTrackCandidates(item.title, item.artist)
                val best = PendingTagRetryPolicy.rank(
                    title = item.title,
                    artist = item.artist,
                    localDurationSeconds = item.durationSeconds,
                    candidates = candidates
                ).firstOrNull()
                if (best == null) {
                    queue.recordFailure(item.songId, "Sin coincidencias en el reintento automático")
                    continue
                }
                val candidate = best.candidate
                queue.markReviewReady(
                    item.songId,
                    PendingTagReviewCandidate(
                        title = candidate.title,
                        artist = candidate.artist,
                        album = candidate.album,
                        genre = candidate.genre,
                        year = candidate.year,
                        score = best.score,
                        source = candidate.source
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                queue.recordFailure(item.songId, "Error en el reintento automático")
            }
        }
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "pending_tag_candidate_refresh"

        fun schedule(context: Context) {
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = PeriodicWorkRequestBuilder<PendingTagRetryWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            } catch (e: IllegalStateException) {
                // Robolectric no ejecuta AndroidX Startup; en dispositivo el provider sí lo hace.
                logE("WorkManager no disponible para reintento automático (${e.javaClass.simpleName})")
            }
        }
    }
}
