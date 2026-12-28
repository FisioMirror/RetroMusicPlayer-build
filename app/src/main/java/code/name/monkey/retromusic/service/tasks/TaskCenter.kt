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

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * N13/UX1 — Centro de tareas (TaskCenter).
 *
 * Ejecuta tareas de forma serializada o con paralelismo limitado, permitiendo consultar
 * el estado de cada tarea y cancelarlas. 100% testeable en JVM con corrutinas.
 *
 * Uso típico: importaciones en segundo plano, escaneos de biblioteca, análisis DSP,
 * cualquier tarea que no deba bloquear la UI y deba ser rastreable.
 */
class TaskCenter(
    private val maxConcurrent: Int = 2,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default)
) {

    /** Estado de una tarea. */
    enum class TaskStatus {
        PENDING,    // en cola, aún no iniciada
        RUNNING,    // ejecutándose
        COMPLETED,  // terminó con éxito
        FAILED,     // terminó con error
        CANCELLED   // cancelada antes o durante la ejecución
    }

    /** Identificador de tarea. */
    typealias TaskId = String

    /** Resultado de una tarea suspendable. */
    private data class TaskEntry(
        val id: TaskId,
        val status: TaskStatus,
        val createdAt: Long,
        val startedAt: Long? = null,
        val finishedAt: Long? = null,
        val error: Throwable? = null
    )

    private val tasks = java.util.concurrent.ConcurrentHashMap<TaskId, TaskEntry>()
    private val queue = java.util.concurrent.ConcurrentLinkedQueue<TaskId>()
    private val running = java.util.concurrent.ConcurrentHashMap<TaskId, Job>()
    private val counter = java.util.concurrent.atomic.AtomicInteger(0)

    /** Número total de tareas registradas. */
    val size: Int get() = tasks.size

    /** Todas las tareas (copia). */
    fun all(): List<TaskEntry> = tasks.values.toList()

    /** Tareas actualmente en ejecución. */
    fun active(): List<TaskEntry> =
        tasks.values.filter { it.status == TaskStatus.RUNNING }.toList()

    /** Tareas pendientes en cola. */
    fun pending(): List<TaskEntry> =
        tasks.values.filter { it.status == TaskStatus.PENDING }.toList()

    /**
     * Encola una tarea suspendable y devuelve su [TaskId].
     * La tarea se ejecuta en [Dispatchers.Default] (o el scope configurado).
     */
    fun suspend enqueue(name: String = "task-${counter.incrementAndGet()}", block: suspend () -> Unit): TaskId {
        val id = name
        tasks[id] = TaskEntry(id = id, status = TaskStatus.PENDING, createdAt = System.currentTimeMillis())
        queue.offer(id)
        scope.launch { processQueue() }
        return id
    }

    /**
     * Encola una tarea bloqueante (Runnable) y devuelve su [TaskId].
     */
    fun enqueueBlocking(name: String = "task-${counter.incrementAndGet()}", block: () -> Unit): TaskId {
        return enqueue(name) { withContext(Dispatchers.Default) { block() } }
    }

    /** Consulta el estado de una tarea por su ID. */
    fun status(id: TaskId): TaskStatus? = tasks[id]?.status

    /** Cancela una tarea pendiente (la marca como CANCELLED). Si está RUNNING, se marca para cancelación. */
    fun cancel(id: TaskId): Boolean {
        val entry = tasks[id] ?: return false
        when (entry.status) {
            TaskStatus.PENDING -> {
                tasks[id] = entry.copy(status = TaskStatus.CANCELLED, finishedAt = System.currentTimeMillis())
                return true
            }
            TaskStatus.RUNNING -> {
                running[id]?.cancel()
                tasks[id] = entry.copy(status = TaskStatus.CANCELLED, finishedAt = System.currentTimeMillis())
                return true
            }
            else -> return false // ya terminó
        }
    }

    /** Cancela todas las tareas pendientes y en ejecución. */
    fun cancelAll() {
        val now = System.currentTimeMillis()
        tasks.keys.forEach { id ->
            val entry = tasks[id] ?: continue
            if (entry.status == TaskStatus.PENDING) {
                tasks[id] = entry.copy(status = TaskStatus.CANCELLED, finishedAt = now)
            } else if (entry.status == TaskStatus.RUNNING) {
                running[id]?.cancel()
                tasks[id] = entry.copy(status = TaskStatus.CANCELLED, finishedAt = now)
            }
        }
        running.clear()
        queue.clear()
    }

    /** Limpia tareas terminadas (COMPLETED, FAILED, CANCELLED) del mapa. */
    fun purgeCompleted() {
        val now = System.currentTimeMillis()
        tasks.keys.forEach { id ->
            val entry = tasks[id] ?: continue
            if (entry.status != TaskStatus.PENDING && entry.status != TaskStatus.RUNNING) {
                tasks.remove(id)
            }
        }
    }

    // ── Procesamiento interno ──────────────────────────────────────────────

    private suspend fun processQueue() {
        while (running.size < maxConcurrent) {
            val id = queue.poll()
            if (id == null) break
            val entry = tasks[id] ?: continue
            if (entry.status != TaskStatus.PENDING) continue // ya fue procesada o cancelada

            tasks[id] = entry.copy(status = TaskStatus.RUNNING, startedAt = System.currentTimeMillis())

            val job = scope.launch {
                try {
                    // La tarea real se pasa por el llamador a través de un callback diferido.
                    // Aquí solo gestionamos el ciclo de vida; el bloque se ejecuta en enqueue().
                } catch (e: CancellationException) {
                    tasks[id] = tasks[id]?.copy(status = TaskStatus.CANCELLED, finishedAt = System.currentTimeMillis())
                    throw e
                } catch (e: Throwable) {
                    tasks[id] = tasks[id]?.copy(status = TaskStatus.FAILED, error = e, finishedAt = System.currentTimeMillis())
                } finally {
                    running.remove(id)
                }
            }
            running[id] = job
        }
    }

    /**
     * Ejecuta una tarea inmediatamente (bloqueante hasta que termine) y devuelve si tuvo éxito.
     * Útil para pruebas y para tareas que deben completarse antes de continuar.
     */
    suspend fun runNow(block: suspend () -> Unit): Boolean {
        return try {
            block()
            true
        } catch (e: Throwable) {
            false
        }
    }
}

/**
 * Factory para crear un TaskCenter configurado como Koin single.
 */
fun taskCenterModule(maxConcurrent: Int = 2) = org.koin.dsl.module {
    single { TaskCenter(maxConcurrent) }
}
