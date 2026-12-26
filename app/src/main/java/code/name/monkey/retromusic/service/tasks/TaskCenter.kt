/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.service.tasks

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** Tipo de tarea de larga duración que muestra el centro de tareas (N13). */
enum class TaskKind { ANALYSIS, DOWNLOAD, MODEL }

enum class TaskState { RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED }

data class TaskInfo(
    val id: String,
    val kind: TaskKind,
    val title: String,
    val detail: String = "",
    val progress: Float? = null,
    val state: TaskState = TaskState.RUNNING,
    val canPause: Boolean = false,
    val canCancel: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val isActive: Boolean get() = state == TaskState.RUNNING || state == TaskState.PAUSED
}

/** Excepción cooperativa para distinguir "cancelado por el usuario" de una cancelación de Job. */
class TaskCancelledException : Exception("Tarea cancelada")

/**
 * N13 — Centro de tareas único en memoria del proceso.
 *
 * Cualquier operación larga (análisis de audio, descargas de YouTube, descarga de modelos)
 * registra una tarea con [start]. La UI ([code.name.monkey.retromusic.activities.TaskCenterActivity])
 * observa [tasks] y permite pausar (si la tarea lo soporta), cancelar o quitar las terminadas.
 *
 * Las tareas con `canPause = true` deben llamar a [TaskHandle.awaitActive] dentro de su bucle
 * de lectura/escritura: ahí se bloquea mientras está en pausa y lanza [TaskCancelledException]
 * si el usuario canceló. Las tareas sin pausa solo cortan entre unidades de trabajo.
 */
object TaskCenter {

    private const val MAX_FINISHED = 30
    private val lock = Any()
    private val handles = HashMap<String, TaskHandle>()

    private val _tasks = MutableStateFlow<List<TaskInfo>>(emptyList())
    val tasks: StateFlow<List<TaskInfo>> = _tasks.asStateFlow()

    fun start(
        kind: TaskKind,
        title: String,
        detail: String = "",
        progress: Float? = null,
        canPause: Boolean = false,
        canCancel: Boolean = true,
        onCancel: (() -> Unit)? = null
    ): TaskHandle {
        val id = UUID.randomUUID().toString()
        val info = TaskInfo(
            id = id,
            kind = kind,
            title = title,
            detail = detail,
            progress = progress,
            state = TaskState.RUNNING,
            canPause = canPause,
            canCancel = canCancel
        )
        val handle = TaskHandle(id, this, onCancel)
        handle.canPause = canPause
        synchronized(lock) {
            handles[id] = handle
            _tasks.value = listOf(info) + _tasks.value
            trimFinishedLocked()
        }
        return handle
    }

    internal fun update(
        id: String,
        progress: Float? = null,
        detail: String? = null
    ) {
        synchronized(lock) {
            _tasks.value = _tasks.value.map { item ->
                if (item.id != id || !item.isActive) {
                    item
                } else {
                    item.copy(
                        progress = progress ?: item.progress,
                        detail = detail ?: item.detail,
                        updatedAt = System.currentTimeMillis()
                    )
                }
            }
        }
    }

    internal fun setPaused(id: String, paused: Boolean) {
        synchronized(lock) {
            _tasks.value = _tasks.value.map { item ->
                if (item.id == id && item.isActive) {
                    item.copy(
                        state = if (paused) TaskState.PAUSED else TaskState.RUNNING,
                        updatedAt = System.currentTimeMillis()
                    )
                } else {
                    item
                }
            }
        }
    }

    internal fun finish(id: String, state: TaskState, detail: String? = null) {
        synchronized(lock) {
            handles.remove(id)
            _tasks.value = _tasks.value.map { item ->
                if (item.id == id) {
                    item.copy(
                        state = state,
                        detail = detail ?: item.detail,
                        progress = if (state == TaskState.COMPLETED) 1f else item.progress,
                        updatedAt = System.currentTimeMillis()
                    )
                } else {
                    item
                }
            }
            trimFinishedLocked()
        }
    }

    /** Pausa o reanuda una tarea activa que lo soporte. */
    fun togglePause(id: String) {
        val handle = synchronized(lock) { handles[id] } ?: return
        if (!handle.canPause) return
        handle.setPaused(!handle.isPaused)
    }

    /** Cancela una tarea activa (cooperativamente). */
    fun cancel(id: String) {
        val handle = synchronized(lock) { handles[id] } ?: return
        handle.cancel()
    }

    /** Quita del historial las tareas ya terminadas. */
    fun clearFinished() {
        synchronized(lock) {
            _tasks.value = _tasks.value.filter { it.isActive }
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            if (handles.containsKey(id)) return
            _tasks.value = _tasks.value.filterNot { it.id == id }
        }
    }

    private fun trimFinishedLocked() {
        val active = _tasks.value.count { it.isActive }
        val maxFinished = (MAX_FINISHED - active).coerceAtLeast(0)
        var seenFinished = 0
        _tasks.value = _tasks.value.filter { item ->
            if (item.isActive) {
                true
            } else {
                seenFinished++
                seenFinished <= maxFinished
            }
        }
    }
}

class TaskHandle internal constructor(
    val id: String,
    private val center: TaskCenter,
    private val cancelAction: (() -> Unit)?
) {
    @Volatile
    private var cancelled = false

    @Volatile
    private var paused = false

    @Volatile
    private var finished = false

    @Volatile
    var canPause: Boolean = false
        internal set

    val isCancelled: Boolean get() = cancelled
    val isPaused: Boolean get() = paused
    val isActive: Boolean get() = !cancelled && !finished

    fun updateProgress(progress: Float?, detail: String? = null) {
        if (!isActive) return
        center.update(id, progress, detail)
    }

    /**
     * Llamar dentro de los bucles de copia/lectura de tareas pausables.
     * Bloquea mientras está en pausa y lanza [TaskCancelledException] si se canceló.
     */
    suspend fun awaitActive() {
        while (paused && !cancelled) {
            delay(100)
        }
        if (cancelled) throw TaskCancelledException()
    }

    fun complete(detail: String = "") {
        if (!isActive) return
        finished = true
        center.finish(id, TaskState.COMPLETED, detail)
    }

    fun fail(message: String = "") {
        if (!isActive) return
        finished = true
        center.finish(id, TaskState.FAILED, message)
    }

    internal fun setPaused(value: Boolean) {
        if (!isActive) return
        paused = value
        center.setPaused(id, value)
    }

    internal fun cancel() {
        if (cancelled) return
        cancelled = true
        paused = false
        center.finish(id, TaskState.CANCELLED, "Cancelada")
        try {
            cancelAction?.invoke()
        } catch (_: Exception) {
        }
    }
}
