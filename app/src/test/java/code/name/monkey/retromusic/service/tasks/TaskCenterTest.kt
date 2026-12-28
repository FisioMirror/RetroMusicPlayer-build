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
package code.name.monkey.retromusic.service.tasks

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

/** N13/UX1 — Pruebas de TaskCenter (puro, sin Android). */
class TaskCenterTest {

    @Test
    fun encolarYEjecutarTareaCambiaEstado() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        var completed = false
        val id = center.enqueue("test-task") {
            completed = true
        }
        assertNotNull(id)
        assertEquals(TaskStatus.PENDING, center.status(id))

        // Dar tiempo a que se ejecute
        thread { Thread.sleep(500) }.join()
        assertEquals(TaskStatus.COMPLETED, center.status(id))
        assertTrue(completed)
    }

    @Test
    fun cancelarTareaPendienteFunciona() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        var started = false
        val id = center.enqueue("cancellable") {
            started = true
            thread { Thread.sleep(5000) }.join() // simular tarea larga
        }

        // Cancelar antes de que empiece
        thread { Thread.sleep(100) }.join()
        assertTrue(center.cancel(id))
        assertEquals(TaskStatus.CANCELLED, center.status(id))
        assertFalse(started)
    }

    @Test
    fun estadoInicialEsPending() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        val id = center.enqueue("initial") { }
        assertEquals(TaskStatus.PENDING, center.status(id))
    }

    @Test
    fun tareaInexistenteDevuelveNull() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        assertNull(center.status("no-existe"))
    }

    @Test
    fun activeDevuelveSoloTareasEnEjecucion() = runBlocking {
        val center = TaskCenter(maxConcurrent = 2)
        var latch = java.util.concurrent.CountDownLatch(2)

        val id1 = center.enqueue("task-1") { latch.countDown(); latch.await() }
        val id2 = center.enqueue("task-2") { latch.countDown(); latch.await() }

        thread { Thread.sleep(200) }.join()

        val active = center.active()
        assertEquals(2, active.size)
        assertTrue(active.any { it.id == id1 })
        assertTrue(active.any { it.id == id2 })

        latch.countDown()
        latch.countDown()
        thread { Thread.sleep(300) }.join()
    }

    @Test
    fun cancelAllCancelaTodas() = runBlocking {
        val center = TaskCenter(maxConcurrent = 2)
        center.enqueue("task-1") { thread { Thread.sleep(5000) }.join() }
        center.enqueue("task-2") { thread { Thread.sleep(5000) }.join() }

        thread { Thread.sleep(100) }.join()
        center.cancelAll()

        assertEquals(TaskStatus.CANCELLED, center.status("task-1"))
        assertEquals(TaskStatus.CANCELLED, center.status("task-2"))
    }

    @Test
    fun purgeCompletedEliminaTerminadas() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        val id = center.enqueue("purge-test") { }
        thread { Thread.sleep(300) }.join()

        assertEquals(1, center.size)
        center.purgeCompleted()
        assertEquals(0, center.size)
    }
}
