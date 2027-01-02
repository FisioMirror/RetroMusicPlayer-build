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
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.helper

import android.app.Application
import code.name.monkey.retromusic.db.DjAudioFeaturesEntity
import code.name.monkey.retromusic.lyrics.provider.LyricsTranslationStore
import code.name.monkey.retromusic.model.ruleplaylist.RulePlaylist
import code.name.monkey.retromusic.repository.RulePlaylistStore
import code.name.monkey.retromusic.service.tagflow.TagBackupRepository
import code.name.monkey.retromusic.service.vault.VaultSong
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** G7/G8 — códecs y almacenes del backup ampliado (features, lista negra, traducciones, reglas, tags). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class BackupDataCodecTest {

    private val context: Application get() = RuntimeEnvironment.getApplication()

    @Test
    fun featuresRoundtripDescartaBaulYNormalizaNoFinitos() {
        val vaultId = VaultSong.VAULT_ID_BASE + 7L
        val features = listOf(
            DjAudioFeaturesEntity(
                songId = 42L,
                bpm = 128,
                key = "Am",
                loudness = -7.5f,
                energy = 0.8f,
                mood = "energetic",
                genre = "House",
                language = "es",
                source = "dsp",
                analyzedAt = 1234L,
                analyzerVersion = 2
            ),
            DjAudioFeaturesEntity(songId = vaultId, bpm = 90),
            DjAudioFeaturesEntity(songId = 43L, loudness = Float.NaN, energy = Float.POSITIVE_INFINITY)
        )
        val json = BackupDataCodec.encodeFeatures(features)
        assertTrue(!json.contains(vaultId.toString()))
        val decoded = BackupDataCodec.decodeFeatures(json)
        assertEquals(2, decoded.size)
        val first = decoded.first { it.songId == 42L }
        assertEquals(0L, first.id)
        assertEquals(128, first.bpm)
        assertEquals("Am", first.key)
        assertEquals(-7.5f, first.loudness, 0.001f)
        assertEquals(0.8f, first.energy, 0.001f)
        assertEquals("energetic", first.mood)
        assertEquals("dsp", first.source)
        assertEquals(2, first.analyzerVersion)
        val second = decoded.first { it.songId == 43L }
        assertEquals(-999f, second.loudness, 0.001f)
        assertEquals(0f, second.energy, 0.001f)
        assertEquals(emptyList<DjAudioFeaturesEntity>(), BackupDataCodec.decodeFeatures("no es json"))
    }

    @Test
    fun pathsRoundtripDescartaRelativasYDuplicados() {
        val json = BackupDataCodec.encodePaths(listOf(" /storage/a ", "/storage/a", "", "/storage/b"))
        val decoded = BackupDataCodec.decodePaths(json)
        assertEquals(listOf("/storage/a", "/storage/b"), decoded)
        val mixed = BackupDataCodec.decodePaths("[\"relativa/x\",\"/ok\",123,\"\"]")
        assertEquals(listOf("/ok"), mixed)
    }

    @Test
    fun traduccionesPersistenYExportanSinBaul() {
        val store = LyricsTranslationStore(context)
        store.put(10L, "es", "[00:01]Hello", "[00:01]Hola")
        store.put(VaultSong.VAULT_ID_BASE + 1L, "es", "[00:01]Secret", "[00:01]Secreto")
        assertEquals("[00:01]Hola", store.get(10L, "es", "[00:01]Hello"))
        assertNull(store.get(10L, "es", "[00:02]Otra letra"))
        assertNull(store.get(VaultSong.VAULT_ID_BASE + 1L, "es", "[00:01]Secret"))
        val exported = store.exportJson()
        assertTrue(!exported.contains("Secreto"))
        val other = LyricsTranslationStore(context)
        other.clear()
        assertEquals(1, other.importJson(exported))
        assertEquals("[00:01]Hola", other.get(10L, "ES", "[00:01]Hello"))
        assertEquals(0, other.importJson("roto"))
        assertTrue(other.all().isEmpty())
    }

    @Test
    fun reglasAsignanIdsNegativosYNormalizanImportadas() {
        val store = RulePlaylistStore(context)
        val created = store.save(RulePlaylist(name = "Nueva"))
        assertTrue(created.id < 0L)
        assertEquals(1, store.all().size)
        store.replaceAll(
            listOf(
                RulePlaylist(id = 5L, name = "Positiva"),
                RulePlaylist(id = -1000L, name = "A"),
                RulePlaylist(id = -1000L, name = "Duplicada")
            )
        )
        val all = store.all()
        assertEquals(3, all.size)
        assertTrue(all.all { it.id < 0L })
        assertEquals(3, all.map { it.id }.toSet().size)
        assertTrue(store.delete(all.first().id))
        assertEquals(2, store.all().size)
    }

    @Test
    fun tagBackupExportaArchivoYRechazaImportInvalido() = runBlocking {
        val repo = TagBackupRepository(context)
        val file = File(context.filesDir, "tags-test.json")
        val count = repo.exportToFile(context, file, emptyList())
        assertEquals(0, count)
        assertTrue(file.exists())
        val report = repo.importFromText(context, file.readText())
        assertNotNull(report)
        assertEquals(0, report.restored)
        val invalid = repo.importFromText(context, "no es json")
        assertEquals(0, invalid.restored)
        assertNotNull(repo.lastFailure)
    }
}
