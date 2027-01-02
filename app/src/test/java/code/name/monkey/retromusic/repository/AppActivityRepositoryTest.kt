/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.repository

import android.app.Application
import android.content.Context
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AppActivityRepositoryTest {

    private lateinit var context: Context
    private lateinit var repository: AppActivityRepository

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "app_activity.json").delete()
        context.getSharedPreferences("app_activity_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        repository = AppActivityRepository(context)
    }

    @Test
    fun porDefecto_todasLasCategoriasEstanActivas() {
        AppActivityCategory.values().forEach { category ->
            assertTrue(category.name, repository.isCategoryEnabled(category))
        }
    }

    @Test
    fun recordPersisteYEntriesDevuelveMasNuevasPrimero() = runBlocking {
        val first = repository.record(AppActivityKind.DJ_ANALYSIS_COMPLETED)
        Thread.sleep(5)
        val second = repository.record(AppActivityKind.BACKUP_COMPLETED)

        val entries = repository.entries()
        assertEquals(listOf(second.id, first.id), entries.map { it.id })
        assertEquals(AppActivityKind.BACKUP_COMPLETED, entries.first().kind)
    }

    @Test
    fun categoriaDesactivadaNoSePersiste() = runBlocking {
        repository.setCategoryEnabled(AppActivityCategory.BACKUP, false)

        repository.record(AppActivityKind.BACKUP_COMPLETED)
        repository.record(AppActivityKind.SCROBBLE_FAILED)

        val entries = repository.entries()
        assertEquals(1, entries.size)
        assertEquals(AppActivityKind.SCROBBLE_FAILED, entries.first().kind)
    }

    @Test
    fun categoriaDesactivadaFiltraEntradasViejasYReactivarLasRecupera() = runBlocking {
        repository.record(AppActivityKind.BACKUP_COMPLETED)
        repository.record(AppActivityKind.DJ_ANALYSIS_COMPLETED)

        repository.setCategoryEnabled(AppActivityCategory.BACKUP, false)
        assertEquals(
            listOf(AppActivityKind.DJ_ANALYSIS_COMPLETED),
            repository.entries().map { it.kind }
        )

        repository.setCategoryEnabled(AppActivityCategory.BACKUP, true)
        assertEquals(2, repository.entries().size)
    }

    @Test
    fun scrobblingYBackupRespetanSuCategoria() = runBlocking {
        repository.setCategoryEnabled(AppActivityCategory.SCROBBLING, false)

        repository.record(AppActivityKind.SCROBBLE_SENT)
        repository.record(AppActivityKind.SCROBBLE_FAILED)
        repository.record(AppActivityKind.BACKUP_COMPLETED)
        repository.record(AppActivityKind.BACKUP_FAILED)

        assertEquals(
            listOf(AppActivityKind.BACKUP_FAILED, AppActivityKind.BACKUP_COMPLETED),
            repository.entries().map { it.kind }
        )
    }

    @Test
    fun markAllReadMarcaTodasLasEntradas() = runBlocking {
        repository.record(AppActivityKind.MODEL_DOWNLOAD_COMPLETED)
        repository.record(AppActivityKind.SCROBBLE_SENT)

        repository.markAllRead()

        assertTrue(repository.entries().all { it.read })
        assertFalse(repository.entries().isEmpty())
    }

    @Test
    fun clearBorraElHistorial() = runBlocking {
        repository.record(AppActivityKind.TASK_FAILED)
        repository.clear()

        assertTrue(repository.entries().isEmpty())
    }

    @Test
    fun persisteSoloEtiquetasGenericasSinDatosPrivados() = runBlocking {
        repository.record(AppActivityKind.BACKUP_COMPLETED, "Backup local", "Copia terminada")

        val raw = File(context.filesDir, "app_activity.json").readText()
        assertTrue(raw.contains("BACKUP_COMPLETED"))
        assertTrue(raw.contains("Backup local"))
        assertFalse(raw.contains("vault"))
        val entry = repository.entries().first()
        assertEquals("Backup local", entry.title)
        assertEquals("Copia terminada", entry.detail)
    }
}
