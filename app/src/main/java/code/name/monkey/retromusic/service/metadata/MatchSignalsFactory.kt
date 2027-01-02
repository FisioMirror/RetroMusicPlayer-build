/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.metadata

import java.io.File

/** Tags actuales de un archivo local, tal como los ve el editor o la automatización. */
data class LocalTrackInfo(
    val path: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationSeconds: Int?
)

/**
 * Un «hermano» de carpeta: otro archivo en el mismo directorio. [album] es su tag actual y
 * [candidateAlbum] el álbum de su mejor candidato si ya se identificó (automatización).
 */
data class SiblingInfo(
    val path: String,
    val album: String?,
    val candidateAlbum: String? = null
)

/** A2/C6 — Arma [MatchSignals] a partir de la pista local, el candidato y sus hermanos. */
object MatchSignalsFactory {

    fun build(
        local: LocalTrackInfo,
        fingerprintScore: Float?,
        candidateTitle: String?,
        candidateArtist: String?,
        candidateAlbum: String?,
        candidateDurationSeconds: Int?,
        siblings: List<SiblingInfo>,
        hasCover: Boolean? = null,
        hasSyncedLyrics: Boolean? = null
    ): MatchSignals {
        val file = File(local.path)
        val parent = file.parentFile
        val sameFolder = siblings.filter { it.path != local.path && File(it.path).parentFile == parent }
        val votes = if (candidateAlbum.isNullOrBlank()) 0 else sameFolder.count { sibling ->
            listOfNotNull(sibling.candidateAlbum, sibling.album).any { album ->
                album.isNotBlank() && MatchConfidence.similarity(album, candidateAlbum) >= 0.85
            }
        }
        return MatchSignals(
            fingerprintScore = fingerprintScore,
            localTitle = local.title,
            localArtist = local.artist,
            localAlbum = local.album,
            fileName = file.nameWithoutExtension.takeIf { it.isNotBlank() },
            folderName = parent?.name,
            localDurationSeconds = local.durationSeconds,
            candidateTitle = candidateTitle,
            candidateArtist = candidateArtist,
            candidateAlbum = candidateAlbum,
            candidateDurationSeconds = candidateDurationSeconds,
            siblingAlbumVotes = votes,
            siblingCount = sameFolder.size,
            hasCover = hasCover,
            hasSyncedLyrics = hasSyncedLyrics
        )
    }

    /** Heurística: el texto de letra trae marcas de tiempo LRC. */
    fun looksSynced(lyrics: String?): Boolean =
        lyrics != null && Regex("\\[\\d{1,2}:\\d{2}(?:[.:]\\d{1,3})?]").containsMatchIn(lyrics)
}
