/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 */
package code.name.monkey.retromusic.service.staging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Tests puros de StagingAssetDraft (K1–K3 / N3): estados, expiración, factories. */
class StagingAssetDraftTest {

    private val now = System.currentTimeMillis()

    private fun draft(
        sha: String = "abc123",
        state: StagingDraftState = StagingDraftState.PENDING,
        expiresAt: Long = now + StagingAssetDraft.EXPIRY_MS
    ) = StagingAssetDraft(
        sourceUri = "/storage/emulated/0/Download/test.mp3",
        sourceType = "file",
        sha256 = sha,
        sizeBytes = 44144,
        durationMs = 120_000,
        mimeType = "audio/mpeg",
        rawTitle = "Título crudo",
        rawArtist = "Artista crudo",
        rawAlbum = "Álbum crudo",
        cleanedTitle = null,
        cleanedArtist = null,
        cleanedAlbum = null,
        state = state,
        duplicateOf = null,
        createdAt = now,
        expiresAt = expiresAt
    )

    @Test
    fun fromFile_creaBorradorConEstadoPendiente() {
        // El test debe crear el archivo: en CI /tmp/test.mp3 no existe.
        val file = File.createTempFile("staging-", ".mp3")
        try {
            file.writeBytes(ByteArray(64) { it.toByte() })
            val sha = StagingAssetDraft.sha256Of(file)
            val d = StagingAssetDraft.fromFile(
                file = file,
                sha256 = sha,
                rawTitle = "Título",
                rawArtist = "Artista",
                rawAlbum = "Álbum",
                durationMs = 100_000,
                mimeType = "audio/mpeg"
            )
            assertEquals("file", d.sourceType)
            assertEquals(sha, d.sha256)
            assertEquals("Título", d.rawTitle)
            assertEquals("Artista", d.rawArtist)
            assertEquals("Álbum", d.rawAlbum)
            assertEquals(100_000L, d.durationMs)
            assertEquals(StagingDraftState.PENDING, d.state)
            assertNull(d.cleanedTitle)
            assertNotNull(d.createdAt)
            assertTrue(d.expiresAt > now)
        } finally {
            file.delete()
        }
    }

    @Test
    fun fromUri_creaBorradorConTipoSaf() {
        val d = StagingAssetDraft.fromUri(
            uri = "content://documents/tree/primary%3ADownload/document/primary%3ADownload%2Fa.mp3",
            sha256 = "sha-uri",
            sizeBytes = 1000,
            rawTitle = "URI Título",
            rawArtist = "URI Artista",
            durationMs = 200_000,
            mimeType = "audio/wav"
        )
        assertEquals("saf", d.sourceType)
        assertEquals("sha-uri", d.sha256)
        assertEquals(1000L, d.sizeBytes)
        assertEquals(200_000L, d.durationMs)
        assertEquals("audio/wav", d.mimeType)
        assertEquals(StagingDraftState.PENDING, d.state)
    }

    @Test
    fun asValidated_cambiaEstadoAValidated() {
        val d = draft(state = StagingDraftState.PENDING)
        val v = d.asValidated()
        assertEquals(StagingDraftState.VALIDATED, v.state)
        assertEquals(d.sha256, v.sha256)
    }

    @Test
    fun asDuplicateOf_marcaEstadoYGuardaId() {
        val d = draft(state = StagingDraftState.PENDING)
        val dup = d.asDuplicateOf(42L)
        assertEquals(StagingDraftState.DUPLICATE, dup.state)
        assertEquals(42L, dup.duplicateOf)
        assertEquals(d.sha256, dup.sha256)
    }

    @Test
    fun asConfirmed_yAsDiscarded_yAsSaved_cambianEstado() {
        val d = draft(state = StagingDraftState.PENDING)
        assertEquals(StagingDraftState.CONFIRMED, d.asConfirmed().state)
        assertEquals(StagingDraftState.DISCARDED, d.asDiscarded().state)
        assertEquals(StagingDraftState.SAVED, d.asSaved().state)
    }

    @Test
    fun withCleanedMetadata_actualizaMetadatosLimpiados() {
        val d = draft()
        val c = d.withCleanedMetadata("Título Limpio", "Artista Limpio", "Álbum Limpio")
        assertEquals("Título Limpio", c.cleanedTitle)
        assertEquals("Artista Limpio", c.cleanedArtist)
        assertEquals("Álbum Limpio", c.cleanedAlbum)
        assertEquals("Título crudo", c.rawTitle) // raw no cambia
    }

    @Test
    fun isExpired_devuelveTrueSiExpiro() {
        val d = draft(expiresAt = now - 1000)
        assertTrue(d.isExpired())
    }

    @Test
    fun isExpired_devuelveFalseSiNoExpiro() {
        val d = draft(expiresAt = now + StagingAssetDraft.EXPIRY_MS)
        assertFalse(d.isExpired())
    }

    @Test
    fun estadosValidos_todosLosEstadosSePuedenAsignar() {
        for (state in StagingDraftState.values()) {
            val d = draft(state = state)
            assertEquals(state, d.state)
        }
    }
}