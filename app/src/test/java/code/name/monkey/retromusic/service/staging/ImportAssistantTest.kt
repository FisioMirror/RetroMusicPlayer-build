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
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.service.staging

import android.app.Application
import android.net.Uri
import code.name.monkey.retromusic.db.VaultItemDao
import code.name.monkey.retromusic.db.VaultItemEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

/** Tests de ImportAssistant: ingestión asistida, dedup y metadatos limpios. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ImportAssistantTest {

    private lateinit var context: android.content.Context
    private lateinit var dao: FakeVaultItemDao
    private lateinit var assistant: ImportAssistant

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        dao = FakeVaultItemDao()
        assistant = ImportAssistant(context, dao, headerValidator = { _, _ -> true })
    }

    @Test
    fun prepareUri_nuevoArchivo_creaBorradorPendiente() = runBlocking {
        val uri = Uri.parse("content://test/audio/uno.mp3")
        val bytes = "audio de prueba".toByteArray()
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes))

        val drafts = assistant.prepareUris(listOf(uri))
        assertEquals(1, drafts.size)

        val draft = drafts[0]
        assertEquals(StagingDraftState.PENDING, draft.state)
        assertNull(draft.duplicateOf)
        assertEquals(bytes.sha256Hex(), draft.sha256)
        assertEquals(bytes.size.toLong(), draft.sizeBytes)
        assertEquals("uno.mp3", draft.rawTitle)
        assertEquals("uno", draft.cleanedTitle)
    }

    @Test
    fun prepareUri_duplicado_estadoDuplicate() = runBlocking {
        val uri = Uri.parse("content://test/audio/duplicado.mp3")
        val bytes = "contenido duplicado".toByteArray()
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes))
        dao.insert(
            VaultItemEntity(
                sha256 = bytes.sha256Hex(),
                blobPath = "/vault/existing.vault",
                uri = "content://test/existing",
                sizeBytes = bytes.size.toLong(),
                durationMs = 100_000,
                addedAt = 1000,
                originalDeleted = false,
                customTitle = "Existente",
                mimeType = "audio/mpeg"
            )
        )

        val draft = assistant.prepareUris(listOf(uri)).single()
        assertEquals(StagingDraftState.DUPLICATE, draft.state)
        assertNotNull(draft.duplicateOf)
    }

    @Test
    fun prepareUri_tituloConSufijo_seLimpia() = runBlocking {
        val uri = Uri.parse("content://test/audio/titulo.mp3")
        shadowOf(context.contentResolver).registerInputStream(
            uri,
            ByteArrayInputStream("audio".toByteArray())
        )

        val draft = assistant.prepareUris(listOf(uri)).single()
        assertNotNull(draft.cleanedTitle)
        assertFalse(draft.cleanedTitle!!.isBlank())
    }

    @Test
    fun prepareUris_variosArchivos_procesaTodos() = runBlocking {
        val uri1 = Uri.parse("content://test/audio/uno.mp3")
        val uri2 = Uri.parse("content://test/audio/dos.mp3")
        shadowOf(context.contentResolver).registerInputStream(
            uri1,
            ByteArrayInputStream("uno".toByteArray())
        )
        shadowOf(context.contentResolver).registerInputStream(
            uri2,
            ByteArrayInputStream("dos".toByteArray())
        )

        val drafts = assistant.prepareUris(listOf(uri1, uri2))
        assertEquals(2, drafts.size)
        assertEquals(2, drafts.count { it.state == StagingDraftState.PENDING })
    }

    @Test
    fun prepareUris_mismoContenido_enElLote_seMarcaDuplicado() = runBlocking {
        val uri1 = Uri.parse("content://test/audio/uno.mp3")
        val uri2 = Uri.parse("content://test/audio/copia.mp3")
        val bytes = "mismo audio".toByteArray()
        shadowOf(context.contentResolver).registerInputStream(uri1, ByteArrayInputStream(bytes))
        shadowOf(context.contentResolver).registerInputStream(uri2, ByteArrayInputStream(bytes))

        val drafts = assistant.prepareUris(listOf(uri1, uri2))
        assertEquals(StagingDraftState.PENDING, drafts[0].state)
        assertEquals(StagingDraftState.DUPLICATE, drafts[1].state)
    }

    @Test
    fun prepareUri_headerInvalido_noQuedaSeleccionable() = runBlocking {
        val invalidAssistant = ImportAssistant(context, dao, headerValidator = { _, _ -> false })
        val uri = Uri.parse("content://test/audio/corrupto.mp3")
        shadowOf(context.contentResolver).registerInputStream(
            uri,
            ByteArrayInputStream("no es audio".toByteArray())
        )

        val draft = invalidAssistant.prepareUris(listOf(uri)).single()
        assertTrue(draft.validationFailed)
        assertTrue(invalidAssistant.pending(listOf(draft)).isEmpty())
    }

    @Test
    fun prepareUri_usaMetadatosEmbebidosYLosLimpia() = runBlocking {
        val metadataAssistant = ImportAssistant(
            context = context,
            vaultItemDao = dao,
            headerValidator = { _, _ -> true },
            metadataReader = { _, _ ->
                AudioMetadata(
                    title = "  Mi Tema (Official Video)  ",
                    artist = "  Artista Real  ",
                    album = "  Álbum Real  ",
                    durationMs = 123_456L
                )
            }
        )
        val uri = Uri.parse("content://test/audio/archivo.mp3")
        shadowOf(context.contentResolver).registerInputStream(
            uri,
            ByteArrayInputStream("audio".toByteArray())
        )

        val draft = metadataAssistant.prepareUris(listOf(uri)).single()
        assertEquals("  Mi Tema (Official Video)  ".trim(), draft.rawTitle)
        assertEquals("Artista Real", draft.rawArtist)
        assertEquals("Álbum Real", draft.rawAlbum)
        assertEquals("Mi Tema", draft.cleanedTitle)
        assertEquals("Artista Real", draft.cleanedArtist)
        assertEquals("Álbum Real", draft.cleanedAlbum)
        assertEquals(123_456L, draft.durationMs)
    }

    @Test
    fun prepareUri_sinMetadatosEmbebidos_caeAlNombreDeArchivo() = runBlocking {
        val metadataAssistant = ImportAssistant(
            context = context,
            vaultItemDao = dao,
            headerValidator = { _, _ -> true },
            metadataReader = { _, _ -> AudioMetadata() }
        )
        val uri = Uri.parse("content://test/audio/desconocido.mp3")
        shadowOf(context.contentResolver).registerInputStream(
            uri,
            ByteArrayInputStream("audio".toByteArray())
        )

        val draft = metadataAssistant.prepareUris(listOf(uri)).single()
        assertEquals("desconocido.mp3", draft.rawTitle)
        assertNull(draft.rawArtist)
        assertNull(draft.rawAlbum)
        assertEquals("desconocido", draft.cleanedTitle)
    }

    @Test
    fun pending_yDuplicate_filtranCorrectamente() = runBlocking {
        val pending = StagingAssetDraft.fromUri(
            uri = "content://test/a.mp3",
            sha256 = "a",
            sizeBytes = 10,
            rawTitle = "A"
        )
        val duplicate = StagingAssetDraft.fromUri(
            uri = "content://test/b.mp3",
            sha256 = "b",
            sizeBytes = 10,
            rawTitle = "B"
        ).asDuplicateOf(1L)

        val all = listOf(pending, duplicate)
        assertEquals(1, assistant.pending(all).size)
        assertEquals(1, assistant.duplicates(all).size)
    }

    private fun ByteArray.sha256Hex(): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        return digest.digest(this).joinToString("") { "%02x".format(it) }
    }

    private class FakeVaultItemDao : VaultItemDao {
        private val entities = mutableMapOf<String, VaultItemEntity>()
        private var nextId = 1L

        override suspend fun insert(item: VaultItemEntity): Long {
            val id = if (item.id == 0L) nextId++ else item.id
            val saved = item.copy(id = id)
            entities[saved.sha256] = saved
            return id
        }

        override suspend fun insertAll(items: List<VaultItemEntity>): List<Long> =
            items.map { insert(it) }

        override suspend fun listAll(): List<VaultItemEntity> = entities.values.toList()

        override suspend fun findBySha256(sha256: String): VaultItemEntity? = entities[sha256]

        override suspend fun findById(id: Long): VaultItemEntity? =
            entities.values.firstOrNull { it.id == id }

        override suspend fun listByIds(ids: List<Long>): List<VaultItemEntity> =
            entities.values.filter { it.id in ids }

        override suspend fun deleteById(id: Long) {
            entities.entries.removeIf { it.value.id == id }
        }

        override suspend fun setOriginalDeleted(id: Long, deleted: Boolean) {
            entities.values.firstOrNull { it.id == id }?.let { entity ->
                entities[entity.sha256] = entity.copy(originalDeleted = deleted)
            }
        }

        override suspend fun updateCustomMetadata(
            id: Long,
            title: String?,
            artist: String?,
            album: String?
        ) {
            entities.values.firstOrNull { it.id == id }?.let { entity ->
                entities[entity.sha256] = entity.copy(
                    customTitle = title,
                    customArtist = artist,
                    customAlbum = album
                )
            }
        }

        override suspend fun clearAll() {
            entities.clear()
        }
    }
}
