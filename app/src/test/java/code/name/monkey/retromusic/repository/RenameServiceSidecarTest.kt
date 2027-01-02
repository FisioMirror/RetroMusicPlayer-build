/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.repository

import android.app.Application
import code.name.monkey.retromusic.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** H3: al renombrar audio, la letra `.lrc` hermana se mueve con él sin pisar destinos. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class RenameServiceSidecarTest {

    private fun song(path: String) = Song(
        id = 1L,
        title = "Tema",
        trackNumber = 1,
        year = 2026,
        duration = 2_000L,
        data = path,
        dateModified = 0L,
        albumId = 1L,
        albumName = "Álbum",
        artistId = 1L,
        artistName = "Artista",
        composer = null,
        albumArtist = null
    )

    @Test
    fun renombraAudioYAcompañaLaLetraLrc() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val dir = File(context.cacheDir, "rename_sidecar_${System.nanoTime()}").apply { mkdirs() }
        val original = File(dir, "viejo.mp3").apply { writeText("audio") }
        val lyric = File(dir, "viejo.lrc").apply { writeText("[00:01.00]hola") }

        val preview = RenamePreview(
            song = song(original.path),
            currentPath = original.path,
            proposedPath = File(dir, "nuevo.mp3").path,
            status = RenameStatus.Ok,
            newFileName = "nuevo.mp3"
        )
        val result = RealRenameService(context).apply(listOf(preview))

        assertEquals(1, result.willRename)
        assertFalse(original.exists())
        assertTrue(File(dir, "nuevo.mp3").exists())
        assertFalse(lyric.exists())
        assertEquals("[00:01.00]hola", File(dir, "nuevo.lrc").readText())
    }

    @Test
    fun deshaceElRenombradoYRestituyeLaLetraLrc() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val dir = File(context.cacheDir, "rename_undo_${System.nanoTime()}").apply { mkdirs() }
        val original = File(dir, "viejo.mp3").apply { writeText("audio") }
        val lyric = File(dir, "viejo.lrc").apply { writeText("[00:01.00]hola") }
        val service = RealRenameService(context)
        val preview = RenamePreview(
            song = song(original.path),
            currentPath = original.path,
            proposedPath = File(dir, "nuevo.mp3").path,
            status = RenameStatus.Ok,
            newFileName = "nuevo.mp3"
        )

        val applied = service.apply(listOf(preview)).applied
        val undone = service.undo(applied)

        assertEquals(1, undone.applied.size)
        assertTrue(original.exists())
        assertFalse(File(dir, "nuevo.mp3").exists())
        assertTrue(lyric.exists())
        assertFalse(File(dir, "nuevo.lrc").exists())
    }

    @Test
    fun noPisaUnaLetraLrcYaExistenteEnElDestino() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val dir = File(context.cacheDir, "rename_sidecar_${System.nanoTime()}").apply { mkdirs() }
        val original = File(dir, "viejo.mp3").apply { writeText("audio") }
        File(dir, "viejo.lrc").apply { writeText("letra vieja") }
        val destino = File(dir, "nuevo.lrc").apply { writeText("letra destino") }

        val preview = RenamePreview(
            song = song(original.path),
            currentPath = original.path,
            proposedPath = File(dir, "nuevo.mp3").path,
            status = RenameStatus.Ok,
            newFileName = "nuevo.mp3"
        )
        RealRenameService(context).apply(listOf(preview))

        assertTrue(File(dir, "nuevo.mp3").exists())
        assertEquals("letra destino", destino.readText())
        assertTrue(File(dir, "viejo.lrc").exists())
    }
}
