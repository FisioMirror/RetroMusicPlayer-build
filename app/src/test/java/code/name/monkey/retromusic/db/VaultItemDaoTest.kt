/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 */
package code.name.monkey.retromusic.db

import android.app.Application
import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** I3 — DAO de `vault_items` contra Room en memoria (índice único por sha256, orden, updates). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class VaultItemDaoTest {

    private lateinit var database: RetroDatabase
    private lateinit var dao: VaultItemDao

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        database = Room.inMemoryDatabaseBuilder(context, RetroDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.vaultItemDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun item(
        sha: String,
        addedAt: Long = 1_000L,
        title: String? = "Título",
        originalDeleted: Boolean = false
    ) = VaultItemEntity(
        sha256 = sha,
        blobPath = "/data/vault/$sha.vault",
        uri = "content://test/$sha",
        sizeBytes = 123L,
        durationMs = 45_000L,
        addedAt = addedAt,
        originalDeleted = originalDeleted,
        customTitle = title,
        mimeType = "audio/mpeg"
    )

    @Test
    fun insert_asignaIdYDuplicarShaDevuelveNegativo() = runBlocking {
        val firstId = dao.insert(item("aaa"))
        assertTrue(firstId > 0L)

        val duplicateId = dao.insert(item("aaa"))
        assertEquals(-1L, duplicateId)
        assertEquals(1, dao.listAll().size)
    }

    @Test
    fun insertAll_persisteVariosYDevuelveSusIds() = runBlocking {
        val ids = dao.insertAll(listOf(item("a", 100), item("b", 200), item("c", 300)))
        assertEquals(3, ids.size)
        assertTrue(ids.all { it > 0L })
        assertEquals(3, dao.listAll().size)
    }

    @Test
    fun listAll_ordenaPorAddedAtDescendente() = runBlocking {
        dao.insert(item("vieja", addedAt = 100))
        dao.insert(item("nueva", addedAt = 300))
        dao.insert(item("media", addedAt = 200))
        assertEquals(
            listOf("nueva", "media", "vieja"),
            dao.listAll().map { it.sha256 }
        )
    }

    @Test
    fun findBySha256_yFindById_encuentranODevuelvenNull() = runBlocking {
        val id = dao.insert(item("hash-1"))
        val bySha = dao.findBySha256("hash-1")
        assertEquals(id, bySha?.id)
        assertEquals("Título", bySha?.customTitle)
        assertNull(dao.findBySha256("inexistente"))

        assertEquals(id, dao.findById(id)?.id)
        assertNull(dao.findById(id + 999))
    }

    @Test
    fun findBySha256In_devuelveTodosLosHashesSolicitados() = runBlocking {
        dao.insertAll(listOf(item("a"), item("b"), item("c")))

        val result = dao.findBySha256In(listOf("a", "c", "missing"))

        assertEquals(setOf("a", "c"), result.map { it.sha256 }.toSet())
        assertTrue(dao.findBySha256In(emptyList()).isEmpty())
    }

    @Test
    fun listByIds_devuelveSoloLosPedidos() = runBlocking {
        val id1 = dao.insert(item("a", 1))
        val id2 = dao.insert(item("b", 2))
        dao.insert(item("c", 3))
        val result = dao.listByIds(listOf(id1, id2))
        assertEquals(setOf(id1, id2), result.map { it.id }.toSet())
    }

    @Test
    fun deleteById_eliminaSoloEsaFila() = runBlocking {
        val id1 = dao.insert(item("a", 1))
        val id2 = dao.insert(item("b", 2))
        dao.deleteById(id1)
        assertNull(dao.findById(id1))
        assertNotNull(dao.findById(id2))
        assertEquals(1, dao.listAll().size)
    }

    @Test
    fun setOriginalDeleted_actualizaBandera() = runBlocking {
        val id = dao.insert(item("a"))
        dao.setOriginalDeleted(id, true)
        assertTrue(dao.findById(id)?.originalDeleted == true)
        dao.setOriginalDeleted(id, false)
        assertTrue(dao.findById(id)?.originalDeleted == false)
    }

    @Test
    fun updateCustomMetadata_reemplazaTituloArtistaYAlbum() = runBlocking {
        val id = dao.insert(item("a", title = "Viejo"))
        dao.updateCustomMetadata(id, "Nuevo", "Artista", "Álbum")
        val updated = dao.findById(id)
        assertEquals("Nuevo", updated?.customTitle)
        assertEquals("Artista", updated?.customArtist)
        assertEquals("Álbum", updated?.customAlbum)

        // null limpia los overrides sin tocar el blob.
        dao.updateCustomMetadata(id, null, null, null)
        val cleared = dao.findById(id)
        assertNull(cleared?.customTitle)
        assertNull(cleared?.customArtist)
        assertNull(cleared?.customAlbum)
        assertEquals("a", cleared?.sha256)
    }

    @Test
    fun clearAll_vaciaLaTabla() = runBlocking {
        dao.insertAll(listOf(item("a"), item("b")))
        dao.clearAll()
        assertTrue(dao.listAll().isEmpty())
    }
}
