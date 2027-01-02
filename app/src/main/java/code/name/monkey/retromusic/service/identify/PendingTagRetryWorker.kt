/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.identify

import android.content.Context
import android.media.MediaScannerConnection
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.tageditor.TagWriter
import code.name.monkey.retromusic.network.CoverArtService
import code.name.monkey.retromusic.network.OnlineTrackCandidate
import code.name.monkey.retromusic.repository.IdentifiedTrack
import code.name.monkey.retromusic.repository.PendingTagItem
import code.name.monkey.retromusic.repository.PendingTagQueueRepository
import code.name.monkey.retromusic.repository.PendingTagReviewCandidate
import code.name.monkey.retromusic.repository.PendingTagRetryPolicy
import code.name.monkey.retromusic.service.tagflow.TagAutoWritePolicy
import code.name.monkey.retromusic.service.tagflow.TagAutoWriteSettings
import code.name.monkey.retromusic.service.tagflow.TagAutoWriteSettingsStore
import code.name.monkey.retromusic.service.tagflow.TagSnapshot
import code.name.monkey.retromusic.service.tagflow.TagSnapshotCapture
import code.name.monkey.retromusic.service.tagflow.TagSnapshotStore
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.util.logE
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import org.koin.core.context.GlobalContext

/**
 * C5 — busca candidatos para items vencidos.
 *
 * Por defecto nunca escribe etiquetas: el item queda en awaitingReview hasta que el usuario
 * elige una coincidencia. Si el usuario habilita la escritura automática (opt-in en
 * `TagAutomationActivity`), completa solo campos vacíos con coincidencias de alta confianza,
 * excluyendo la IA y el baúl, guardando antes un backup para deshacer. Si la escritura falla
 * (por ejemplo por storage scopeado en Android 11+), el item pasa a revisión manual y no se
 * reintenta en bucle.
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
        val appContext = applicationContext
        val settingsStore = TagAutoWriteSettingsStore(appContext)
        val settings = settingsStore.load()
        val snapshotStore = if (settings.enabled) {
            runCatching { GlobalContext.get().get<TagSnapshotStore>() }.getOrNull()
        } else {
            null
        }
        val autoWriteActive = settings.enabled && snapshotStore != null
        var autoWritten = 0
        var autoFailed = 0
        var autoReview = 0
        val runSnapshots = mutableListOf<TagSnapshot>()

        for (item in queue.dueSnapshot()) {
            if (VaultSong.isVaultId(item.songId)) continue
            if (autoWriteActive && autoWritten >= settings.maxPerRun) break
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
                val review = PendingTagReviewCandidate(
                    title = candidate.title,
                    artist = candidate.artist,
                    album = candidate.album,
                    genre = candidate.genre,
                    year = candidate.year,
                    score = best.score,
                    source = candidate.source
                )
                if (autoWriteActive && snapshotStore != null) {
                    val outcome = attemptAutoWrite(
                        appContext = appContext,
                        item = item,
                        candidate = candidate,
                        score = best.score,
                        settings = settings,
                        review = review,
                        snapshotStore = snapshotStore,
                        runSnapshots = runSnapshots,
                        queue = queue
                    )
                    when (outcome) {
                        AutoWriteOutcome.WRITTEN -> {
                            autoWritten++
                            continue
                        }
                        AutoWriteOutcome.FAILED -> {
                            autoFailed++
                            autoReview++
                            continue
                        }
                        AutoWriteOutcome.REVIEW -> {
                            autoReview++
                            continue
                        }
                    }
                }
                queue.markReviewReady(item.songId, review)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                queue.recordFailure(item.songId, "Error en el reintento automático")
            }
        }
        if (autoWriteActive && (autoWritten > 0 || autoFailed > 0 || autoReview > 0)) {
            settingsStore.recordRun(autoWritten, autoFailed, autoReview)
        }
        return Result.success()
    }

    private suspend fun attemptAutoWrite(
        appContext: Context,
        item: PendingTagItem,
        candidate: OnlineTrackCandidate,
        score: Float,
        settings: TagAutoWriteSettings,
        review: PendingTagReviewCandidate,
        snapshotStore: TagSnapshotStore,
        runSnapshots: MutableList<TagSnapshot>,
        queue: PendingTagQueueRepository
    ): AutoWriteOutcome {
        val file = File(item.path)
        val isVault = VaultCryptoStore.isVaultPath(appContext, item.path)
        val fileAvailable = !isVault && file.isFile && file.canRead()
        val snapshot = if (fileAvailable) TagSnapshotCapture.capture(file) else null
        val track = IdentifiedTrack(
            acoustId = null,
            mbid = null,
            title = candidate.title,
            artist = candidate.artist,
            album = candidate.album,
            genre = candidate.genre,
            year = candidate.year,
            score = score,
            durationSeconds = candidate.durationSeconds ?: 0,
            coverUrl = candidate.coverUrl,
            source = candidate.source,
            previewUrl = candidate.previewUrl
        )
        val decision = TagAutoWritePolicy.decide(
            settings = settings,
            track = track,
            score = score,
            localTitle = item.title,
            localArtist = item.artist,
            currentFields = snapshot?.standardValues().orEmpty(),
            isVault = isVault,
            fileAvailable = fileAvailable && snapshot != null
        )
        if (!decision.accepted || snapshot == null) {
            queue.markReviewReady(
                item.songId,
                review,
                appContext.getString(R.string.tag_auto_write_review_rejected)
            )
            return AutoWriteOutcome.REVIEW
        }
        val updatedSnapshots = runSnapshots + snapshot
        if (!snapshotStore.save(updatedSnapshots)) {
            queue.markReviewReady(
                item.songId,
                review,
                appContext.getString(R.string.tag_auto_write_review_error_backup)
            )
            return AutoWriteOutcome.FAILED
        }
        if (TagWriter.writeTagFields(appContext, file, decision.fields)) {
            runSnapshots.clear()
            runSnapshots.addAll(updatedSnapshots)
            MediaScannerConnection.scanFile(appContext, arrayOf(item.path), null, null)
            queue.remove(item.songId)
            return AutoWriteOutcome.WRITTEN
        }
        // La escritura falló sin tocar el archivo (p. ej. scoped storage): revertir el undo recién
        // guardado para no dejar un backup de algo que no cambió y derivar a revisión manual.
        if (runSnapshots.isEmpty()) {
            snapshotStore.clear()
        } else {
            snapshotStore.save(runSnapshots)
        }
        queue.markReviewReady(
            item.songId,
            review,
            appContext.getString(R.string.tag_auto_write_review_error_write)
        )
        return AutoWriteOutcome.FAILED
    }

    private enum class AutoWriteOutcome {
        WRITTEN,
        FAILED,
        REVIEW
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
