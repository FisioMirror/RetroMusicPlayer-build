/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package code.name.monkey.retromusic.service.tasks

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class TaskCenterTest {

    @Test
    fun encolarYEjecutarTareaCambiaEstado() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        val completed = CountDownLatch(1)
        val id = center.enqueue("test-task") { completed.countDown() }

        assertNotNull(id)
        assertTrue(completed.await(2, TimeUnit.SECONDS))
        awaitStatus(center, id, TaskStatus.COMPLETED)
    }

    @Test
    fun cancelarTareaPendienteFunciona() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        val blockerStarted = CountDownLatch(1)
        val releaseBlocker = CountDownLatch(1)
        center.enqueue("blocker") {
            blockerStarted.countDown()
            releaseBlocker.await()
        }
        assertTrue(blockerStarted.await(2, TimeUnit.SECONDS))

        var started = false
        val id = center.enqueue("cancellable") { started = true }
        assertEquals(TaskStatus.PENDING, center.status(id))
        assertTrue(center.cancel(id))
        releaseBlocker.countDown()

        assertEquals(TaskStatus.CANCELLED, center.status(id))
        assertFalse(started)
    }

    @Test
    fun estadoInicialEsPending() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        val blockerStarted = CountDownLatch(1)
        val releaseBlocker = CountDownLatch(1)
        center.enqueue("blocker") {
            blockerStarted.countDown()
            releaseBlocker.await()
        }
        assertTrue(blockerStarted.await(2, TimeUnit.SECONDS))

        val id = center.enqueue("initial") { }
        assertEquals(TaskStatus.PENDING, center.status(id))
        center.cancel(id)
        releaseBlocker.countDown()
    }

    @Test
    fun tareaInexistenteDevuelveNull() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        assertNull(center.status("no-existe"))
    }

    @Test
    fun activeDevuelveSoloTareasEnEjecucion() = runBlocking {
        val center = TaskCenter(maxConcurrent = 2)
        val started = CountDownLatch(2)
        val release = CountDownLatch(1)

        val id1 = center.enqueue("task-1") {
            started.countDown()
            release.await()
        }
        val id2 = center.enqueue("task-2") {
            started.countDown()
            release.await()
        }

        assertTrue(started.await(2, TimeUnit.SECONDS))
        val active = center.active()
        assertEquals(2, active.size)
        assertTrue(active.any { it.id == id1 })
        assertTrue(active.any { it.id == id2 })
        release.countDown()
    }

    @Test
    fun cancelAllCancelaTodas() = runBlocking {
        val center = TaskCenter(maxConcurrent = 2)
        val started = CountDownLatch(2)
        val release = CountDownLatch(1)
        center.enqueue("task-1") {
            started.countDown()
            release.await()
        }
        center.enqueue("task-2") {
            started.countDown()
            release.await()
        }
        assertTrue(started.await(2, TimeUnit.SECONDS))

        center.cancelAll()
        release.countDown()

        assertEquals(TaskStatus.CANCELLED, center.status("task-1"))
        assertEquals(TaskStatus.CANCELLED, center.status("task-2"))
    }

    @Test
    fun purgeCompletedEliminaTerminadas() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        val completed = CountDownLatch(1)
        center.enqueue("purge-test") { completed.countDown() }
        assertTrue(completed.await(2, TimeUnit.SECONDS))
        awaitStatus(center, "purge-test", TaskStatus.COMPLETED)

        assertEquals(1, center.size)
        center.purgeCompleted()
        assertEquals(0, center.size)
    }

    @Test
    fun startEjecutaBloqueYCompletaHandle() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        val completed = CountDownLatch(1)
        val handle = center.start(TaskKind.ANALYSIS, "start-task") {
            completed.countDown()
        }

        assertTrue(completed.await(2, TimeUnit.SECONDS))
        awaitStatus(center, handle.id, TaskStatus.COMPLETED)
    }

    @Test
    fun startSinBloquePermiteCompletarManualmente() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        val handle = center.start(TaskKind.DOWNLOAD, "manual-task")

        awaitStatus(center, handle.id, TaskStatus.RUNNING)
        handle.updateProgress(0.5f, "mitad")
        handle.complete("listo")

        assertEquals(TaskStatus.COMPLETED, center.status(handle.id))
        assertFalse(handle.isActive)
    }

    @Test
    fun exceptionMessageIsNotStoredAsRawTaskError() = runBlocking {
        val center = TaskCenter(maxConcurrent = 1)
        val handle = center.start(TaskKind.ANALYSIS, "unsafe-error") {
            throw IllegalStateException("https://example.invalid/private.mp3")
        }

        awaitStatus(center, handle.id, TaskStatus.FAILED)
        val error = center.snapshot().single { it.id == handle.id }.error.orEmpty()
        assertTrue(error.contains("IllegalStateException"))
        assertFalse(error.contains("example.invalid"))
        assertFalse(error.contains("private.mp3"))
    }

    private suspend fun awaitStatus(center: TaskCenter, id: String, expected: TaskStatus) {
        withTimeout(2_000) {
            while (center.status(id) != expected) delay(10)
        }
    }
}
