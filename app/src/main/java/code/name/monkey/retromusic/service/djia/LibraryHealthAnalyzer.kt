package code.name.monkey.retromusic.service.djia

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Log
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.health.HealthFlags
import code.name.monkey.retromusic.service.health.HealthFlagsCollection
import code.name.monkey.retromusic.util.filterPublicLibraryHealthSongs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File

/**
 * DJ-D2 — Radar adicional de solo lectura para comprobaciones que el scanner principal no cubre:
 * bitrate bajo, portadas de baja resolución, nombres de archivo sucios y archivos dañados.
 * No modifica tags, archivos ni la base de datos.
 */
object LibraryHealthAnalyzer {

    private const val TAG = "LibraryHealthAnalyzer"
    private const val MIN_COVER_SIZE = 500
    private const val MIN_BITRATE = 128_000

    enum class Severity { INFO, WARNING, CRITICAL }

    enum class IssueType {
        NO_COVER, LOW_RES_COVER, NO_LYRICS, LOW_BITRATE, DIRTY_NAME, CORRUPTED
    }

    data class HealthIssue(
        val songId: Long,
        val title: String,
        val artist: String,
        val filePath: String,
        val type: IssueType,
        val severity: Severity,
        val detail: String
    )

    data class HealthReport(
        val totalSongs: Int,
        val issues: List<HealthIssue>,
        val scannedAt: Long = System.currentTimeMillis(),
        val flags: HealthFlagsCollection = HealthFlagsCollection()
    ) {
        val criticalCount get() = issues.count { it.severity == Severity.CRITICAL }
        val warningCount get() = issues.count { it.severity == Severity.WARNING }
        val infoCount get() = issues.count { it.severity == Severity.INFO }
        val healthScore get() = flags.healthScore
    }

    suspend fun analyzeLibrary(
        context: Context,
        songs: List<Song>,
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ): HealthReport =
        withContext(Dispatchers.IO) {
            val issues = mutableListOf<HealthIssue>()
            val publicSongs = filterPublicLibraryHealthSongs(songs, context)
            onProgress?.invoke(0, publicSongs.size)
            for ((index, song) in publicSongs.withIndex()) {
                currentCoroutineContext().ensureActive()
                if (index > 0 && index % 25 == 0) {
                    onProgress?.invoke(index, publicSongs.size)
                    yield()
                }
                try {
                    analyzeSong(context, song, issues)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Error analizando una canción de biblioteca: ${e.javaClass.simpleName}")
                }
            }
            onProgress?.invoke(publicSongs.size, publicSongs.size)
            val scannedAt = System.currentTimeMillis()
            val issuesBySong = issues.groupBy { it.songId }
            val flags = publicSongs.map { song ->
                HealthFlags.fromIssues(
                    songId = song.id,
                    issues = issuesBySong[song.id].orEmpty().map { it.type.toHealthFlagType() },
                    scannedAt = scannedAt
                )
            }
            HealthReport(
                totalSongs = publicSongs.size,
                issues = issues.sortedWith(
                    compareBy<HealthIssue> { it.severity.ordinal }.thenBy { it.title }
                ),
                scannedAt = scannedAt,
                flags = HealthFlagsCollection.fromFlags(flags)
            )
        }

    private fun IssueType.toHealthFlagType(): HealthFlags.IssueType = when (this) {
        IssueType.NO_COVER -> HealthFlags.IssueType.NO_COVER
        IssueType.LOW_RES_COVER -> HealthFlags.IssueType.LOW_RES_COVER
        IssueType.NO_LYRICS -> HealthFlags.IssueType.NO_LYRICS
        IssueType.LOW_BITRATE -> HealthFlags.IssueType.LOW_BITRATE
        IssueType.DIRTY_NAME -> HealthFlags.IssueType.DIRTY_NAME
        IssueType.CORRUPTED -> HealthFlags.IssueType.CORRUPTED
    }

    private fun analyzeSong(context: Context, song: Song, issues: MutableList<HealthIssue>) {
        val file = File(song.data)
        if (!file.isFile || !file.canRead()) {
            issues.add(
                HealthIssue(
                    songId = song.id,
                    title = song.title,
                    artist = song.artistName,
                    filePath = song.data,
                    type = IssueType.CORRUPTED,
                    severity = Severity.CRITICAL,
                    detail = context.getString(R.string.library_health_detail_missing_file)
                )
            )
            return
        }

        detectDirtyName(context, song, issues)

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(song.data)

            val picture = retriever.embeddedPicture
            if (picture == null) {
                issues.add(
                    HealthIssue(
                        songId = song.id,
                        title = song.title,
                        artist = song.artistName,
                        filePath = song.data,
                        type = IssueType.NO_COVER,
                        severity = Severity.WARNING,
                        detail = context.getString(R.string.library_health_detail_no_cover)
                    )
                )
            } else {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(picture, 0, picture.size, options)
                val width = options.outWidth
                val height = options.outHeight
                if (width > 0 && height > 0 && (width < MIN_COVER_SIZE || height < MIN_COVER_SIZE)) {
                    issues.add(
                        HealthIssue(
                            songId = song.id,
                            title = song.title,
                            artist = song.artistName,
                            filePath = song.data,
                            type = IssueType.LOW_RES_COVER,
                            severity = Severity.INFO,
                            detail = context.getString(
                                R.string.library_health_detail_low_res_cover,
                                width,
                                height
                            )
                        )
                    )
                }
            }

            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull() ?: 0
            if (bitrate in 1 until MIN_BITRATE) {
                issues.add(
                    HealthIssue(
                        songId = song.id,
                        title = song.title,
                        artist = song.artistName,
                        filePath = song.data,
                        type = IssueType.LOW_BITRATE,
                        severity = Severity.WARNING,
                        detail = context.getString(
                            R.string.library_health_detail_low_bitrate,
                            bitrate / 1000
                        )
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            issues.add(
                HealthIssue(
                    songId = song.id,
                    title = song.title,
                    artist = song.artistName,
                    filePath = song.data,
                    type = IssueType.CORRUPTED,
                    severity = Severity.CRITICAL,
                    detail = context.getString(R.string.library_health_read_error_generic)
                )
            )
        } finally {
            runCatching { retriever.release() }
        }

        val lrcFile = file.resolveSibling(file.nameWithoutExtension + ".lrc")
        val txtFile = file.resolveSibling(file.nameWithoutExtension + ".txt")
        if (!lrcFile.exists() && !txtFile.exists()) {
            issues.add(
                HealthIssue(
                    songId = song.id,
                    title = song.title,
                    artist = song.artistName,
                    filePath = song.data,
                    type = IssueType.NO_LYRICS,
                    severity = Severity.INFO,
                    detail = context.getString(R.string.library_health_detail_no_lyrics)
                )
            )
        }
    }

    private fun detectDirtyName(context: Context, song: Song, issues: MutableList<HealthIssue>) {
        val fileName = File(song.data).name
        val patterns = listOf("%20", "[320K]", "[MP3]", "(Official", "(Video)", "_")
        val pattern = patterns.firstOrNull { fileName.contains(it, ignoreCase = true) } ?: return
        issues.add(
            HealthIssue(
                songId = song.id,
                title = song.title,
                artist = song.artistName,
                filePath = song.data,
                type = IssueType.DIRTY_NAME,
                severity = Severity.INFO,
                detail = context.getString(R.string.library_health_detail_dirty_name, pattern)
            )
        )
    }
}
