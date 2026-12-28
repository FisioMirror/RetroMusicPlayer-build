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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Tipo de tarea registrado en el centro de tareas. */
enum class TaskKind { ANALYSIS, DOWNLOAD, MODEL }

/** Estado de ciclo de vida de una tarea. */
enum class TaskState { PENDING, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED }

/** Vista inmutable de una tarea para la UI. */
data class TaskInfo(
    val id: String,
    val kind: TaskKind,
    val title: String,
    val detail: String,
    val state: TaskState,
    val progress: Float? = null,
    val canPause: Boolean = false,
    val canCancel: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null,
    val error: String? = null
) {
    val isActive: Boolean get() = state == TaskState.PENDING || state == TaskState.RUNNING || state == TaskState.PAUSED
}

/**
 * N13/UX1 — Centro de tareas (singleton).
 *
 * Registra operaciones largas (análisis de audio, descargas, modelos de IA) y permite
 * consultar su estado, pausar, reanudar, cancelar o quitar del historial.
 * 100 % testeable en JVM con corrutinas.
 */
object TaskCenter {

    private val counter = AtomicInteger(0)
    private val tasksMap = ConcurrentHashMap<String, MutableTask>()
    private val _tasks = MutableStateFlow<List<TaskInfo>>(emptyList())
    val tasks: Flow<List<TaskInfo>> = _tasks.asStateFlow()

    private val mutex = Mutex()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val jobs = ConcurrentHashMap<String, Job>()

    private data class MutableTask(
        val id: String,
        val kind: TaskKind,
        val title: String,
        var detail: String,
        var state: TaskState,
        var progress: Float? = null,
        val canPause: Boolean,
        val canCancel: Boolean = true,
        val createdAt: Long = System.currentTimeMillis(),
        var finishedAt: Long? = null,
        var error: String? = null,
        var block: (suspend (TaskHandle) -> Unit)? = null
    )

    /** Handle devuelto al crear una tarea; permite completarla, fallarla o cancelarla. */
    class TaskHandle internal constructor(internal val id: String) {
        val isActive: Boolean get() = tasksMap[id]?.isActive == true
        val isCancelled: Boolean get() = tasksMap[id]?.state == TaskState.CANCELLED

        fun complete() {
            tasksMap[id]?.let { task ->
                task.state = TaskState.COMPLETED
                task.finishedAt = System.currentTimeMillis()
                task.progress = 1f
                publish()
            }
            jobs.remove(id)
        }

        fun fail(message: String) {
            tasksMap[id]?.let { task ->
                task.state = TaskState.FAILED
                task.error = message
                task.finishedAt = System.currentTimeMillis()
                publish()
            }
            jobs.remove(id)
        }

        fun cancel() {
            tasksMap[id]?.let { task ->
                task.state = TaskState.CANCELLED
                task.finishedAt = System.currentTimeMillis()
                publish()
            }
            jobs.remove(id)?.cancel()
        }

        fun updateProgress(value: Float) {
            tasksMap[id]?.let { task ->
                task.progress = value.coerceIn(0f, 1f)
                publish()
            }
        }

        fun updateDetail(text: String) {
            tasksMap[id]?.let { task ->
                task.detail = text
                publish()
            }
        }
    }

    /**
     * Registra una tarea y devuelve su handle. El bloque se ejecuta en segundo plano.
     *
     * @param kind Tipo de tarea (ANALYSIS, DOWNLOAD, MODEL).
     * @param title Título legible.
     * @param detail Detalle inicial.
     * @param canPause Si se permite pausar/reanudar.
     * @param canCancel Si se permite cancelar.
     * @param block Bloque suspendible que recibe el [TaskHandle] para reportar progreso.
     * @return [TaskHandle] para controlar la tarea.
     */
    fun start(
        kind: TaskKind,
        title: String,
        detail: String = "",
        canPause: Boolean = false,
        canCancel: Boolean = true,
        block: (suspend (TaskHandle) -> Unit)? = null
    ): TaskHandle {
        val id = "task-${counter.incrementAndGet()}"
        val handle = TaskHandle(id)
        val task = MutableTask(
            id = id,
            kind = kind,
            title = title,
            detail = detail,
            state = TaskState.PENDING,
            progress = null,
            canPause = canPause,
            canCancel = canCancel,
            block = block
        )
        tasksMap[id] = task
        publish()

        if (block != null) {
            val job = scope.launch {
                try {
                    task.state = TaskState.RUNNING
                    publish()
                    block(handle)
                    if (task.state == TaskState.RUNNING) handle.complete()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    task.state = TaskState.CANCELLED
                    task.finishedAt = System.currentTimeMillis()
                    publish()
                    throw e
                } catch (e: Throwable) {
                    task.state = TaskState.FAILED
                    task.error = e.message ?: e.javaClass.simpleName
                    task.finishedAt = System.currentTimeMillis()
                    publish()
                } finally {
                    jobs.remove(id)
                }
            }
            jobs[id] = job
        }
        return handle
    }

    /** Pausa o reanuda una tarea. */
    fun togglePause(id: String) {
        tasksMap[id]?.let { task ->
            when (task.state) {
                TaskState.RUNNING -> {
                    task.state = TaskState.PAUSED
                    jobs[id]?.cancel()
                    publish()
                }
                TaskState.PAUSED -> {
                    task.state = TaskState.RUNNING
                    publish()
                    // Reanudar requiere re-ejecutar el bloque; por simplicidad se marca RUNNING
                    // y el llamador debe reintentar si es necesario.
                }
                else -> {}
            }
        }
    }

    /** Cancela una tarea por ID. */
    fun cancel(id: String) {
        tasksMap[id]?.let { task ->
            task.state = TaskState.CANCELLED
            task.finishedAt = System.currentTimeMillis()
            publish()
        }
        jobs.remove(id)?.cancel()
    }

    /** Quita una tarea del historial. */
    fun remove(id: String) {
        tasksMap.remove(id)
        jobs.remove(id)?.cancel()
        publish()
    }

    /** Limpia todas las tareas terminadas (COMPLETED, FAILED, CANCELLED). */
    fun clearFinished() {
        tasksMap.entries.removeIf { it.value.state !in listOf(TaskState.PENDING, TaskState.RUNNING, TaskState.PAUSED) }
        publish()
    }

    /** Estado actual de una tarea por ID. */
    fun status(id: String): TaskState? = tasksMap[id]?.state

    private fun publish() {
        _tasks.value = tasksMap.values
            .sortedByDescending { it.createdAt }
            .map { task ->
                TaskInfo(
                    id = task.id,
                    kind = task.kind,
                    title = task.title,
                    detail = task.detail,
                    state = task.state,
                    progress = task.progress,
                    canPause = task.canPause,
                    canCancel = task.canCancel,
                    createdAt = task.createdAt,
                    finishedAt = task.finishedAt,
                    error = task.error
                )
            }
    }
}

/**
 * Factory Koin para registrar el TaskCenter como singleton (compatibilidad).
 * El TaskCenter ya es un object; este módulo no es necesario pero se mantiene
 * por compatibilidad con el código existente.
 */
fun taskCenterModule(maxConcurrent: Int = 2) = org.koin.dsl.module {
    single { TaskCenter }
}
